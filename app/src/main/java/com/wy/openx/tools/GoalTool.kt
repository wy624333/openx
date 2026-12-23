package com.wy.openx.tools

import kotlin.coroutines.coroutineContext

/**
 * 宣告本轮任务目标已达成。
 *
 * 只在「持续模式」开启时下发给模型（见 ToolRegistry.getApiTools 的 enablePersistentMode）。
 * 不开持续模式时它根本不存在，模型无从误调；开了之后它才是停止续跑的正规出口。
 *
 * 为什么需要这个工具：持续模式靠「一轮结束后自动开下一轮」实现，而判定「任务做完了没有」
 * 只能由模型自己给出——代码层面无从得知「用户要的功能写完没有」。没有这个显式信号，
 * 就只能一直跑到轮次上限，长任务会白烧 token。
 *
 * 标记写进 AppContextHolder 的按会话槽位而不是返回值：工具返回的字符串只是给模型看的，
 * 决定「还要不要续跑」的是 VM，它在工具循环之外，只能通过共享状态拿到这个事实。
 */
class GoalCompleteTool : AgentTool {
    override val name = "goal_complete"

    override val description = "宣告当前任务的目标已全部达成，持续模式将不再自动续跑。" +
        "只有在真的完成（有实际证据：文件已写入、命令已跑通、测试已通过）时才能调用；" +
        "仍在推进、或只是完成了一个阶段时**不要**调用它。"

    override val parameters = buildToolParameters(
        ToolParameter(
            "summary", ParameterType.STRING,
            "已完成内容的简述：做了什么、用什么证据确认它确实完成了",
            required = true
        )
    )

    override suspend fun execute(args: Map<String, Any>): String {
        val summary = (args["summary"] as? String)?.trim().orEmpty()
        if (summary.isEmpty()) return "错误：必须提供 summary 说明完成了什么"
        val cid = coroutineContext[AppContextHolder.ConversationId]?.id
            ?: AppContextHolder.currentConversationId ?: 0L
        AppContextHolder.markGoalComplete(cid)
        return "已记录：目标达成。持续模式将在此轮结束后停止续跑。"
    }
}
