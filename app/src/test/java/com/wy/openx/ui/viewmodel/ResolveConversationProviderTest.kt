package com.wy.openx.ui.viewmodel

import com.wy.openx.data.model.AIProviderConfig
import com.wy.openx.data.model.ProviderType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 按会话解析模型：每个会话用自己选的模型，不能串到别的会话。
 *
 * ## 真机 bug
 * 在 A 会话选了模型 → 切到 B 会话 → 长按输入栏上下文圆环，弹出的「模型设置」
 * 标题显示的是 **A 会话的模型**（截图：顶栏 `deepseek-v4.1-flash`，弹窗
 * `qwen4-35b-a3b-ud-iq4_xs`）。
 *
 * 根因：`currentModelName()` / `currentModelMetadata()` / `updateCurrentModelMeta()`
 * 都走全局 `activeProvider()`（永远返回 settings.selectedProviderId 那家），
 * 与会话无关。已改为经本函数按 conversationId 解析。
 */
class ResolveConversationProviderTest {

    private fun provider(id: String, model: String, name: String = id) = AIProviderConfig(
        id = id,
        name = name,
        type = ProviderType.OPENAI,
        apiKey = "sk-test",
        baseUrl = "http://localhost/v1",
        defaultModel = model,
        selectedModel = model
    )

    private val providers = listOf(
        provider("p1", "deepseek-v4.1-flash"),
        provider("p2", "qwen4-35b-a3b-ud-iq4_xs")
    )

    @Test
    fun `会话级模式下取该会话自己的提供商与模型`() {
        val a = resolveConversationProvider(
            modelGlobalMode = false,
            providerIdOverride = "p1",
            modelOverride = "deepseek-v4.1-flash",
            providers = providers
        )
        assertEquals("p1", a?.id)
        assertEquals("deepseek-v4.1-flash", a?.effectiveModel)

        val b = resolveConversationProvider(
            modelGlobalMode = false,
            providerIdOverride = "p2",
            modelOverride = "qwen4-35b-a3b-ud-iq4_xs",
            providers = providers
        )
        assertEquals("p2", b?.id)
        assertEquals("qwen4-35b-a3b-ud-iq4_xs", b?.effectiveModel)
    }

    @Test
    fun `两个会话互不影响`() {
        // 同一个 providers 列表，不同 override → 得到不同模型（这就是修复的核心保证）
        val a = resolveConversationProvider(false, "p1", "deepseek-v4.1-flash", providers)
        val b = resolveConversationProvider(false, "p2", "qwen4-35b-a3b-ud-iq4_xs", providers)
        assert(a?.effectiveModel != b?.effectiveModel) {
            "两个会话解析出同一个模型，说明仍在用全局值"
        }
    }

    @Test
    fun `全局模式忽略会话 override`() {
        // modelGlobalMode=true 时所有会话共用一个模型，返回 null 让调用方回落全局
        assertNull(resolveConversationProvider(true, "p1", "deepseek-v4.1-flash", providers))
    }

    @Test
    fun `会话未选提供商时返回 null 回落全局`() {
        assertNull(resolveConversationProvider(false, null, null, providers))
        assertNull(resolveConversationProvider(false, "", null, providers))
    }

    @Test
    fun `提供商 id 不存在时返回 null`() {
        assertNull(resolveConversationProvider(false, "p-gone", "any", providers))
    }

    @Test
    fun `modelOverride 为空时跟随该提供商的选中模型`() {
        val p = resolveConversationProvider(false, "p1", null, providers)
        assertEquals("p1", p?.id)
        assertEquals("deepseek-v4.1-flash", p?.effectiveModel)

        // 空白也算未指定
        val blank = resolveConversationProvider(false, "p1", "   ", providers)
        assertEquals("deepseek-v4.1-flash", blank?.effectiveModel)
    }

    @Test
    fun `modelOverride 覆盖提供商的默认模型`() {
        val p = resolveConversationProvider(false, "p1", "deepseek-v5-preview", providers)
        assertEquals("p1", p?.id)
        assertEquals("deepseek-v5-preview", p?.effectiveModel)
    }
}
