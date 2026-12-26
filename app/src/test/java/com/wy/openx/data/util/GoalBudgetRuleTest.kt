package com.wy.openx.data.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 目标（`/goal`）预算判定的回归。
 *
 * 判定逻辑内联在 MainViewModel 里（依赖 Android 运行时，无法直接单测），
 * 这里锁住它依赖的**阈值语义**：轮数 0 = 不限、token 0 = 不限、
 * 以及「无进展轮数」与「停止阈值」的关系。这些值写错会让循环要么永不停、
 * 要么一推就断，而两者在真机上都很难一眼看出来。
 */
class GoalBudgetRuleTest {

    /** 与 MainViewModel 中的常量保持一致（漂移即失败）。 */
    @Test
    fun `源码里的阈值常量符合设计`() {
        val root = guessProjectDir()
        val vm = java.io.File(root, "app/src/main/java/com/wy/openx/ui/viewmodel/MainViewModel.kt").readText()
        assertEquals(
            "连续无进展轮数阈值应为 3：太小会让模型一次犹豫就停，太大则空转烧 token",
            3,
            Regex("""MAX_GOAL_EMPTY_TURNS\s*=\s*(\d+)""").find(vm)!!.groupValues[1].toInt()
        )
        assertTrue(
            "目标文本须截断上限，避免超长目标把系统提示词撑爆",
            Regex("""MAX_GOAL_CHARS\s*=\s*(\d{3,5})""").containsMatchIn(vm)
        )
    }

    /** 预算上下界：偏好设置写入时会被 coerce，这里验证默认值本身合法。 */
    @Test
    fun `默认预算落在合法区间`() {
        val root = guessProjectDir()
        val models = java.io.File(root, "app/src/main/java/com/wy/openx/data/model/AppModels.kt").readText()
        val store = java.io.File(root, "app/src/main/java/com/wy/openx/data/store/SettingsStore.kt").readText()

        val defaultTurns = Regex("""goalMaxTurns:\s*Int\s*=\s*(\d+)""").find(models)!!.groupValues[1].toInt()
        val defaultTokens = Regex("""goalMaxTokens:\s*Int\s*=\s*([\d_]+)""").find(models)!!.groupValues[1].replace("_", "").toInt()
        assertTrue("默认轮数上限应大于持续模式默认轮数", defaultTurns > 20)
        assertTrue("默认 token 预算应为百万级", defaultTokens >= 100_000)

        // 读写两侧都要有 coerce，否则用户手改配置文件能塞进负数让循环立刻停。
        assertTrue(store.contains("goalMaxTurns"))
        assertTrue(Regex("""goalMaxTurns.*coerceIn\(0,""").containsMatchIn(store))
        assertTrue(Regex("""goalMaxTokens.*coerceIn\(0,""").containsMatchIn(store))
    }

    /** 续跑指令必须回显目标与轮次：这是模型在长循环里不跑偏的关键锚点。 */
    @Test
    fun `续跑指令带轮次与目标回显`() {
        val root = guessProjectDir()
        val vm = java.io.File(root, "app/src/main/java/com/wy/openx/ui/viewmodel/MainViewModel.kt").readText()
        // 该常量在 companion object 里（缩进 8 空格），用定位取片段而不是端到端正则，
        // 否则缩进一变测试就假失败。
        val start = vm.indexOf("fun goalContinuationText(")
        assertTrue("找不到 goalContinuationText", start >= 0)
        val body = vm.substring(start, minOf(start + 400, vm.length))
        assertTrue("续跑指令必须包含轮次", "\$turn" in body)
        assertTrue("续跑指令必须回显目标文本", "\$goal" in body)
        assertTrue("续跑指令必须指向 goal_status", "goal_status" in body)
    }

    /** 持续模式不得因单轮纯文本收尾就直接判停：应容忍连续多轮无工具动作，与目标循环同阈值。 */
    @Test
    fun `持续模式容忍连续无工具轮`() {
        val root = guessProjectDir()
        val vm = java.io.File(root, "app/src/main/java/com/wy/openx/ui/viewmodel/MainViewModel.kt").readText()
        assertEquals(
            "持续模式连续无工具轮数阈值应为 3（对齐目标循环）",
            3,
            Regex("""MAX_PERSISTENT_EMPTY_TURNS\s*=\s*(\d+)""").find(vm)!!.groupValues[1].toInt()
        )
        assertTrue("空轮续跑应使用更强的续跑指令", "PERSISTENT_EMPTY_CONTINUATION_TEXT" in vm)
        assertTrue("应有连续空轮计数器，达到阈值才停", "persistentEmptyTurns" in vm)
        assertTrue(
            "达到阈值后的提示应带实际轮数",
            "MAX_PERSISTENT_EMPTY_TURNS 轮未调用任何工具" in vm
        )
    }

    private fun guessProjectDir(): String {
        var dir: java.io.File? = java.io.File("").absoluteFile
        while (dir != null) {
            if (java.io.File(dir, "app/build.gradle.kts").exists()) return dir.absolutePath
            dir = dir.parentFile
        }
        error("找不到项目根目录")
    }
}
