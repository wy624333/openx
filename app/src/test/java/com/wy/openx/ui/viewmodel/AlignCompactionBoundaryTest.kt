package com.wy.openx.ui.viewmodel

import com.wy.openx.data.model.ChatMessageModel
import com.wy.openx.data.model.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 折叠边界修正：只跳过「孤立的旧格式 tool 结果」，新格式工具消息原样接受。
 *
 * ## 为什么这条规则很窄
 * 现在的工具消息是**单条就地更新**：一条消息同时含 toolName 与 toolResult，
 * 拆协议时自己就展开成 `assistant(tool_calls) + tool(result)`，配对完整。
 * 它被折叠或被保留都安全，所以不该因为它而移动边界。
 *
 * 只有**旧格式**（升级前落库的 `assistant(tool_calls)` + `system(result)` 两条）
 * 才会出问题：boundary 若落在两者之间，result 失去配对的 tool_calls → 上游 400。
 *
 * ## 两次踩坑（都别重犯）
 * 1. `while (msgs[b].toolName != null) b++`：把边界一路推到末尾。工具循环内压缩的
 *    保留尾恰好经常全是刚执行完的工具消息，于是 `b >= size` → **整次压缩被放弃**，
 *    压缩卡不显示（日志：`就地压缩落库: 边界=90/92` 之后再无「压缩事务提交后」）。
 * 2. 改成「向前回退到真实用户消息」：长工具链里一退退到 17，只折叠 17 条，
 *    压缩后仍有 70K，很快又达阈值再次压缩（用户报「30 几 K 就又触发压缩」）。
 *    日志：`就地压缩落库: 边界=152/169` → `事后: boundary=17 | 压缩17条
 *    保留152条(≈53704tok) 预估合计≈70378tok`。
 */
class AlignCompactionBoundaryTest {

    private fun user(id: Long) = ChatMessageModel(id, MessageRole.USER, "我", "10:00", "请求$id")

    private fun assistant(id: Long) =
        ChatMessageModel(id, MessageRole.ASSISTANT, "AI", "10:00", "回复$id")

    /** 新格式：一条消息同时含调用与结果。 */
    private fun tool(id: Long) = ChatMessageModel(
        id, MessageRole.ASSISTANT, "AI", "10:00", "工具$id",
        toolName = "terminal", toolResult = "ok", toolCallId = "call_$id"
    )

    /** 旧格式：孤立的 result（toolName 为空但有 toolResult）。 */
    private fun orphanResult(id: Long) = ChatMessageModel(
        id, MessageRole.SYSTEM, "系统", "10:00", "结果$id",
        toolResult = "ok", toolCallId = "call_$id"
    )

    @Test
    fun `新格式工具消息不移动边界`() {
        // 复刻真机形态：边界 5 落在工具消息上，不能推走、更不能回退
        val msgs = listOf(user(1), assistant(2), tool(3), tool(4), tool(5), tool(6), tool(7))
        assertEquals("边界应保持在 5", 5, alignCompactionBoundary(msgs, 5))
    }

    @Test
    fun `连续新格式工具消息到末尾也不放弃`() {
        // 边界 3 之后全是工具消息：旧实现会推到 7 然后 return false（压缩被丢弃）
        val msgs = listOf(user(1), assistant(2), tool(3), tool(4), tool(5))
        assertEquals(3, alignCompactionBoundary(msgs, 3))
    }

    @Test
    fun `旧格式孤立 result 被跳过`() {
        // 边界 2 是孤立 result，其配对 call 在 1（已被折叠）→ 必须跳过
        val msgs = listOf(user(1), assistant(2), orphanResult(3), user(4))
        assertEquals(3, alignCompactionBoundary(msgs, 2))
    }

    @Test
    fun `连续多个旧格式孤立 result 全部跳过`() {
        val msgs = listOf(user(1), assistant(2), orphanResult(3), orphanResult(4), user(5))
        assertEquals(4, alignCompactionBoundary(msgs, 2))
    }

    @Test
    fun `越界或零边界返回负值`() {
        val msgs = listOf(user(1), assistant(2))
        assertEquals(-1, alignCompactionBoundary(msgs, 0))
        assertEquals(-1, alignCompactionBoundary(msgs, 2))
        assertEquals(-1, alignCompactionBoundary(msgs, 99))
    }

    @Test
    fun `末尾全是孤立 result 时返回负值`() {
        // 没有任何可保留的完整消息 → 放弃本次压缩（不能把 result 全丢了）
        val msgs = listOf(user(1), assistant(2), orphanResult(3), orphanResult(4))
        assertEquals(-1, alignCompactionBoundary(msgs, 2))
    }

    @Test
    fun `普通消息边界原样返回`() {
        val msgs = listOf(user(1), assistant(2), user(3), assistant(4))
        assertEquals(2, alignCompactionBoundary(msgs, 2))
    }
}
