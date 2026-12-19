package com.palmzzu.app.ui.components.dui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.theme.AiRadius
import com.palmzzu.app.ui.theme.AiSize
import com.palmzzu.app.ui.theme.rememberAiColors

/** DUI 滑块：6dp 圆角轨道 + 20dp 滑块 + 48dp 热区，支持拖动/点击/键盘语义。 */
@Composable
fun DuiSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors(minCardAlpha = 0.88f)
    val span = (valueRange.endInclusive - valueRange.start).takeIf { it != 0f } ?: 1f
    val fraction = if (value.isFinite()) ((value - valueRange.start) / span).coerceIn(0f, 1f) else 0f
    val shape = RoundedCornerShape(AiRadius.Pill)
    val trackColor = if (enabled) scheme.surfaceVariant else colors.disabledContainer
    val fillColor = if (enabled) scheme.primary else colors.disabledContent
    val thumbColor = if (enabled) scheme.primary else colors.disabledContent

    fun updateFromX(x: Float, width: Int) {
        if (!enabled || width <= 0) return
        val f = (x / width).coerceIn(0f, 1f)
        onValueChange(valueRange.start + f * span)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(AiSize.Touch)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, valueRange)
                if (enabled) {
                    setProgress { target ->
                        val clamped = target.coerceIn(valueRange.start, valueRange.endInclusive)
                        onValueChange(clamped)
                        onValueChangeFinished?.invoke()
                        true
                    }
                } else {
                    disabled()
                }
            }
            .pointerInput(enabled, valueRange, span) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset ->
                    updateFromX(offset.x, size.width)
                    onValueChangeFinished?.invoke()
                }
            }
            .pointerInput(enabled, valueRange, span) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { offset -> updateFromX(offset.x, size.width) },
                    onDragEnd = { onValueChangeFinished?.invoke() },
                    onDragCancel = { onValueChangeFinished?.invoke() },
                ) { change, _ ->
                    change.consume()
                    updateFromX(change.position.x, size.width)
                }
            },
    ) {
        val trackWidth = maxWidth
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth()
                .height(6.dp)
                .clip(shape)
                .background(trackColor),
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth(fraction)
                .height(6.dp)
                .clip(shape)
                .background(fillColor),
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset(x = (trackWidth - 20.dp) * fraction)
                .size(20.dp)
                .clip(CircleShape)
                .background(thumbColor)
                .border(2.dp, scheme.surface, CircleShape),
        )
    }
}