package com.palmzzu.app.ui.homework

import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.palmzzu.app.domain.homework.CheckMode
import com.palmzzu.app.domain.homework.CheckProgress
import com.palmzzu.app.domain.homework.StarSheenStyle
import com.palmzzu.app.ui.components.GlassCard
import com.palmzzu.app.ui.components.LocalMotionScale
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** 用户敲定的搜题浮层默认高度：占屏幕 65%，内容超出只在浮层内部手动滑动。 */
internal const val SEARCH_SHEET_HEIGHT_FRACTION = 0.65f

/** 把手向上拖拽时浮层最多展开到屏幕的 90%。 */
internal const val SEARCH_SHEET_MAX_HEIGHT_FRACTION = 0.9f

/**
 * 下拉关闭阈值（按用户截图实测定）：松手时浮层顶边要落到屏幕 69% 处及以下——
 * 也就是露出的浮层高度不超过屏幕的 31%（2670px 屏 = 828px，截图里顶边在 1837px → 露 833px）。
 */
internal const val SHEET_DISMISS_REMAINING_SCREEN_FRACTION = 0.31f

/** 同时至少拖动浮层自身可见高度的一半：生成中的矮浮层本来就贴着屏幕底，不会一碰就关。 */
internal const val SHEET_DISMISS_MIN_DRAG_FRACTION = 0.5f

/**
 * 松手时是否关闭浮层：只看浮层最终停在哪里，不再看甩动速度（之前下甩一下就从任意高度关掉，太容易误触）。
 *
 * 两条同时满足才关闭，否则弹簧回位：
 *  1. 拖动量 ≥ 浮层可见高度的一半（[SHEET_DISMISS_MIN_DRAG_FRACTION]）；
 *  2. 松手时露出的浮层高度 ≤ 屏幕高度的 31%（[SHEET_DISMISS_REMAINING_SCREEN_FRACTION]），
 *     即浮层顶边已落到屏幕 69% 处及以下——正文态 65% 高时约等于把浮层拖下去屏幕高度的 34%。
 */
internal fun shouldDismissSearchSheet(
    offset: Float,
    visibleHeight: Float,
    screenHeight: Float,
): Boolean {
    if (offset <= 0f || visibleHeight <= 0f || screenHeight <= 0f) return false
    val draggedEnough = offset >= visibleHeight * SHEET_DISMISS_MIN_DRAG_FRACTION
    val remaining = visibleHeight - offset
    val lowEnough = remaining <= screenHeight * SHEET_DISMISS_REMAINING_SCREEN_FRACTION
    return draggedEnough && lowEnough
}

/** 正文出现时，浮层从「包住进度区」的高度展开到目标高度的时长。 */
private const val SHEET_EXPAND_MS = 300

/** 生成结束：进度条补满变薄荷绿后停留这么久，再让进度区淡出、正文淡入（满条 = 结束）。 */
private const val FINISH_HOLD_MS = 400L

/**
 * 「搜题」结果浮层（底部上拉，Hanako 结果面板同款交互）。
 *
 * 默认高度 65%：顶部把手可上下拖拽——上拖 1:1 跟手展开到 90% 屏高、松手停在原地；
 * 下拖整块跟手下移：要拖到浮层顶边落到屏幕 69% 处及以下（露出的高度 ≤ 屏幕 31%，
 * 且至少拖动自身可见高度的一半）松手才关闭，否则无回弹弹簧平滑回位；
 * 生成中浮层只包住进度区（不撑满），出结果后平滑展开回默认高度，正文区独立 verticalScroll；
 * 解析用 MathArticle 渲染 Markdown/LaTeX（人类可读的“答案 → 思路 → 关键步骤”）；
 * 简评/详解可在浮层内随时切换（已缓存不重发，未缓存复用同一张题图重解）。
 */
@Composable
internal fun HomeworkSearchSheet(
    state: HomeworkAssistUiState,
    onSelectMode: (CheckMode) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    /** 宿主 Activity 实测的导航栏/手势条高度。Dialog 窗口在部分机型（如 HyperOS）
     *  不下发 navigationBars insets，单靠浮层内 navigationBarsPadding 会算成 0，
     *  导致底部按钮落到手势条下被裁掉；这里用宿主值兜底。 */
    systemBottomPadding: Dp = 0.dp,
    /** 「搜题与检查」设置里的完成态星标流光开关与方向（光效 1 / 光效 2）。 */
    starSheenEnabled: Boolean = true,
    starSheenStyle: StarSheenStyle = StarSheenStyle.DEFAULT_STYLE,
) {
    val phase = state.searchPhase
    if (phase is SearchPhase.Idle) return
    val scheme = MaterialTheme.colorScheme
    val clipboard = LocalClipboardManager.current
    val motion = LocalMotionScale.current
    val enterDuration = if (motion > 0f) (220f * motion).roundToInt().coerceAtLeast(1) else 0
    val visibleState = remember { MutableTransitionState(false).apply { targetState = true } }
    val scrimInteraction = remember { MutableInteractionSource() }
    val sheetInteraction = remember { MutableInteractionSource() }
    var copied by remember { mutableStateOf(false) }

    // 生成结束：先把进度条补满并停留 FINISH_HOLD_MS，再切到解析正文（满条 = 结束）
    var finishing by remember { mutableStateOf(false) }
    var lastProgress by remember { mutableStateOf<CheckProgress?>(null) }
    LaunchedEffect(phase) {
        when (phase) {
            is SearchPhase.Processing -> {
                lastProgress = phase.progress
                finishing = false
            }
            is SearchPhase.Done -> {
                finishing = true
                delay(FINISH_HOLD_MS)
                finishing = false
            }
            else -> finishing = false
        }
    }
    // 进度区与正文共用同一个调用点：生成结束补满时动画状态不丢；
    // 补满后停 FINISH_HOLD_MS，再让进度区淡出、正文淡入（不再硬切）
    val showProgress = phase is SearchPhase.Processing ||
        (phase is SearchPhase.Done && finishing)
    val showArticle = !showProgress &&
        (phase is SearchPhase.Done || phase is SearchPhase.Failed)
    val blockAlpha by animateFloatAsState(
        targetValue = if (showProgress) 1f else 0f,
        animationSpec = tween(durationMillis = 250),
        label = "searchBlockAlpha",
    )
    val articleAlpha by animateFloatAsState(
        targetValue = if (showArticle) 1f else 0f,
        // 淡入慢一点（320ms），淡出快一点（150ms，重新解析时浮层要尽快收回）
        animationSpec = tween(durationMillis = if (showArticle) 320 else 150),
        label = "searchArticleAlpha",
    )

    // 把手拖拽（全程 1:1 跟手）：
    // - 向上拖：直接撑高正文区（最高 90% 屏高），松手停在原地；
    // - 向下拖：整块浮层跟手下移，松手时只有浮层顶边已拖到屏幕 69% 处及以下（露出高度 ≤ 屏幕 31%，
    //   且至少拖动自身可见高度的一半）才关闭，否则用无回弹的弹簧平滑回位；不看甩动速度。
    // 下面几个状态只在 layout / offset 与手势回调里读、绝不在 composition 里读：
    // 拖动时每帧只走 measure/placement，不触发重组，也不牵动正文 WebView。
    val density = LocalDensity.current
    val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val sheetFractionState = remember { mutableFloatStateOf(SEARCH_SHEET_HEIGHT_FRACTION) }
    // 用户拖到的停留高度（默认 65%，最多 90%）；生成中临时包住进度区时不覆盖它
    val restFractionState = remember { mutableFloatStateOf(SEARCH_SHEET_HEIGHT_FRACTION) }
    val sheetOffsetState = remember { mutableFloatStateOf(0f) }
    val sheetHeightState = remember { mutableIntStateOf(0) }
    val sheetMaxHeightState = remember { mutableIntStateOf(0) }
    val sheetAnimJob = remember { arrayOfNulls<Job>(1) }
    val sheetScope = rememberCoroutineScope()

    fun maxHeightPx(): Float {
        val maxH = sheetMaxHeightState.intValue
        return if (maxH > 0) maxH.toFloat() else screenHeightPx
    }

    fun visibleHeight(): Float {
        val measured = sheetHeightState.intValue.toFloat()
        return if (measured > 0f) measured else sheetFractionState.floatValue * maxHeightPx()
    }

    val handleDragState = rememberDraggableState { delta ->
        if (delta >= 0f) {
            sheetOffsetState.floatValue = (sheetOffsetState.floatValue + delta).coerceAtMost(visibleHeight())
        } else {
            val up = -delta
            val fromOffset = minOf(up, sheetOffsetState.floatValue)
            if (fromOffset > 0f) sheetOffsetState.floatValue -= fromOffset
            val rest = up - fromOffset
            // 生成中浮层只包住进度区，没有可撑高的空间；正文态才展开
            if (rest > 0f && showArticle) {
                val maxH = maxHeightPx()
                val cur = sheetFractionState.floatValue * maxH
                val next = maxOf(cur, (cur + rest).coerceAtMost(SEARCH_SHEET_MAX_HEIGHT_FRACTION * maxH))
                val frac = next / maxH
                sheetFractionState.floatValue = frac
                restFractionState.floatValue = frac
            }
        }
    }

    // 正文出现时，从「包住进度区」的实际高度平滑展开到用户停下的位置（默认 65%，最多 90%）
    LaunchedEffect(showArticle) {
        if (!showArticle) return@LaunchedEffect
        val from = sheetFractionState.floatValue
        val to = restFractionState.floatValue
        if (abs(to - from) < 0.005f) return@LaunchedEffect
        sheetAnimJob[0]?.cancel()
        sheetAnimJob[0] = currentCoroutineContext()[Job]
        val anim = Animatable(from)
        anim.animateTo(to, tween(durationMillis = SHEET_EXPAND_MS, easing = FastOutSlowInEasing)) {
            sheetFractionState.floatValue = value
        }
    }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_600)
            copied = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false,
            // 交给内容自己处理系统栏；默认 true 在新系统上会把弹窗底部尺寸算错，
            // 导致「复制解析」只露出顶部一截青色（被手势条和屏幕底边裁掉）。
            decorFitsSystemWindows = false,
        ),
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        // 只在窗口就绪时设置一次，避免每帧重组都 setLayout 触发窗口重排、insets 被重置。
        LaunchedEffect(dialogWindow) {
            dialogWindow?.apply {
                setLayout(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                )
                setGravity(Gravity.BOTTOM)
            }
        }
        // 手势条/导航栏高度取「宿主实测」与「Dialog 自身 insets」的较大值，
        // 任一来源失效（部分机型 Dialog 不下发 insets）时另一个兜底，保证按钮抬到手势条上方。
        val bottomInset = maxOf(
            systemBottomPadding,
            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
        )
        Box(Modifier.fillMaxSize()) {
            // 半透明遮罩：点空白处关闭；不用 ripple，避免在网页上闪一圈光。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.36f))
                    .clickable(
                        interactionSource = scrimInteraction,
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    // 高度只在 layout 里读状态：拖动时每帧只重排（measure/placement），不重组
                    .layout { measurable, constraints ->
                        val maxH = constraints.maxHeight
                        if (sheetMaxHeightState.intValue != maxH) sheetMaxHeightState.intValue = maxH
                        val target = (maxH * sheetFractionState.floatValue)
                            .roundToInt()
                            .coerceIn(0, maxH)
                        val placeable = measurable.measure(
                            constraints.copy(minHeight = 0, maxHeight = target),
                        )
                        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                    },
                contentAlignment = Alignment.BottomCenter,
            ) {
                AnimatedVisibility(
                    visibleState = visibleState,
                    enter = slideInVertically(
                        animationSpec = tween(durationMillis = enterDuration),
                        initialOffsetY = { it },
                    ) + fadeIn(animationSpec = tween(durationMillis = enterDuration)),
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                        Surface(
                            modifier = Modifier
                                .widthIn(max = 620.dp)
                                .fillMaxWidth()
                                // 生成中包住内容（不撑满），完成/失败时由内容区 weight 撑到目标高度；
                                // 不再用 animateContentSize：它会和拖动抢高度，导致上拖滞后、不跟手
                                .wrapContentHeight(Alignment.Bottom)
                                .offset { IntOffset(0, sheetOffsetState.floatValue.roundToInt()) }
                                .onSizeChanged { size ->
                                    sheetHeightState.intValue = size.height
                                    if (!showArticle) {
                                        // 生成中浮层只包住进度区：把实际高度换算成比例记下来，
                                        // 正文出现时就从这里起步平滑展开（代替会被拖动打断的 animateContentSize）
                                        val maxH = sheetMaxHeightState.intValue
                                        if (maxH > 0 && size.height > 0) {
                                            sheetFractionState.floatValue = size.height.toFloat() / maxH
                                        }
                                    }
                                }
                                .testTag(HomeworkCheckTestTags.SEARCH_SHEET)
                                // 拦住落在浮层空白处的点击，避免穿透到下方遮罩把浮层误关。
                                .clickable(
                                    interactionSource = sheetInteraction,
                                    indication = null,
                                    onClick = {},
                                ),
                            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                            color = scheme.surface,
                            contentColor = scheme.onSurface,
                            tonalElevation = 5.dp,
                        ) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = bottomInset)
                                    .padding(bottom = 12.dp),
                            ) {
                                // 拖拽把手：命中区放大成整条顶部区域（32dp 高），只有这里能拖
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(32.dp)
                                        .align(Alignment.CenterHorizontally)
                                        .draggable(
                                            state = handleDragState,
                                            orientation = Orientation.Vertical,
                                            onDragStarted = { sheetAnimJob[0]?.cancel() },
                                            // 甩动速度不再参与判定：只看松手时浮层顶边落到了屏幕哪里
                                            onDragStopped = { _ ->
                                                val offset = sheetOffsetState.floatValue
                                                if (offset > 0f) {
                                                    val visible = visibleHeight()
                                                    val dismiss = shouldDismissSearchSheet(
                                                        offset = offset,
                                                        visibleHeight = visible,
                                                        screenHeight = screenHeightPx,
                                                    )
                                                    sheetAnimJob[0] = sheetScope.launch {
                                                        val anim = Animatable(offset)
                                                        if (dismiss) {
                                                            anim.animateTo(
                                                                targetValue = visible + 64f,
                                                                animationSpec = tween(
                                                                    durationMillis = 180,
                                                                    easing = FastOutSlowInEasing,
                                                                ),
                                                            ) { sheetOffsetState.floatValue = value }
                                                            onDismiss()
                                                        } else {
                                                            // 无回弹弹簧：平滑回到原位，不再「往上一弹」
                                                            anim.animateTo(
                                                                targetValue = 0f,
                                                                animationSpec = spring(
                                                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                                                    stiffness = Spring.StiffnessMediumLow,
                                                                ),
                                                            ) { sheetOffsetState.floatValue = value }
                                                        }
                                                    }
                                                }
                                            },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(width = 36.dp, height = 4.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(scheme.onSurfaceVariant.copy(alpha = 0.35f)),
                                    )
                                }
                                SearchSheetHeader(
                                    phase = phase,
                                    mode = state.searchMode,
                                    onDismiss = onDismiss,
                                )
                                SearchDepthToggle(
                                    activeMode = state.searchMode,
                                    enabled = phase !is SearchPhase.Processing,
                                    onSelect = onSelectMode,
                                )
                                // 状态栏（解析强度下方的黄框位置）：星标 + 状态文案。
                                // 生成中与完成态都留在这里，完成后常驻，所以从「爬升」到「解析完成」没有任何东西跳位。
                                val statusText = when {
                                    phase is SearchPhase.Done -> "解析完成"
                                    phase is SearchPhase.Processing &&
                                        phase.progress?.receivedFirstToken == true -> "AI 正在组织讲解…"
                                    phase is SearchPhase.Processing -> "AI 正在读题并解答…"
                                    else -> null
                                }
                                AnimatedVisibility(
                                    visible = statusText != null,
                                    enter = fadeIn(animationSpec = tween(durationMillis = 200)),
                                    exit = fadeOut(animationSpec = tween(durationMillis = 200)),
                                ) {
                                    LucianThinkingLine(
                                        text = statusText.orEmpty(),
                                        done = phase is SearchPhase.Done,
                                        sheenEnabled = starSheenEnabled,
                                        sheenStyle = starSheenStyle,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 20.dp, vertical = 6.dp),
                                    )
                                }
                                HorizontalDivider(
                                    color = scheme.outlineVariant.copy(alpha = 0.55f),
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                                // 进度区与正文共用同一个调用点：生成结束补满时动画状态不丢（showProgress / blockAlpha 在外部）
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        // 生成中不占满高度，浮层只包住进度区；出结果后撑满并让正文区内滑
                                        .then(if (showProgress) Modifier else Modifier.weight(1f)),
                                ) {
                                    if (blockAlpha > 0f) {
                                        SearchProcessingBody(
                                            mode = when (phase) {
                                                is SearchPhase.Processing -> phase.mode
                                                is SearchPhase.Done -> phase.mode
                                                else -> state.searchMode
                                            },
                                            progress = (phase as? SearchPhase.Processing)?.progress ?: lastProgress,
                                            completed = phase is SearchPhase.Done,
                                            modifier = Modifier.graphicsLayer { alpha = blockAlpha },
                                        )
                                    }
                                    if (articleAlpha > 0f) {
                                        Box(
                                            Modifier.graphicsLayer {
                                                alpha = articleAlpha
                                                translationY = (1f - articleAlpha) * 12.dp.toPx()
                                            },
                                        ) {
                                            when (phase) {
                                                is SearchPhase.Done -> SearchDoneBody(phase.text)
                                                is SearchPhase.Failed -> SearchFailedBody(phase)
                                                else -> Unit
                                            }
                                        }
                                    }
                                }
                                // 底部按钮区与正文一起淡入（之前是硬切出现）
                                AnimatedVisibility(
                                    visible = showArticle,
                                    enter = fadeIn(animationSpec = tween(durationMillis = 250)),
                                    exit = fadeOut(animationSpec = tween(durationMillis = 150)),
                                ) {
                                    Column(Modifier.fillMaxWidth()) {
                                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.55f))
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            if (phase is SearchPhase.Done) {
                                                Button(
                                                    onClick = {
                                                        clipboard.setText(AnnotatedString(phase.text))
                                                        copied = true
                                                    },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(48.dp)
                                                        .testTag(HomeworkCheckTestTags.SEARCH_COPY),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.ContentCopy,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(if (copied) "已复制解析" else "复制解析")
                                                }
                                                TextButton(
                                                    onClick = onDismiss,
                                                    modifier = Modifier.height(48.dp),
                                                ) { Text("关闭") }
                                            } else {
                                                Button(
                                                    onClick = onRetry,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(48.dp)
                                                        .testTag(HomeworkCheckTestTags.SEARCH_RETRY),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Refresh,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                    Spacer(Modifier.width(8.dp))
                                                    Text("重试")
                                                }
                                                OutlinedButton(
                                                    onClick = onDismiss,
                                                    modifier = Modifier.height(48.dp),
                                                ) { Text("关闭") }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchSheetHeader(
    phase: SearchPhase,
    mode: CheckMode,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "搜题解析",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = scheme.onSurface,
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = scheme.primary.copy(alpha = 0.14f),
                    contentColor = scheme.primary,
                ) {
                    // 状态徽标同样 200ms 交叉淡入，避免与进度条完成同时硬切
                    AnimatedContent(
                        targetState = when (phase) {
                            is SearchPhase.Processing -> "正在解析"
                            is SearchPhase.Failed -> "解析失败"
                            else -> mode.label
                        },
                        transitionSpec = {
                            fadeIn(animationSpec = tween(durationMillis = 200)) togetherWith
                                fadeOut(animationSpec = tween(durationMillis = 200))
                        },
                        label = "searchHeaderBadge",
                    ) { value ->
                        Text(
                            text = value,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        )
                    }
                }
            }
            Text(
                text = "已自动截取当前题目 · 不需要上传手稿",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(
            onClick = onDismiss,
            modifier = Modifier
                .size(48.dp)
                .testTag(HomeworkCheckTestTags.SEARCH_CLOSE),
        ) {
            Icon(Icons.Filled.Close, contentDescription = "关闭搜题解析")
        }
    }
}

/** 浮层内紧凑的简评/详解切换：沿用 G1 的薄荷色选中药丸，高度 44dp、两段等宽好点。 */
@Composable
private fun SearchDepthToggle(
    activeMode: CheckMode,
    enabled: Boolean,
    onSelect: (CheckMode) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    val shape = RoundedCornerShape(50)
    val selectedTop = androidx.compose.ui.graphics.lerp(scheme.primary, Color.White, 0.18f)
    Row(
        modifier = Modifier
            .padding(horizontal = 20.dp, vertical = 2.dp)
            .fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "解析强度",
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        Row(
            modifier = Modifier
                .height(44.dp)
                .alpha(if (enabled) 1f else 0.55f)
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        listOf(scheme.surfaceContainerHigh, scheme.surfaceContainerLow),
                    ),
                )
                .border(
                    1.dp,
                    if (dark) Color.White.copy(alpha = 0.12f) else scheme.outlineVariant.copy(alpha = 0.55f),
                    shape,
                )
                .padding(2.dp)
                .selectableGroup(),
        ) {
            CheckMode.entries.forEach { mode ->
                val selected = activeMode == mode
                val interaction = remember(mode) { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .clip(shape)
                        .background(
                            if (selected) {
                                Brush.verticalGradient(listOf(selectedTop, scheme.primary))
                            } else {
                                Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                            },
                        )
                        .selectable(
                            selected = selected,
                            enabled = enabled,
                            role = Role.Tab,
                            interactionSource = interaction,
                            indication = null,
                            onClick = { onSelect(mode) },
                        )
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = mode.label,
                        color = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

/**
 * 生成中的进度区（浮层只包住这一块，不撑满高度）。
 *
 * 星标与状态文案在上方状态栏（解析强度下方）常驻，这里只放进度条 + 模式 + 说明；
 * 不显示任何数字、字数或百分比。
 */
@Composable
private fun SearchProcessingBody(
    mode: CheckMode,
    progress: CheckProgress?,
    completed: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val firstToken = progress?.receivedFirstToken == true
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(top = 14.dp, bottom = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LucianStreamProgress(
            // 等待首字时慢爬，出字后按估算填充，结束时补满变薄荷绿
            fraction = when {
                completed -> 1f
                firstToken -> estimatedStreamFraction(progress?.generatedChars ?: 0, mode)
                else -> null
            },
            completed = completed,
            height = 8.dp,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "${mode.label}模式",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "已自动截取当前题目，不需要上传手稿。",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant.copy(alpha = 0.86f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
    }
}

@Composable
private fun SearchDoneBody(text: String) {
    val scrollState = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp)
            .padding(top = 10.dp, bottom = 18.dp),
    ) {
        MathArticle(
            text = text,
            fontSizeSp = 15.5f,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SearchFailedBody(phase: SearchPhase.Failed) {
    val scheme = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp)
            .padding(top = 16.dp, bottom = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GlassCard(Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.ErrorOutline,
                    contentDescription = null,
                    tint = scheme.error,
                    modifier = Modifier.size(30.dp),
                )
                Text(
                    text = "这次没解出来",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                )
                Text(
                    text = phase.failure.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "题目截图已经保留；可以直接重试，或关闭浮层后把题目对准屏幕中央再点一次悬浮球。",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.86f),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}