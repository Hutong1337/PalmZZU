package com.palmzzu.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.theme.AuiSize
import com.palmzzu.app.ui.theme.PalmZZUTheme

/**
 * 自绘分段控件：hairline 底 + 3dp 内距 + 选中实底轻影。
 *
 * 不用 M3 SegmentedButton：后者的勾选/间距/高度与样稿差异大。
 * 选中指示条用单独一层按等宽轨道滑动（180ms），Row 仍是尺寸决定者。
 */
@Composable
fun AuiSegmented(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val motionScale = LocalMotionScale.current
    val itemShape = RoundedCornerShape(8.dp)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(scheme.outlineVariant.copy(alpha = 0.25f))
            .padding(3.dp)
            .selectableGroup(),
    ) {
        val gap = 3.dp
        val count = options.size.coerceAtLeast(1)
        val cellWidth = if (options.isEmpty()) {
            0.dp
        } else {
            (maxWidth - gap * (count - 1).toFloat()) / count.toFloat()
        }
        val indicatorX by animateDpAsState(
            targetValue = (cellWidth + gap) * selectedIndex.coerceIn(0, (options.size - 1).coerceAtLeast(0)),
            animationSpec = motionTween(180, motionScale),
            label = "segIndicator",
        )
        // 指示条只是装饰层：matchParentSize 不参与测量，高度由下面的 Row 决定。
        Box(Modifier.matchParentSize()) {
            Box(
                Modifier
                    // 在 layout 阶段读指示条位置，滑动期间不重组整行
                    .offset { IntOffset(indicatorX.roundToPx(), 0) }
                    .width(cellWidth)
                    .fillMaxHeight()
                    .shadow(1.dp, itemShape, clip = false)
                    .clip(itemShape)
                    .background(scheme.surfaceContainerHighest),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            options.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                val textColor by animateColorAsState(
                    targetValue = if (selected) scheme.onSurface else scheme.onSurfaceVariant,
                    animationSpec = motionTween(140, motionScale),
                    label = "segTextColor",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = AuiSize.Touch)
                        .selectable(
                            selected = selected,
                            onClick = { onSelect(index) },
                            role = Role.RadioButton,
                        )
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = AuiType.Meta,
                        color = textColor,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Preview(name = "AuiSegmented · 浅色", showBackground = true)
@Composable
private fun AuiSegmentedPreview() {
    PalmZZUTheme {
        AuiSegmented(
            options = listOf("标准", "紧凑"),
            selectedIndex = 0,
            onSelect = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}
