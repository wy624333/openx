package com.wy.openx.tools

import kotlin.coroutines.coroutineContext

/**
 * 更新会话持续目标（`/goal`）的生命周期状态，供自主循环中的模型自判。
 *
 * 移植自 AiCode 的 GoalStatusTool，改动两处：
 * - 工具名用 snake_case（`goal_status`），与本项目的 `web_search`/`file_manager` 一致；
 * - 不直接写 Room：本项目工具层拿不到仓储（见 AppContextHolder 的既有约定），
 *   改为写按会话的信号，由 MainViewModel 在轮次结束时消费并落库、同时写系统消息。
 *
 * 比 `goal_complete` 多一个 `blocked` 出口，这是 AiCode 设计里最有价值的一点：
 * 「做完了」和「卡住了需要用户介入」是两种完全不同的结论。只有 complete 的话，
 * 模型遇到阻塞要么硬撑着重试、要么谎报完成；有了 blocked，它能诚实停下来交还控制权。
 *
 * 只在会话存在 ACTIVE 目标时下发（见 ToolRegistry 的 goalActive 过滤）。
 */
class GoalStatusTool : AgentTool {
    override val name = "goal_status"

    override val description = "更新当前会话目标（goal）的状态。仅当会话存在进行中的目标时可用：" +
        "action=\"complete\" 表示你已判定目标达成（在 reason 里给出逐项验证证据）；" +
        "action=\"blocked\" 表示受阻、需要用户介入（在 reason 里说明原因）。" +
        "两种情况都会停止自主循环，把控制权交还用户。目标未达成且能继续时**不要**调用本工具。"

    override val parameters = buildToolParameters(
        ToolParameter(
            "action", ParameterType.STRING,
            "操作：'complete' 判定目标已达成；'blocked' 受阻、需用户介入",
            required = true,
            enumValues = listOf("complete", "blocked")
        ),
        ToolParameter(
            "reason", ParameterType.STRING,
            "complete 时填逐项验证证据；blocked 时填受阻原因与需要用户提供什么。会展示给用户",
            required = true
        )
    )

    override suspend fun execute(args: Map<String, Any>): String {
        val action = (args["action"] as? String)?.trim()?.lowercase()
            ?: return "错误：缺少必需参数 action（complete / blocked）"
        val reason = (args["reason"] as? String)?.trim().orEmpty()
        if (action != "complete" && action != "blocked") {
            return "错误：action 只能是 'complete' 或 'blocked'，收到：$action"
        }
        if (reason.isEmpty()) return "错误：必须提供 reason 说明依据或受阻原因"

        val cid = coroutineContext[AppContextHolder.ConversationId]?.id
            ?: AppContextHolder.currentConversationId ?: 0L
        // 校验确实有进行中的目标：否则模型可能凭空结束一个不存在的循环。
        if (!AppContextHolder.hasActiveGoal(cid)) {
            return "错误：当前会话没有进行中的目标（goal），无需也无法更新状态。"
        }
        AppContextHolder.markGoalSignal(cid, action, reason)
        return if (action == "complete") {
            "已记录：目标达成。自主循环将在本轮结束后停止。"
        } else {
            "已记录：目标受阻，等待用户介入。自主循环将在本轮结束后停止。"
        }
    }
}
