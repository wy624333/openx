package com.wy.openx.data.local

import com.wy.openx.data.model.ConversationModel
import com.wy.openx.data.model.GoalStatus

fun ConversationEntity.toModel(): ConversationModel {
    return ConversationModel(
        id = id,
        title = title,
        meta = meta,
        active = active,
        requestCount = requestCount,
        lastInputTokens = lastInputTokens,
        isPinned = isPinned,
        lastActiveAt = lastActiveAt,
        isArchived = isArchived,
        // 会话级模型选择（未选过时为 null → 跟随全局）
        providerId = providerId,
        model = model,
        fastMode = fastMode,
        persistentMode = persistentMode,
        goal = goal,
        goalStatus = goalStatus?.let { s -> runCatching { GoalStatus.valueOf(s) }.getOrNull() },
        goalTurnCount = goalTurnCount,
        goalTokensUsed = goalTokensUsed,
        titleFinalized = titleFinalized
    )
}

fun ConversationModel.toEntity(): ConversationEntity {
    return ConversationEntity(
        id = if (id <= 0) 0 else id,
        title = title,
        meta = meta,
        active = active,
        requestCount = requestCount,
        lastInputTokens = lastInputTokens,
        isPinned = isPinned,
        lastActiveAt = lastActiveAt,
        isArchived = isArchived,
        providerId = providerId,
        model = model,
        // 必须带上：本函数产出的实体走 REPLACE 写入，漏字段等于把用户的快速模式清零。
        fastMode = fastMode,
        persistentMode = persistentMode,
        goal = goal,
        goalStatus = goalStatus?.name,
        goalTurnCount = goalTurnCount,
        goalTokensUsed = goalTokensUsed,
        titleFinalized = titleFinalized
    )
}
