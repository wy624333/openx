package com.wy.openx.data.local

import com.wy.openx.data.model.Role
import com.wy.openx.data.model.RoleAvatarKind

/** [RoleEntity] ↔ [Role] 互转。头像类型存字符串，读到未知值时回落 NONE（不炸、不丢整行）。 */
fun RoleEntity.toRole(): Role = Role(
    id = id,
    name = name,
    description = description,
    identityPrompt = identityPrompt,
    avatarKind = runCatching { RoleAvatarKind.valueOf(avatarKind) }.getOrDefault(RoleAvatarKind.NONE),
    avatarValue = avatarValue,
    sortOrder = sortOrder,
    createdAt = createdAt,
    updatedAt = updatedAt
)

fun Role.toEntity(): RoleEntity = RoleEntity(
    id = id,
    name = name,
    description = description,
    identityPrompt = identityPrompt,
    avatarKind = avatarKind.name,
    avatarValue = avatarValue,
    sortOrder = sortOrder,
    createdAt = createdAt,
    updatedAt = updatedAt
)
