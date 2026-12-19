package com.palmzzu.app.ui.components.ai

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.theme.AiRadius
import com.palmzzu.app.ui.theme.AiSize
import com.palmzzu.app.ui.theme.rememberAiColors
import kotlin.math.min

/**
 * AI 身份标记：四芒星核（与上游「检查一下」图标星芒同几何，四角内凹二次曲线）。
 *
 * ≤24dp 的内联标记统一用它，不缩绘立体 CheckIcon。渐变 primary → tertiary，
 * 方向固定左上 → 右下（与所有釉光高光同向）。
 */
@Composable
fun AiSparkMark(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    withCompanion: Boolean = false,
    contentDescription: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val brush = Brush.linearGradient(colors = listOf(scheme.primary, scheme.tertiary))
    val companionBrush = Brush.linearGradient(colors = listOf(scheme.tertiary, scheme.secondary))
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    Canvas(modifier = modifier.size(size).then(semanticsModifier)) {
        val w = this.size.width
        val h = this.size.height
        val r = min(w, h) * 0.5f
        val inner = r * 0.24f
        drawPath(sparkPath(center = Offset(w / 2f, h / 2f), radius = r, inner = inner), brush)
        if (withCompanion) {
            scale(scaleX = 0.80f, scaleY = 0.80f, pivot = Offset(w * 0.80f, h * 0.20f)) {
                drawPath(
                    sparkPath(center = Offset(w * 0.80f, h * 0.20f), radius = r * 0.26f, inner = r * 0.06f),
                    companionBrush,
                )
            }
        }
    }
}

private fun sparkPath(center: Offset, radius: Float, inner: Float): Path {
    val cx = center.x
    val cy = center.y
    return Path().apply {
        moveTo(cx, cy - radius)
        quadraticTo(cx + inner, cy - inner, cx + radius, cy)
        quadraticTo(cx + inner, cy + inner, cx, cy + radius)
        quadraticTo(cx - inner, cy + inner, cx - radius, cy)
        quadraticTo(cx - inner, cy - inner, cx, cy - radius)
        close()
    }
}

/** 图标池色调：品牌（棱镜边 + 主色光斑）/ 错误（errorContainer）/ 中性。 */
enum class AiMarkTone { Brand, Error, Neutral }

/**
 * 空态 / 等待态 / 错误恢复态的圆角图标池（§4.4）：surfaceContainer 底 + 静态径向光斑 +
 * 1dp 棱镜边（Error 用语义色边）。内容由调用方传入：上游 CheckIcon、[AiSparkMark] 或普通图标。
 *
 * 不依赖 CheckIcon 的具体实现，等上游图标落地后直接作为 content 使用即可。
 */
@Composable
fun AiMarkPool(
    modifier: Modifier = Modifier,
    size: Dp = AiSize.MarkPool,
    shape: Shape = RoundedCornerShape(AiRadius.Card),
    tone: AiMarkTone = AiMarkTone.Brand,
    content: @Composable BoxScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors()
    val container = when (tone) {
        AiMarkTone.Brand -> scheme.surfaceContainer
        AiMarkTone.Error -> scheme.errorContainer
        AiMarkTone.Neutral -> scheme.surfaceContainerHigh
    }
    val glowColor = when (tone) {
        AiMarkTone.Brand -> colors.glowA
        AiMarkTone.Error -> scheme.error.copy(alpha = 0.16f)
        AiMarkTone.Neutral -> scheme.onSurface.copy(alpha = 0.06f)
    }
    val rimBrush = when (tone) {
        AiMarkTone.Brand -> Brush.linearGradient(colors = colors.rim)
        AiMarkTone.Error -> Brush.linearGradient(
            colors = listOf(
                scheme.error.copy(alpha = 0.55f),
                scheme.error.copy(alpha = 0.22f),
            ),
        )
        AiMarkTone.Neutral -> Brush.linearGradient(
            colors = listOf(
                scheme.outlineVariant.copy(alpha = 0.60f),
                scheme.outlineVariant.copy(alpha = 0.30f),
            ),
        )
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(container)
            .drawBehind {
                val radius = this.size.minDimension * 0.82f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(glowColor, Color.Transparent),
                        center = Offset(this.size.width * 0.32f, this.size.height * 0.28f),
                        radius = radius,
                    ),
                    radius = radius,
                    center = Offset(this.size.width * 0.32f, this.size.height * 0.28f),
                )
            }
            .border(width = 1.dp, brush = rimBrush, shape = shape),
        contentAlignment = Alignment.Center,
        content = content,
    )
}