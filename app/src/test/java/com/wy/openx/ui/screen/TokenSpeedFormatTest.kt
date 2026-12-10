package com.wy.openx.ui.screen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 令牌吞吐量统计的格式化逻辑。
 *
 * 这三个数（首字耗时、均速）是用户判断渠道质量的依据，四舍五入写错就会误导判断，
 * 所以边界值必须钉死：0.95s 该显示 950ms 还是 1.0s、9.96 t/s 该进位到 10 还是留 10.0。
 */
class TokenSpeedFormatTest {

    // ===== 首字耗时 =====

    @Test
    fun `不足一秒显示整数毫秒`() {
        assertEquals("0ms", formatFirstToken(0))
        assertEquals("1ms", formatFirstToken(1))
        assertEquals("350ms", formatFirstToken(350))
        assertEquals("999ms", formatFirstToken(999))
    }

    @Test
    fun `一秒起保留一位小数`() {
        assertEquals("1.0s", formatFirstToken(1000))
        assertEquals("1.2s", formatFirstToken(1200))
        assertEquals("12.3s", formatFirstToken(12300))
    }

    @Test
    fun `毫秒到秒的四舍五入不出现两位小数`() {
        // 1049ms → 1.0s（1049+50=1099, /100=10 → 1.0）
        assertEquals("1.0s", formatFirstToken(1049))
        // 1050ms → 1.1s（1050+50=1100, /100=11 → 1.1）
        assertEquals("1.1s", formatFirstToken(1050))
    }

    @Test
    fun `长耗时不会退化成科学计数或负数`() {
        assertEquals("60.0s", formatFirstToken(60000))
        assertEquals("120.0s", formatFirstToken(120000))
    }

    // ===== 平均生成速度 =====

    @Test
    fun `缺任一数据时不出数`() {
        assertNull(formatTokensPerSecond(0, 4000L))
        assertNull(formatTokensPerSecond(100, null))
        assertNull(formatTokensPerSecond(100, null))
        assertNull(formatTokensPerSecond(-5, 4000L))
    }

    @Test
    fun `生成窗口过短时不显示速度`() {
        // 总耗时 1100ms，首字 1000ms → 生成窗口只有 100ms，采样噪声太大
        assertNull(formatTokensPerSecond(50, 100L))
        // 边界：299ms 仍不出数
        assertNull(formatTokensPerSecond(50, 299L))
        // 300ms 起才出数；166.67 t/s 按「10 以上取整」得 167
        assertEquals("167 t/s", formatTokensPerSecond(50, 300L))
    }

    @Test
    fun `速度从首字算起而非从请求发出算起`() {
        // 总 10s，首字 9s → 生成窗口 1s；输出 20 token → 20 t/s
        // 若错误地从请求发出算（10s），会得到 2 t/s
        assertEquals("20 t/s", formatTokensPerSecond(20, 1000L))
    }

    @Test
    fun `十以下保留一位小数`() {
        // 5 token / 1s = 5.0
        assertEquals("5.0 t/s", formatTokensPerSecond(5, 1000L))
        // 9.9 token/s
        assertEquals("9.9 t/s", formatTokensPerSecond(99, 10_000L))
    }

    @Test
    fun `十及以上取整`() {
        assertEquals("10 t/s", formatTokensPerSecond(100, 10_000L))
        assertEquals("125 t/s", formatTokensPerSecond(1000, 8000L))
    }

    @Test
    fun `生成窗口为零或负时不崩且不出数`() {
        assertNull(formatTokensPerSecond(100, 0L))
        // firstTokenMs 大于 timeMs 属异常数据，按无窗口处理
        assertNull(formatTokensPerSecond(100, -500L))
    }
}
