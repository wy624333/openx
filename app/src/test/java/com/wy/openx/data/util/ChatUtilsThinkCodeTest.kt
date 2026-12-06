package com.wy.openx.data.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 思考内容里出现 `</think` **字面量**（代码/行内引用）时的解析行为。
 *
 * ## 为什么需要这组用例
 * `THINK_CAPTURE` 是非贪婪的，在遇到的第一个 `</think` 处就闭合。而 AI 在思考里
 * 讨论这个标签本身、或贴一段含该标签的示例代码时，那个 `</think` 只是**字面量**，
 * 于是后半段思考被整段判成正文漏到气泡里（用户报的「思考内容跑出来」）。
 *
 * 修法：含反引号时改走 `scanExtract` 手动扫描，跳过代码区间内的标签。
 */
class ChatUtilsThinkCodeTest {

    @Test
    fun `思考里的行内代码含闭合标签字面量时不提前闭合`() {
        val content = "<think>讨论：`</think` 出现即表示思考结束。后面还有思考。</think>正文"
        val (body, thinking) = ChatUtils.extractThinkingContent(content)
        assertEquals("正文", body)
        assertEquals("讨论：`</think` 出现即表示思考结束。后面还有思考。", thinking)
    }

    @Test
    fun `思考里的围栏代码含闭合标签字面量时不提前闭合`() {
        val content = "<think>示例：\n```\n</think>\n```\n继续思考</think>真正的正文"
        val (body, thinking) = ChatUtils.extractThinkingContent(content)
        assertEquals("真正的正文", body)
        assertTrue("思考里应保留代码块", thinking.contains("</think>"))
        assertTrue("思考后半段不该漏出去", thinking.contains("继续思考"))
    }

    @Test
    fun `思考里的围栏代码含开标签字面量时不额外开段`() {
        val content = "<think>示例：\n```kotlin\nval s = \"<think>\"\n```\n结论</think>正文"
        val (body, thinking) = ChatUtils.extractThinkingContent(content)
        assertEquals("正文", body)
        assertEquals("示例：\n```kotlin\nval s = \"<think>\"\n```\n结论", thinking)
    }

    @Test
    fun `正文里的行内代码含闭合标签字面量时不被剥掉`() {
        val content = "说明：`</think` 是闭合标签，别乱写"
        val (body, thinking) = ChatUtils.extractThinkingContent(content)
        assertEquals("说明：`</think` 是闭合标签，别乱写", body)
        assertEquals("", thinking)
    }

    @Test
    fun `正文里的围栏代码含闭合标签字面量时不被剥掉`() {
        val content = "看这段：\n```\n</think>\n```\n完"
        val (body, thinking) = ChatUtils.extractThinkingContent(content)
        assertEquals("看这段：\n```\n</think>\n```\n完", body)
        assertEquals("", thinking)
    }

    @Test
    fun `流式中未闭合的围栏把剩余内容都算思考`() {
        val content = "<think>正在写代码\n```kotlin\nval x = \"</think\"\n"
        val (body, thinking) = ChatUtils.extractThinkingContent(content, cacheable = false)
        assertEquals("", body)
        assertTrue(thinking.contains("val x"))
        assertTrue("未闭合围栏内的标签是字面量，不能闭合思考", thinking.contains("</think"))
    }

    @Test
    fun `未闭合的行内代码不吞掉后续正文`() {
        val content = "<think>想完了</think>正文里有个孤立反引号 ` 后面还有正文"
        val (body, thinking) = ChatUtils.extractThinkingContent(content)
        assertEquals("正文里有个孤立反引号 ` 后面还有正文", body)
        assertEquals("想完了", thinking)
    }

    @Test
    fun `多段思考各自保留且段间换行`() {
        val content = "<think>第一段</think>中间正文<think>第二段</think>结尾正文"
        val (body, thinking) = ChatUtils.extractThinkingContent(content)
        assertEquals("中间正文结尾正文", body)
        assertEquals("第一段\n第二段", thinking)
    }

    @Test
    fun `代码外的孤立闭合标签仍然被剥掉`() {
        val content = "正文开头</think:6124c78e>正文结尾，`</think` 这个保留"
        val (body, thinking) = ChatUtils.extractThinkingContent(content)
        assertEquals("正文开头正文结尾，`</think` 这个保留", body)
        assertEquals("", thinking)
    }

    @Test
    fun `两条路径（正则 vs 扫描）在无标签字面量时结果一致`() {
        // 开头拼一段行内代码，强制走 scanExtract 分支；它只会进正文。
        // （拼在末尾不行：未闭合思考会把尾部内容全算进去，两路径自然不同。）
        val cases = listOf(
            "<think>思考</think>正文",
            "<thinking>思考</thinking>正文",
            "<think:abc123>思考</think:abc123>正文",
            "正文<think>还没想完",
            "纯正文没有任何标签",
            "<think>A</think><think>B</think>尾",
            ""
        )
        for (c in cases) {
            val viaRegex = ChatUtils.extractThinkingContent(c, cacheable = false)
            val viaScan = ChatUtils.extractThinkingContent("`x`" + c, cacheable = false)
            assertEquals("内容 [$c] 的思考应一致", viaRegex.second, viaScan.second)
            assertEquals("内容 [$c] 的正文应只多出那段代码", "`x`" + viaRegex.first, viaScan.first)
        }
    }
}
