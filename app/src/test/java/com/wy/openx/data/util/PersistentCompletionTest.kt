package com.wy.openx.data.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 持续模式「口头宣告完成」识别的回归测试。
 *
 * 直接对应用户实测的空转现象：模型回一句「已完成」但不调 goal_complete，
 * 状态机不认，自动续跑，模型再说一遍「已完成」——必须靠这套规则停下来。
 *
 * 同时锁住反向风险：半途的「第一步完成，接下来做第二步」绝不能被判成完成，
 * 否则任务会停在半路。
 */
class PersistentCompletionTest {

    // ---- 应识别为完成 ----

    @Test
    fun `典型完成声明`() {
        assertTrue(PersistentCompletion.isCompletionClaim("任务已完成。"))
        assertTrue(PersistentCompletion.isCompletionClaim("全部完成，构建通过，APK 已产出。"))
        assertTrue(PersistentCompletion.isCompletionClaim("修改已完成并通过编译验证。"))
        assertTrue(PersistentCompletion.isCompletionClaim("已做完所有要求的改动。"))
    }

    @Test
    fun `用户实测的空转回复`() {
        // 模型检查后回一句就结束，这是触发无限续跑的原句形态
        assertTrue(PersistentCompletion.isCompletionClaim("检查完毕，代码已按要求实现，任务完成。"))
        assertTrue(PersistentCompletion.isCompletionClaim("确认无需进一步修改，目标已达成。"))
    }

    @Test
    fun `英文完成声明`() {
        assertTrue(PersistentCompletion.isCompletionClaim("Task complete. All tests passed."))
        assertTrue(PersistentCompletion.isCompletionClaim("Done."))
    }

    // ---- 不应识别为完成 ----

    @Test
    fun `半途声明不算完成`() {
        // 含「接下来」：模型自己说还有活儿
        assertFalse(PersistentCompletion.isCompletionClaim("第一步完成，接下来做第二步。"))
        assertFalse(PersistentCompletion.isCompletionClaim("模块 A 已完成，下一步处理模块 B。"))
        assertFalse(PersistentCompletion.isCompletionClaim("接下来继续做剩余的接口改造。"))
    }

    @Test
    fun `否定表述不算完成`() {
        assertFalse(PersistentCompletion.isCompletionClaim("任务尚未完成，还需要继续修改。"))
        assertFalse(PersistentCompletion.isCompletionClaim("目前还没做完，编译仍有错误。"))
        assertFalse(PersistentCompletion.isCompletionClaim("Not done yet, still fixing errors."))
    }

    @Test
    fun `疑问句不算完成`() {
        // 在征询用户，不是宣告完成
        assertFalse(PersistentCompletion.isCompletionClaim("以上改动是否满足需求，可以视为完成吗？"))
        assertFalse(PersistentCompletion.isCompletionClaim("Is the task complete?"))
    }

    @Test
    fun `开头的任务描述不算完成`() {
        // 任务描述出现在开头，末尾是实际进度：只看末尾才不会误判
        val long = "目标是完成登录模块的改造，需要处理以下三个文件。".repeat(20) + "目前刚读完第一个文件，继续处理。"
        assertFalse(PersistentCompletion.isCompletionClaim(long))
    }

    @Test
    fun `空文本不算完成`() {
        assertFalse(PersistentCompletion.isCompletionClaim(""))
        assertFalse(PersistentCompletion.isCompletionClaim("   \n  "))
    }
}
