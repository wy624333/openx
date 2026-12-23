package com.wy.openx.data.util

/**
 * 持续模式：「模型口头声明完成」的启发式识别。
 *
 * ## 为什么需要它
 *
 * 持续模式的正规结束信号是模型调用 `goal_complete` 工具。但实测中模型经常只是
 * 在正文里写一句「已完成」，并不调工具——状态机据此认为任务没做完，于是自动续跑，
 * 模型再回一遍「已完成」，再续跑……形成空转，直到跑满轮次上限，白烧 token。
 *
 * 所以需要一个文本层的兜底：从最终回复里读出「它自认为做完了」这个事实。
 *
 * ## 为什么只看末尾
 *
 * 正文开头常出现「目标是完成 X」「需要完成以下几步」这类表述，那是**任务描述**而非
 * 完成声明。只看最后 400 字符能把这类误判压到很低。
 *
 * ## 为什么排除疑问句
 *
 * 「全部完成了吗？」是在问用户，不是宣告完成。以问号收尾一律不算。
 *
 * 这套规则刻意偏保守：宁可多续跑一轮（代价是多一次请求），也不要半途停掉没做完的任务。
 * 判不准的情况交给轮次上限兜底。
 */
object PersistentCompletion {

    /**
     * 完成声明。
     *
     * 刻意要求**完成态标记**（已 / 已经 / 均已 / 全部 / 都），不接受裸的「完成」二字：
     * 「目标是完成登录模块」这种任务描述里也有「完成」，但它不是完成声明。
     */
    private val CLAIM = Regex(
        "(已|已经|均已|全部|都)(完成|做完|搞定|收尾|交付)|" +
            "(任务|工作|目标|需求)(已|已经)?(完成|做完|搞定|达成|实现)|做完了|搞定了|" +
            "无需(再)?(进一步|其他|继续|额外)|没有(其他|更多|进一步).{0,6}(需要|可做)|" +
            "\\b(done|finished|completed|task complete)\\b",
        RegexOption.IGNORE_CASE
    )

    /**
     * 否定 / 还要继续的信号。命中即不算完成。
     *
     * 「接下来」「下一步」「继续做」这类词说明模型自己认为还有活儿要干，
     * 即使句子里出现了「完成」（如「第一步完成，接下来做第二步」）也不能停。
     */
    private val NOT_DONE = Regex(
        "(未|还没|尚未|没有|并未).{0,3}(完成|做完|搞定)|待完成|未做完|未完成|" +
            "仍需|还需要(继续|做)|接下来|下一步|继续做|稍后|" +
            "\\bnot (done|finished|complete)\\b|\\bincomplete\\b",
        RegexOption.IGNORE_CASE
    )

    /** 只看末尾这么长：足够覆盖收尾结论，又不至于读到开头的任务描述。 */
    private const val TAIL_CHARS = 400

    /**
     * 这段正文是否在宣告「任务已完成」。
     *
     * @param text 本轮模型的最终回复正文（可含 Markdown）。
     * @return true = 可以据此停止续跑。
     */
    fun isCompletionClaim(text: String): Boolean {
        if (text.isBlank()) return false
        val tail = text.takeLast(TAIL_CHARS)
        // 疑问句是在征询用户，不是宣告完成。
        val trimmed = tail.trimEnd()
        if (trimmed.endsWith("?") || trimmed.endsWith("？")) return false
        return CLAIM.containsMatchIn(tail) && !NOT_DONE.containsMatchIn(tail)
    }
}
