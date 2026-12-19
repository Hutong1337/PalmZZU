package com.palmzzu.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.components.ai.AiSegmented
import com.palmzzu.app.ui.theme.AuiSize
import com.palmzzu.app.ui.theme.LocalDuiTheme
import com.palmzzu.app.ui.theme.PalmZZUTheme

/**
 * 自绘分段控件：玻璃轨道 + 悬浮药丸，等宽轨道上滑一块 220ms ease-out 的指示条。
 *
 * 不用 M3 SegmentedButton：后者的勾选/间距/高度与样稿差异大。
 *
 * 视觉分两套（按主题明度自动切，调用方不用传参）：
 * - 浅色：淡灰轨道（82% 不透明，压住壁纸花纹）+ 纸白药丸 + 细描边 + 3dp 软投影；
 * - 深色：高一档的容器色轨道（94%）+ 再提亮 5% 的药丸 + 白色细描边。
 *   两侧都靠"药丸浮在轨道上"表达选中。旧版是 outlineVariant@0.25 轨道 + surfaceContainerHighest 药丸，
 *   压在壁纸/深色底上两者明度只差一档，选中几乎看不出来，本次把它拆成"托底 + 浮起"两层。
 *
 * 布局尺寸一分未动：3dp 内距、等分列、[AuiSize.Touch] 最小高度都保持原样。
 */
@Composable
fun AuiSegmented(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (LocalDuiTheme) {
        AiSegmented(
            options = options,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            modifier = modifier,
        )
        return
    }
    val scheme = MaterialTheme.colorScheme
    val motionScale = LocalMotionScale.current
    val dark = scheme.surface.luminance() < 0.5f
    val outerShape = RoundedCornerShape(11.dp)
    val itemShape = RoundedCornerShape(8.dp)

    // 轨道：真正的"半透明白叠白"在壁纸亮部会直接消失，所以改用 90% 左右的高不透明面，
    // 既压住背后的花纹，又保证不管壁纸深浅都有一块稳定的托底
    val trackColor = scheme.surfaceContainerHigh.copy(alpha = if (dark) 0.94f else 0.82f)
    val trackBorder = if (dark) {
        Color.White.copy(alpha = 0.09f)
    } else {
        scheme.outlineVariant.copy(alpha = 0.55f)
    }
    // 选中药丸：深色取比轨道亮一档的容器色（再提 5% 白，避免两档太接近看不出选中），
    // 浅色取纸白；两者都靠"浮起"表达选中
    val pillColor = if (dark) {
        lerp(scheme.surfaceContainerHighest, Color.White, 0.05f)
    } else {
        scheme.surface
    }
    val pillBorder = if (dark) {
        Color.White.copy(alpha = 0.16f)
    } else {
        scheme.outlineVariant.copy(alpha = 0.60f)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(outerShape)
            .background(trackColor)
            .border(1.dp, trackBorder, outerShape)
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
            // 220ms ease-out：比旧版 180ms 略柔，起手快、收尾稳，和全站动效同一套曲线
            animationSpec = motionTween(220, motionScale),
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
                    // 深色下投影看不见，直接不加，省一层
                    .then(if (dark) Modifier else Modifier.shadow(3.dp, itemShape, clip = false))
                    .clip(itemShape)
                    .background(pillColor)
                    .border(1.dp, pillBorder, itemShape),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            options.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                val textColor by animateColorAsState(
                    targetValue = if (selected) {
                        scheme.onSurface
                    } else if (dark) {
                        scheme.onSurface.copy(alpha = 0.72f)
                    } else {
                        scheme.onSurfaceVariant
                    },
                    // 和指示条同一条曲线，只是更短：先亮起来，药丸随后到位
                    animationSpec = motionTween(160, motionScale),
                    label = "segTextColor",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = AuiSize.Touch)
                        .clip(itemShape)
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