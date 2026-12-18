package com.palmzzu.app.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.theme.AuiAlpha
import com.palmzzu.app.ui.theme.AuiSize
import com.palmzzu.app.ui.theme.PalmZZUTheme

data class AuiDockItem(
    val label: String,
    val icon: ImageVector,
    val outlinedIcon: ImageVector,
    val contentDescription: String = label,
    val badge: Boolean = false,
)

/** 掌灯液态玻璃 dock 总开关：出问题时可单独关掉回到原掌灯 Surface 样式，不动其它代码 */
private const val LAMP_LIQUID_DOCK_ENABLED = true

/**
 * 悬浮 dock 的视觉层；路由、选中态与切换逻辑仍由 AppNav 负责。
 *
 * 调用方负责 navigationBarsPadding 与左右/底部边距；这里只画胶囊本体。
 *
 * 掌灯主题（[LocalLampTheme]）下走 [AuiLiquidDock] 的液态玻璃分支；默认主题保持原样。
 */
@Composable
fun AuiDock(
    items: List<AuiDockItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    showLabels: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surface.copy(alpha = AuiAlpha.Dock),
    shadowElevation: Dp = 6.dp,
) {
    if (LocalLampTheme.current && LAMP_LIQUID_DOCK_ENABLED) {
        AuiLiquidDock(
            items = items,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            modifier = modifier,
            showLabels = showLabels,
            containerColor = containerColor,
            shadowElevation = shadowElevation,
        )
        return
    }

    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.background.luminance() < 0.5f
    val lamp = LocalLampTheme.current
    val motionScale = LocalMotionScale.current
    val tapHaptic = rememberTapHaptic()
    val pillWidth = 56.dp
    val pillHeight = if (showLabels) 46.dp else 30.dp
    // 两版共用同一个悬浮圆角胶囊；默认版是实底 + 选中指示胶囊，
    // 掌灯版沿用半透明容器与 6dp 影（1.2.11 曾把默认换成 M3 NavigationBar，
    // 通栏方角与原版不符，已回退）。
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(AuiSize.Dock),
        shape = RoundedCornerShape(AuiSize.DockRadius),
        color = if (lamp) containerColor else scheme.surface,
        shadowElevation = if (lamp) shadowElevation else 1.dp,
        border = BorderStroke(
            if (lamp) 1.dp else 0.5.dp,
            if (lamp) {
                Brush.verticalGradient(
                    listOf(
                        scheme.primary.copy(alpha = 0.55f),
                        scheme.primary.copy(alpha = 0.10f),
                        scheme.outlineVariant,
                    ),
                )
            } else {
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (isDark) 0.10f else 0.25f),
                        scheme.outlineVariant.copy(alpha = 0.6f),
                        scheme.outlineVariant.copy(alpha = 0.6f),
                    ),
                )
            },
        ),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
        val safeSelected = selectedIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        val cellWidth = if (items.isNotEmpty()) maxWidth / items.size.toFloat() else 0.dp
        val pillOffset by animateDpAsState(
            targetValue = cellWidth * safeSelected.toFloat() + (cellWidth - pillWidth) / 2f,
            animationSpec = motionTween(180, motionScale),
            label = "dockPillOffset",
        )
        if (lamp) {
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.linearGradient(
                            listOf(
                                Color.White.copy(alpha = 0.10f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )
        }
        // 选中指示胶囊：绝对尺寸 + 只动偏移，不参与 Row 测量，避免 dock 高度/文字抖动。
        if (!lamp && items.isNotEmpty()) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = pillOffset)
                    .size(width = pillWidth, height = pillHeight)
                    .clip(RoundedCornerShape(23.dp))
                    .background(scheme.primary.copy(alpha = 0.12f)),
            )
        }
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                val iconScale by animateFloatAsState(
                    targetValue = if (selected) 1.08f else 1f,
                    animationSpec = motionTween(160, motionScale),
                    label = "dockIconScale",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            // 去掉整格矩形波纹：选中态只保留胶囊，避免两层特效叠加
                            indication = null,
                            interactionSource = remember { MutableInteractionSource() },
                            onClick = {
                                if (!selected) tapHaptic()
                                onSelect(index)
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (selected) item.icon else item.outlinedIcon,
                                contentDescription = item.contentDescription,
                                tint = if (selected) scheme.primary else scheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(AuiSize.IconAction)
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    },
                            )
                            if (item.badge) {
                                Box(
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 1.dp, y = (-1).dp)
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(scheme.error),
                                )
                            }
                        }
                        if (showLabels) {
                            Text(
                                text = item.label,
                                style = AuiType.Micro,
                                color = if (selected) scheme.primary else scheme.onSurfaceVariant,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
        }
    }
}

@Preview(name = "AuiDock · 浅色", showBackground = true)
@Composable
private fun AuiDockPreview() {
    PalmZZUTheme {
        AuiDock(
            items = listOf(
                AuiDockItem("首页", Icons.Filled.Home, Icons.Filled.Home),
                AuiDockItem("课表", Icons.Filled.DateRange, Icons.Filled.DateRange),
                AuiDockItem("作业", Icons.Filled.Edit, Icons.Filled.Edit, "作业系统"),
                AuiDockItem("流水", Icons.Filled.Star, Icons.Filled.Star),
                AuiDockItem("更多", Icons.Filled.Settings, Icons.Filled.Settings, badge = true),
            ),
            selectedIndex = 0,
            onSelect = {},
        )
    }
}
