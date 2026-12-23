package com.wy.openx.tools

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 持续模式 `goal_complete` 的下发链路自检。
 *
 * ## 为什么用源码文本检查而不是直接调 getApiTools
 *
 * 真实的失效不是过滤逻辑写错，而是**调用点漏传参数**：`getApiTools` 的
 * `enablePersistentMode` 默认 false，只要发送路径没显式传，`goal_complete` 就不会
 * 出现在下发给模型的工具列表里。而系统提示词里却写着「必须调用 goal_complete」——
 * 于是模型只能回复「当前工具集中没有 goal_complete 这个工具」，任务永远停不下来。
 *
 * 这个缺陷在编译期完全不报错（参数有默认值），单测里实例化 ToolRegistry 又会拖进
 * 一批依赖 Android 运行时的工具，所以这里直接比对真源码：
 * **只要提示词还在要求模型调它，发送路径就必须真的把它下发。**
 */
class GoalToolWiringTest {

    private val srcRoot = File(guessProjectDir(), "app/src/main/java/com/wy/openx")

    private val registry get() = File(srcRoot, "tools/ToolRegistry.kt").readText()
    private val viewModel get() = File(srcRoot, "ui/viewmodel/MainViewModel.kt").readText()
    private val chatRepo get() = File(srcRoot, "data/repository/ChatRepository.kt").readText()

    @Test
    fun `注册表注册了 goal_complete 且受开关控制`() {
        assertTrue("GoalCompleteTool 必须 register，否则模型永远调不到", "register(GoalCompleteTool())" in registry)
        assertTrue(
            "getApiTools 必须有 enablePersistentMode 参数",
            Regex("""enablePersistentMode\s*:\s*Boolean""").containsMatchIn(registry)
        )
        assertTrue(
            "goal_complete 必须由 enablePersistentMode 决定是否下发",
            Regex(""""goal_complete"\s*->\s*enablePersistentMode""").containsMatchIn(registry)
        )
    }

    @Test
    fun `发送路径显式传了 enablePersistentMode`() {
        // 事故复现点：这里漏传 = 提示词要求调的工具实际没下发（编译不报错、测试不报错）。
        val call = Regex("""getApiTools\((?:[^()]|\([^()]*\))*""").find(viewModel)
        assertTrue("MainViewModel 里找不到主发送路径的 getApiTools 调用", call != null)
        assertTrue(
            "主发送路径必须显式传 enablePersistentMode（默认 false 会让 goal_complete 永不下发，" +
                "模型会回复『没有这个工具』，持续模式只能靠兜底文本停）",
            Regex("""enablePersistentMode\s*=\s*rq\.persistentMode""").containsMatchIn(call!!.value)
        )
    }

    @Test
    fun `提示词要求调用的工具必须同时被下发`() {
        // 跨文件一致性：提示词提到 goal_complete，就得保证它真能出现在工具列表里。
        val promptRequires = "goal_complete" in chatRepo
        val wired = Regex("""enablePersistentMode\s*=\s*rq\.persistentMode""").containsMatchIn(viewModel)
        assertTrue(
            "ChatRepository 的持续模式提示词要求模型调用 goal_complete，" +
                "但 MainViewModel 没把它下发 —— 模型会看到指令却调不到工具。",
            !promptRequires || wired
        )
    }

    @Test
    fun `子代理不下发 goal_complete`() {
        // 子代理只执行分派给它的子任务，无权宣告用户的主任务已完成。
        val dispatcher = File(srcRoot, "tools/SubAgentDispatcher.kt").readText()
        val call = Regex("""getApiTools\((?:[^()]|\([^()]*\))*""").find(dispatcher)
        assertTrue("SubAgentDispatcher 里找不到 getApiTools 调用", call != null)
        assertTrue(
            "子代理不得下发 goal_complete（它不该宣告主任务完成）",
            "enablePersistentMode" !in call!!.value
        )
    }

    private fun guessProjectDir(): String {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "app/build.gradle.kts").exists()) return dir.absolutePath
            dir = dir.parentFile
        }
        error("找不到项目根目录（含 app/build.gradle.kts）")
    }

    // ---- 以下为 /goal 移植新增的下发链路自检（同一类事故：参数漏传，编译与运行都不报错） ----

    @Test
    fun `注册表注册了 goal_status 且受目标状态控制`() {
        assertTrue("GoalStatusTool 必须 register", "register(GoalStatusTool())" in registry)
        assertTrue(
            "getApiTools 必须有 goalActive 参数",
            Regex("""goalActive\s*:\s*Boolean""").containsMatchIn(registry)
        )
        assertTrue(
            "goal_status 必须由 goalActive 决定是否下发",
            "\"goal_status\" -> goalActive" in registry
        )
    }

    @Test
    fun `发送路径显式传了 goalActive`() {
        val call = Regex("""getApiTools\((?:[^()]|\([^()]*\))*""").find(viewModel)
        assertTrue("找不到主发送路径的 getApiTools 调用", call != null)
        assertTrue(
            "主发送路径必须显式传 goalActive —— 漏传等于 /goal 设了目标却永远下发不了 " +
                "goal_status，模型无法宣告完成，只能靠空转检测硬停。",
            Regex("""goalActive\s*=\s*goalActiveFor\(requestConversationId\)""").containsMatchIn(call!!.value)
        )
    }

    @Test
    fun `目标提示块要求的工具必须同时被下发`() {
        // ChatRepository 的 goal 提示块让模型调 goal_status；两处判定必须同源。
        val promptMentionsTool = "goal_status" in chatRepo
        val wired = Regex("""goalActive\s*=\s*goalActiveFor\(requestConversationId\)""").containsMatchIn(viewModel)
        assertTrue(
            "goal 提示块要求调用 goal_status，但发送路径没下发它。",
            !promptMentionsTool || wired
        )
    }

    @Test
    fun `提示块注入与工具下发共用同一判定`() {
        // settingsFor 里注入提示块用的 goalActive，与 getApiTools 传的值都来自 goalActiveFor，
        // 否则会出现「提示词说你在目标循环、工具却说没有」的自相矛盾。
        assertTrue(
            "必须有统一的 goalActiveFor 判定函数",
            Regex("""private fun goalActiveFor\(conversationId: Long\): Boolean""").containsMatchIn(viewModel)
        )
        assertTrue(
            "settingsFor 的 goalActive 必须走 goalActiveFor（不能另写一份表达式）",
            Regex("""goalActive = goalActiveFor\(conversationId\)""").containsMatchIn(viewModel)
        )
        assertTrue(
            "工具层校验标志必须由同一处推送，保证与下发一致",
            Regex("""setActiveGoal\(""").containsMatchIn(viewModel)
        )
    }

    @Test
    fun `斜杠命令表注册了 goal`() {
        val commands = File(srcRoot, "ui/command/SlashCommands.kt").readText()
        assertTrue("""/goal""" in commands)
        assertTrue("命令实现必须被 handleSlashCommand 分派", """/goal" -> handleGoalCommand""" in viewModel)
    }

}
