package com.palmzzu.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * 圆点滑杆：标签 + 轨道 + 右侧数值。
 *
 * 为什么不用 Material3 的 `Slider`：默认滑块是一根 4×44 的**竖线**，
 * 换成圆点后轨道仍按 4dp 滑块留 gap，圆点和轨道之间会露出一道白缝，看着像断开的；
 * 而且竖线滑块本身在这种紧凑设置行里很突兀。这里轨道从圆心画起，间隙为 0。
 */
@Composable
fun RoundSlider(
    label: String? = null,
    valueText: String? = null,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val thumbDiameter = 18.dp
    val thumbPx = with(density) { thumbDiameter.toPx() }
    val span = (range.endInclusive - range.start).takeIf { it > 0f } ?: 1f
    val fraction = ((value - range.start) / span).coerceIn(0f, 1f)
    // 颜色必须在组合作用域取好：Canvas 的绘制 lambda 不是 @Composable
    val trackColor = MaterialTheme.colorScheme.primary

    fun valueAt(x: Float, width: Int): Float {
        val usable = (width - thumbPx).coerceAtLeast(1f)
        val f = ((x - thumbPx / 2f) / usable).coerceIn(0f, 1f)
        return range.start + f * span
    }

    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (label != null) {
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(36.dp)
                .padding(horizontal = 8.dp)
                .pointerInput(range, thumbPx) {
                    detectDragGestures(
                        onDragStart = { offset -> onValueChange(valueAt(offset.x, size.width)) },
                        onDragEnd = onValueChangeFinished,
                        onDragCancel = onValueChangeFinished,
                    ) { change, _ ->
                        change.consume()
                        onValueChange(valueAt(change.position.x, size.width))
                    }
                }
                .pointerInput(range, thumbPx) {
                    detectTapGestures { offset ->
                        onValueChange(valueAt(offset.x, size.width))
                        onValueChangeFinished()
                    }
                },
        ) {
            val trackHeight = 8.dp.toPx()
            val centerY = size.height / 2f
            val startX = thumbPx / 2f
            val thumbX = startX + fraction * (size.width - thumbPx)

            drawRoundRect(
                color = trackColor.copy(alpha = 0.22f),
                topLeft = Offset(startX, centerY - trackHeight / 2f),
                size = Size((size.width - thumbPx).coerceAtLeast(0f), trackHeight),
                cornerRadius = CornerRadius(trackHeight / 2f),
            )
            if (thumbX > startX) {
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(startX, centerY - trackHeight / 2f),
                    size = Size(thumbX - startX, trackHeight),
                    cornerRadius = CornerRadius(trackHeight / 2f),
                )
            }
            drawCircle(color = trackColor, radius = thumbPx / 2f, center = Offset(thumbX, centerY))
        }
        if (valueText != null) {
            Text(
                valueText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.width(44.dp),
            )
        }
    }
}
