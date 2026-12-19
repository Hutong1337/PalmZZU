package com.palmzzu.app.ui.components.ai

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.palmzzu.app.domain.DarkMode
import com.palmzzu.app.ui.theme.AiDurations
import com.palmzzu.app.ui.theme.AiRadius
import com.palmzzu.app.ui.theme.AiSize
import com.palmzzu.app.ui.theme.AiType
import com.palmzzu.app.ui.theme.PalmZZUTheme
import com.palmzzu.app.ui.theme.rememberAiColors

/**
 * DUI 下拉选择：触发器高 52、圆角 12，下方 8dp 弹出圆角 18 菜单，项高 48 圆角 12，
 * 选中项带 primary 勾；菜单宽度跟随触发器（限制 220–360dp），由系统 Popup 负责
 * ↑↓ / Enter / Esc、点击外部关闭、边界翻转与焦点归还。
 */
@Composable
fun AiSelect(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "请选择",
    enabled: Boolean = true,
    isError: Boolean = false,
    supportingText: String? = null,
    leadingIcon: ImageVector? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors()
    val motion = rememberAiMotionScale()
    val dark = scheme.surface.luminance() < 0.5f
    var expanded by remember { mutableStateOf(false) }
    var triggerWidthPx by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    val menuWidth = with(density) { triggerWidthPx.toDp() }.coerceIn(220.dp, 360.dp)
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(AiRadius.Sm)
    val selected = options.getOrNull(selectedIndex.coerceIn(0, (options.size - 1).coerceAtLeast(0)))
    val borderColor by animateColorAsState(
        targetValue = when {
            !enabled -> Color.Transparent
            isError -> colors.danger
            focused || expanded -> colors.focusRing
            else -> scheme.outlineVariant.copy(alpha = 0.80f)
        },
        animationSpec = aiTween(AiDurations.State, motion),
        label = "aiSelectBorder",
    )
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = aiTween(AiDurations.State, motion),
        label = "aiSelectArrow",
    )
    val container = when {
        !enabled -> colors.disabledContainer
        expanded -> scheme.surfaceContainerLow
        hovered -> androidx.compose.ui.graphics.lerp(
            scheme.surfaceContainerLow.copy(alpha = 0.65f),
            scheme.onSurface,
            if (dark) 0.08f else 0.05f,
        )
        else -> scheme.surfaceContainerLow.copy(alpha = 0.65f)
    }
    Column(modifier = modifier.fillMaxWidth()) {
        if (label != null) {
            Text(
                text = label,
                style = AiType.Meta.copy(fontWeight = FontWeight.SemiBold),
                color = if (enabled) scheme.onSurface else colors.disabledContent,
                modifier = Modifier.padding(start = 2.dp, bottom = 6.dp),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { triggerWidthPx = it.size.width },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = AiSize.Input)
                    .clip(shape)
                    .background(container)
                    .border(if (focused || expanded || isError) 1.5.dp else 1.dp, borderColor, shape)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        enabled = enabled,
                        role = Role.DropdownList,
                        onClick = { expanded = true },
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = if (enabled) scheme.onSurfaceVariant else colors.disabledContent,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Text(
                    text = selected ?: placeholder,
                    style = AiType.AnswerBody,
                    color = when {
                        !enabled -> colors.disabledContent
                        selected == null -> scheme.onSurfaceVariant.copy(alpha = 0.75f)
                        else -> scheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = if (enabled) scheme.onSurfaceVariant else colors.disabledContent,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(arrowRotation),
                )
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier
                    .width(if (triggerWidthPx > 0) menuWidth else 240.dp)
                    .background(scheme.surfaceContainer, RoundedCornerShape(18.dp))
                    .border(1.dp, colors.hairline, RoundedCornerShape(18.dp)),
                offset = DpOffset(x = 0.dp, y = 8.dp),
                shape = RoundedCornerShape(18.dp),
                containerColor = scheme.surfaceContainer,
                tonalElevation = 0.dp,
                shadowElevation = 8.dp,
                border = BorderStroke(1.dp, colors.hairline),
            ) {
                Column(modifier = Modifier.padding(6.dp)) {
                    options.forEachIndexed { index, option ->
                        val isSelected = index == selectedIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(AiRadius.Sm))
                                .background(
                                    if (isSelected) scheme.primaryContainer.copy(alpha = 0.70f) else Color.Transparent,
                                )
                                .clickable(role = Role.Button) {
                                    expanded = false
                                    onSelect(index)
                                }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = option,
                                style = AiType.AnswerBody.copy(
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                color = if (isSelected) scheme.onPrimaryContainer else scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = scheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 18.dp)
                .padding(start = 2.dp, top = 3.dp),
        ) {
            if (supportingText != null) {
                Text(
                    text = supportingText,
                    style = AiType.Caption,
                    color = if (isError) colors.danger else colors.neutral,
                )
            }
        }
    }
}

@Preview(name = "AiSelect · 浅色", showBackground = true, widthDp = 360)
@Composable
private fun AiSelectPreview() {
    PalmZZUTheme(darkMode = DarkMode.LIGHT) {
        Box(Modifier.padding(16.dp)) {
            AiSelect(
                options = listOf("自动", "始终浅色", "始终深色"),
                selectedIndex = 0,
                onSelect = {},
                label = "深浅模式",
                supportingText = "跟随系统时会随日落切换",
            )
        }
    }
}