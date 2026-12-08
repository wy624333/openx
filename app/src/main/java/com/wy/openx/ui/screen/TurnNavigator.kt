package com.wy.openx.ui.screen

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wy.openx.ui.theme.Accent
import com.wy.openx.ui.theme.BgSecondary
import com.wy.openx.ui.theme.Border
import com.wy.openx.ui.theme.PanelAlt
import com.wy.openx.ui.theme.TextPrimary
import com.wy.openx.ui.theme.TextSecondary
import kotlin.math.abs
import kotlin.math.roundToInt

/** 少于这么多轮对话时不显示导航条：两三个横条既定位不了什么，又白白占住右缘。 */
internal const val TURN_NAV_MIN_MARKERS = 3

/** 常显窗口固定 7 条：当前轮 + 上方 3 条 + 下方 3 条，顶部到底部时自动让出 6 条给同侧。 */
private const val WINDOW_SLOTS = 7
private const val WINDOW_CENTER_SLOT = WINDOW_SLOTS / 2

/** 预览文案最多取多少个字符。 */
private const val PREVIEW_CHARS = 18

/** 导航条宽度：容纳最长的选中横条加右端留白。列表右侧留白按它加大，横条不压气泡与按钮行。 */
internal val TURN_NAV_WIDTH = 22.dp
private val SlotSpacing = 10.dp

/** 未选中横条长度；选中再长一倍。 */
private val TickWidth = 10.dp
private val ActiveTickWidth = 20.dp
private val TickHeight = 3.dp

/** 横条右端与聊天区右缘的留白。 */
private val TickEndInset = 2.dp

/**
 * 整列上移的距离。
 *
 * 贴屏幕垂直居中会偏下，但上移太多又会顶到顶栏、离底部输入框太远；
 * 取一个小幅上移，让横条落在视觉中位。
 * 横条列与尺子游标共用这一个值（必须同源，否则游标会偏离横条）。
 */
private val NavigatorLift = 24.dp

// ── 刻度尺 ──
private val RulerWidth = 56.dp
private val RulerMarginV = 20.dp

/** 面板最大高度：铺满全屏显得笨重，封顶后居中悬浮，更像一块小尺子。 */
private val RulerMaxHeight = 320.dp
private val RulerMinTickSpacing = 22.dp
private val RulerTickLong = 18.dp
private val RulerTickShort = 10.dp
private val PreviewMinWidth = 128.dp
private val PreviewMaxWidth = 208.dp

/**
 * 导航条里的一轮用户消息。
 *
 * @property groupIndex 它在 `displayGroups` 里的下标——跳转直接 `scrollToItem` 用它，
 *   不必再按 id 反查（会话很长时反查是 O(n)）。
 */
internal data class TurnMarker(
    val messageId: Long,
    val time: String,
    val preview: String,
    val groupIndex: Int,
)

/** 预览文案：正文去掉换行后的前 [PREVIEW_CHARS] 个字符。 */
internal fun turnMarkerPreview(content: String): String {
    val text = content.replace('\n', ' ').trim()
    return if (text.length > PREVIEW_CHARS) text.take(PREVIEW_CHARS) + "…" else text
}

/**
 * 聊天区右缘的轮次导航条。
 *
 * 常显部分是一扇 7 条的窗口（当前 ±3，到顶/到底时改为 6 条同侧）；**长按**会在右缘展开
 * 一条竖向刻度尺，尺面按轮次铺满整个会话高度，上下拖动跟手滚动，尺子中心那条固定游标
 * 所指即选中轮次，左侧预览卡随之更新，松手跳到那一轮。
 *
 * 与 AiCode 的半圆表盘不同，这里用直尺而非轮盘：直尺的「距离 = 轮次差」是线性映射，
 * 拖动量与视觉位移严格 1:1，长会话也能按需微调；表盘的角度映射在轮次多时过于灵敏，
 * 且半圆造型与 OpenX 的扁平直角语言不搭。
 *
 * @param markers 整个会话的用户消息，按显示序
 * @param currentIndex 当前读到的那一轮在 [markers] 中的下标
 * @param onSeek 跳到指定轮，由调用方负责滚动
 */
@Composable
internal fun TurnNavigator(
    markers: List<TurnMarker>,
    currentIndex: Int,
    onSeek: (TurnMarker) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (markers.size < TURN_NAV_MIN_MARKERS) return

    val safeCurrentIndex = currentIndex.coerceIn(0, markers.lastIndex)
    // 尺面选中项（markers 下标）；null = 未展开。
    // 不用 markers 做 key：流式输出时列表会反复重建，重建会把正在拖的尺子收起来。
    var rulerSelection by remember { mutableStateOf<Int?>(null) }
    // 收起动画期间保留最后选中的下标，避免退场帧闪烁或跳回起点。
    var lastSelection by remember { mutableIntStateOf(safeCurrentIndex) }
    rulerSelection?.let { lastSelection = it.coerceIn(0, markers.lastIndex) }

    val latestMarkers by rememberUpdatedState(markers)
    val latestCurrentIndex by rememberUpdatedState(safeCurrentIndex)
    val hapticFeedback = LocalHapticFeedback.current
    // 横条列与尺子游标一起上移：两者必须同源，否则游标会偏离横条。
    val liftPx = with(LocalDensity.current) { NavigatorLift.roundToPx() }

    val rulerOpen = rulerSelection != null
    val openProgress by animateFloatAsState(
        targetValue = if (rulerOpen) 1f else 0f,
        animationSpec = if (rulerOpen) {
            spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.82f)
        } else {
            tween(durationMillis = 150)
        },
        label = "turn-nav-ruler-open",
    )

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        // 面板高度：封顶 [RulerMaxHeight]，且不超出上下留白后的可用高度。
        // 刻度间距与手势映射都基于这个高度，两者必须同源，拖动才与视觉位移 1:1。
        val availablePx = (constraints.maxHeight - with(LocalDensity.current) { (RulerMarginV * 2).toPx() })
            .coerceAtLeast(1f)
        val rulerHeightPx = minOf(availablePx, with(LocalDensity.current) { RulerMaxHeight.toPx() })
        val minSpacingPx = with(LocalDensity.current) { RulerMinTickSpacing.toPx() }
        val tickSpacingPx = if (markers.size <= 1) {
            minSpacingPx
        } else {
            minOf(minSpacingPx, rulerHeightPx / (markers.size - 1))
        }

        if (openProgress > 0.01f) {
            TurnRuler(
                markers = markers,
                selection = lastSelection.coerceIn(0, markers.lastIndex),
                currentIndex = safeCurrentIndex,
                liftPx = liftPx,
                rulerHeight = with(LocalDensity.current) { rulerHeightPx.toDp() },
                tickSpacingPx = tickSpacingPx,
                openProgress = openProgress.coerceIn(0f, 1f),
                modifier = Modifier.fillMaxSize(),
            )
        }
        TurnStrip(
            markers = markers,
            currentSlot = safeCurrentIndex,
            stripAlpha = (1f - openProgress * 2f).coerceIn(0f, 1f),
            tickSpacingPx = tickSpacingPx,
            onTap = { slot -> onSeek(latestMarkers[slot]) },
            onRulerStart = {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                rulerSelection = latestCurrentIndex
            },
            onRulerSelect = { slot ->
                hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                rulerSelection = slot
            },
            onRulerEnd = {
                val selected = rulerSelection?.coerceIn(0, latestMarkers.lastIndex)
                rulerSelection = null
                // 没推动尺子就松手（选中项仍是当前轮）不跳，避免「只是想看一眼」被拽到别处。
                if (selected != null && selected != latestCurrentIndex) {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.GestureEnd)
                    onSeek(latestMarkers[selected])
                }
            },
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .offset { IntOffset(0, -liftPx) },
        )
    }
}

/**
 * 常显的 7 条窗口。尺子展开时渐隐（触摸区保持挂载，避免手势中断）。
 *
 * 手势全部在这里接管：点一条跳到那一轮；长按展开尺子，之后上下拖动按
 * `(按下点 - 当前点) / 刻度间距` 换算成轮次偏移 —— 与尺面绘制共用 [tickSpacingPx]，
 * 所以拖动多少像素，尺面就滚多少像素，不会出现「拖了半屏才动一格」的滞后感。
 */
@Composable
private fun TurnStrip(
    markers: List<TurnMarker>,
    currentSlot: Int,
    stripAlpha: Float,
    tickSpacingPx: Float,
    onTap: (Int) -> Unit,
    onRulerStart: () -> Unit,
    onRulerSelect: (Int) -> Unit,
    onRulerEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val idleColor = TextSecondary.copy(alpha = 0.48f)
    val activeColor = Accent
    val windowStart = (currentSlot - WINDOW_CENTER_SLOT)
        .coerceIn(0, (markers.size - WINDOW_SLOTS).coerceAtLeast(0))
    val visibleSlots = minOf(WINDOW_SLOTS, markers.size - windowStart)

    // 手势块只用最新值：markers 在流式输出时随消息落库频繁重建，
    // 拿它当 pointerInput 的 key 会在长按/拖动途中断掉手势。
    val latestMarkers by rememberUpdatedState(markers)
    val latestCurrentSlot by rememberUpdatedState(currentSlot)
    val latestWindowStart by rememberUpdatedState(windowStart)
    val latestSpacingPx by rememberUpdatedState(tickSpacingPx)
    val latestOnTap by rememberUpdatedState(onTap)
    val latestOnRulerStart by rememberUpdatedState(onRulerStart)
    val latestOnRulerSelect by rememberUpdatedState(onRulerSelect)
    val latestOnRulerEnd by rememberUpdatedState(onRulerEnd)

    Canvas(
        modifier = modifier
            .width(TURN_NAV_WIDTH)
            // 窗口不满 7 条时按实际条数收窄，整列仍垂直居中：尺子游标与横条列中点重合。
            .height(SlotSpacing * (visibleSlots - 1) + TickHeight)
            .pointerInput(Unit) {
                val spacingPx = SlotSpacing.toPx()
                val tickHeightPx = TickHeight.toPx()

                fun slotAt(y: Float): Int {
                    val raw = ((y - tickHeightPx / 2f) / spacingPx).roundToInt()
                    return (latestWindowStart + raw).coerceIn(latestWindowStart, latestMarkers.lastIndex)
                }

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val longPress = awaitLongPressOrCancellation(down.id)
                    if (longPress == null) {
                        // 没到长按时长就返回：手已松开 = 点了一条，按滑到别处（想滚列表）= 什么也不做。
                        val released = currentEvent.changes.none { it.id == down.id && it.pressed }
                        if (released) latestOnTap(slotAt(down.position.y))
                        return@awaitEachGesture
                    }
                    longPress.consume()
                    latestOnRulerStart()
                    // 以按下时的当前轮为基准做增量映射：手指往上拖（y 变小）= 往后面的轮次走。
                    val baseY = longPress.position.y
                    val baseIndex = latestCurrentSlot
                    var lastIndex = baseIndex
                    fun follow(y: Float) {
                        val spacing = latestSpacingPx.coerceAtLeast(1f)
                        val idx = (baseIndex + (baseY - y) / spacing).roundToInt()
                            .coerceIn(0, latestMarkers.lastIndex)
                        if (idx != lastIndex) {
                            lastIndex = idx
                            latestOnRulerSelect(idx)
                        }
                    }
                    follow(longPress.position.y)
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        change.consume()
                        follow(change.position.y)
                    }
                    latestOnRulerEnd()
                }
            }
    ) {
        if (stripAlpha <= 0f) return@Canvas
        for (slot in 0 until visibleSlots) {
            val markerSlot = windowStart + slot
            val active = markerSlot == currentSlot
            val tickWidth = if (active) ActiveTickWidth.toPx() else TickWidth.toPx()
            val top = slot * SlotSpacing.toPx()
            val baseColor = if (active) activeColor else idleColor
            drawRoundRect(
                color = baseColor.copy(alpha = baseColor.alpha * stripAlpha),
                topLeft = Offset(size.width - TickEndInset.toPx() - tickWidth, top),
                size = Size(tickWidth, TickHeight.toPx()),
                cornerRadius = CornerRadius(TickHeight.toPx() / 2f),
            )
        }
    }
}

/**
 * 展开后的竖向刻度尺。
 *
 * 结构：右缘一块实底面板（主题 surface + 细描边 + 阴影），面板里是一条按轮次铺开的刻度带，
 * 面板垂直中心有一条**固定游标**（Accent 实心横杠）——刻度带在游标下方滚动，游标所指即选中轮次。
 * 面板左侧浮一张预览卡，位置固定居中，随选中项更新序号、时间与正文摘要。
 *
 * 用直尺而非轮盘的理由见 [TurnNavigator] 的 KDoc：线性映射、拖动 1:1、与 OpenX 的扁平语言一致。
 */
@Composable
private fun TurnRuler(
    markers: List<TurnMarker>,
    selection: Int,
    currentIndex: Int,
    liftPx: Int,
    rulerHeight: Dp,
    tickSpacingPx: Float,
    openProgress: Float,
    modifier: Modifier = Modifier,
) {
    val selectedMarker = markers.getOrNull(selection) ?: return

    // 刻度带滚动动画：选中项变化时让刻度滑过去，而不是瞬跳。
    val animatedSelection by animateFloatAsState(
        targetValue = selection.toFloat(),
        animationSpec = spring(
            stiffness = Spring.StiffnessMedium,
            dampingRatio = Spring.DampingRatioNoBouncy,
        ),
        label = "turn-nav-ruler-scroll",
    )

    val panelColor = BgSecondary
    val tickColor = TextSecondary
    val cursorColor = Accent

    Box(modifier = modifier.fillMaxSize()) {
        // ── 刻度面板 ──
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .offset { IntOffset(0, -liftPx) }
                .width(RulerWidth)
                .height(rulerHeight)
                .graphicsLayer {
                    alpha = openProgress
                    // 从右缘向内展开：横向压扁 + 右缘为变换原点，像抽屉滑出。
                    scaleX = 0.55f + 0.45f * openProgress
                    transformOrigin = TransformOrigin(1f, 0.5f)
                }
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(14.dp),
                color = panelColor,
                border = BorderStroke(1.dp, Border),
                shadowElevation = 6.dp,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val cursorY = h / 2f
                    val longLen = RulerTickLong.toPx()
                    val shortLen = RulerTickShort.toPx()
                    val tickH = 1.5.dp.toPx()

                    // 刻度：位置 = 游标 + (轮次 - 选中) × 间距，只画落在面板内的。
                    // 相邻轮次靠得近（轮次很多时间距被压缩）就跳过次刻度，避免糊成一条实线。
                    val skipMinor = tickSpacingPx < 6.dp.toPx()
                    for (i in markers.indices) {
                        val offset = (i - animatedSelection) * tickSpacingPx
                        val y = cursorY + offset
                        if (y < -tickH || y > h + tickH) continue
                        val isMajor = i == 0 || i == markers.lastIndex || i % 5 == 0
                        if (!isMajor && skipMinor) continue
                        // 离游标越远越淡：视觉焦点聚在选中项上。
                        val fade = (1f - (abs(offset) / (h / 2f)).coerceIn(0f, 1f)).coerceAtLeast(0.12f)
                        val len = if (isMajor) longLen else shortLen
                        drawLine(
                            color = tickColor.copy(alpha = (if (isMajor) 0.62f else 0.34f) * fade * openProgress),
                            start = Offset(w - 8.dp.toPx() - len, y),
                            end = Offset(w - 8.dp.toPx(), y),
                            strokeWidth = if (isMajor) 2.dp.toPx() else tickH,
                        )
                    }

                    // 固定游标：横跨面板的实心 Accent 横杠 + 左端圆头。
                    val barH = 3.dp.toPx()
                    drawRoundRect(
                        color = cursorColor.copy(alpha = 0.92f * openProgress),
                        topLeft = Offset(6.dp.toPx(), cursorY - barH / 2f),
                        size = Size(w - 12.dp.toPx(), barH),
                        cornerRadius = CornerRadius(barH / 2f),
                    )
                    drawCircle(
                        color = cursorColor.copy(alpha = openProgress),
                        radius = 3.dp.toPx(),
                        center = Offset(6.dp.toPx() + 1.5.dp.toPx(), cursorY),
                    )

                    // 上下两端渐隐到面板底色：刻度滚出边界时不会硬切。
                    drawRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to panelColor,
                                0.10f to Color.Transparent,
                                0.90f to Color.Transparent,
                                1f to panelColor,
                            ),
                            startY = 0f,
                            endY = h,
                        ),
                        size = Size(w, h),
                    )
                }
            }
        }

        // ── 预览卡：固定在游标左侧，不跟随拖动移动 ──
        Surface(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = RulerWidth + 10.dp)
                .offset { IntOffset(0, -liftPx) }
                .graphicsLayer {
                    alpha = openProgress
                    val s = 0.94f + 0.06f * openProgress
                    scaleX = s
                    scaleY = s
                    translationX = (1f - openProgress) * 14.dp.toPx()
                    transformOrigin = TransformOrigin(1f, 0.5f)
                },
            shape = RoundedCornerShape(12.dp),
            color = BgSecondary,
            contentColor = TextPrimary,
            border = BorderStroke(1.dp, Border),
            shadowElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(min = PreviewMinWidth, max = PreviewMaxWidth)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = PanelAlt,
                        contentColor = TextPrimary,
                    ) {
                        Text(
                            text = "${selection + 1}/${markers.size}",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.5.dp),
                        )
                    }
                    Text(
                        text = selectedMarker.time,
                        fontSize = 10.sp,
                        color = TextSecondary,
                    )
                    if (selection == currentIndex) {
                        Text(
                            text = "当前",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = Accent,
                        )
                    }
                }
                Text(
                    text = selectedMarker.preview.ifEmpty { "（无文字内容）" },
                    fontSize = 12.sp,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
