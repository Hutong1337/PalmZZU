package com.palmzzu.app.ui.components

import android.animation.ValueAnimator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.theme.AuiAlpha
import com.palmzzu.app.ui.theme.AuiSize
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs
import kotlin.math.min

/** 托盘内边距：与既有 dock 视觉一致，入口格子从 4dp 内缩处开始 */
private val LiquidBarPadding = 4.dp

/** 透镜在按住/拖动时由 4 边的增长量（最多 50dp → 58dp，刚好不超出 58dp 的 dock 高度） */
private val LiquidLensGrowth = 4.dp

/** 纯图标态（大字号）时透镜的基础高度，比带标签时矮一点，避免顶到文字行位置 */
private val LiquidIconOnlyLensHeight = 42.dp

/** 透镜中心在 dock 内的横坐标（px）；RTL 下镜像 */
private fun lensCenterX(
    pos: Float,
    padPx: Float,
    innerWidthPx: Float,
    cellWidthPx: Float,
    ltr: Boolean,
): Float {
    val logical = (pos + 0.5f) * cellWidthPx
    return padPx + if (ltr) logical else innerWidthPx - logical
}

/**
 * 掌灯主题专用的「液态玻璃」dock。
 *
 * 与默认主题的 [AuiDock] 是两套分支：默认主题仍走原 Surface + 选中胶囊，不受本文件影响
 * （[AuiDock] 在非掌灯时根本不会组合本组件）。
 *
 * 实现分两层：
 *  - **P0 交互/动画**：按住抬起、横向拖选、悬停轻触觉、松手按速度提交、果冻形变与回落；
 *    外形沿用掌灯既有材质（半透明容器 + 主色渐变 rim + 柔影），加一枚选中托盘。
 *  - **P1 半光学层**：拖动时选中格内容在透镜内显示、透镜边缘叠加轻微色散描边与跟随触点的柔光；
 *    不采样外部内容层，也不依赖任何新库。
 *
 * 性能约束（每帧动画只动图层与绘制，不动布局、不重组、不做整行裁切）：
 *  - 透镜/托盘的位移全部走 `graphicsLayer` 的 translation，避免 `offset {}` 每帧触发布局；
 *  - 托盘、透镜玻璃面、rim、色散、触点柔光合并在上下两层 [Canvas] 中绘制，不再用
 *    `drawWithContent + clipPath(Difference)` 挖洞，改为把被透镜盖住的格子用图层 alpha 让位；
 *  - 透镜内的选中项不做非等比缩放（旧实现按透镜宽高比拉伸图层，文字会发虚变形），
 *    只跟随位置与透明度，文本保持 1:1 像素渲染；
 *  - 静态外壳用 `drawWithCache` 缓存画刷/路径，动画期间不重录。
 *
 * 动效关闭（[LocalMotionScale] <= 0 或系统关闭动画）时退化为静态玻璃托盘 + 选中高亮，
 * 点击仍可切换；不启动任何弹簧循环。
 */
@Composable
internal fun AuiLiquidDock(
    items: List<AuiDockItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    showLabels: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surface.copy(alpha = AuiAlpha.Dock),
    shadowElevation: Dp = 6.dp,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.background.luminance() < 0.5f
    val motionScale = LocalMotionScale.current
    val animationsOn = motionScale > 0f && ValueAnimator.areAnimatorsEnabled()
    val tapHaptic = rememberTapHaptic()
    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr

    val safeCount = items.size.coerceAtLeast(1)
    val safeSelected = if (items.isEmpty()) 0 else selectedIndex.coerceIn(0, items.size - 1)
    val latestSelected by rememberUpdatedState(safeSelected)
    val latestOnSelect by rememberUpdatedState(onSelect)

    // 五组弹簧：透镜位置 / 抬起 / 撑开 / 横向拉伸 / 果冻形变
    val lensSpring = remember { DockSpring1D(safeSelected.toFloat()) }
    val liftSpring = remember { DockSpring1D(0f) }
    val swellSpring = remember { DockSpring1D(0f) }
    val stretchSpring = remember { DockSpring1D(0f, rest = 0.05f) }
    val jellySpring = remember { DockSpring1D(0f, rest = 3e-3f) }

    var touchPoint by remember { mutableStateOf<Offset?>(null) }
    var dragging by remember { mutableStateOf(false) }
    var dropping by remember { mutableStateOf(false) }

    // 外部选中项变化（点 tab / 小组件路由跳转 / 程序切换）→ 透镜滑到新格
    LaunchedEffect(safeSelected, safeCount, animationsOn) {
        if (!animationsOn) {
            lensSpring.snapTo(safeSelected.toFloat())
            liftSpring.snapTo(0f)
            swellSpring.snapTo(0f)
            stretchSpring.snapTo(0f)
            jellySpring.snapTo(0f)
            dragging = false
            dropping = false
            touchPoint = null
            return@LaunchedEffect
        }
        if (!dragging && lensSpring.target != safeSelected.toFloat()) {
            lensSpring.springTo(
                safeSelected.toFloat(),
                LiquidDockConstants.LENS_STIFFNESS,
                LiquidDockConstants.LENS_RATIO,
            )
        }
    }

    // 弹簧循环：只在任一弹簧活跃或落回过程中逐帧推进，静止即停
    LaunchedEffect(animationsOn) {
        if (!animationsOn) return@LaunchedEffect
        snapshotFlow {
            lensSpring.active || liftSpring.active || swellSpring.active ||
                stretchSpring.active || jellySpring.active || dropping
        }
            .distinctUntilChanged()
            .collectLatest { running ->
                if (!running) return@collectLatest
                var lastNanos = 0L
                while (lensSpring.active || liftSpring.active || swellSpring.active ||
                    stretchSpring.active || jellySpring.active || dropping
                ) {
                    withFrameNanos { now ->
                        val dt = if (lastNanos == 0L) 1f / 60f else ((now - lastNanos) / 1_000_000_000f)
                        lastNanos = now

                        val velocity = lensSpring.velocity
                        val acceleration = lensSpring.acceleration
                        jellySpring.springTo(
                            jellyTarget(velocity, acceleration),
                            LiquidDockConstants.JELLY_STIFFNESS,
                            LiquidDockConstants.JELLY_RATIO,
                        )

                        lensSpring.step(dt)
                        liftSpring.step(dt)
                        swellSpring.step(dt)
                        stretchSpring.step(dt)
                        jellySpring.step(dt)

                        if (dropping && !dragging &&
                            liftSpring.value >= LiquidDockConstants.LIFT_SNAP &&
                            abs(lensSpring.target - lensSpring.value) <= LiquidDockConstants.LIFT_RELEASE
                        ) {
                            dropping = false
                            liftSpring.springTo(
                                0f,
                                LiquidDockConstants.LIFT_SETTLE_STIFFNESS,
                                LiquidDockConstants.LIFT_SETTLE_RATIO,
                            )
                        }
                    }
                }
            }
    }

    // 透镜状态派生（只在跨阈值/跨格时变化，绘制期不逐帧重组）：
    //  - lensLifted：透镜是否可见（抬起超过阈值）；
    //  - claimedIndex：透镜已“认领”的格，>=0 时该格基础内容让位，由透镜内副本接替；
    //  - accentIndex：填充图标/加粗标签跟随的格（抬起后跟透镜，静止时跟选中项）。
    val lensLifted by remember(animationsOn) { derivedStateOf { animationsOn && liftSpring.value > 0.01f } }
    val claimedIndex by remember(animationsOn) {
        derivedStateOf {
            if (animationsOn && liftSpring.value > 0.28f) indexFromPos(lensSpring.value, safeCount) else -1
        }
    }
    val accentIndex by remember(animationsOn, safeSelected) {
        derivedStateOf {
            if (animationsOn && liftSpring.value > 0.01f) indexFromPos(lensSpring.value, safeCount) else safeSelected
        }
    }
    val useRestingAccent by remember(animationsOn) { derivedStateOf { !animationsOn || liftSpring.value < 0.35f } }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(AuiSize.Dock),
    ) {
        val barWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val barHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val padPx = with(density) { LiquidBarPadding.toPx() }
        val growthPx = with(density) { LiquidLensGrowth.toPx() }
        val innerWidthPx = (barWidthPx - padPx * 2f).coerceAtLeast(1f)
        val slotHeightPx = (barHeightPx - padPx * 2f).coerceAtLeast(1f)
        val cellWidthPx = innerWidthPx / safeCount
        val pullLimitPx = with(density) { 18.dp.toPx() }
        val barRadiusPx = with(density) { AuiSize.DockRadius.toPx() }
        val lensBaseHeightPx = if (showLabels) {
            slotHeightPx
        } else {
            with(density) { LiquidIconOnlyLensHeight.toPx() }.coerceAtMost(slotHeightPx)
        }
        val maxLensWidthPx = cellWidthPx + growthPx * 2f
        val maxLensHeightPx = lensBaseHeightPx + growthPx * 2f
        val swellGrowth = min(0.014f, with(density) { 5.dp.toPx() } / barWidthPx)

        val barCenterX = barWidthPx / 2f
        val barCenterY = barHeightPx / 2f
        val strokeWidthPlatter: Float = with(density) { 0.8.dp.toPx() }
        val strokeWidthDispersion: Float = with(density) { 1.dp.toPx() }
        val strokeWidthRim: Float = with(density) { 1.1.dp.toPx() }
        val rimInset: Float = with(density) { 0.6.dp.toPx() }
        val dispersionSpread: Float = with(density) { 0.8.dp.toPx() }
        val glowReach: Float = with(density) { 30.dp.toPx() }

        // 静态材质刷子：只在尺寸/配色变化时重建，动画期间不分配
        val platterFill = scheme.primary.copy(alpha = if (isDark) 0.22f else 0.13f)
        val platterStroke = scheme.primary.copy(alpha = if (isDark) 0.30f else 0.22f)
        val lensFill = remember(isDark, scheme, maxLensWidthPx, maxLensHeightPx) {
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (isDark) 0.20f else 0.34f),
                    Color.White.copy(alpha = 0.05f),
                    scheme.surface.copy(alpha = 0.10f),
                ),
                start = Offset.Zero,
                end = Offset(maxLensWidthPx, maxLensHeightPx),
            )
        }
        val bottomShade = remember(maxLensHeightPx) {
            Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.06f)),
                startY = 0f,
                endY = maxLensHeightPx,
            )
        }
        val dispersionWarm = scheme.tertiary
        val dispersionCool = scheme.primary
        val rimTopAlpha = (if (isDark) 0.34f else 0.55f)
        val rimMidColor = scheme.primary

        // 包住全部图层的容器；手势挂在这里（子项只有语义、不抢触摸）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val swell = 1f + swellGrowth * swellSpring.value
                    scaleX = swell * (1f + abs(stretchSpring.value) / barWidthPx * LiquidDockConstants.PULL_STRETCH)
                    scaleY = swell
                    translationX = stretchSpring.value
                }
                .pointerInput(safeCount, animationsOn, isLtr, cellWidthPx, innerWidthPx, padPx, barWidthPx, pullLimitPx) {
                    if (safeCount <= 0) return@pointerInput
                    val slop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        val rawDown = rawPosFromX(down.position.x, padPx, innerWidthPx, cellWidthPx, isLtr)
                        val downIdx = indexFromPos(clampedPosFromX(rawDown, safeCount), safeCount)

                        if (!animationsOn) {
                            // 动效关闭：只识别一次点选（不拖选、不抬头像）
                            var moved = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!moved && (change.position - down.position).getDistance() > slop) moved = true
                                if (!change.pressed) {
                                    change.consume()
                                    if (!moved) latestOnSelect(downIdx)
                                    break
                                }
                            }
                            return@awaitEachGesture
                        }

                        touchPoint = down.position
                        dragging = true
                        dropping = false
                        val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
                        var currentIdx = downIdx
                        var startedDrag = false
                        var commitOnExit = false

                        liftSpring.springTo(
                            1f,
                            LiquidDockConstants.LIFT_UP_STIFFNESS,
                            LiquidDockConstants.LIFT_UP_RATIO,
                        )
                        swellSpring.springTo(
                            1f,
                            LiquidDockConstants.SWELL_UP_STIFFNESS,
                            LiquidDockConstants.SWELL_UP_RATIO,
                        )
                        lensSpring.springTo(
                            currentIdx.toFloat(),
                            LiquidDockConstants.LENS_STIFFNESS,
                            LiquidDockConstants.LENS_RATIO,
                        )

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    commitOnExit = true
                                    break
                                }
                                change.consume()
                                tracker.addPosition(change.uptimeMillis, change.position)
                                touchPoint = change.position

                                if (!startedDrag && abs(change.position.x - down.position.x) > slop) {
                                    startedDrag = true
                                }
                                if (startedDrag) {
                                    val rubberPos = clampedPosFromX(
                                        rawPosFromX(change.position.x, padPx, innerWidthPx, cellWidthPx, isLtr),
                                        safeCount,
                                    )
                                    lensSpring.springTo(
                                        rubberPos,
                                        LiquidDockConstants.LENS_DRAG_STIFFNESS,
                                        LiquidDockConstants.LENS_DRAG_RATIO,
                                    )

                                    val endZone = cellWidthPx * 0.22f
                                    val edgeOvershoot = change.position.x -
                                        change.position.x.coerceIn(padPx + endZone, padPx + innerWidthPx - endZone)
                                    val pastBarOvershoot = change.position.x -
                                        change.position.x.coerceIn(0f, barWidthPx)
                                    val totalOvershoot = edgeOvershoot * 0.48f + pastBarOvershoot * 0.85f
                                    stretchSpring.springTo(
                                        rubberBand(totalOvershoot, pullLimitPx),
                                        LiquidDockConstants.STRETCH_ACTIVE_STIFFNESS,
                                        LiquidDockConstants.STRETCH_ACTIVE_RATIO,
                                    )

                                    val hovered = indexFromPos(rubberPos, safeCount)
                                    if (hovered != currentIdx) {
                                        currentIdx = hovered
                                        tapHaptic()
                                    }
                                }
                            }
                        } finally {
                            dragging = false
                            val velocityX = runCatching { tracker.calculateVelocity().x }.getOrDefault(0f)
                            val finalIdx = if (commitOnExit) {
                                if (startedDrag) {
                                    commitIndexOnRelease(
                                        lensSpring.target,
                                        velocityX,
                                        cellWidthPx,
                                        currentIdx,
                                        safeCount,
                                        isLtr,
                                    )
                                } else {
                                    currentIdx
                                }
                            } else {
                                latestSelected
                            }
                            if (commitOnExit) {
                                if (startedDrag) {
                                    if (finalIdx != latestSelected) latestOnSelect(finalIdx)
                                } else {
                                    if (currentIdx != latestSelected) tapHaptic()
                                    // 与旧 AuiDock 的 selectable 行为一致：点已选中项也回调
                                    latestOnSelect(currentIdx)
                                }
                            }
                            dropping = true
                            swellSpring.springTo(
                                0f,
                                LiquidDockConstants.SWELL_SETTLE_STIFFNESS,
                                LiquidDockConstants.SWELL_SETTLE_RATIO,
                            )
                            stretchSpring.springTo(
                                0f,
                                LiquidDockConstants.STRETCH_SETTLE_STIFFNESS,
                                LiquidDockConstants.STRETCH_SETTLE_RATIO,
                            )
                            lensSpring.springTo(
                                (if (commitOnExit) finalIdx else latestSelected).toFloat(),
                                LiquidDockConstants.LENS_STIFFNESS,
                                LiquidDockConstants.LENS_RATIO,
                            )
                            touchPoint = null
                        }
                    }
                },
        ) {
            // ① 托盘外壳：静态材质（半透明容器 + 左上白高光 + 主色渐变描边 + 柔影），不随动画失效
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .auiSoftShadow(AuiSize.DockRadius, isDark)
                    .drawWithCache {
                        val radius = CornerRadius(barRadiusPx, barRadiusPx)
                        val highlight = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isDark) 0.10f else 0.16f),
                                Color.Transparent,
                            ),
                            start = Offset.Zero,
                            end = Offset(size.width * 0.6f, size.height),
                        )
                        val rim = Brush.verticalGradient(
                            colors = listOf(
                                scheme.primary.copy(alpha = 0.55f),
                                scheme.primary.copy(alpha = 0.10f),
                                scheme.outlineVariant,
                            ),
                        )
                        val inset = 0.5.dp.toPx()
                        onDrawBehind {
                            drawRoundRect(
                                color = containerColor,
                                topLeft = Offset.Zero,
                                size = Size(size.width, size.height),
                                cornerRadius = radius,
                            )
                            drawRoundRect(
                                brush = highlight,
                                topLeft = Offset.Zero,
                                size = Size(size.width, size.height),
                                cornerRadius = radius,
                            )
                            drawRoundRect(
                                brush = rim,
                                topLeft = Offset(inset, inset),
                                size = Size(size.width - inset * 2f, size.height - inset * 2f),
                                cornerRadius = CornerRadius(barRadiusPx - inset, barRadiusPx - inset),
                                style = Stroke(width = 1.dp.toPx()),
                            )
                        }
                    },
            )

            // ② 托盘底部一层：静止选中胶囊 + 透镜玻璃面（每帧只重绘这一层，无裁切、无分配几何对象）
            Canvas(Modifier.matchParentSize()) {
                val lift = liftSpring.value.coerceIn(0f, 1.05f)
                val pos = lensSpring.value.coerceIn(
                    -LiquidDockConstants.OVERDRAG_TABS,
                    (safeCount - 1) + LiquidDockConstants.OVERDRAG_TABS,
                )
                val centerX = lensCenterX(pos, padPx, innerWidthPx, cellWidthPx, isLtr)

                // 静止态选中胶囊：抬起后淡出，交给透镜
                if (lift < 0.999f) {
                    val fade = 1f - lift.coerceIn(0f, 1f)
                    val radius = CornerRadius(lensBaseHeightPx / 2f, lensBaseHeightPx / 2f)
                    val topLeft = Offset(centerX - cellWidthPx / 2f, barCenterY - lensBaseHeightPx / 2f)
                    val platterSize = Size(cellWidthPx, lensBaseHeightPx)
                    drawRoundRect(
                        color = platterFill.copy(alpha = platterFill.alpha * fade),
                        topLeft = topLeft,
                        size = platterSize,
                        cornerRadius = radius,
                    )
                    drawRoundRect(
                        color = platterStroke.copy(alpha = platterStroke.alpha * fade),
                        topLeft = topLeft,
                        size = platterSize,
                        cornerRadius = radius,
                        style = Stroke(width = strokeWidthPlatter),
                    )
                }

                // 透镜玻璃面：果冻形变只作用在透镜形状上，不拉伸内容
                if (animationsOn && lift > 0.01f) {
                    val jelly = jellySpring.value.coerceIn(-0.24f, 0.28f)
                    val lensLift = lift.coerceIn(0f, 1f)
                    val w = ((cellWidthPx + growthPx * 2f * lift) * (1f + jelly)).coerceAtLeast(1f)
                    val h = ((lensBaseHeightPx + growthPx * 2f * lift) *
                        (1f - jelly * LiquidDockConstants.JELLY_ASPECT)).coerceAtLeast(1f)
                    val radius = CornerRadius(min(w, h) / 2f, min(w, h) / 2f)
                    translate(left = centerX - w / 2f, top = barCenterY - h / 2f) {
                        drawRoundRect(
                            brush = lensFill,
                            topLeft = Offset.Zero,
                            size = Size(w, h),
                            cornerRadius = radius,
                            alpha = lensLift,
                        )
                        drawRoundRect(
                            brush = bottomShade,
                            topLeft = Offset.Zero,
                            size = Size(w, h),
                            cornerRadius = radius,
                            alpha = lensLift,
                        )
                    }
                }
            }

            // ③ 基础选项层：被透镜盖住的格子用图层 alpha 让位（不再整行裁切），其余保持原样
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = LiquidBarPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEachIndexed { index, item ->
                    val selected = index == safeSelected
                    val accent = index == accentIndex && useRestingAccent
                    DockItemCell(
                        item = item,
                        icon = if (accent) item.icon else item.outlinedIcon,
                        tint = if (accent) scheme.primary else scheme.onSurfaceVariant,
                        showLabels = showLabels,
                        fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Medium,
                        iconScale = { 1f },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .graphicsLayer {
                                // 被透镜认领的格子直接让位，由透镜内副本接替（不做长交叉淡入，避免两份文字重影）
                                alpha = if (index == claimedIndex) 0f else 1f
                            }
                            .semantics(mergeDescendants = true) {
                                role = Role.Tab
                                this.selected = selected
                                contentDescription = item.contentDescription
                                onClick(label = item.label) {
                                    latestOnSelect(index)
                                    true
                                }
                            },
                    )
                }
            }

            // ④ 透镜内重绘的选中项：只跟随位置，不做缩放（文本 1:1 渲染，不发虚）
            val liftedItem = items.getOrNull(accentIndex)
            if (lensLifted && liftedItem != null) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            val pos = lensSpring.value.coerceIn(
                                -LiquidDockConstants.OVERDRAG_TABS,
                                (safeCount - 1) + LiquidDockConstants.OVERDRAG_TABS,
                            )
                            translationX = lensCenterX(pos, padPx, innerWidthPx, cellWidthPx, isLtr) - barCenterX
                            alpha = liftSpring.value.coerceIn(0f, 1f)
                        }
                        .clearAndSetSemantics {},
                    contentAlignment = Alignment.Center,
                ) {
                    DockItemCell(
                        item = liftedItem,
                        icon = liftedItem.icon,
                        tint = scheme.primary,
                        showLabels = showLabels,
                        fontWeight = FontWeight.SemiBold,
                        iconScale = { 1f },
                    )
                }
            }

            // ⑤ 顶层：透镜 rim、边缘色散、跟随触点的柔光
            Canvas(Modifier.matchParentSize()) {
                val lift = liftSpring.value.coerceIn(0f, 1.05f)
                if (!animationsOn || lift <= 0.01f) return@Canvas
                val pos = lensSpring.value.coerceIn(
                    -LiquidDockConstants.OVERDRAG_TABS,
                    (safeCount - 1) + LiquidDockConstants.OVERDRAG_TABS,
                )
                val jelly = jellySpring.value.coerceIn(-0.24f, 0.28f)
                val centerX = lensCenterX(pos, padPx, innerWidthPx, cellWidthPx, isLtr)
                val lensLift = lift.coerceIn(0f, 1f)
                val w = ((cellWidthPx + growthPx * 2f * lift) * (1f + jelly)).coerceAtLeast(1f)
                val h = ((lensBaseHeightPx + growthPx * 2f * lift) *
                    (1f - jelly * LiquidDockConstants.JELLY_ASPECT)).coerceAtLeast(1f)
                val left = centerX - w / 2f
                val top = barCenterY - h / 2f
                val radius = min(w, h) / 2f

                // 边缘色散：极轻的冷暖偏移描边，只挂在透镜外沿
                val spread: Float = dispersionSpread * lensLift
                drawRoundRect(
                    color = dispersionWarm.copy(alpha = 0.16f * lensLift),
                    topLeft = Offset(left - spread, top - spread),
                    size = Size(w + spread * 2f, h + spread * 2f),
                    cornerRadius = CornerRadius(radius + spread, radius + spread),
                    style = Stroke(width = strokeWidthDispersion),
                )
                drawRoundRect(
                    color = dispersionCool.copy(alpha = 0.14f * lensLift),
                    topLeft = Offset(left + spread, top + spread),
                    size = Size(w - spread * 2f, h - spread * 2f),
                    cornerRadius = CornerRadius(
                        (radius - spread).coerceAtLeast(0f),
                        (radius - spread).coerceAtLeast(0f),
                    ),
                    style = Stroke(width = strokeWidthDispersion),
                )

                // 透镜 rim：上亮下柔，深浅色分别控制强度
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = rimTopAlpha * lensLift),
                            rimMidColor.copy(alpha = 0.18f * lensLift),
                            Color.White.copy(alpha = 0.06f * lensLift),
                        ),
                        startY = top + rimInset,
                        endY = top + h - rimInset,
                    ),
                    topLeft = Offset(left + rimInset, top + rimInset),
                    size = Size(
                        (w - rimInset * 2f).coerceAtLeast(0f),
                        (h - rimInset * 2f).coerceAtLeast(0f),
                    ),
                    cornerRadius = CornerRadius(
                        (radius - rimInset).coerceAtLeast(0f),
                        (radius - rimInset).coerceAtLeast(0f),
                    ),
                    style = Stroke(width = strokeWidthRim),
                )

                // 跟随触点的柔光：拖动时把光学重心带向手指
                val touch = touchPoint
                if (touch != null) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                rimMidColor.copy(alpha = 0.14f * lensLift),
                                Color.Transparent,
                            ),
                            center = touch,
                            radius = glowReach,
                        ),
                        radius = glowReach,
                        center = touch,
                    )
                }
            }
        }
    }
}

/** 单个选项内容（图标在上、标签在下），基础层与透镜重绘层共用 */
@Composable
private fun DockItemCell(
    item: AuiDockItem,
    icon: ImageVector,
    tint: Color,
    showLabels: Boolean,
    fontWeight: FontWeight,
    iconScale: () -> Float,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier
                        .size(AuiSize.IconAction)
                        .graphicsLayer {
                            val scale = iconScale()
                            scaleX = scale
                            scaleY = scale
                        },
                )
                if (item.badge) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 1.dp, y = (-1).dp)
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.error),
                    )
                }
            }
            if (showLabels) {
                Text(
                    text = item.label,
                    style = AuiType.Micro,
                    color = tint,
                    fontWeight = fontWeight,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
