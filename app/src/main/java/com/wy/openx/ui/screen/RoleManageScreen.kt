package com.wy.openx.ui.screen

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wy.openx.data.model.Role
import com.wy.openx.data.model.RoleAvatarKind
import com.wy.openx.ui.component.SlideAction
import com.wy.openx.ui.component.SlidableRow
import com.wy.openx.ui.component.rememberSlidableGroupState
import com.wy.openx.ui.theme.Accent
import com.wy.openx.ui.theme.Border
import com.wy.openx.ui.theme.PageBg
import com.wy.openx.ui.theme.PanelAlt
import com.wy.openx.ui.theme.TextPrimary
import com.wy.openx.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 设置 → 「角色」子页：全局单角色的管理。
 *
 * 全局单角色——所有会话共用同一个「当前角色」，选定后其身份正文注入系统提示词最前。
 * 本页只负责角色的增删改与选用，不提供会话级切换（侧边栏/聊天页均无入口）。
 *
 * 行样式复用 [ManageCard]（与提示词 / 记忆 / MCP 页同源）；新建与编辑走 [ManageFormDialog]。
 */
@Composable
fun RoleManageScreen(
    roles: List<Role>,
    currentRoleId: String,
    onBack: () -> Unit,
    onSelect: (String) -> Unit,
    /** 保存角色：existing 为 null 表示新建；参数依次为 名称 / 简介 / 身份正文 / 头像类型 / 头像值。 */
    onSave: (Role?, String, String, String, RoleAvatarKind, String) -> Unit,
    onDelete: (String) -> Unit,
    /** 选中图片后转存为本地文件，回调返回落盘路径（失败为 null）。由 ViewModel 实现。 */
    onSaveAvatar: (android.net.Uri, (String?) -> Unit) -> Unit = { _, cb -> cb(null) }
) {
    var editorTarget by remember { mutableStateOf<Role?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<Role?>(null) }
    var showGuide by remember { mutableStateOf(false) }
    val slideGroup = rememberSlidableGroupState()

    if (showGuide) {
        GuideDialog(
            title = "角色说明",
            blocks = listOf(
                "全局单角色" to "选定后所有会话都按这个身份回答，对下一条消息生效。",
                "不选角色" to "沿用「高级 → 系统提示词」里的默认身份。",
                "怎么用" to "点右上角「+」新建，例如「投资分析助手」「代码审查员」；点卡片设为当前角色，右侧铅笔可编辑，左滑卡片可删除。"
            ),
            onDismiss = { showGuide = false }
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(PageBg).statusBarsPadding()) {
        ManageTopBar(title = "角色", onBack = onBack, onGuide = { showGuide = true }) {
            IconButton(onClick = { editorTarget = null; showEditor = true }) {
                Icon(Icons.Outlined.Add, contentDescription = "新建角色", tint = Accent)
            }
        }
        Spacer(Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "__none__") {
                NoRoleCard(selected = currentRoleId.isBlank(), onClick = { onSelect("") })
            }
            if (roles.isEmpty()) {
                item(key = "__empty__") {
                    Text(
                        "还没有角色",
                        color = TextSecondary, fontSize = 12.sp, lineHeight = 18.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            } else {
                items(roles, key = { it.id }) { role ->
                    SlidableRow(
                        itemId = role.id,
                        groupState = slideGroup,
                        actions = listOf(
                            SlideAction(icon = Icons.Outlined.Delete, tint = Color(0xFFFF6B6B)) {
                                deleteTarget = role
                            }
                        ),
                        onFullSwipe = { deleteTarget = role }
                    ) {
                        RoleCard(
                            role = role,
                            selected = role.id == currentRoleId,
                            onSelect = { onSelect(role.id) },
                            onEdit = { editorTarget = role; showEditor = true }
                        )
                    }
                }
            }
        }
    }

    if (showEditor) {
        RoleEditorDialog(
            initial = editorTarget,
            onDismiss = { showEditor = false; editorTarget = null },
            onSave = { name, desc, identity, kind, value ->
                onSave(editorTarget, name, desc, identity, kind, value)
                showEditor = false
                editorTarget = null
            },
            onDelete = editorTarget?.let { target ->
                { deleteTarget = target; showEditor = false; editorTarget = null }
            },
            onSaveAvatar = onSaveAvatar
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除角色", fontWeight = FontWeight.Bold, color = TextPrimary) },
            text = { Text("确定删除「${target.name}」吗？此操作不可撤销。", color = TextSecondary) },
            confirmButton = {
                TextButton(onClick = { onDelete(target.id); deleteTarget = null }) {
                    Text("删除", color = Color(0xFFFF6B6B))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消", color = TextSecondary) }
            }
        )
    }
}

/** 「不使用角色」行：显式表达「不注入任何身份」，而不是只能靠取消选中去猜。 */
@Composable
private fun NoRoleCard(selected: Boolean, onClick: () -> Unit) {
    ManageCard(
        icon = Icons.Outlined.Person,
        title = "不使用角色",
        summary = "沿用「高级 → 系统提示词」里的默认身份",
        onClick = onClick,
        trailing = {
            if (selected) Icon(Icons.Outlined.Check, contentDescription = "当前", tint = Accent, modifier = Modifier.size(18.dp))
        }
    )
}

/** 单个角色行：头像 + 名称 + 简介，右侧选中标记与编辑入口。 */
@Composable
private fun RoleCard(
    role: Role,
    selected: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit
) {
    ManageCard(
        icon = Icons.Outlined.Person,
        title = role.name,
        summary = role.description.ifBlank {
            role.identityPrompt.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(50)
        },
        onClick = onSelect,
        iconContent = { RoleAvatarView(role = role, size = 34.dp) },
        titleBadges = {
            if (selected) {
                Spacer(Modifier.height(4.dp))
                ManageTag("当前角色", Accent)
            }
        },
        trailing = {
            if (selected) {
                Icon(Icons.Outlined.Check, contentDescription = "当前", tint = Accent, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(6.dp))
            IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Outlined.Edit, contentDescription = "编辑", tint = TextSecondary, modifier = Modifier.size(16.dp))
            }
        }
    )
}

/** 角色头像：EMOJI 直接渲染字符；IMAGE 异步解码本地图片；其余回退人形图标。 */
@Composable
private fun RoleAvatarView(role: Role?, size: Dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(Accent.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        when {
            role?.avatarKind == RoleAvatarKind.IMAGE && role.avatarValue.isNotBlank() -> {
                val bitmap by produceState<android.graphics.Bitmap?>(null, role.avatarValue) {
                    value = withContext(Dispatchers.IO) {
                        runCatching { decodeSampledBitmap(role.avatarValue, 192) }.getOrNull()
                    }
                }
                bitmap?.let {
                    Image(
                        bitmap = it.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            role?.avatarKind == RoleAvatarKind.EMOJI && role.avatarValue.isNotBlank() -> {
                Text(
                    role.avatarValue,
                    fontSize = with(LocalDensity.current) { (size.value * 0.5f).sp },
                    maxLines = 1,
                    color = TextPrimary
                )
            }
            else -> Icon(Icons.Outlined.Person, contentDescription = null, tint = Accent, modifier = Modifier.size(size * 0.5f))
        }
    }
}

/** 按目标边长做 2 的幂采样，避免把几 MB 的原图整张解码进内存。 */
private fun decodeSampledBitmap(path: String, targetPx: Int): android.graphics.Bitmap? {
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / sample > targetPx * 2 && bounds.outHeight / sample > targetPx * 2) sample *= 2
    val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
    return android.graphics.BitmapFactory.decodeFile(path, opts)
}

/** 头像类型选择 chip。 */
@Composable
private fun AvatarKindChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) }
    )
}

/**
 * 新建 / 编辑角色对话框。
 *
 * 表单字段：名称（必填）→ 简介 → 身份正文 → 头像。编辑态底部多一个「删除角色」入口，
 * 点击后交由外层确认（本组件不直接删，避免误触）。
 */
@Composable
private fun RoleEditorDialog(
    initial: Role?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, RoleAvatarKind, String) -> Unit,
    onDelete: (() -> Unit)?,
    onSaveAvatar: (android.net.Uri, (String?) -> Unit) -> Unit
) {
    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var description by remember(initial) { mutableStateOf(initial?.description.orEmpty()) }
    var identity by remember(initial) { mutableStateOf(initial?.identityPrompt.orEmpty()) }
    var avatarKind by remember(initial) { mutableStateOf(initial?.avatarKind ?: RoleAvatarKind.NONE) }
    var avatarValue by remember(initial) { mutableStateOf(initial?.avatarValue.orEmpty()) }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onSaveAvatar(uri) { path -> if (path != null) avatarValue = path }
    }

    ManageFormDialog(
        title = if (initial == null) "新建角色" else "编辑角色",
        subtitle = "身份正文会注入系统提示词最前，决定 AI 以什么身份、什么职责回答。",
        onDismiss = onDismiss,
        canSave = name.isNotBlank(),
        onSave = { onSave(name, description, identity, avatarKind, avatarValue) },
        form = {
            ManageTextField(
                value = name,
                onValueChange = { name = it.truncateToUtf8Bytes(Role.NAME_MAX_BYTES) },
                label = "角色名称"
            )
            ManageTextField(
                value = description,
                onValueChange = { description = it },
                label = "一句话简介（可选，仅列表展示）"
            )
            ManageTextField(
                value = identity,
                onValueChange = { identity = it },
                label = "身份正文（注入系统提示词最前）",
                singleLine = false,
                minLines = 8
            )

            Text("头像", color = TextSecondary, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                AvatarKindChip("无", avatarKind == RoleAvatarKind.NONE) { avatarKind = RoleAvatarKind.NONE }
                AvatarKindChip("Emoji", avatarKind == RoleAvatarKind.EMOJI) { avatarKind = RoleAvatarKind.EMOJI }
                AvatarKindChip("图片", avatarKind == RoleAvatarKind.IMAGE) { avatarKind = RoleAvatarKind.IMAGE }
            }
            when (avatarKind) {
                RoleAvatarKind.EMOJI -> ManageTextField(
                    value = avatarValue,
                    onValueChange = { avatarValue = it.take(4) },
                    label = "Emoji（如 🤖）"
                )
                RoleAvatarKind.IMAGE -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RoleAvatarView(
                            role = Role(id = "", name = name, avatarKind = avatarKind, avatarValue = avatarValue),
                            size = 44.dp
                        )
                        Spacer(Modifier.width(12.dp))
                        TextButton(onClick = { pickImage.launch(arrayOf("image/*")) }) {
                            Text(if (avatarValue.isBlank()) "选择图片" else "更换图片", color = Accent)
                        }
                        if (avatarValue.isNotBlank()) {
                            TextButton(onClick = { avatarValue = "" }) {
                                Text("清除", color = TextSecondary)
                            }
                        }
                    }
                }
                RoleAvatarKind.NONE -> Unit
            }

            if (onDelete != null) {
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
                    Text("删除角色", color = Color(0xFFFF6B6B))
                }
            }
        }
    )
}

/** 按 UTF-8 字节截断，避免把多字节字符从中间切断产生乱码。 */
private fun String.truncateToUtf8Bytes(maxBytes: Int): String {
    val bytes = toByteArray(Charsets.UTF_8)
    if (bytes.size <= maxBytes) return this
    var end = maxBytes
    // 回退到完整的 UTF-8 字符边界（10xxxxxx 是续字节）
    while (end > 0 && (bytes[end].toInt() and 0xC0) == 0x80) end--
    return String(bytes, 0, end, Charsets.UTF_8)
}
