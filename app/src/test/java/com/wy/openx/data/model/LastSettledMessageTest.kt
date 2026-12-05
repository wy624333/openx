package com.wy.openx.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * `lastSettledOrNull()` 的回归：跳过末尾排队用户消息。
 *
 * 排队气泡是 append 到 messages 末尾的（`sendMessage` 的 queuedMsgId 分支）。
 * 所有「看最后一条是什么」的判定都依赖这个语义，一旦退回 `lastOrNull()`：
 * - 流式正文会另开一个缺 `<thinking>` 开标签的气泡 → AI 思考跑到正文里
 * - 停止时部分内容落库落空
 * - 工具调用前思考不落库、计时不断
 *
 * 这几种都是**静默**的错误（不崩、不报错），所以用测试锁住。
 */
class LastSettledMessageTest {

    private fun user(id: Long, queued: Boolean = false) = ChatMessageModel(
        id = id, role = MessageRole.USER, author = "wy", time = "10:00",
        content = "第 $id 条", queued = queued
    )

    private fun assistant(id: Long, toolName: String? = null, author: String = "构建助手") =
        ChatMessageModel(
            id = id, role = MessageRole.ASSISTANT, author = author, time = "10:00",
            content = "回复 $id", toolName = toolName
        )

    @Test
    fun `空列表返回 null`() {
        assertNull(emptyList<ChatMessageModel>().lastSettledOrNull())
    }

    @Test
    fun `末尾无排队消息时等同于 lastOrNull`() {
        val list = listOf(user(1), assistant(2))
        assertEquals(2L, list.lastSettledOrNull()?.id)
    }

    @Test
    fun `跳过末尾一条排队消息`() {
        val list = listOf(user(1), assistant(2), user(3, queued = true))
        assertEquals(2L, list.lastSettledOrNull()?.id)
    }

    @Test
    fun `跳过末尾多条排队消息`() {
        val list = listOf(user(1), assistant(2), user(3, queued = true), user(4, queued = true))
        assertEquals(2L, list.lastSettledOrNull()?.id)
    }

    @Test
    fun `非排队的用户消息不被跳过`() {
        val list = listOf(assistant(1), user(2))
        assertEquals(2L, list.lastSettledOrNull()?.id)
    }

    @Test
    fun `全是排队消息时返回 null`() {
        val list = listOf(user(1, queued = true), user(2, queued = true))
        assertNull(list.lastSettledOrNull())
    }

    @Test
    fun `工具消息与摘要卡不被跳过`() {
        val list = listOf(user(1), assistant(2, toolName = "read_file"))
        assertEquals(2L, list.lastSettledOrNull()?.id)
        val compacted = listOf(user(1), assistant(2, author = "系统"))
        assertEquals(2L, compacted.lastSettledOrNull()?.id)
    }

    @Test
    fun `排队消息夹在中间时不影响末尾判定`() {
        val list = listOf(user(1, queued = true), assistant(2))
        assertEquals(2L, list.lastSettledOrNull()?.id)
    }
}
