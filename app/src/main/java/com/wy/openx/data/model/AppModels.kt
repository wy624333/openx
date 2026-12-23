package com.wy.openx.data.model

enum class MessageRole {
    USER, ASSISTANT, SYSTEM
}

/** 已发送/已生成消息附带的附件：渲染气泡下方附件行 + 点击打开。 */
data class MessageAttachment(
    val fileName: String,
    val containerPath: String,
    val localPath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val isImage: Boolean
)

data class ChatMessageModel(
    val id: Long,
    val role: MessageRole,
    val author: String,
    val time: String,
    val content: String,
    val isCode: Boolean = false,
    val isSteps: Boolean = false,
    val steps: List<String> = emptyList(),
    val imageUri: String? = null,
    val attachments: List<MessageAttachment> = emptyList(),
    val tokens: Int? = null,
    val inputTokens: Int? = null,
    val cachedInputTokens: Int? = null,
    val timeMs: Long? = null,
    /**
     * 请求发出到首个内容块到达的毫秒数（含思考阶段，避免推理模型的首字被拉长）。
     * 与 [timeMs] 一起算出平均生成速度：速度 = tokens / (timeMs - firstTokenMs)。
     * 未采集到（非流式/失败）时为 null，此时不展示速度。
     */
    val firstTokenMs: Long? = null,
    /** 正文首块到达时刻（思考闭合）。 */
    val firstContentMs: Long? = null,
    /** 本条消息自身的生成窗口（正文末块 - 首块，毫秒）。速度分母用它，不用整轮 timeMs。 */
    val genMs: Long? = null,
    val toolCallId: String? = null,
    val toolName: String? = null,
    val toolArguments: String? = null,
    val toolResult: String? = null,
    /**
     * 工具执行中的实时进度（子代理并行分派时逐行累积；其他工具为 null）。
     * 不落库：只用于当轮 UI 展示，工具完成后由 toolResult 取代。
     */
    val toolProgress: String? = null,
    /**
     * 已被压缩摘要取代、但仍保留在库里的历史消息（只用于 UI 翻阅，不进请求）。
     *
     * ⚠ **只影响「进不进模型请求」，不影响渲染**：被压缩的消息在聊天页就是普通气泡，
     * 与压缩前长得一模一样。
     * 压缩的唯一可见产物是那条「上下文已压缩」卡片，消息结构本身不变。
     */
    val folded: Boolean = false,
    /**
     * 会话内单调递增的**显示序号**（库统一分配，见 `MessageEntity.seq`）。
     *
     * 必须穿过模型层：压缩时新插入的 marker/摘要要按「压缩发生的时刻」排序，
     * 而它俩此刻还没有真实的库 id；若 seq 在模型层丢失（落库时取默认 0），
     * 排序就会把它们顶到所有历史之前 —— 卡片跑到最上面、历史看着全乱。
     */
    val seq: Long = 0,
    /**
     * 排队中：AI 正在生成时用户发的消息，已在聊天页显示且已落库，但尚未发给模型。
     * 落库是刻意的——否则排队期间进程被杀就彻底丢失，且聊天页看不到这条消息。
     */
    val queued: Boolean = false
)

/**
 * 跳过末尾的排队用户消息，取真正的最后一条。
 *
 * 排队气泡是 append 到列表末尾的（见 `sendMessage` 的 queuedMsgId 分支）。凡是
 * 「看最后一条是什么」的判定都得用它，否则排队消息一插入，last 就变成 USER：
 * 流式正文会另开气泡（思考跑到正文里）、停止时落库落空、工具调用前思考不落库且
 * 计时不断。
 */
fun List<ChatMessageModel>.lastSettledOrNull(): ChatMessageModel? =
    dropLastWhile { it.role == MessageRole.USER && it.queued }.lastOrNull()

/**
 * 按显示序排序：已落库的按 `seq`，未落库（`seq == 0`）排到最后。
 *
 * ⚠ `seq == 0` 这一组**不再按 id 兜底**，而是保持列表原有相对顺序（sortedWith 稳定）。
 * 踩过的坑：排队消息在入队时就建好气泡、拿到一个很小的内存 id，而本轮 AI 回复是
 * 事后才建的（id 更大）。一旦按 id 兜底，排队消息就被顶到回复**之前**，表现为
 * 「队列消息自动发出后，跑到 AI 回复上面」。
 * 列表顺序本身就是创建顺序，比 id 更可信（id 有两套来源，见 MessageEntity.seq）。
 */
fun List<ChatMessageModel>.sortedForDisplay(): List<ChatMessageModel> =
    sortedWith(compareBy({ if (it.seq == 0L) Long.MAX_VALUE else it.seq }, { if (it.seq == 0L) 0L else it.id }))

data class ConversationModel(
    val id: Long,
    val title: String,
    val meta: String,
    val active: Boolean = false,
    val requestCount: Int = 0,
    val lastInputTokens: Int = 0,
    /** 手动置顶：常驻列表最前。 */
    val isPinned: Boolean = false,
    /** 最近活跃时间（epoch millis）：发消息时刷新，用于「最近聊天上浮」。 */
    val lastActiveAt: Long = 0,
    /** 已归档：收进「历史」页，数据保留（非删除）。 */
    val isArchived: Boolean = false,
    /**
     * 本会话显式选定的提供商 id（「模型选择模式」开关开启时写入）。
     * null = 未选择过 → 跟随全局当前提供商。
     */
    val providerId: String? = null,
    /** 本会话显式选定的模型名。null = 跟随该提供商的当前选中模型。 */
    val model: String? = null,
    /**
     * 本会话的快速模式开关（仅 OpenAI 类型提供商生效，对应请求体 `service_tier = "fast"`）。
     * 与思考强度正交，可同时开启。
     */
    val fastMode: Boolean = false,
    /**
     * 本会话的持续模式开关：开启后任务未完成就自动续跑下一轮。
     * 详见 [com.wy.openx.data.local.ConversationEntity.persistentMode]。
     */
    val persistentMode: Boolean = false,
    /**
     * 会话持续目标文本（`/goal` 设定）；null = 未设定。
     * 详见 [com.wy.openx.data.local.ConversationEntity.goal]。
     */
    val goal: String? = null,
    /** 目标生命周期；[goal] 为 null 时无意义。 */
    val goalStatus: GoalStatus? = null,
    /** 本目标已自主续跑轮数。 */
    val goalTurnCount: Int = 0,
    /** 本目标期间已消耗 token（输入+输出）。 */
    val goalTokensUsed: Int = 0,
    /**
     * 标题是否已定稿：AI 生成成功或用户手动改名。true 后不再自动生成标题。
     * 持久化以扛住 App 重启（原先只在内存，重启即重生成并覆盖）。
     */
    val titleFinalized: Boolean = false
)

/**
 * 会话持续目标（goal）的生命周期。
 *
 * 与「持续模式」的区别见 [ConversationModel.goal]：goal 带目标文本并每轮注入提示词。
 * 两者同时开启时 goal 优先（它有明确的结束语义与预算）。
 */
enum class GoalStatus {
    /** 自主循环进行中。 */
    ACTIVE,

    /** 用户暂停（`/goal pause`），不再自动续跑，但目标保留。 */
    PAUSED,

    /** 模型判定已达成（goalStatus(action=complete)）。 */
    COMPLETED,

    /** 受阻，需用户介入（模型自报，或连续无进展轮自动置位）。 */
    BLOCKED,

    /** 轮次或 token 预算耗尽。 */
    EXHAUSTED
}

data class AgentModel(
    val id: Long,
    val name: String,
    val desc: String,
    val status: String,
    val selected: Boolean = false
)

data class ToolCallModel(
    val id: Long,
    val name: String,
    val detail: String,
    val state: String
)

data class ApiPreset(
    val name: String, val provider: String,
    val baseUrl: String, val model: String,
    val apiKey: String = "",
    val note: String = "", val isCustom: Boolean = false,
    val contextTokens: Long? = null,
    val outputTokens: Long? = null
)

data class SkillPreset(
    val name: String,
    val description: String,
    val enabled: Boolean = true,
    val instructions: String = "",
    /**
     * 技能作用域（与记忆一致）：`"global"` = 全局技能（跨项目共享）；`"project"` = 项目技能
     * （按当前项目隔离，存在于 skills/projects/<项目>/）。字段由**存储位置**决定，不落 SKILL.md。
     */
    val scope: String = com.wy.openx.data.store.SCOPE_GLOBAL
)

data class TaskItem(
    val id: Long,
    val description: String,
    val status: TaskStatus = TaskStatus.PENDING,
    /**
     * 显示顺序（升序）。**快照式 todo 工具的数组下标**即此值，
     * 面板按它排序显示，与执行时序无关。
     *
     * UI 手动新增的任务取「当前最大值 + 1」排到末尾。
     */
    val order: Int = 0
)

enum class TaskStatus { PENDING, IN_PROGRESS, COMPLETED, CANCELLED }

data class QuestionInfo(
    val question: String,
    val options: List<String> = emptyList(),
    val allowCustom: Boolean = true,
    val multiSelect: Boolean = false,
    /**
     * 多问题模式（`ask_user` 的 `questions` 参数，1–4 问）：非空时 UI 走多问面板，
     * [question]/[options] 只是第一问的副本，便于旧代码兜底。
     */
    val items: List<QuestionItem> = emptyList()
)

/** 一个带说明的选项。 */
data class QuestionOption(
    val label: String,
    val description: String = ""
)

/** 多问题模式下的单个问题。 */
data class QuestionItem(
    val question: String,
    /** 短标题（如「方案」「范围」），UI 用作小标签。 */
    val header: String = "",
    val options: List<QuestionOption> = emptyList(),
    val allowCustom: Boolean = true,
    val multiSelect: Boolean = false
)

data class PendingToolCallInfo(
    val toolName: String,
    val toolCallId: String,
    val arguments: String,
    val description: String,
    /**
     * 人类可读的动作摘要，如「写入 ~/workspace/notes.md」。
     *
     * 工具参数是 JSON，原样摊给用户看很难读（file_manager 的 write 还带整篇转义过的正文），
     * 所以按工具抽关键信息。为空表示没生成出摘要（未知工具），UI 会退回显示原始参数——
     * 宁可难看也别丢信息。
     */
    val actionLine: String = "",
    /** 动作附带的元信息（字符数 / 行数 / 写入模式…），UI 逐行列出。 */
    val extras: List<String> = emptyList(),
    /**
     * 「始终允许」到底会记住什么（按会话当前工具生成）。
     *
     * shell 类工具由权限策略引擎给出**指令前缀**（避免点一次就把 `rm -rf /` 也放行），
     * 其它工具记的是整个工具；引擎判定不可记忆时这里写原因。
     */
    val alwaysAllowHint: String = ""
)

/**
 * 待确认工具调用的策略评估结果（shell 类工具）。
 * 「始终允许」据此记忆**指令前缀**；为空则不可记忆，只能单次放行。
 */
data class PendingPermissionEval(
    val toolName: String,
    val rememberablePatterns: List<String>,
    val rememberDisabledReason: String?
)

data class AppSettings(
    val provider: String = "SiliconFlow",
    val model: String = "Qwen/Qwen3.5-4B",
    val baseUrl: String = "https://api.siliconflow.cn/v1",
    val apiKey: String = "",
    /**
     * 系统提示词默认值 = 高级设置里「通用助手」模板的原文（用户要求：默认改通用助手）。
     *
     * 为什么默认给通用助手而不是那套很长的「资深全栈开发工程师」规范：
     * openx 是**通用**客户端（聊天 / 翻译 / 分析 / 写代码都用它），预设一个强编程人设会让
     * 非编程场景的回答莫名其妙地夹带代码块规范。原先默认提示词里还写着
     * 「所有代码用 ``` 代码块包裹」这类约束，对翻译、写作类任务是纯粹的干扰。
     *
     * 需要那套工程规范的用户，在「高级 → 系统提示词」里点一下「编程专家」模板即可。
     *
     * ⚠ 与 `SettingsStore` 里 `prefs[...] ?: ...` 的兜底值必须保持一致，
     * 否则新装（没写进 DataStore）与首帧默认值会不一致。
     */
    val systemPrompt: String = "你是一个聪明、有用的AI助手。",
    /**
     * 当前角色 id（全局单角色）。空串 = 不启用角色，不注入任何身份正文。
     *
     * 角色本体存 Room 的 `roles` 表（见 [com.wy.openx.data.local.RoleEntity]），
     * 这里只存「选中的是哪个」——与提供商表的 selectedProviderId 同口径。
     */
    val currentRoleId: String = "",
    val temperature: Float = 0.7f,
    /**
     * 是否自定义 [maxTokens]。默认关闭：请求里不发送 max_tokens，由模型网关按自己的默认上限处理。
     * 关闭时 [maxTokens] 仅作为上下文窗口的兜底估算值，不随请求发出。
     */
    val maxTokensCustom: Boolean = false,
    /**
     * 单次回复的最大输出 token。
     *
     * 默认 65536（64K）：写代码/大文件时，内容作为**模型输出**吐出来，小额度会在长文件写到一半
     * 被硬截断 → 工具参数是残缺 JSON → 写出半截文件。65536 能覆盖绝大多数单文件；
     * 再长的文件仍建议用 writeFile + appendFile 分块。
     */
    val maxTokens: String = "65536",
    /**
     * 压缩摘要请求的最大输出 token（与 [maxTokens] 相互独立）。
     *
     * 摘要本身不长，且输出里常含思维链 token，4096 足够；单独成项是为了不让它跟着「最大输出」
     * 一起被调大/调小——写大文件需要大 maxTokens，但摘要没必要跟着放大。
     */
    val compactionMaxTokens: String = "4096",
    /**
     * 单会话最多保留的**压缩层数**（历史轮次上限）。
     *
     * 每次压缩新增一层「折叠原文 + marker + 摘要」；长跑会话会无限叠层、存储越滚越大。
     * 超过本值的层会被整层删除（含折叠原文，不可恢复）。默认 10。
     */
    val compactionKeepLayers: String = "10",
    val enableStream: Boolean = true,
    val autoToolCall: Boolean = true,
    val currentProject: String = "",
    /**
     * 工具调用方式：true=并行（同批已批准工具并发执行），false=串行（逐个执行）。
     *
     * 默认并行（原为串行）：聊天页已能在频繁撞 429 时弹窗提示并一键切回串行，
     * 有了这个兜底，先拿并行的速度、撞限流再降级，比一律默认慢更划算。
     */
    val parallelToolCalls: Boolean = true,
    val showLogs: Boolean = true,
    /** 启动时自动检查更新（每天一次）。关掉后只能手动点版本行检查。 */
    val autoCheckUpdate: Boolean = true,
    /**
     * 上下文压缩阈值是否跟随系统默认（90%）。移植自 rc7「上下文压缩」设置：
     * - true（默认）：始终按 90% 触发（等价 rc7 的「使用默认」开关开启）；
     * - false：使用 [contextRatio] 手动的百分比（滑块 50%~95%）。
     */
    val compactUseDefault: Boolean = true,
    val selectedApiPreset: String = "SiliconFlow",
    /**
     * 当前激活的提供商 id（ai_providers 表主键）。空串表示未绑定，
     * 请求层回退到扁平字段（provider/baseUrl/apiKey/model）——兼容旧数据。
     */
    val selectedProviderId: String = "",
    val customApiName: String = "我的自定义接口",
    val customApiUrl: String = "",
    val customApiModel: String = "",
    val language: String = "跟随系统",
    val themeName: String = "系统默认",
    /**
     * 主题模式（浅色/深色/跟随系统），与 [themeName] 正交：
     * [themeName] 决定**配色**，本字段决定**明暗**。每个配色都有浅/深两套。
     *
     * - `"system"`（默认）：跟随系统深浅；
     * - `"light"`：强制浅色；
     * - `"dark"`：强制深色。
     *
     * 与 [themeName] = "系统默认" 的区别：后者是「选哪套配色（默认是浅米配色）」，
     * 本字段是「明暗切换」。两者叠加：themeName 选配色、themeMode 选明暗。
     * 注意同名陷阱：[themeMode] = "system" 的档位显示名仍是「跟随系统」，
     * 而 [themeName] 那一档已在 2.5.1 改名为「系统默认」——两者指的是不同维度。
     */
    val themeMode: String = "system",
    val rules: String = "",
    /**
     * 界面字号档位：`"small"` / `"medium"` / `"large"` / `"custom"`。
     * 前三个是预设档（横屏还会再降一档）；`"custom"` 表示改用 [fontSizeCustomSp] 的绝对 sp 值。
     */
    val fontSize: String = "medium",

    /** [fontSize] == "custom" 时的字号（sp），由设置页外观区的滑杆调节。 */
    val fontSizeCustomSp: Int = 15,

    /**
     * 界面整体缩放档位：`"small"` / `"standard"` / `"large"` / `"custom"`。
     *
     * 与 [fontSize] 是两回事：字号只改文字大小，本项按比例缩放**全部 dp 与 sp**
     * （间距、图标、控件高度一并变），用来抹平不同分辨率设备上的观感差异。
     * `"custom"` 时用 [uiScaleCustom]。
     */
    val uiScalePreset: String = "standard",

    /** [uiScalePreset] == "custom" 时的倍率（1.0 = 原始尺寸）。 */
    val uiScaleCustom: Float = 1.0f,

    // ===== 外观设置子页面：聊天文本 =====
    /** 聊天文本颜色模式：`"auto"` 自动跟随背景明暗 / `"custom"` 用 [chatTextHexColor]。 */
    val chatTextColorMode: String = "auto",
    /** 自定义聊天文本色号，`#RRGGBB` 或 `#AARRGGBB`；仅 [chatTextColorMode] = custom 时生效。 */
    val chatTextHexColor: String = "",

    // ===== 外观设置子页面：背景图 =====
    /** 是否启用背景图（全应用）。关闭时下列字段保留但不渲染。 */
    val bgEnabled: Boolean = false,
    /** 背景来源：`"none"` / `"local"`（本地图片）/ `"remote"`（图片直链）。 */
    val bgSourceType: String = "none",
    /** 本地图片的宿主绝对路径。 */
    val bgLocalPath: String = "",
    /** 图片直链（http/https）。 */
    val bgRemoteUrl: String = "",
    /** 背景柔化强度（0..24），作用于图片上方的蒙版模糊。 */
    val bgBlurSigma: Float = 8f,
    /** 蒙版强度（0..0.55），越高页面元素越干净、背景越淡。 */
    val bgOverlayAlpha: Float = 0.18f,
    /** 蒙版明暗（0.5..1.5），提亮或压暗蒙版，不改原图。 */
    val bgBrightness: Float = 1f,
    /** 图片焦点 X（-1..1），与 [bgFocalY] 一起决定缩放/裁剪的锚点。 */
    val bgFocalX: Float = 0f,
    /** 图片焦点 Y（-1..1）。 */
    val bgFocalY: Float = 0f,
    /** 图片缩放（1..3），预览里双指缩放的持久化值。 */
    val bgImageScale: Float = 1f,
    val showTimestamp: Boolean = false,
    /**
     * 在每条 AI 回复的 token 统计后追加「首字耗时 + 平均生成速度」。
     *
     * 默认开：这两个数值是判断渠道质量的关键依据（首字慢=线路/排队，速度慢=限速），
     * 而它只占一行字，不需要时为省空间可关。
     */
    val showTokenSpeed: Boolean = true,
    val hapticFeedback: Boolean = true,
    val notifyOnComplete: Boolean = false,
    val vibrateOnComplete: Boolean = false,
    val notificationSound: String = "default",
    val contextWindow: String = "",
    val autoScroll: Boolean = true,
    /**
     * 侧边栏「插件快捷区」是否展开。
     *
     * 默认 **折叠**（false）：插件多了会把侧边栏撑满、压掉下方会话列表。
     * 用户在设置页的偏好设置里切换，或在侧边栏点标题行/箭头就地切换（就地切换同样写回这里，
     * 保证下次启动保持一致）。
     */
    val pluginQuickBarExpanded: Boolean = false,
    val contextRatio: Float = 0.8f,
    val thinkingAutoFoldSeconds: Int = 0,
    /**
     * 聊天页思考块是否始终展开。
     *
     * false（默认）：思考进行中自动展开，这段思考一结束就自动折叠；
     * 用户手动点过的块不再被自动改。
     */
    val thinkingAlwaysExpanded: Boolean = false,
    // 用户通过「添加本地目录」注册的设备本地目录（宿主绝对路径，容器内映射到 /root/local/<name>）
    val externalWorkspaces: List<ExternalWorkspace> = emptyList(),
    // 规划模式下免除工具确认的「始终允许」工具白名单
    val toolAllowList: List<String> = emptyList(),

    /**
     * 工具权限档位（全局，对 构建/股票/规划 模式生效；聊天模式恒为只读、不参与）：
     * - `"allow"`：完全允许（默认），工具直接执行，不弹确认；
     * - `"workspace"`：仅工作区修改，工作区内的写/执行类工具直接放行（不弹窗）；
     *   越界时退回「弹窗确认」由用户定夺（`/root/workspace`、`/root/local` 为工作区）；
     * - `"confirm"`：弹窗确认，每次写/执行类工具调用前弹窗由用户决定；
     * - `"readonly"`：只读，**不下发**写/执行类工具给模型（模型无从调用）。
     */
    val toolPermissionMode: String = "allow",

    /**
     * 思考强度（推理强度），对应 OpenAI 兼容接口的 `reasoning_effort` 参数。
     * - `"default"`：模型默认（默认值）——**不发送**该参数，行为与改造前一致，避免不支持的网关报错；
     * - 其余取值（`none`/`minimal`/`low`/`medium`/`high`/`xhigh`/`max`）会写入请求体。
     */
    val reasoningEffort: String = "default",

    /**
     * 工具权限档的「全局设置模式」开关（默认关）。
     * 关：聊天页切档只改**当前会话**（会话级 override）。
     * 开：聊天页切档改**全局默认**，并把所有会话的 override 清空 → 全部统一跟随。
     */
    val toolPermissionGlobalMode: Boolean = false,

    /** 思考强度的「全局设置模式」开关，语义同 [toolPermissionGlobalMode]。 */
    val reasoningEffortGlobalMode: Boolean = false,

    /**
     * 快速模式（对应 OpenAI 的 `service_tier = "fast"`）。
     *
     * 这里只作为**下发载体**：真正生效的值由 VM 按会话注入
     * （见 `settingsFor`），不是用户可在设置页调的全局项——快速模式是会话级开关。
     */
    val fastMode: Boolean = false,

    /**
     * 持续模式开关（下发载体，同 [fastMode]）。
     *
     * 仓库层读它决定要不要把「任务未完则继续」的规则写进系统提示词；
     * 真正的续跑判定在 VM。
     */
    val persistentMode: Boolean = false,

    /**
     * 会话持续目标文本（下发载体，由 VM 按会话注入）。仓库层读它拼
     * 「当前会话目标」系统提示块；空串 = 无目标。
     */
    val goal: String = "",

    /** 目标是否处于自主循环中（仅 ACTIVE 为 true）：决定提示块与 goalStatus 工具是否下发。 */
    val goalActive: Boolean = false,

    /**
     * 模型选择的「全局设置模式」开关（**默认关**）。与上面两个开关**方向一致**：
     * **开 = 全局模式**，聊天页切模型改全局当前提供商；
     * **关（默认）= 会话级模式**，聊天页切模型只改当前会话（写入会话的 providerId/model 并持久化），
     * 不影响其他会话；新会话默认「未选择模型」，需用户自己选。
     *
     * 默认值从 true 改为 false（用户 2026-11-22 要求）：全局模式下全新安装会直接沿用
     * [model] 的出厂默认值，聊天页顶栏一开就显示一个用户从未选过的模型名；
     * 默认会话级后新会话一律「未选择模型」，更符合「自己选」的预期。
     * 已有用户的已存值不受影响（见 SettingsStore 的读取顺序）。
     *
     * 历史沿革：本字段原为 `modelSessionMode`（默认 `false`，且方向与另两个开关**相反**）。
     * 用户反馈「开=全局、关=会话级」才符合直觉（与 toolPermissionGlobalMode /
     * reasoningEffortGlobalMode 一致），故翻转语义并改名为 …GlobalMode。
     * 旧 DataStore 里的 `model_session_mode` 键在读取时按**取反**迁移（见 SettingsStore）。
     */
    val modelGlobalMode: Boolean = false,

    /**
     * 首次响应超时（秒，偏好设置）：等待首个响应数据块的最长时间；**0 = 不限制**。
     * 默认 120（与此前写死的首字节看门狗一致）。
     */
    val firstByteTimeoutSec: Int = 120,

    /**
     * 数据块超时（秒，偏好设置）：两个响应数据块之间的最长等待；**0 = 不限制**。
     * 默认 300（与此前 OkHttp 读超时一致）。
     */
    val streamIdleTimeoutSec: Int = 300,

    /**
     * 网络失败后的重试次数（偏好设置）：不含首次请求；**0 = 不重试**。
     * 默认 6（与此前写死的 MAX_RETRIES 一致）。
     */
    val maxNetworkRetries: Int = 6,

    /**
     * 持续模式最多续跑多少轮（偏好设置）。
     *
     * 这是**安全阀**：模型自己宣告目标达成（goal_complete）是首选出口，
     * 但它可能永远不宣告（卡在同一个失败点反复重试、或反复「再检查一下」），
     * 所以必须有一个硬上限。0 = 不续跑（等价于关掉持续模式）。
     */
    val persistentMaxRounds: Int = 20,

    /**
     * `/goal` 自主循环的轮次上限（偏好设置）。0 = 不限制轮数（仍受 token 预算约束）。
     *
     * 与 [persistentMaxRounds] 分开：goal 每轮带着明确目标文本与审计规则，
     * 跑得更稳，默认给比持续模式更大的额度。
     */
    val goalMaxTurns: Int = 50,

    /**
     * `/goal` 自主循环的 token 预算（输入+输出合计，偏好设置）。0 = 不限制。
     *
     * 为什么光有轮数不够：单轮可能烧掉几万 token（大文件读取 + 长思考），
     * 轮数上限下费用可以差出一个量级。token 才是真实的成本单位。
     */
    val goalMaxTokens: Int = 2_000_000,

    /**
     * MCP 请求超时（秒，偏好设置）：MCP 出网请求与连接超时；stdio 最低 120 秒；**0 = 不限制**。
     * 默认 60。
     */
    val mcpRequestTimeoutSec: Int = 60,

    /**
     * 自动归档天数（偏好设置）：**0 = 关闭**（默认）。
     * 大于 0 时，启动会话列表后把「超过该天数未活跃」的会话批量归档进「历史」页。
     * 与加密传输等并列，属于「偏好设置」区。
     */
    val autoArchiveDays: Int = 0,

    /**
     * 启动时是否恢复上次关闭前的对话。
     * - `true`（默认）：恢复上次的当前会话，行为与本设置引入前一致；
     * - `false`：每次启动都新建一个会话。
     */
    val restoreLastConversation: Boolean = true,

    /**
     * 是否使用独立的发送按钮。
     * - `false`（默认）：键盘回车 = 直接发送；
     * - `true`：回车 = 换行，必须点发送按钮才发出。
     */
    val separateSendButton: Boolean = false,

    /** 任务运行期间保持屏幕常亮（等效 FLAG_KEEP_SCREEN_ON）。 */
    val keepScreenOnWhileRunning: Boolean = false,

    /** 后台保活：开一个前台服务常驻通知栏，降低被系统回收的概率。 */
    val backgroundKeepAlive: Boolean = false,

    /**
     * 悬浮窗（AI 运行进度小窗）。
     *
     * 开启后，当 AI 正在生成**且 openx 处于后台**时，用系统悬浮窗显示实时回复流与工具执行状态，
     * 方便切到别的应用时瞄一眼进度。回到 openx 或生成结束即自动隐去。
     *
     * 依赖 `SYSTEM_ALERT_WINDOW` 权限（「应用权限授权」页可跳转授予）；未授予时开关打开也不显示。
     */
    val floatingOverlay: Boolean = false,
    /**
     * AI 每条回复落地后自动朗读（系统 TTS）。
     *
     * 默认关：朗读会出声，不该在新装时就让用户措手不及。
     * 语音输入发起的那一轮**不受此开关影响**，始终朗读——对着手机说话本就期待被回话。
     */
    /**
     * 出站脱敏（默认开）：发给模型的正文/思考/工具参数里的密钥、手机号、身份证、
     * 银行卡等换成 `{{SECRET_xxx}}` 占位符，回复再回填成原文。
     *
     * 默认开：它不会改变用户看到的内容（双向可逆），但能防住供应商侧的泄漏。
     */
    /** 出站脱敏开关（默认**关**）。开着时发给供应商的正文/思考/工具参数里的凭据会被换成占位符。 */
    val maskOutbound: Boolean = false,
    val voiceAutoSpeak: Boolean = false,

    /**
     * 识图专用模型（providerId + model，来自「默认模型」设置；两值同时设为空即「跟随当前聊天模型」）。
     *「默认模型」分区：独立识图（view_image）调用使用该模型。
     */
    val visionProviderId: String = "",
    val visionModel: String = "",

    /**
     * 压缩专用模型（providerId + model，来自「默认模型」设置；两值同时设为空即「跟随当前聊天模型」）。
     * 上下文压缩（工具循环就地压缩 / 手动压缩）的摘要请求使用该模型，避免用主模型做大摘要耗额度。
     */
    val compactionProviderId: String = "",
    val compactionModel: String = "",

    /**
     * 起标题专用模型（providerId + model，来自「默认模型」设置；两值同时设为空即「跟随当前聊天模型」）。
     * 新建会话时的 AI 标题生成使用该模型。
     */
    val titleProviderId: String = "",
    val titleModel: String = "",

    /**
     * 知识提炼：每轮对话结束后交给一个独立模型读，抽出可复用的经验/踩坑/约定写进知识库
     * （`filesDir/openx/knowledge/`，容器内 `/root/.openx/knowledge/`）。
     *
     * 默认**关闭**：每轮都跑一次模型是有成本的，而且多数轮次没有值得沉淀的东西。
     * [knowledgeExtractEveryN] 控制攒几轮提炼一次（1 = 每轮，默认 3）——攒批同时省调用与噪声，
     * 攒下的几轮会合并成一次请求。
     */
    val knowledgeExtractEnabled: Boolean = false,
    val knowledgeExtractEveryN: Int = 3,

    /**
     * 知识提炼专用模型（providerId + model，来自「默认模型」设置；两值同时设为空即「跟随当前聊天模型」）。
     * 提炼是「读长文本 → 产出结构化 JSON」，用便宜快的小模型即可，没必要占主模型的额度。
     */
    val knowledgeProviderId: String = "",
    val knowledgeModel: String = "",

    /**
     * 子代理专用模型（providerId + model，来自「默认模型」设置；两值同时设为空即「跟随当前聊天模型」）。
     * subagent_dispatch 分派出去的子代理使用该模型：探索类任务通常可以塞便宜快的模型，
     * 通用/规划类留在主模型上更稳。未配置时子代理沿用当前聊天模型。
     */
    val subagentProviderId: String = "",
    val subagentModel: String = "",

    /**
     * 子代理并发上限（设置 → 子代理设置，1..5，默认 3）。
     * 只做**上限**：模型在 subagent_dispatch 里传的 concurrency 仍可更低。
     * 有状态工具（terminal / browser）并发会互相干扰，故默认压到 3；中转站限流或按量计费时可再压到 1。
     */
    val subagentConcurrency: Int = 3,

    /** 单个子代理超时秒数（30..7200，默认 1800）。改代码/大仓库探索容易慢，超时太短会半途截断。 */
    val subagentTimeoutSec: Int = 1800,

    /**
     * 单个子代理允许的工具调用轮次上限（1..200，默认 50）。
     *
     * 与 [subagentTimeoutSec] 是两个独立的熔断，**失败方式不同**，所以要一起看：
     * - 轮次触顶：发一次不带工具的收尾请求，模型基于已有信息给结论（拿不到就用兜底摘要）；
     * - 超时触顶：直接判 timeout，之前累积的上下文全丢。
     * 因此调大轮次时通常也要同步放宽超时，否则只是把熔断原因从「轮次」换成更糟的「超时」。
     */
    val subagentMaxRounds: Int = 50,

    /**
     * 子代理强制只读（设置 → 子代理设置，默认关闭）。
     * 开启后所有角色的权限面收敛到 explore 的只读集合：不得写文件、不得执行命令、
     * 不得做 browser 的 click/evaluate 等改状态动作。记忆库写入保留——那是 memory-curator 的职责本身，
     * 且范围可控、可单条删除。
     */
    val subagentReadOnly: Boolean = false,

    /**
     * 生图专用模型（providerId + model，来自「默认模型」设置）。
     * 与识图/压缩/起标题不同：生图**不跟随聊天模型**（聊天模型通常是纯文本模型，
     * 没有图像输出能力），配置后 generate_image 工具使用该模型调用 images/generations；
     * 未配置时生图工具直接报错并指引去设置。
     */
    val imageGenProviderId: String = "",
    val imageGenModel: String = "",

    /**
     * 设置 → 提示词：内置 AI 行为规则**总开关**（默认开）。
     *
     * 关 = `memory/agent/` 那套内置规则整段不再注入系统提示词（文件保留，随时可开回来）。
     * 单条的停用见 [agentRuleDisabled]；两者都只影响注入，不影响设置页展示。
     */
    val agentRulesEnabled: Boolean = true,

    /**
     * 设置 → 提示词：被**单独停用**的规则 key（文件名去 `.md`，如 `30-comments`）。
     *
     * 存 Set 而非 List：增删单条开关是高频动作，语义上无序；序列化为 JSON 数组落 DataStore。
     * 总开关 [agentRulesEnabled] 关闭时整表不注入，这里的单条状态保留不动。
     */
    val agentRuleDisabled: Set<String> = emptySet(),

    /**
     * 备份时要包含的数据段 id 集合（设置 → 备份与恢复，默认见
     * `BackupSectionCatalog.defaultSelection`）。
     *
     * 用 String 而不是 Set 存进 DataStore：跨版本增删段时，未知 id 会被 [BackupSectionCatalog]
     * 侧忽略、缺失的段会按默认补齐，所以这里只做「用户意图」而非强 schema。
     */
    val backupSectionIds: Set<String> = emptySet()
)

/**
 * 界面缩放的实际倍率（预设档位 → 倍率；custom 用 [AppSettings.uiScaleCustom]）。
 *
 * 放在类外做成扩展属性：带 getter 的属性不能出现在 data class 的构造参数列表里
 * （构造参数只允许 `val name: Type = default` 形式）。
 */
val AppSettings.effectiveUiScale: Float
    get() = when (uiScalePreset) {
        "small" -> 0.85f
        "large" -> 1.15f
        "custom" -> uiScaleCustom
        else -> 1.0f
    }

/** 外部本地目录工作区：name 为显示名/选择标识，path 为宿主绝对路径。 */
data class ExternalWorkspace(
    val name: String = "",
    val path: String = ""
)

/** 角色头像的呈现类型。 */
enum class RoleAvatarKind {
    /** 头像是一个 emoji 字符，存于 [Role.avatarValue]。 */
    EMOJI,

    /** 头像是一张本地图片（路径），存于 [Role.avatarValue]。 */
    IMAGE,

    /** 不显示头像。 */
    NONE
}

/**
 * 角色：接手「AI 该以什么身份、什么职责回答」这一维度。
 *
 * 全局单角色——设置里选定一个角色作为当前角色（[AppSettings.currentRoleId]），所有会话都用它，
 * 其 [identityPrompt] 注入系统提示词最前。空 [identityPrompt] 表示该角色不额外注入身份。
 */
data class Role(
    val id: String,
    val name: String,
    /** 一句话简介，只在角色列表展示，不进系统提示词。 */
    val description: String = "",
    /** 注入系统提示词最前的身份正文。 */
    val identityPrompt: String = "",
    val avatarKind: RoleAvatarKind = RoleAvatarKind.NONE,
    /** 头像内容：emoji 字符或本地图片路径；[avatarKind] 为 NONE 时无意义。 */
    val avatarValue: String = "",
    /** 列表排序权重，数值越小越靠前。 */
    val sortOrder: Int = 0,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
) {
    companion object {
        /**
         * 角色名称的 UTF-8 字节上限（约 8 个中文字或 24 个英文字母）。
         *
         * 按字节而非字数限：让中英文都能输入到接近同一个展示宽度，列表行不会因长名称撑坏布局。
         */
        const val NAME_MAX_BYTES = 24
    }
}
