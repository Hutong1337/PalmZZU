package com.palmzzu.app.ui.components.ai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.palmzzu.app.domain.DarkMode
import com.palmzzu.app.ui.theme.AiRadius
import com.palmzzu.app.ui.theme.AiType
import com.palmzzu.app.ui.theme.PalmZZUTheme
import com.palmzzu.app.ui.theme.rememberAiColors

/** 弹出菜单项：危险项用 error 色；enabled=false 时禁用且不触发点击。 */
data class AiMenuItem(
    val label: String,
    val onClick: () -> Unit,
    val icon: ImageVector? = null,
    val enabled: Boolean = true,
    val danger: Boolean = false,
    val selected: Boolean = false,
)

/**
 * DUI 弹出菜单（桌面右键菜单与 Android 长按菜单同源）：
 * 宽 200–240、圆角 16、内边 6、项高 44（热区 48）、圆角 12、危险项 error。
 * 展开/收起由 Popup 的进出场过渡负责；键盘上下选择、Esc 关闭、焦点归还由 DropdownMenu 处理。
 */
@Composable
fun AiPopoverMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    items: List<AiMenuItem>,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors()
    val shape = RoundedCornerShape(AiRadius.Md)
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier
            .widthIn(min = 200.dp, max = 240.dp)
            .background(scheme.surfaceContainer, shape),
        offset = DpOffset(x = 0.dp, y = 4.dp),
        shape = shape,
        containerColor = scheme.surfaceContainer,
        tonalElevation = 0.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, colors.hairline),
    ) {
        Column(
            modifier = Modifier.padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items.forEach { item ->
                val contentColor = when {
                    !item.enabled -> colors.disabledContent
                    item.danger -> colors.danger
                    else -> scheme.onSurface
                }
                Row(
                    modifier = Modifier
                        .widthIn(min = 188.dp, max = 228.dp)
                        .height(44.dp)
                        .clip(RoundedCornerShape(AiRadius.Sm))
                        .background(if (item.selected) scheme.primaryContainer.copy(alpha = 0.55f) else Color.Transparent)
                        .clickable(
                            enabled = item.enabled,
                            role = Role.Button,
                            onClick = {
                                onDismissRequest()
                                item.onClick()
                            },
                        )
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (item.icon != null) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Text(
                        text = item.label,
                        style = AiType.AnswerBody.copy(
                            fontWeight = if (item.selected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** 语义别名：桌面右键与移动端长按统一走 [AiPopoverMenu]。 */
@Composable
fun AiContextMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    items: List<AiMenuItem>,
    modifier: Modifier = Modifier,
) {
    AiPopoverMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        items = items,
        modifier = modifier,
    )
}

@Preview(name = "AiMenu · 浅色", showBackground = true, widthDp = 360)
@Composable
private fun AiMenuPreview() {
    PalmZZUTheme(darkMode = DarkMode.LIGHT) {
        Box(Modifier.padding(16.dp)) {
            AiPopoverMenu(
                expanded = true,
                onDismissRequest = {},
                items = listOf(
                    AiMenuItem(label = "复制答案", onClick = {}, selected = true),
                    AiMenuItem(label = "重新检查", onClick = {}),
                    AiMenuItem(label = "删除记录", onClick = {}, danger = true),
                ),
            )
        }
    }
}