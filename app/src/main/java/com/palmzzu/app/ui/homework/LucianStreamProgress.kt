// Lucian UX/UI Prompt #083 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/#083
// Lucian UX/UI Prompt #453 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/#453
package com.palmzzu.app.ui.homework

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.util.lerp
import com.palmzzu.app.domain.homework.CheckMode
import com.palmzzu.app.domain.homework.StarSheenStyle
import com.palmzzu.app.ui.components.LocalMotionScale
import kotlin.math.ceil
import kotlin.math.exp

/*
 * 主题 token 映射（`tokens.css` → 应用配色）：
 *   --ux-surface-3 → colorScheme.surfaceVariant（进度条轨道）
 *   --ux-accent    → colorScheme.primary（填充 / 高亮）
 *   --ux-mint      → 浅色 #119C72、深色 #7EE8C0（完成态）
 *   --ux-ink       → colorScheme.onSurface
 *   --ux-ink-3     → colorScheme.onSurfaceVariant（降低不透明度）
 *   --ux-ease      → CubicBezierEasing(0.2, 0.8, 0.2, 1)
 * 尺寸、圆角、时长、缓动曲线按元素原值移植；轨道高度按需求加粗到 8dp。
 * 按用户决策，#083 只保留「确定进度」这一条动画线（等待态的两段滑动条已移除，改为同一根填充条慢爬）。
 */

private const val START_FRACTION = 0.06f
private const val STREAM_CAP = 0.94f
private const val EXPECTED_CHARS_CONCISE = 700f
private const val EXPECTED_CHARS_DETAILED = 1_800f

/**
 * 生成进度估算：只服务动画观感，不显示任何数字。
 *
 * 按「已生成字数 / 该模式常见长度」做渐近增长（越长涨得越慢），上限 [STREAM_CAP]，
 * 生成结束前永远不会跑满；估错无妨，结束时由调用方传 `completed = true` 补满。
 */
internal fun estimatedStreamFraction(chars: Int, mode: CheckMode): Float {
    if (chars <= 0) return START_FRACTION
    val expected = when (mode) {
        CheckMode.CONCISE -> EXPECTED_CHARS_CONCISE
        CheckMode.DETAILED -> EXPECTED_CHARS_DETAILED
    }
    val ratio = 1f - exp(-chars.toFloat() / expected)
    return START_FRACTION + (STREAM_CAP - START_FRACTION) * ratio
}

/** 等待期慢爬：请求发出后填充从 0 渐近爬到 8%；首字到来后从当前值继续增长，不会回退。 */
private const val CREEP_CAP = 0.08f
private const val CREEP_DURATION_MS = 8_000

/**
 * Lucian #083「Queue bar turning into progress」的进度条。
 *
 * 按用户决策只保留一条动画线——全程只有「填充变长 + 填充段上的流动高光」，不再有等待态的两段滑动条：
 * - [fraction] 为 null（等待首字）：填充从 0 慢速爬向 [CREEP_CAP]；
 * - [fraction] 非 null（出字后）：按调用方估算继续增长，且不会回退到等待期已爬到的位置；
 * - [completed]：填充补满并变成薄荷绿。
 *
 * 系统关闭动画或应用「减少动态」时不画流光，等待期直接停在 [CREEP_CAP]。
 */
@Composable
internal fun LucianStreamProgress(
    fraction: Float?,
    modifier: Modifier = Modifier,
    completed: Boolean = false,
    height: Dp = 8.dp,
) {
    val scheme = MaterialTheme.colorScheme
    val motionScale = LocalMotionScale.current
    val animate = remember { ValueAnimator.areAnimatorsEnabled() } && motionScale > 0f
    val mint = if (scheme.surface.luminance() < 0.5f) Color(0xFF7EE8C0) else Color(0xFF119C72)
    val fillColor by animateColorAsState(
        targetValue = if (completed) mint else scheme.primary,
        animationSpec = tween(400),
        label = "lucianFillColor",
    )
    val creep = remember { Animatable(0f) }
    LaunchedEffect(fraction == null) {
        if (fraction != null) return@LaunchedEffect
        if (!animate) {
            creep.snapTo(CREEP_CAP)
            return@LaunchedEffect
        }
        creep.snapTo(0f)
        creep.animateTo(
            targetValue = CREEP_CAP,
            animationSpec = tween(durationMillis = CREEP_DURATION_MS, easing = FastOutSlowInEasing),
        )
    }
    val target = when {
        completed -> 1f
        fraction != null -> maxOf(fraction, creep.value)
        else -> creep.value
    }.coerceIn(0f, 1f)
    val fill by animateFloatAsState(
        targetValue = target,
        animationSpec = if (completed) {
            tween(durationMillis = 140, easing = FastOutSlowInEasing)
        } else {
            tween(durationMillis = 500, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f))
        },
        label = "lucianFill",
    )
    val shimmer by rememberInfiniteTransition(label = "lucianShimmer").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1_200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "lucianShimmerShift",
    )
    val trackColor = scheme.surfaceVariant
    val highlight = scheme.onPrimary.copy(alpha = 0.5f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(trackColor),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val radius = CornerRadius(h / 2f, h / 2f)
            val filled = w * fill
            if (filled <= 0f) return@Canvas
            drawRoundRect(fillColor, Offset(0f, 0f), Size(filled, h), radius)
            if (animate) {
                // 填充很短时高光至少 3 倍条高宽，慢爬阶段也能看出「在动」
                val band = maxOf(filled * 0.6f, minOf(filled, h * 3f))
                val start = -band + shimmer * (filled + band)
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, highlight, Color.Transparent),
                        startX = start,
                        endX = start + band,
                    ),
                    size = Size(filled, h),
                )
            }
        }
    }
}

/**
 * Lucian #453「Thinking text」的思考行：星标缓慢转动并呼吸，文字上有一道扫光。
 *
 * - 星标：全程 AI 蓝紫渐变（#4285F4 → #9B72CB）；
 *   进行中 2.4s 自转一圈并呼吸（1→.78→1）；[done] 时停止转动、收拢到最近的 90°（四角星正位）并回到原大小，
 *   改为在星标上叠一层淡淡的循环流光（2.4s 一趟，斜向扫过；方向由 [sheenStyle] 决定，[sheenEnabled] 可整体关闭）。
 * - 文字：进行中带扫光，[done] 时扫光停止；文案切换 300ms 交叉淡入。
 *
 * 只移植形态与节奏（原元素的可展开思考列表未移植，本场景没有思考内容）。
 */
private val AiSparkBlue = Color(0xFF4285F4)
private val AiSparkPurple = Color(0xFF9B72CB)

/** 星标流光的带宽（24 视口单位）与一程扫过的距离；光效 1 / 光效 2 共用。 */
private const val STAR_SHEEN_BAND = 12f
private const val STAR_SHEEN_TRAVEL = 36f

/**
 * 星标流光高光带起点沿左上→右下对角线的坐标（24 视口）。
 *
 * 高光带占据 `[start, start + 12]`，随 progress 0→1 走完一程：
 *  - 光效 1（原版）：`-12 → 24`，与上线版本逐帧一致；
 *  - 光效 2（反向）：`24 → -12`，只把行进方向反过来，其余一致。
 */
internal fun starSheenBandStart(progress: Float, style: StarSheenStyle): Float {
    val t = progress.coerceIn(0f, 1f)
    return when (style) {
        StarSheenStyle.FLOW_1 -> -STAR_SHEEN_BAND + t * STAR_SHEEN_TRAVEL
        StarSheenStyle.FLOW_2 -> 24f - t * STAR_SHEEN_TRAVEL
    }
}

@OptIn(ExperimentalTextApi::class)
@Composable
internal fun LucianThinkingLine(
    text: String,
    modifier: Modifier = Modifier,
    done: Boolean = false,
    style: TextStyle = MaterialTheme.typography.titleMedium,
    /** 完成态流光总开关：关闭后星标静止，不播放流光（进行中的自转/扫光不受影响）。 */
    sheenEnabled: Boolean = true,
    /** 完成态流光方向：光效 1（原版）/ 光效 2（反向）。 */
    sheenStyle: StarSheenStyle = StarSheenStyle.DEFAULT_STYLE,
) {
    val scheme = MaterialTheme.colorScheme
    val motionScale = LocalMotionScale.current
    val animate = remember { ValueAnimator.areAnimatorsEnabled() } && motionScale > 0f
    val ink = scheme.onSurface
    val ink3 = scheme.onSurfaceVariant.copy(alpha = 0.62f)

    // 自转只在进行中挂；完成态停掉，改用一次归位动画
    var lastSpin by remember { mutableFloatStateOf(0f) }
    var spun by remember { mutableStateOf(false) }
    var liveSpin = 0f
    if (animate && !done) {
        // 2.4s 一圈：0°→180° 缩放 1→.78，180°→360° 缩放 .78→1
        val p by rememberInfiniteTransition(label = "lucianThinkStar").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = keyframes {
                    durationMillis = 2_400
                    0f at 0
                    0.5f at 1_200
                    1f at 2_400
                },
                repeatMode = RepeatMode.Restart,
            ),
            label = "lucianThinkSpin",
        )
        SideEffect { lastSpin = p; spun = true }
        liveSpin = p
    }
    // 文字扫光只在进行中：background-size 280%，background-position 100% → 0，1.9s cubic-bezier(.45,0,.55,1)
    var sweep = 0f
    if (animate && !done) {
        val s by rememberInfiniteTransition(label = "lucianThinkSweep").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1_900, easing = CubicBezierEasing(0.45f, 0f, 0.55f, 1f)),
                repeatMode = RepeatMode.Restart,
            ),
            label = "lucianThinkSweepShift",
        )
        sweep = s
    }
    // 完成后的星标流光：2.4s 一趟，循环播放；方向由 sheenStyle 决定（光效 1 原版 / 光效 2 反向）
    var sheen = 0f
    if (animate && done && sheenEnabled) {
        val s by rememberInfiniteTransition(label = "lucianThinkSheen").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(2_400, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)),
                repeatMode = RepeatMode.Restart,
            ),
            label = "lucianThinkSheenShift",
        )
        sheen = s
    }
    // 完成归位：从当前角度收拢到最近的 90°（+25° 提前量），缩放回到 1；750ms cubic-bezier(.3,1.45,.5,1)
    val settle = remember { Animatable(0f) }
    LaunchedEffect(done) {
        if (!done) {
            settle.snapTo(0f)
            return@LaunchedEffect
        }
        settle.snapTo(0f)
        if (!spun) {
            // 一进入就是完成态（没有转过）时直接正位，不播放归位
            settle.snapTo(1f)
            return@LaunchedEffect
        }
        settle.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 750, easing = CubicBezierEasing(0.3f, 1.45f, 0.5f, 1f)),
        )
    }
    val startDeg = lastSpin * 360f
    val startScale = if (lastSpin < 0.5f) 1f - 0.44f * lastSpin else 0.78f + 0.44f * (lastSpin - 0.5f)
    val targetDeg = ceil((startDeg + 25f) / 90f) * 90f
    val progress = if (done) settle.value else 0f
    val deg = if (done) lerp(startDeg, targetDeg, progress) else liveSpin * 360f
    val scaleValue = when {
        !animate -> 1f
        done -> lerp(startScale, 1f, progress)
        liveSpin < 0.5f -> 1f - 0.44f * liveSpin
        else -> 0.78f + 0.44f * (liveSpin - 0.5f)
    }
    var textWidthPx by remember { mutableFloatStateOf(0f) }
    val sweeping = animate && !done && textWidthPx > 0f
    val offset = (-1.8f + 1.8f * sweep) * textWidthPx
    // 原版图标 18px 配 15px 文字（≈1.2×字号）；字号随系统字体设置变化时图标同比例跟随
    val iconSize = if (style.fontSize.isSpecified) (style.fontSize.value * 1.2f).dp else 18.dp
    val sheenActive = animate && done && sheenEnabled

    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(iconSize)) {
            // 原版 path：M12 1.6c.8 5.3 5.1 9.6 10.4 10.4-5.3.8-9.6 5.1-10.4 10.4C11.2 17.1 6.9 12.8 1.6 12 6.9 11.2 11.2 6.9 12 1.6Z
            // 四段互为绕中心 90° 旋转，四角完全对称
            val star = Path().apply {
                moveTo(12f, 1.6f)
                cubicTo(12.8f, 6.9f, 17.1f, 11.2f, 22.4f, 12f)
                cubicTo(17.1f, 12.8f, 12.8f, 17.1f, 12f, 22.4f)
                cubicTo(11.2f, 17.1f, 6.9f, 12.8f, 1.6f, 12f)
                cubicTo(6.9f, 11.2f, 11.2f, 6.9f, 12f, 1.6f)
                close()
            }
            val unit = size.minDimension / 24f
            // 呼吸与自转都绕画布中心；path 先按 24 视口等比放大铺满画布（中心正好是星标中心）
            scale(scaleValue) {
                rotate(deg) {
                    scale(unit, unit, Offset.Zero) {
                        drawPath(
                            star,
                            brush = Brush.linearGradient(
                                colors = listOf(AiSparkBlue, AiSparkPurple),
                                start = Offset(2f, 2f),
                                end = Offset(22f, 22f),
                            ),
                        )
                        if (sheenActive) {
                            // 淡淡的流光：裁在星标形状内，斜向高光带循环扫过；方向随 sheenStyle 镜像
                            clipPath(star) {
                                val d = starSheenBandStart(sheen, sheenStyle)
                                drawRect(
                                    brush = Brush.linearGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            Color.White.copy(alpha = 0.5f),
                                            Color.Transparent,
                                        ),
                                        start = Offset(d, d),
                                        end = Offset(d + STAR_SHEEN_BAND, d + STAR_SHEEN_BAND),
                                    ),
                                    size = Size(24f, 24f),
                                )
                            }
                        }
                    }
                }
            }
        }
        // 文案切换（「读题并解答」→「组织讲解」→「解析完成」）300ms 交叉淡入，不再硬切
        AnimatedContent(
            targetState = text,
            modifier = Modifier.padding(start = 8.dp),
            transitionSpec = {
                fadeIn(animationSpec = tween(300)) togetherWith fadeOut(animationSpec = tween(300))
            },
            label = "lucianThinkText",
        ) { value ->
            Text(
                text = value,
                style = style.copy(
                    fontWeight = FontWeight.SemiBold,
                    brush = if (sweeping) {
                        Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0f to ink3,
                                0.36f to ink3,
                                0.5f to ink,
                                0.64f to ink3,
                                1f to ink3,
                            ),
                            startX = offset,
                            endX = offset + 2.8f * textWidthPx,
                        )
                    } else {
                        null
                    },
                ),
                color = if (sweeping) Color.Unspecified else ink,
                onTextLayout = { textWidthPx = it.size.width.toFloat() },
            )
        }
    }
}
