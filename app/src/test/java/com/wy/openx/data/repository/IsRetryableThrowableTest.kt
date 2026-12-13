package com.wy.openx.data.repository

import com.google.gson.JsonIOException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketException
import java.net.SocketTimeoutException

/**
 * 异常链判定：包装过的网络故障必须仍被识别为可重试。
 *
 * ## 真机 bug
 * 请求体写入阶段碰到 `SocketException: Broken pipe`（客户端复用了服务端已关闭的
 * keep-alive 连接），Gson 把它包成 `JsonIOException`。
 *
 * `JsonIOException` 继承 **RuntimeException** 而不是 IOException，message 里也没有
 * HTTP 状态码 —— 于是旧的 `isRetryable`（`e is IOException` + message 里的 HTTP 码）
 * 两条判断全部落空，判定为**不可重试**。
 *
 * 结果：一次重发就能恢复的抖动，直接在正文里写成
 * 「[工具链中断：后续请求出错 java.net.SocketException: Broken pipe，基于已获得的信息继续。]」
 *
 * 日志实证（session-572）：`REQUEST #69` → 28ms 后 `ERROR #69 JsonIOException: Broken pipe`
 * → 3ms 后 `REQUEST #70` → 2分35秒后 `RESPONSE #70` 成功。
 */
class IsRetryableThrowableTest {

    @Test
    fun `Gson 包装的 Broken pipe 应可重试`() {
        // 真实形态：JsonIOException(cause = SocketException)
        val e = JsonIOException(SocketException("Broken pipe"))
        assertTrue("JsonIOException 包装的 Broken pipe 必须可重试", isRetryableThrowable(e))
    }

    @Test
    fun `裸 SocketException 可重试`() {
        assertTrue(isRetryableThrowable(SocketException("Broken pipe")))
        assertTrue(isRetryableThrowable(SocketTimeoutException("timeout")))
    }

    @Test
    fun `多层包装仍能挖到 IOException`() {
        val deep = RuntimeException("outer", IllegalStateException("mid", IOException("inner")))
        assertTrue(isRetryableThrowable(deep))
    }

    @Test
    fun `纯业务异常不可重试`() {
        // 序列化逻辑错误（如循环引用）不是网络故障，不该被当成可重试
        val e = JsonIOException("circular reference")
        assertFalse(isRetryableThrowable(e))

        assertFalse(isRetryableThrowable(IllegalArgumentException("bad arg")))
        assertFalse(isRetryableThrowable(RuntimeException("boom")))
    }

    @Test
    fun `自身无 cause 的 IOException 可重试`() {
        assertTrue(isRetryableThrowable(IOException("connection reset")))
    }
}
