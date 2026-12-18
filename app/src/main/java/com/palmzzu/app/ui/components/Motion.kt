package com.palmzzu.app.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.delay

/** 全局默认强 ease-out；动效一律短、可打断，不做循环 */
val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

/**
 * 动效缩放（1f = 原速，0f = 直接切到终态）。
 *
 * 本次只提供读取位，由各动画自行乘以 `motionMillis` / `motionTween`，
 * 暂不暴露设置项；后续接入「减弱动态效果」时只需在顶层提供 Provider。
 */
val LocalMotionScale = staticCompositionLocalOf { 1f }

fun motionMillis(baseMillis: Int, scale: Float = 1f): Int =
    (baseMillis * scale.coerceAtLeast(0f)).roundToInt().coerceAtLeast(0)

fun <T> motionTween(baseMillis: Int, scale: Float = 1f): TweenSpec<T> =
    tween(durationMillis = motionMillis(baseMillis, scale), easing = EaseOut)

/** 关键操作的一次轻触觉反馈；系统关闭触感时由系统自行忽略。 */
@Composable
fun rememberTapHaptic(): () -> Unit {
    val haptic = LocalHapticFeedback.current
    return remember(haptic) {
        { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    }
}

/**
 * 主 CTA / 入口行的按压反馈：0.97 → 1。
 *
 * 只给主操作使用；列表行不加，避免整页都在动。系统关闭动画时直接不缩放。
 */
fun Modifier.pressScale(interactionSource: InteractionSource): Modifier = composed {
    val motion = LocalMotionScale.current
    if (!ValueAnimator.areAnimatorsEnabled() || motion <= 0f) return@composed this
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = motionTween(120, motion),
        label = "pressScale",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

private val StaggerDelays = longArrayOf(0L, 50L, 90L, 130L)

/**
 * 区块入场：淡入 + 上移 12dp，按 [index] 错峰（0/50/90/130ms），只播一次。
 * 系统关闭动画时直接显示，保留 Crossfade 级别的克制。
 */
@Composable
fun StaggerEnter(index: Int, content: @Composable () -> Unit) {
    val motion = LocalMotionScale.current
    val animatorsEnabled = ValueAnimator.areAnimatorsEnabled() && motion > 0f
    var visible by remember { mutableStateOf(!animatorsEnabled) }
    val offsetPx = with(LocalDensity.current) { 12.dp.roundToPx() }
    LaunchedEffect(Unit) {
        if (animatorsEnabled) {
            delay((StaggerDelays.getOrElse(index) { StaggerDelays.last() } * motion).roundToLong())
            visible = true
        }
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motionTween(220, motion)) +
            slideInVertically(motionTween(220, motion)) { offsetPx },
    ) {
        content()
    }
}
