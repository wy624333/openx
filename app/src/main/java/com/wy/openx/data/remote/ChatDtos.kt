package com.wy.openx.data.remote

import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonParser
import com.google.gson.TypeAdapter
import com.google.gson.annotations.JsonAdapter
import com.google.gson.annotations.SerializedName
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonWriter
import com.wy.openx.tools.ToolCall
import com.wy.openx.tools.ToolDef
import kotlin.jvm.Transient

data class ChatRequest(
    @SerializedName("model") val model: String,
    @SerializedName("messages") val messages: List<ChatMessageDto>,
    @SerializedName("temperature") val temperature: Float = 0.7f,
    @SerializedName("stream") val stream: Boolean? = null,
    @SerializedName("stream_options") val streamOptions: StreamOptions? = null,
    @SerializedName("max_tokens") val maxTokens: Int? = null,
    @SerializedName("tools") val tools: List<ToolDef>? = null,
    @SerializedName("tool_choice") val toolChoice: String? = null,
    /**
     * 思考强度。null 表示不发送该字段（"模型默认"档）——避免不支持的网关因未知参数报错。
     * OpenAI 兼容网关识别 `reasoning_effort`（low/medium/high 等）。
     */
    @SerializedName("reasoning_effort") val reasoningEffort: String? = null,
    /**
     * 缓存 shard 路由键（prompt_cache_key）。仅 OpenAI Chat Completions 兼容服务
     * （如 DeepInfra/Cerebras）支持；openx 由提供商开关 openaiChatCacheKey 控制，
     * 关闭时传 null 不发该字段。
     */
    @SerializedName("prompt_cache_key") val promptCacheKey: String? = null,
    /**
     * 服务层级（快速模式）。null = 不发送该字段（关闭）。
     * 仅 OpenAI 官方端点识别 `service_tier`，取值 `"fast"` 走低延迟通道。
     */
    @SerializedName("service_tier") val serviceTier: String? = null
)

// OpenAI 流式协议：请求 include_usage 后，最后一个 chunk 的 usage 才返回 token 统计
data class StreamOptions(
    @SerializedName("include_usage") val includeUsage: Boolean = true
)

/**
 * 让 [ChatMessageDto.content] 在「无正文」时仍序列化出显式 `null`，而不是把字段整个丢掉。
 *
 * Gson 内置的 JsonElement 适配器在 `serializeNulls=false` 下遇到 JsonNull 会连字段名一起
 * 跳过；本适配器只在写 null 的那一刻临时打开 `serializeNulls`，不影响请求体里其他可选字段
 * （`tool_calls`、`reasoning_content` 等仍照旧省略）。
 */
class ContentOrNullAdapter : TypeAdapter<JsonElement>() {
    override fun write(out: JsonWriter, value: JsonElement?) {
        if (value == null || value is JsonNull) {
            val prev = out.getSerializeNulls()
            out.setSerializeNulls(true)
            out.nullValue()
            out.setSerializeNulls(prev)
        } else {
            out.jsonValue(value.toString())
        }
    }

    override fun read(input: JsonReader): JsonElement? = JsonParser.parseReader(input)
}

data class ChatMessageDto(
    @SerializedName("role") val role: String,
    /**
     * 消息正文。**必须保证序列化后 `content` 字段存在**，即使是无正文的
     * `assistant + tool_calls` 消息也得发显式 `null`。
     *
     * 两个坑叠在一起才会发现：
     * 1. Gson 默认 `serializeNulls=false`，对 [JsonNull] 走 `nullValue()` 时会把**字段名
     *    一起跳过**（实测：`{"role":"assistant","tool_calls":[...]}`，无 content）；
     * 2. 字段为可空时，Kotlin null 更早被跳过，连自定义适配器都不会被调用。
     * 上游按严格 schema 校验时会直接 400：`messages[N]: missing field content`。
     *
     * 所以这里同时做两件事：类型改成非空（默认 [JsonNull]，让编译器拦住任何传 null 的写法）
     * + 挂 [ContentOrNullAdapter] 把无正文序列化成显式 `null`。
     */
    @JsonAdapter(ContentOrNullAdapter::class)
    @SerializedName("content")
    val content: JsonElement = JsonNull.INSTANCE,
    @SerializedName("tool_call_id") val toolCallId: String? = null,
    @SerializedName("tool_calls") val toolCalls: List<ToolCall>? = null,
    /**
     * DeepSeek 思考模式的 reasoning_content：带 tool_calls 的 assistant 消息回传时必须携带该字段
     * 
     */
    @SerializedName("reasoning_content") val reasoningContent: String? = null,
    /**
     * **仅进程内使用**：本条消息在 `MainViewModel.slot.messages` 里的来源消息 id（DB 主键）。
     *
     * 存在的唯一理由：让「工具循环内就地压缩」的折叠边界能被**精确**回传给 VM 去落库。
     * 一条 slot 消息在请求里会展开成多条 DTO（工具消息拆成 assistant(tool_calls) + tool(result)），
     * 故「折了多少条 DTO」与「该折多少条 slot 消息」毫无关系——只能靠 id 定位。
     * 用 `contextSummaryCutoffEntryDbId`（消息身份而非数组下标）定位 cutoff。
     *
     * `@Transient` ⇒ Gson 默认 Excluder 跳过 transient 字段，**不会**发给任何网关。
     */
    @Transient val srcMsgId: Long? = null
)

data class ChatResponse(
    @SerializedName("choices") val choices: List<Choice>?,
    @SerializedName("usage") val usage: Usage? = null
)

data class PromptTokensDetails(
    @SerializedName("cached_tokens") val cachedTokens: Int = 0
)

data class Usage(
    @SerializedName("prompt_tokens") val promptTokens: Int = 0,
    @SerializedName("completion_tokens") val completionTokens: Int = 0,
    @SerializedName("total_tokens") val totalTokens: Int = 0,
    @SerializedName("prompt_cache_hit_tokens") val promptCacheHitTokens: Int = 0,
    @SerializedName("cache_read_input_tokens") val cacheReadInputTokens: Int = 0,
    @SerializedName("cache_creation_input_tokens") val cacheCreationInputTokens: Int = 0,
    @SerializedName("prompt_tokens_details") val promptTokensDetails: PromptTokensDetails? = null
) {
    /**
     * 前缀缓存**命中**的 prompt token 数，兼容三种主流命名：
     * - DeepSeek 原生：`prompt_cache_hit_tokens`
     * - Anthropic 风格：`cache_read_input_tokens`（缓存读取）
     * - OpenAI 风格：`prompt_tokens_details.cached_tokens`
     *
     * 三者按优先级取第一个非 0 值。它们表示的是同一件事，正常情况下只会出现一种；
     * 用 when 而不是相加，避免某个网关同时返回两个字段时命中量被算成两倍。
     *
     * **不要混入 [cacheCreationInputTokens]**：那是「写入缓存」的 token（首次建立缓存），
     * 不是命中。混进来会让命中率虚高，失去参考意义。
     */
    val effectiveCacheHitTokens: Int
        get() = when {
            promptCacheHitTokens > 0 -> promptCacheHitTokens
            cacheReadInputTokens > 0 -> cacheReadInputTokens
            else -> promptTokensDetails?.cachedTokens ?: 0
        }

    /**
     * 本次请求的上下文占用（ `resolveReportedContextTokens`）：
     * `max(total_tokens, prompt_tokens + completion_tokens)`。
     *
     * 取两者较大而非只用 prompt_tokens：有的 provider 会把本轮输出算进 total 但不在
     * prompt_tokens 里（session-338 实测 prompt=219821/completion=526/total=220347），
     * 只看 prompt 会漏掉这轮输出。两者都缺时返回 0，由调用方回退本地估算。
     *
     * **绝不能加 [effectiveCacheHitTokens]**：实测 prompt+completion==total，
     * cached_tokens 是 prompt 的子集，重复加会让「窗口占用」随缓存命中量剧烈抖动
     * （命中 211456 报 424465、只命中 10240 报 230061，而真实占用始终约 21 万）。
     */
    fun reportedContextTokens(): Int {
        val total = totalTokens.takeIf { it >= 0 }
        val promptPlusCompletion = promptTokens.takeIf { it >= 0 }?.let { prompt ->
            (prompt.toLong() + completionTokens.coerceAtLeast(0).toLong())
                .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        }
        return listOfNotNull(total, promptPlusCompletion).maxOrNull() ?: 0
    }
}

data class Choice(
    @SerializedName("message") val message: ResponseMessage?,
    @SerializedName("delta") val delta: Delta? = null,
    @SerializedName("finish_reason") val finishReason: String? = null
)

data class ResponseMessage(
    @SerializedName("role") val role: String?,
    @SerializedName("content") val content: String?,
    @SerializedName("tool_calls") val toolCalls: List<ToolCall>? = null,
    @SerializedName("reasoning") val reasoning: String? = null,
    @SerializedName("reasoning_content") val reasoningContent: String? = null
)

data class Delta(
    @SerializedName("content") val content: String? = null,
    @SerializedName("tool_calls") val toolCalls: List<com.wy.openx.tools.ToolCallDelta>? = null
)
