package com.wy.openx.data.util

import android.content.Context
import android.net.Uri
import java.io.BufferedReader
import java.io.InputStreamReader

object FileContentReader {
    private const val MAX_READ_CHARS = 2_000_000

    /**
     * 二进制判定采样字节数。
     *
     * 只取开头一段而不是整份文件：二进制格式的魔数、NUL 填充、非 UTF-8 字节序列在头部
     * 就会出现（JPEG 的 `FF D8 FF E0`、ZIP 的 `PK\x03\x04`、PDF 的 `%PDF`），扫全文件是
     * 白烧 IO。
     */
    private const val BINARY_PROBE_BYTES = 4096

    /** 采样段内不可打印字节占比超过该阈值即判为二进制。 */
    private const val BINARY_NON_PRINTABLE_RATIO = 0.1

    /** 判定为二进制时的返回值：空串表示「没有可读文本」，调用方据此不生成预览。 */
    private const val BINARY_RESULT = ""

    fun readText(context: Context, uri: Uri): Result<String> {
        return runCatching {
            context.contentResolver.openInputStream(uri).use { inputStream ->
                requireNotNull(inputStream) { "无法打开文件流" }
                // 必须先探测二进制再按文本解码：图片/压缩包/PDF 直接当 UTF-8 读会得到
                // 一屏乱码（用户看到的就是把 JPEG 的 Exif 段当正文显示）。
                // 探测与读取共用同一个流，用 mark/reset 回到起点，避免重复 openInputStream。
                if (!inputStream.markSupported()) {
                    inputStream.buffered().let { buffered ->
                        return@use readTextFrom(buffered)
                    }
                }
                inputStream.mark(BINARY_PROBE_BYTES)
                val probe = ByteArray(BINARY_PROBE_BYTES)
                val probed = inputStream.read(probe)
                inputStream.reset()
                if (probed > 0 && isBinary(probe, probed)) {
                    BINARY_RESULT
                } else {
                    readTextFrom(inputStream)
                }
            }
        }
    }

    private fun readTextFrom(inputStream: java.io.InputStream): String =
        BufferedReader(InputStreamReader(inputStream)).use { reader ->
            val buf = CharArray(MAX_READ_CHARS)
            val read = reader.read(buf)
            val content = if (read < 0) "" else String(buf, 0, read)
            // 超大文件截断，防止 OOM
            if (reader.read() >= 0) {
                content + "\n\n[文件过大，已截断至前 ${MAX_READ_CHARS / 10000} 万字符]"
            } else content
        }

    /**
     * 采样段是否像二进制。
     *
     * 判据取两条任一命中：出现 NUL 字节（文本文件不会有），或不可打印字节占比超阈值。
     * 只按「不可打印占比」单条判会把 UTF-8 中文误杀——多字节序列在字节层面都是高位字节，
     * 先按 UTF-8 解码再用 [Character.isISOControl] 判，中文能正确算作可打印。
     *
     * internal 而非 private：判定阈值直接决定「会不会把中文源码误杀成二进制」，
     * 必须能被单测锁定。
     */
    internal fun isBinary(bytes: ByteArray, length: Int): Boolean {
        for (i in 0 until length) {
            if (bytes[i] == 0.toByte()) return true
        }
        val decoded = String(bytes, 0, length, Charsets.UTF_8)
        if (decoded.isEmpty()) return false
        var nonPrintable = 0
        for (ch in decoded) {
            // 允许常见文本控制符：\t \n \r \f \b
            if (Character.isISOControl(ch) && ch !in "\t\n\r\u000C\b") nonPrintable++
        }
        return nonPrintable.toDouble() / decoded.length > BINARY_NON_PRINTABLE_RATIO
    }
}
