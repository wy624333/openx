package com.wy.openx.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentThinkingFilterTest {
    @Test
    fun `正常正文里的行内代码标签不被剥离`() {
        val filter = ChatRepository.ContentThinkingFilter()
        val text = "支持 `<thinking>` 与 `</thinking>` 字面量"
        assertEquals(text, filter.feed(text) + filter.flush())
        assertEquals("", filter.strippedThinking.toString())
    }

    @Test
    fun `剥离包含字面量闭合标签的思考块`() {
        val filter = ChatRepository.ContentThinkingFilter()
        val input = "<thinking>推理里的 `</thinking>` 字面量，以及 `</thinking>` 仍属思考</thinking>真正正文"
        assertEquals("真正正文", filter.feed(input) + filter.flush())
        assertTrue(filter.strippedThinking.contains("仍属思考"))
    }

    @Test
    fun `跨分片的标签与代码围栏`() {
        val filter = ChatRepository.ContentThinkingFilter()
        val chunks = listOf(
            "<thi",
            "nking>第一段\n```",
            "\n</thinking>\n```\n仍然思考</think",
            "ing>可见正文"
        )
        val out = buildString { chunks.forEach { append(filter.feed(it)) } ; append(filter.flush()) }
        assertEquals("可见正文", out)
        assertTrue(filter.strippedThinking.contains("仍然思考"))
    }

    @Test
    fun `只有思考包裹时正文为空`() {
        val filter = ChatRepository.ContentThinkingFilter()
        assertEquals("", filter.feed("<thinking>只有思考</thinking>") + filter.flush())
    }
}
