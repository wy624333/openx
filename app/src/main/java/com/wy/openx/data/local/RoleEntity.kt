package com.wy.openx.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 角色表：一个角色 = 一段注入系统提示词最前的身份正文。
 *
 * 全局单角色：设置里选定一个角色作为「当前角色」（[com.wy.openx.data.model.AppSettings.currentRoleId]），
 * 所有会话都用它。角色本身只管身份与职责，不参与工具权限、模型选择等其它维度。
 */
@Entity(tableName = "roles")
data class RoleEntity(
    @PrimaryKey val id: String,
    val name: String,
    /** 一句话简介，只在角色列表展示，不进系统提示词。 */
    val description: String,
    /** 注入系统提示词最前的身份正文；空表示该角色不额外注入身份。 */
    val identityPrompt: String,
    /** 头像类型：EMOJI / IMAGE / NONE，见 [com.wy.openx.data.model.RoleAvatarKind]。 */
    val avatarKind: String,
    /** 头像内容：emoji 字符或本地图片路径；[avatarKind] 为 NONE 时无意义。 */
    val avatarValue: String,
    val sortOrder: Int,
    val createdAt: Long,
    val updatedAt: Long
)
