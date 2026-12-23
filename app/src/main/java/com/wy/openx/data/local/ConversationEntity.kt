package com.wy.openx.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val meta: String,
    val active: Boolean = false,
    val requestCount: Int = 0,
    val lastInputTokens: Int = 0,
    /** 手动置顶：常驻列表最前（置顶组内仍按最近活跃排序）。 */
    val isPinned: Boolean = false,
    /** 最近活跃时间（epoch millis）：发消息时刷新，用于列表「最近聊天上浮」。0 表示旧数据。 */
    val lastActiveAt: Long = 0,
    /**
     * 已归档：从侧边栏主列表收进「历史」页，数据保留（**不是删除**）。
     *
     * 两个来源：用户手动归档；以及「偏好设置 → 自动归档」按天数把长期未更新的会话批量归档。
     */
    val isArchived: Boolean = false,
    /**
     * 本会话显式选定的提供商 id（「模型选择模式」开关**开启**时写入）。
     *
     * null = 未选择过 → 跟随全局当前提供商（开关关闭时的行为）。
     * 与 [model] 成对使用：提供商与模型必须一起记，否则会出现
     * 「提供商是 A、模型是 B 家的」这种拼不出的组合。
     */
    val providerId: String? = null,
    /** 本会话显式选定的模型名（见 [providerId]）。null = 跟随该提供商的当前选中模型。 */
    val model: String? = null,
    /**
     * 本会话的「快速模式」开关（仅 [com.wy.openx.data.model.ProviderType.OPENAI] 生效）。
     *
     * 开启后请求体带 `service_tier = "fast"`，由服务端走低延迟通道（通常加价）。
     * 与思考强度**正交**：两者可同时开启，互不影响。
     *
     * 为什么必须持久化：原先只活在内存槽位，切走再切回（或重启）就丢，
     * 而它直接影响计费，用户会以为「开着」实际已经关了。
     */
    val fastMode: Boolean = false,
    /**
     * 本会话的「持续模式」开关。
     *
     * 开启后一轮正常收尾时，若模型没有主动宣告目标达成、用户没停止、且未跑满
     * `settings.persistentMaxRounds` 上限，就自动接着开下一轮，直到任务真正做完。
     * 与思考强度、快速模式**正交**：三者可任意组合。
     *
     * 为什么必须持久化：它决定一个会话会不会自己反复跑，重启后若静默变回关闭，
     * 用户会以为任务还在推进，实际早已停下。
     */
    val persistentMode: Boolean = false,
    /**
     * 会话级持续目标（`/goal <文本>` 设定）。null = 未设定。
     *
     * 与 [persistentMode] 的区别：持续模式只是「未完就自动续跑」的开关，没有目标文本，
     * 模型得自己从历史里回忆任务是什么；goal 把目标文本**每轮注入系统提示词**，
     * 长循环里模型不会跑着跑着忘了自己要干什么。两者可并存（见 GoalStatus 注释）。
     *
     * 设定即自动起第一轮，因此必须持久化：否则重启后目标丢失而续跑链断裂，
     * 用户看到一个没头没尾的中间轮。
     */
    val goal: String? = null,
    /**
     * 目标生命周期，存 [com.wy.openx.data.model.GoalStatus] 的枚举名；null = 无目标。
     */
    val goalStatus: String? = null,
    /** 本目标已自主续跑的轮数（设新目标时归零）。 */
    val goalTurnCount: Int = 0,
    /**
     * 本目标期间已消耗的 token（输入+输出）。
     *
     * 累加值而不是「设定时的快照」：会话表本来就没有全量 token 字段，
     * 做差需要额外加两个累计列，不划算。
     */
    val goalTokensUsed: Int = 0,
    /**
     * 标题是否已「定稿」——AI 生成成功（含已过 stripThinkingBlocks）或用户手动改名。
     *
     * 为什么必须持久化：判定标志原先只活在内存 `SessionSlot.titleGeneratedByAi`，
     * App 一重启就丢 → 在任意已有会话里发消息会**重新生成并覆盖**旧标题，
     * 违背「每个会话只生成一次」。同时手动改名也得置位，否则改名后 AI 仍会覆盖。
     *
     * 注意：首轮的「截取前 20 字占位标题」**不**置位（否则会挡住后续 AI 生成）。
     */
    val titleFinalized: Boolean = false
)
