package com.wy.openx.data.remote

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 锁定 `ChatMessageDto.content` 一定被序列化出来。
 *
 * ## 为什么必须锁
 * `ChatRepository` 用默认 `Gson()`（`serializeNulls=false`）。该配置下 Gson 遇到
 * JsonNull 会走 `nullValue()`，而 **字段名一起被跳过**；字段若为可空类型，Kotlin null
 * 更早在反射层就被跳过、连自定义适配器都不调用。两种情况产出的 JSON 都是
 * `{"role":"assistant","tool_calls":[...]}` —— 没有 content。
 *
 * 按严格 schema 校验的上游会直接 400：
 * `messages[N]: missing field content`。用户侧表现为「发图片链接必失败、
 * 直接加图正常」——因为链接触发工具调用，回传的 assistant(tool_calls) 消息正是无正文那条。
 */
class ChatMessageDtoContentFieldTest {

    /** 与 ChatRepository 的 `private val gson = Gson()` 保持一致。 */
    private val gson = Gson()

    private fun toolCallDto(content: com.google.gson.JsonElement) =
        gson.toJson(
            ChatMessageDto(
                role = "assistant",
                content = content,
                toolCalls = listOf(
                    com.wy.openx.tools.ToolCall(
                        id = "call_1",
                        function = com.wy.openx.tools.ToolCallFunction(
                            name = "web_fetch",
                            arguments = """{"url":"https://x.com/a.jpg"}"""
                        )
                    )
                )
            )
        )

    @Test
    fun `无正文的 tool_calls 消息仍带 content 且值为 null`() {
        val json = toolCallDto(JsonNull.INSTANCE)
        assertTrue("content 字段被丢掉了: $json", json.contains("\"content\""))
        assertTrue("content 应为显式 null: $json", json.contains("\"content\":null"))
        assertTrue(json.contains("\"tool_calls\""))
    }

    @Test
    fun `有正文的 tool_calls 消息保留正文`() {
        val json = toolCallDto(JsonPrimitive("我先看一眼这个链接"))
        assertTrue(json.contains("\"content\":\"我先看一眼这个链接\""))
    }

    @Test
    fun `多模态数组 content 原样序列化`() {
        val parts = JsonArray().apply {
            add(JsonObject().apply {
                addProperty("type", "text"); addProperty("text", "看这张图")
            })
            add(JsonObject().apply {
                addProperty("type", "image_url")
                add("image_url", JsonObject().apply { addProperty("url", "data:image/jpeg;base64,AAA") })
            })
        }
        val json = gson.toJson(ChatMessageDto(role = "user", content = parts))
        val back = gson.fromJson(json, ChatMessageDto::class.java)
        assertTrue(back.content is JsonArray)
        val arr = back.content as JsonArray
        assertEquals(2, arr.size())
        assertEquals("image_url", arr[1].asJsonObject.get("type").asString)
        assertEquals(
            "data:image/jpeg;base64,AAA",
            arr[1].asJsonObject.getAsJsonObject("image_url").get("url").asString
        )
    }

    @Test
    fun `默认构造的 content 是 JsonNull 而非缺字段`() {
        val json = gson.toJson(ChatMessageDto(role = "tool", content = JsonPrimitive("结果")))
        assertTrue(json.contains("\"content\":\"结果\""))

        val bare = gson.toJson(ChatMessageDto(role = "system", content = JsonNull.INSTANCE))
        assertTrue("system 消息也不能丢 content: $bare", bare.contains("\"content\":null"))
    }

    @Test
    fun `其他可选字段仍按默认省略`() {
        // 修复只针对 content，不能把 tool_call_id / reasoning_content 也变成 null 发出去
        val json = gson.toJson(ChatMessageDto(role = "user", content = JsonPrimitive("hi")))
        assertFalse("不该带 tool_call_id", json.contains("tool_call_id"))
        assertFalse("不该带 reasoning_content", json.contains("reasoning_content"))
        assertFalse("不该带 tool_calls", json.contains("tool_calls"))
    }

    @Test
    fun `srcMsgId 是 transient 不进请求体`() {
        val json = gson.toJson(ChatMessageDto(role = "user", content = JsonPrimitive("hi"), srcMsgId = 42L))
        assertFalse(json.contains("srcMsgId"))
        assertFalse(json.contains("42"))
    }
}
