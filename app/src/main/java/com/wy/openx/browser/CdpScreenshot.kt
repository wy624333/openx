package com.wy.openx.browser

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.Process
import android.util.Base64
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.wy.openx.container.FileLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.Random

private const val TAG = "CdpScreenshot"
private const val DEVTOOLS_SOCKET_PREFIX = "webview_devtools_remote_"
private const val SOCKET_TIMEOUT_MS = 3_000
private const val CALL_TIMEOUT_MS = 10_000
/** 单帧上限：412×915 的 JPEG base64 约几百 KB，留足余量但拦住异常大帧。 */
private const val MAX_FRAME_BYTES = 32L * 1024 * 1024
private const val MAX_HEADER_BYTES = 8 * 1024
/** 等响应期间最多跳过多少条事件消息（CDP 会主动推事件）。 */
private const val MAX_SKIPPED_MESSAGES = 32

/** 一个可截图的页面 target。 */
private data class PageTarget(val id: String, val url: String, val wsPath: String)

/**
 * 通过 Chrome DevTools Protocol 给 WebView 截图。
 *
 * 为什么需要它：WebView 平时是 `LAYER_TYPE_HARDWARE`，WebGL / `<video>` / canvas 的内容
 * 全在 GPU 纹理里。`wv.draw(softwareCanvas)` 只能遍历 display list 里的普通绘制指令，
 * 抓不到这些内容（画出来是空白）；`PixelCopy` 抓的是窗口合成结果，能抓到，但要求
 * WebView 真的显示在屏幕内——而 AI 操作浏览器时面板是关着的，WebView 挂在 1×1、
 * `translationX -10000` 的 hiddenHost 上，PixelCopy 同样拿不到。
 *
 * CDP 的 `Page.captureScreenshot` 由 Chromium 自己从合成器输出帧，与 View 是否挂在
 * 窗口、是否在屏幕内、用什么 LayerType 全部无关，也不需要移动 WebView（移动会触发
 * detach/re-attach，导致 viewport 变化、页面重排，截图内容与 AI 后续操作的状态对不上）。
 *
 * ## 为什么不直接用 OkHttp 的 WebSocket
 *
 * WebView 的 devtools server **只监听抽象 unix socket**（`webview_devtools_remote_<pid>`），
 * 不开 TCP 端口。`/json/list` 里返回的 `webSocketDebuggerUrl` 却是
 * `ws://localhost:9222/devtools/page/<id>` —— 那是给 `adb forward` 场景用的，
 * 在 App 进程内连不上。所以在 unix socket 上自己说一遍 WebSocket 协议：
 * 握手 + 掩码帧收发。截图是低频操作，帧数固定（一问一答），实现量可控。
 *
 * 前提：[android.webkit.WebView.setWebContentsDebuggingEnabled] 必须已开启，
 * 见 [BrowserManager] 初始化处的说明。
 */
internal object CdpScreenshot {

    /**
     * 对指定页面截图。返回 null 表示 CDP 不可用（未开调试 / 找不到 target / 调用失败），
     * 由调用方退回 PixelCopy 或软件绘制。
     *
     * @param pageUrl 目标页面地址，用于在多标签间定位；为 null 或匹配不上时取第一个页面
     */
    suspend fun capture(pageUrl: String?, quality: Int): Bitmap? = withContext(Dispatchers.IO) {
        val targets = runCatching { discoverPages() }.getOrElse {
            FileLogger.w(TAG, "发现 devtools 端点失败: ${it.message}")
            return@withContext null
        }
        if (targets.isEmpty()) {
            FileLogger.w(TAG, "没有可用的 devtools 页面 target")
            return@withContext null
        }
        val target = pickTarget(targets, pageUrl)
        withTimeoutOrNull(CALL_TIMEOUT_MS.toLong()) {
            runCatching { callCaptureScreenshot(target.wsPath, quality) }.getOrElse {
                FileLogger.w(TAG, "captureScreenshot 失败: ${it.message}")
                null
            }
        }
    }

    /**
     * 在多标签里定位目标页。
     *
     * 优先按 url 精确匹配（忽略末尾斜杠——站点普遍会补一个，但 `/json/list` 里的 url
     * 是最终地址）。匹配不上时退回第一个页面：AI 通常只开一个标签，
     * 此时「唯一那个」就是目标。
     */
    private fun pickTarget(targets: List<PageTarget>, pageUrl: String?): PageTarget {
        val want = pageUrl?.trim()?.trimEnd('/')
        if (!want.isNullOrEmpty()) {
            targets.firstOrNull { it.url.trimEnd('/') == want }?.let { return it }
        }
        return targets.first()
    }

    /**
     * 从 devtools unix socket 读 `/json/list`，解析出页面 target。
     *
     * socket 名带本进程 pid：每个 App 进程各自起一个 devtools server，
     * 用 pid 定位才能保证连的是自己进程里的 WebView。
     */
    private fun discoverPages(): List<PageTarget> {
        val body = LocalSocket().use { sock ->
            sock.connect(
                LocalSocketAddress(
                    DEVTOOLS_SOCKET_PREFIX + Process.myPid(),
                    LocalSocketAddress.Namespace.ABSTRACT
                )
            )
            sock.soTimeout = SOCKET_TIMEOUT_MS
            // Connection: close 让服务端回完就断开，readBytes 能读到 EOF 而不是干等超时
            val req = "GET /json/list HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n"
            sock.outputStream.write(req.toByteArray(Charsets.UTF_8))
            sock.outputStream.flush()
            String(sock.inputStream.readBytes(), Charsets.UTF_8)
        }
        val json = body.substringAfter("\r\n\r\n", "")
        if (json.isBlank()) return emptyList()
        val arr = runCatching { JsonParser.parseString(json).asJsonArray }.getOrNull()
            ?: return emptyList()
        return arr.mapNotNull { el ->
            val o = runCatching { el.asJsonObject }.getOrNull() ?: return@mapNotNull null
            val type = o.get("type")?.asString
            val id = o.get("id")?.asString
            val ws = o.get("webSocketDebuggerUrl")?.asString
            if (type != "page" || id.isNullOrBlank() || ws.isNullOrBlank()) return@mapNotNull null
            // ws://localhost:9222/devtools/page/<id> → /devtools/page/<id>
            val path = ws.substringAfter("://", ws).substringAfter('/', "").let { "/$it" }
            PageTarget(id = id, url = o.get("url")?.asString.orEmpty(), wsPath = path)
        }
    }

    /**
     * 在 devtools unix socket 上跑一次 WebSocket 会话，取回 `Page.captureScreenshot` 结果。
     *
     * 每次调用新建连接（不复用）：截图是低频操作，连接生命周期短反而省去
     * 「连接被对端关掉后要重连」的状态管理。
     */
    private fun callCaptureScreenshot(wsPath: String, quality: Int): Bitmap? {
        val socket = LocalSocket()
        try {
            socket.connect(
                LocalSocketAddress(
                    DEVTOOLS_SOCKET_PREFIX + Process.myPid(),
                    LocalSocketAddress.Namespace.ABSTRACT
                )
            )
            socket.soTimeout = CALL_TIMEOUT_MS
            val input = socket.inputStream
            val output = socket.outputStream

            handshake(output, input, wsPath)

            val params = JsonObject().apply {
                addProperty("format", "jpeg")
                addProperty("quality", quality.coerceIn(1, 100))
                // 只抓视口。captureBeyondViewport=true 会把整页拼成长图，
                // 与 AI「看看现在屏幕上是什么」的诉求不符，且超大页面会吃满内存。
                addProperty("captureBeyondViewport", false)
                // **必须为 false**。实测（Android 14 / WebView 120）：
                // fromSurface=true（默认）抓的是窗口合成后的 surface，WebView 的 WebGL
                // 内容不在其中，截出来立方体位置是空白；false 走 renderer 视图合成，
                // WebGL 正常出图。两者字节数也不同（76KB vs 95KB）。
                addProperty("fromSurface", false)
            }
            val msg = JsonObject().apply {
                addProperty("id", 1)
                addProperty("method", "Page.captureScreenshot")
                add("params", params)
            }.toString()
            writeTextFrame(output, msg)

            // 只认 id=1 的响应；CDP 可能先推若干事件（无 id 字段）
            repeat(MAX_SKIPPED_MESSAGES) {
                val text = readMessage(input) ?: return null
                val obj = runCatching { JsonParser.parseString(text).asJsonObject }.getOrNull()
                    ?: return@repeat
                if (obj.get("id")?.asInt != 1) return@repeat
                obj.getAsJsonObject("error")?.let {
                    FileLogger.w(TAG, "CDP 返回错误: ${it.get("message")?.asString}")
                    return null
                }
                val data = obj.getAsJsonObject("result")?.get("data")?.asString ?: return null
                val bytes = Base64.decode(data, Base64.DEFAULT)
                return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
            FileLogger.w(TAG, "等 captureScreenshot 响应时跳过事件过多，放弃")
            return null
        } finally {
            runCatching { socket.close() }
        }
    }

    /** WebSocket 握手。devtools server 不校验 Origin，只要 Sec-WebSocket-Key 合法。 */
    private fun handshake(output: OutputStream, input: InputStream, wsPath: String) {
        val keyBytes = ByteArray(16).also { Random().nextBytes(it) }
        val key = Base64.encodeToString(keyBytes, Base64.NO_WRAP)
        val req = buildString {
            append("GET ").append(wsPath).append(" HTTP/1.1\r\n")
            append("Host: localhost\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Key: ").append(key).append("\r\n")
            append("Sec-WebSocket-Version: 13\r\n")
            append("\r\n")
        }
        output.write(req.toByteArray(Charsets.UTF_8))
        output.flush()

        val header = readHttpHeader(input)
        val statusLine = header.lineSequence().firstOrNull().orEmpty()
        if (!statusLine.contains("101")) {
            throw IllegalStateException("WebSocket 握手失败: $statusLine")
        }
    }

    /** 逐字节读到 `\r\n\r\n` 为止，返回含头的字符串。 */
    private fun readHttpHeader(input: InputStream): String {
        val buf = ByteArrayOutputStream()
        var matched = 0
        while (buf.size() < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b < 0) break
            buf.write(b)
            matched = when {
                b == '\r'.code && (matched == 0 || matched == 2) -> matched + 1
                b == '\n'.code && (matched == 1 || matched == 3) -> matched + 1
                b == '\r'.code -> 1
                else -> 0
            }
            if (matched == 4) break
        }
        return String(buf.toByteArray(), Charsets.UTF_8)
    }

    /** 发一个带掩码的文本帧（RFC 6455：客户端发出的帧必须掩码）。 */
    private fun writeTextFrame(output: OutputStream, text: String) {
        val payload = text.toByteArray(Charsets.UTF_8)
        val mask = ByteArray(4).also { Random().nextBytes(it) }
        val frame = ByteArrayOutputStream()
        frame.write(0x81) // FIN=1, opcode=1(text)
        when {
            payload.size < 126 -> frame.write(0x80 or payload.size)
            payload.size <= 0xFFFF -> {
                frame.write(0x80 or 126)
                frame.write((payload.size shr 8) and 0xFF)
                frame.write(payload.size and 0xFF)
            }
            else -> {
                frame.write(0x80 or 127)
                for (i in 7 downTo 0) frame.write(((payload.size.toLong() shr (8 * i)) and 0xFF).toInt())
            }
        }
        frame.write(mask)
        for (i in payload.indices) {
            frame.write((payload[i].toInt() xor mask[i % 4].toInt()) and 0xFF)
        }
        output.write(frame.toByteArray())
        output.flush()
    }

    /**
     * 读一条完整消息（可能被拆成多个 continuation 帧）。
     * 返回 null = 对端关闭或数据异常。
     */
    private fun readMessage(input: InputStream): String? {
        val acc = ByteArrayOutputStream()
        while (true) {
            val b0 = input.read()
            val b1 = input.read()
            if (b0 < 0 || b1 < 0) return null
            val fin = (b0 and 0x80) != 0
            val opcode = b0 and 0x0F
            val masked = (b1 and 0x80) != 0
            var len = (b1 and 0x7F).toLong()
            if (len == 126L) {
                val hi = input.read()
                val lo = input.read()
                if (hi < 0 || lo < 0) return null
                len = ((hi shl 8) or lo).toLong()
            } else if (len == 127L) {
                var v = 0L
                for (i in 0 until 8) {
                    val b = input.read()
                    if (b < 0) return null
                    v = (v shl 8) or b.toLong()
                }
                len = v
            }
            if (len < 0 || len > MAX_FRAME_BYTES) {
                FileLogger.w(TAG, "帧长度异常: $len")
                return null
            }
            val maskKey = if (masked) ByteArray(4).also { readFully(input, it) } else null
            val payload = ByteArray(len.toInt())
            readFully(input, payload)
            if (maskKey != null) {
                for (i in payload.indices) {
                    payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
                }
            }
            when (opcode) {
                0x1, 0x0 -> { // text / continuation
                    acc.write(payload)
                    if (fin) return String(acc.toByteArray(), Charsets.UTF_8)
                }
                0x8 -> return null // close
                // ping/pong：不回 pong。响应帧很小且紧跟其后，对端不会因缺 pong 断开
                0x9, 0xA -> Unit
                else -> if (fin) return null
            }
        }
    }

    private fun readFully(input: InputStream, dest: ByteArray) {
        var off = 0
        while (off < dest.size) {
            val n = input.read(dest, off, dest.size - off)
            if (n < 0) throw IllegalStateException("socket 提前 EOF（已读 $off/${dest.size}）")
            off += n
        }
    }
}
