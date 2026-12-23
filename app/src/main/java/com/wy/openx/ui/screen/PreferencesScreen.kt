package com.wy.openx.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AllInclusive
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.Brightness6
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Power
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wy.openx.data.model.AppSettings
import com.wy.openx.ui.theme.Accent
import com.wy.openx.ui.theme.BgPrimary
import com.wy.openx.ui.theme.BgSecondary
import com.wy.openx.ui.theme.Border
import com.wy.openx.ui.theme.PageBg
import com.wy.openx.ui.theme.Panel
import com.wy.openx.ui.theme.PanelAlt
import com.wy.openx.ui.theme.TextPrimary
import com.wy.openx.ui.theme.TextSecondary

/**
 * 偏好设置页。
 *
 * 页面结构照实现：
 * - 顶栏：左返回 + 标题；
 * - 分区标题：小字标签 + 右侧一条分隔线（`_buildSettingsSection`）；
 * - 设置项：`[图标] 标题 / 副标题 [尾部控件]`；跳转型项的尾部是「去开启 ›」。
 */
@Composable
fun PreferencesScreen(
    settings: AppSettings,
    onBack: () -> Unit,
    onUpdate: (AppSettings) -> Unit,
    onAutoArchiveDaysChanged: (Int) -> Unit = {}
) {
    val context = LocalContext.current
    var networkEdit by remember { mutableStateOf<NetworkEdit?>(null) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PageBg)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // 顶栏不铺底色：透出页面底色/背景图，与 Git、量化页一致
                // （TopAppBar containerColor = Transparent）观感相同。
                // 原来用 BgSecondary（= surface，浅米下纯白）会形成一条白带，选背景图时更是挡图。
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                    tint = TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text("偏好设置", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = TextPrimary)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(18.dp))

            // ===== 启动与输入 =====
            GroupLabel("启动与输入")

            SettingsRow(
                icon = Icons.Outlined.PlayArrow,
                title = "启动时",
                subtitle = if (settings.restoreLastConversation)
                    "恢复上次关闭的对话"
                else
                    "新建会话",
                trailing = {
                    Switch(
                        checked = settings.restoreLastConversation,
                        onCheckedChange = { onUpdate(settings.copy(restoreLastConversation = it)) },
                        colors = switchColors()
                    )
                }
            )
            RowDivider()

            SettingsRow(
                icon = Icons.Outlined.Send,
                title = "使用独立的发送按钮",
                subtitle = if (settings.separateSendButton)
                    "回车为换行，点发送按钮才发出"
                else
                    "回车直接发送",
                trailing = {
                    Switch(
                        checked = settings.separateSendButton,
                        onCheckedChange = { onUpdate(settings.copy(separateSendButton = it)) },
                        colors = switchColors()
                    )
                }
            )

            Spacer(Modifier.height(22.dp))

            // ===== 运行 =====
            GroupLabel("运行")

            SettingsRow(
                icon = Icons.Outlined.Brightness6,
                title = "防止任务运行时屏幕休眠",
                subtitle = "任务运行期间保持屏幕常亮",
                trailing = {
                    Switch(
                        checked = settings.keepScreenOnWhileRunning,
                        onCheckedChange = { onUpdate(settings.copy(keepScreenOnWhileRunning = it)) },
                        colors = switchColors()
                    )
                }
            )
            RowDivider()

            SettingsRow(
                icon = Icons.Outlined.Power,
                title = "后台保活",
                subtitle = "前台服务常驻通知栏，降低被系统回收的概率",
                trailing = {
                    Switch(
                        checked = settings.backgroundKeepAlive,
                        onCheckedChange = { onUpdate(settings.copy(backgroundKeepAlive = it)) },
                        colors = switchColors()
                    )
                }
            )
            RowDivider()

            val overlayGranted = remember(settings.floatingOverlay) {
                com.wy.openx.service.FloatingOverlayController.canDrawOverlays(context)
            }
            SettingsRow(
                icon = Icons.Outlined.PictureInPictureAlt,
                title = "悬浮窗",
                subtitle = when {
                    !settings.floatingOverlay -> "切到其他应用时，用悬浮窗显示 AI 回复与工具状态"
                    !overlayGranted -> "尚未授予「悬浮窗权限」，请到「应用权限授权」中开启"
                    else -> "AI 运行中且 OpenX 在后台时显示"
                },
                trailing = {
                    Switch(
                        checked = settings.floatingOverlay,
                        onCheckedChange = { onUpdate(settings.copy(floatingOverlay = it)) },
                        colors = switchColors()
                    )
                }
            )
            RowDivider()

            SettingsRow(
                icon = Icons.Outlined.AllInclusive,
                title = "持续模式最多轮数",
                subtitle = if (settings.persistentMaxRounds > 0)
                    "开启持续模式的会话最多自动续跑 ${settings.persistentMaxRounds} 轮，跑满即停"
                else
                    "0 = 不续跑，持续模式不生效",
                onClick = { networkEdit = NetworkEdit.PersistentRounds },
                trailing = { ValueTrailing("${settings.persistentMaxRounds} 轮") }
            )
            RowDivider()

            SettingsRow(
                icon = Icons.Outlined.Flag,
                title = "目标循环最多轮数",
                subtitle = if (settings.goalMaxTurns > 0)
                    "/goal 自主循环最多推进 ${settings.goalMaxTurns} 轮，跑满即停"
                else
                    "0 = 不限轮数（仍受下方 token 预算约束）",
                onClick = { networkEdit = NetworkEdit.GoalTurns },
                trailing = { ValueTrailing(if (settings.goalMaxTurns > 0) "${settings.goalMaxTurns} 轮" else "不限") }
            )
            RowDivider()

            SettingsRow(
                icon = Icons.Outlined.DataUsage,
                title = "目标循环 token 预算",
                subtitle = if (settings.goalMaxTokens > 0)
                    "单个目标累计消耗达 ${formatTokens(settings.goalMaxTokens.toLong())} token 即停"
                else
                    "0 = 不限 token（仅靠轮数与完成判定停止）",
                onClick = { networkEdit = NetworkEdit.GoalTokens },
                trailing = { ValueTrailing(if (settings.goalMaxTokens > 0) formatTokens(settings.goalMaxTokens.toLong()) else "不限") }
            )

            Spacer(Modifier.height(22.dp))

            // ===== 网络 =====
            GroupLabel("网络")

            SettingsRow(
                icon = Icons.Outlined.Timer,
                title = "首次响应超时",
                subtitle = "等待第一个响应数据块的最长时间；0 = 不限制",
                onClick = { networkEdit = NetworkEdit.FirstByte },
                trailing = { ValueTrailing("${settings.firstByteTimeoutSec} 秒") }
            )
            RowDivider()

            SettingsRow(
                icon = Icons.Outlined.DataUsage,
                title = "数据块超时",
                subtitle = "两个响应数据块之间的最长等待；0 = 不限制",
                onClick = { networkEdit = NetworkEdit.StreamIdle },
                trailing = { ValueTrailing("${settings.streamIdleTimeoutSec} 秒") }
            )
            RowDivider()

            SettingsRow(
                icon = Icons.Outlined.Autorenew,
                title = "重试次数",
                subtitle = "网络失败后的指数退避重试次数（不含首次请求）；0 = 不重试",
                onClick = { networkEdit = NetworkEdit.Retries },
                trailing = { ValueTrailing("${settings.maxNetworkRetries} 次") }
            )

            Spacer(Modifier.height(22.dp))

            // ===== 工具 =====
            GroupLabel("工具")

            McpTimeoutRow(settings) { networkEdit = NetworkEdit.McpTimeout }

            Spacer(Modifier.height(22.dp))

            // ===== 会话 =====
            GroupLabel("会话")

            val archiveEnabled = settings.autoArchiveDays > 0
            SettingsRow(
                icon = Icons.Outlined.Archive,
                title = "自动归档",
                subtitle = if (archiveEnabled)
                    "超过 ${settings.autoArchiveDays} 天未活跃的会话自动收进「历史」"
                else
                    "关闭；会话仍可在侧边栏左滑手动归档",
                trailing = {
                    Switch(
                        checked = archiveEnabled,
                        onCheckedChange = { on ->
                            // 开关只负责开/关，具体天数用下方档位选。默认开启时给 7 天。
                            val days = if (on) (settings.autoArchiveDays.takeIf { it > 0 } ?: 7) else 0
                            onUpdate(settings.copy(autoArchiveDays = days))
                            if (days > 0) onAutoArchiveDaysChanged(days)
                        },
                        colors = switchColors()
                    )
                }
            )
            // 开关打开后才显示天数档位——关着时给档位没意义，只会让页面变噪
            if (archiveEnabled) {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(7, 30, 90, 180).forEach { days ->
                        val selected = settings.autoArchiveDays == days
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (selected) Accent else PanelAlt)
                                .clickable {
                                    onUpdate(settings.copy(autoArchiveDays = days))
                                    onAutoArchiveDaysChanged(days)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "${days}天",
                                color = if (selected) TextPrimary else TextSecondary,
                                fontSize = 10.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(22.dp))

            Spacer(Modifier.height(32.dp))
        }
    }

    networkEdit?.let { which ->
        when (which) {
            NetworkEdit.FirstByte -> NumberEditDialog(
                title = "首次响应超时", unit = "秒", initial = settings.firstByteTimeoutSec, maxValue = 86_400,
                hint = "等待第一个响应数据块的最长时间；0 = 不限制。默认 120 秒。",
                onDismiss = { networkEdit = null },
                onConfirm = { onUpdate(settings.copy(firstByteTimeoutSec = it)); networkEdit = null }
            )
            NetworkEdit.StreamIdle -> NumberEditDialog(
                title = "数据块超时", unit = "秒", initial = settings.streamIdleTimeoutSec, maxValue = 86_400,
                hint = "两个响应数据块之间的最长等待；0 = 不限制。默认 300 秒。",
                onDismiss = { networkEdit = null },
                onConfirm = { onUpdate(settings.copy(streamIdleTimeoutSec = it)); networkEdit = null }
            )
            NetworkEdit.Retries -> NumberEditDialog(
                title = "重试次数", unit = "次", initial = settings.maxNetworkRetries, maxValue = 20,
                hint = "网络失败后的指数退避重试次数（不含首次请求）；0 = 不重试。默认 6 次。",
                onDismiss = { networkEdit = null },
                onConfirm = { onUpdate(settings.copy(maxNetworkRetries = it)); networkEdit = null }
            )
            NetworkEdit.McpTimeout -> NumberEditDialog(
                title = "MCP 请求超时", unit = "秒", initial = settings.mcpRequestTimeoutSec, maxValue = 3_600,
                hint = "单次 MCP 工具调用的最长等待；0 = 不限制。默认 60 秒；stdio 类型至少 120 秒。",
                onDismiss = { networkEdit = null },
                onConfirm = { onUpdate(settings.copy(mcpRequestTimeoutSec = it)); networkEdit = null }
            )
            NetworkEdit.GoalTurns -> NumberEditDialog(
                title = "目标循环最多轮数", unit = "轮", initial = settings.goalMaxTurns, maxValue = 500,
                hint = "用 /goal 设定目标后，AI 自主循环最多推进多少轮。模型宣告完成或受阻时会提前停止，" +
                    "这个上限只兜住「一直判定不完」的情况。默认 50，0 = 不限轮数。",
                onDismiss = { networkEdit = null },
                onConfirm = { onUpdate(settings.copy(goalMaxTurns = it)); networkEdit = null }
            )
            NetworkEdit.GoalTokens -> NumberEditDialog(
                title = "目标循环 token 预算", unit = "token", initial = settings.goalMaxTokens, maxValue = 100_000_000,
                hint = "单个目标从设定起累计消耗（输入+输出）达到该值即停止自主循环。" +
                    "轮数只控制次数，token 才是真实成本：单轮可能烧掉几万 token。默认 200 万，0 = 不限。",
                onDismiss = { networkEdit = null },
                onConfirm = { onUpdate(settings.copy(goalMaxTokens = it)); networkEdit = null }
            )
            NetworkEdit.PersistentRounds -> NumberEditDialog(
                title = "持续模式最多轮数", unit = "轮", initial = settings.persistentMaxRounds, maxValue = 200,
                hint = "开启持续模式的会话最多自动续跑多少轮。任务完成时模型会主动结束，不必等跑满；" +
                    "这个上限只用来兜住「模型反复重试却始终不停」的情况。默认 20，0 = 不续跑。",
                onDismiss = { networkEdit = null },
                onConfirm = { onUpdate(settings.copy(persistentMaxRounds = it)); networkEdit = null }
            )
        }
    }
}

private enum class NetworkEdit { FirstByte, StreamIdle, Retries, McpTimeout, PersistentRounds, GoalTurns, GoalTokens }

@Composable
private fun McpTimeoutRow(settings: AppSettings, onClick: () -> Unit) {
    SettingsRow(
        icon = Icons.Outlined.Hub,
        title = "MCP 请求超时",
        subtitle = "单次 MCP 工具调用的最长等待；0 = 不限制",
        onClick = onClick,
        trailing = {
            ValueTrailing(if (settings.mcpRequestTimeoutSec > 0) "${settings.mcpRequestTimeoutSec} 秒" else "不限制")
        }
    )
}

@Composable
private fun ValueTrailing(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = TextSecondary, fontSize = 12.sp)
        Spacer(Modifier.width(2.dp))
        Icon(
            Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = TextSecondary,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun NumberEditDialog(
    title: String,
    unit: String,
    initial: Int,
    hint: String,
    maxValue: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    var text by remember(initial) { mutableStateOf(initial.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column {
                Text(hint, color = TextSecondary, fontSize = 12.sp, lineHeight = 17.sp)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter { c -> c.isDigit() }.take(6) },
                    singleLine = true,
                    label = { Text(unit, color = TextSecondary) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Accent, unfocusedBorderColor = Border,
                        focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary,
                        cursorColor = Accent
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm((text.toIntOrNull() ?: initial).coerceIn(0, maxValue)) },
                enabled = text.isNotEmpty()
            ) { Text("确定", color = Accent) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = TextSecondary) }
        },
        containerColor = Panel
    )
}

@Composable
private fun switchColors() = SwitchDefaults.colors(
    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
    checkedTrackColor = Accent,
    uncheckedThumbColor = TextSecondary,
    uncheckedTrackColor = Border
)

/** 分区标题：小字标签 + 右侧分隔线（照搬参考实现 `_buildSettingsSection`）。 */
@Composable
private fun GroupLabel(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(Border.copy(alpha = 0.6f))
        )
    }
    Spacer(Modifier.height(6.dp))
}

/** 项间分隔线：左缩进 28（图标 18 + 间距 10），让线从文字左侧开始而非横贯图标。 */
@Composable
private fun RowDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 28.dp)
            .height(0.5.dp)
            .background(Border.copy(alpha = 0.5f))
    )
}

/**
 * 单个设置项：[图标] 标题/副标题 [尾部控件]。
 * 排布与字号 `_buildSettingTile`（图标 18、标题 14/w500、副标题 11）。
 */
@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
            if (!subtitle.isNullOrEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = TextSecondary, fontSize = 11.sp, lineHeight = 15.sp)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}
