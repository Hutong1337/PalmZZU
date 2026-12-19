package com.palmzzu.app.ui.components.dui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.theme.AiRadius

/** 静态 72° 开环：只用于“刷新中/提交中”的视觉提示，不旋转、不循环。 */
@Composable
fun DuiRing72(
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    strokeWidth: Dp = 2.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val stroke = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
        val inset = strokeWidth.toPx() / 2f
        drawArc(
            color = color,
            startAngle = -90f,
            sweepAngle = 288f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(this.size.width - inset * 2, this.size.height - inset * 2),
            style = stroke,
        )
    }
}

/** 确定性进度条：静态比例，支持 0..1，无 indeterminate 动画。 */
@Composable
fun DuiStaticBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp,
    color: Color? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val fraction = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
    val fill = color ?: scheme.primary
    val shape = RoundedCornerShape(AiRadius.Pill)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(scheme.surfaceVariant, shape),
    ) {
        if (fraction > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .background(fill, shape),
            )
        }
    }
}

/** 额度/进度条阈值色：<80% primary，80–100% tertiary，>100% error。 */
@Composable
fun duiProgressColor(ratio: Float): Color {
    val scheme = MaterialTheme.colorScheme
    return when {
        ratio > 1f -> scheme.error
        ratio >= 0.8f -> scheme.tertiary
        else -> scheme.primary
    }
}