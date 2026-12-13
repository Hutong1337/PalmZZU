package com.palmzzu.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.theme.AuiSpacing
import com.palmzzu.app.ui.theme.PalmZZUTheme

/**
 * 设置滑杆行：标题 + 数值 + 4dp 轨 + 14dp 圆点。
 *
 * 与 RoundSlider 的 8/18 配方区分；这里用于卡片浓度、提前量等设置行。
 * 触控高度 48dp，轨道本身仍保持轻量。
 */
@Composable
fun AuiSliderRow(
    title: String,
    value: Float,
    valueText: String,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    range: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChangeFinished: () -> Unit = {},
    enabled: Boolean = true,
) {
    val density = LocalDensity.current
    val thumbPx = with(density) { 14.dp.toPx() }
    val span = (range.endInclusive - range.start).takeIf { it > 0f } ?: 1f
    val fraction = ((value - range.start) / span).coerceIn(0f, 1f)
    val scheme = MaterialTheme.colorScheme
    val active = scheme.primary
    val inactive = scheme.outlineVariant.copy(alpha = 0.5f)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)

    val titleColor = if (enabled) scheme.onSurface else scheme.onSurface.copy(alpha = 0.38f)
    val valueColor = if (enabled) active else scheme.onSurfaceVariant.copy(alpha = 0.38f)
    val inactiveColor = if (enabled) inactive else scheme.onSurface.copy(alpha = 0.12f)
    val activeColor = if (enabled) active else active.copy(alpha = 0.38f)
    val thumbOuter = if (enabled) active else scheme.onSurface.copy(alpha = 0.38f)
    val thumbInner = if (enabled) scheme.surfaceBright else scheme.surface

    fun valueAt(x: Float, width: Int): Float {
        val usable = (width - thumbPx).coerceAtLeast(1f)
        val f = ((x - thumbPx / 2f) / usable).coerceIn(0f, 1f)
        return range.start + f * span
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = AuiSpacing.Row),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = AuiType.RowTitle,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueText,
                style = numberStyle(AuiType.Meta),
                color = valueColor,
                maxLines = 1,
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 7.dp)
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(value, range)
                    if (enabled) {
                        setProgress { target ->
                            currentOnValueChange(target)
                            currentOnFinished()
                            true
                        }
                    }
                }
                .pointerInput(enabled, range, thumbPx) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { offset -> currentOnValueChange(valueAt(offset.x, size.width)) },
                        onDragEnd = { currentOnFinished() },
                        onDragCancel = { currentOnFinished() },
                    ) { change, _ ->
                        change.consume()
                        currentOnValueChange(valueAt(change.position.x, size.width))
                    }
                }
                .pointerInput(enabled, range, thumbPx) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { offset ->
                        currentOnValueChange(valueAt(offset.x, size.width))
                        currentOnFinished()
                    }
                },
        ) {
            val trackHeight = 4.dp.toPx()
            val centerY = size.height / 2f
            val startX = thumbPx / 2f
            val thumbX = startX + fraction * (size.width - thumbPx)
            drawRoundRect(
                color = inactiveColor,
                topLeft = Offset(startX, centerY - trackHeight / 2f),
                size = Size((size.width - thumbPx).coerceAtLeast(0f), trackHeight),
                cornerRadius = CornerRadius(trackHeight / 2f),
            )
            if (thumbX > startX) {
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(startX, centerY - trackHeight / 2f),
                    size = Size(thumbX - startX, trackHeight),
                    cornerRadius = CornerRadius(trackHeight / 2f),
                )
            }
            drawCircle(color = thumbOuter, radius = thumbPx / 2f, center = Offset(thumbX, centerY))
            drawCircle(
                color = thumbInner,
                radius = thumbPx / 2f - 2.dp.toPx(),
                center = Offset(thumbX, centerY),
            )
        }
    }
}

@Preview(name = "AuiSliderRow · 浅色", showBackground = true)
@Composable
private fun AuiSliderRowPreview() {
    PalmZZUTheme {
        AuiSliderRow(
            title = "卡片浓度",
            value = 0.92f,
            valueText = "92%",
            onValueChange = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}
