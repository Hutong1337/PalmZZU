package com.palmzzu.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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

/**
 * 悬浮 dock 的视觉层；路由、选中态与切换逻辑仍由 AppNav 负责。
 *
 * 调用方负责 navigationBarsPadding 与左右/底部边距；这里只画胶囊本体。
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
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.background.luminance() < 0.5f
    if (!LocalLampTheme.current) {
        NavigationBar(
            modifier = modifier,
            containerColor = scheme.surface,
            tonalElevation = 3.dp,
            windowInsets = WindowInsets(0, 0, 0, 0),
        ) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelect(index) },
                    icon = {
                        BadgedBox(badge = { if (item.badge) Badge() }) {
                            Icon(
                                imageVector = if (selected) item.icon else item.outlinedIcon,
                                contentDescription = item.contentDescription,
                            )
                        }
                    },
                    label = {
                        if (showLabels) {
                            Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    },
                    alwaysShowLabel = showLabels,
                )
            }
        }
        return
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(AuiSize.Dock),
        shape = RoundedCornerShape(AuiSize.DockRadius),
        color = containerColor,
        shadowElevation = shadowElevation,
        border = BorderStroke(
            0.5.dp,
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = if (isDark) 0.10f else 0.25f),
                    scheme.outlineVariant.copy(alpha = 0.6f),
                    scheme.outlineVariant.copy(alpha = 0.6f),
                ),
            ),
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { onSelect(index) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Box {
                            Icon(
                                imageVector = if (selected) item.icon else item.outlinedIcon,
                                contentDescription = item.contentDescription,
                                tint = if (selected) scheme.primary else scheme.onSurfaceVariant,
                                modifier = Modifier.size(AuiSize.IconAction),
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
