package com.palmzzu.app.ui.components.ai

import android.animation.ValueAnimator
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.getValue
import com.palmzzu.app.ui.components.EaseOut
import com.palmzzu.app.ui.components.LocalMotionScale
import com.palmzzu.app.ui.components.motionMillis
import com.palmzzu.app.ui.theme.AiDurations

/** 轻回弹曲线：只用于一次性小元素（菜单展开、press 回弹、勾出现），不用于长中文位移。 */
val AiPop = CubicBezierEasing(0.34f, 1.35f, 0.5f, 1f)

/** 退场曲线：短促收束，不拖尾。 */
val AiExit = CubicBezierEasing(0.4f, 0f, 1f, 1f)

/**
 * 当前 DUI 动效缩放：`LocalMotionScale <= 0` 或系统关闭动画时返回 0f，所有时长直接归零。
 * 与 [motionMillis] 同一口径，组件里不要再自己判断 `ValueAnimator.areAnimatorsEnabled()`。
 */
@Composable
fun rememberAiMotionScale(): Float {
    val scale = LocalMotionScale.current
    val animatorsEnabled = remember { ValueAnimator.areAnimatorsEnabled() }
    return if (!animatorsEnabled) 0f else scale.coerceAtLeast(0f)
}

@Composable
fun rememberReducedMotion(): Boolean = rememberAiMotionScale() <= 0f

/** 使用 EaseOut 的 DUI 时长；[scale] 传 [rememberAiMotionScale] 的结果。 */
fun <T> aiTween(
    baseMillis: Int,
    scale: Float,
    easing: Easing = EaseOut,
): TweenSpec<T> = tween(durationMillis = motionMillis(baseMillis, scale), easing = easing)

/** 按压回弹：按压缩到 0.97，松手用 [AiPop] 回 1；关闭动画时不动。 */
fun Modifier.aiPressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.97f,
    enabled: Boolean = true,
): Modifier = composed {
    val scale = rememberAiMotionScale()
    if (!enabled || scale <= 0f) return@composed this
    val pressed by interactionSource.collectIsPressedAsState()
    val value by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = if (pressed) {
            aiTween(AiDurations.Press, scale, EaseOut)
        } else {
            aiTween(AiDurations.Enter, scale, AiPop)
        },
        label = "aiPressScale",
    )
    graphicsLayer {
        scaleX = value
        scaleY = value
    }
}