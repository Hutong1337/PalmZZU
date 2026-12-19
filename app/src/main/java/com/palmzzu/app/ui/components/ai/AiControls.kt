package com.palmzzu.app.ui.components.ai

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.palmzzu.app.domain.DarkMode
import com.palmzzu.app.ui.theme.AiDurations
import com.palmzzu.app.ui.theme.AiRadius
import com.palmzzu.app.ui.theme.AiSize
import com.palmzzu.app.ui.theme.AiSpacing
import com.palmzzu.app.ui.theme.AiType
import com.palmzzu.app.ui.theme.PalmZZUTheme
import com.palmzzu.app.ui.theme.rememberAiColors

/**
 * DUI 开关：轨道 44×26，滑块 20，内边 3，行程 18；按压时滑块横向拉伸到 24（只拉伸不弹跳）。
 * 整控件热区 ≥48dp；hover/focus/禁用/错误都有独立视觉。
 */
@Composable
fun AiSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isError: Boolean = false,
    contentDescription: String? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = AiSize.Touch, minHeight = AiSize.Touch)
            .toggleable(
                value = checked,
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        AiSwitchVisual(
            checked = checked,
            enabled = enabled,
            isError = isError,
            interaction = interaction,
        )
    }
}

/**
 * 设置行开关：整行可点（Role.Switch），最小高 56dp；标题 + 可选描述/错误提示。
 * 行内直接嵌 [AiSwitchVisual]（不再嵌套可点 Switch，避免双击切换）。
 */
@Composable
fun AiSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
    isError: Boolean = false,
    errorText: String? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(AiRadius.Md)
    val overlay = when {
        !enabled -> Color.Transparent
        pressed -> scheme.onSurface.copy(alpha = if (scheme.surface.luminance() < 0.5f) 0.12f else 0.09f)
        hovered -> scheme.onSurface.copy(alpha = if (scheme.surface.luminance() < 0.5f) 0.08f else 0.05f)
        focused -> colors.focusHalo
        else -> Color.Transparent
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(shape)
            .background(overlay)
            .then(if (focused) Modifier.border(2.dp, colors.focusRing, shape) else Modifier)
            .toggleable(
                value = checked,
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (leading != null) leading()
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = AiType.CardTitle,
                color = if (enabled) scheme.onSurface else colors.disabledContent,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = AiType.Meta,
                    color = if (enabled) scheme.onSurfaceVariant else colors.disabledContent,
                )
            }
            if (isError && errorText != null) {
                Text(
                    text = errorText,
                    style = AiType.Caption,
                    color = if (enabled) colors.danger else colors.disabledContent,
                )
            }
        }
        // 行本身已经是 toggleable，这里只画轨道，不再叠第二层点击语义。
        Box(modifier = Modifier.size(width = AiSize.SwitchTrackW, height = AiSize.Touch), contentAlignment = Alignment.Center) {
            AiSwitchVisual(checked = checked, enabled = enabled, isError = isError, interaction = interaction)
        }
    }
}

@Composable
private fun AiSwitchVisual(
    checked: Boolean,
    enabled: Boolean,
    isError: Boolean,
    interaction: MutableInteractionSource,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors()
    val motion = rememberAiMotionScale()
    val dark = scheme.surface.luminance() < 0.5f
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()

    val trackTarget = when {
        !enabled -> colors.disabledContainer
        checked -> scheme.primary
        else -> scheme.surfaceContainerHighest
    }
    val track by animateColorAsState(
        targetValue = trackTarget,
        animationSpec = aiTween(AiDurations.State, motion),
        label = "aiSwitchTrack",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            !enabled -> Color.Transparent
            isError -> colors.danger
            checked -> Color.Transparent
            focused -> colors.focusRing
            else -> scheme.outlineVariant.copy(alpha = 0.80f)
        },
        animationSpec = aiTween(AiDurations.State, motion),
        label = "aiSwitchBorder",
    )
    val borderWidth = when {
        isError -> 1.5.dp
        focused -> 2.dp
        else -> 1.dp
    }
    val thumbColor by animateColorAsState(
        targetValue = when {
            !enabled -> colors.disabledContent
            checked -> scheme.onPrimary
            else -> if (dark) scheme.onSurface else scheme.surface
        },
        animationSpec = aiTween(AiDurations.State, motion),
        label = "aiSwitchThumb",
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (pressed && enabled && motion > 0f) AiSize.SwitchStretch else AiSize.SwitchThumb,
        animationSpec = aiTween(AiDurations.Press, motion),
        label = "aiSwitchThumbW",
    )
    val travel = 38.dp - thumbWidth
    val thumbX by animateDpAsState(
        targetValue = if (checked) travel else 0.dp,
        animationSpec = aiTween(AiDurations.Move, motion),
        label = "aiSwitchThumbX",
    )
    val fillOverlay by animateColorAsState(
        targetValue = if (!enabled) Color.Transparent else scheme.onSurface.copy(
            alpha = if (pressed) 0.08f else if (hovered) 0.04f else 0f,
        ),
        animationSpec = aiTween(AiDurations.State, motion),
        label = "aiSwitchOverlay",
    )
    Box(
        modifier = Modifier
            .size(AiSize.SwitchTrackW, AiSize.SwitchTrackH),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(CircleShape)
                .background(track)
                .background(fillOverlay)
                .border(borderWidth, borderColor, CircleShape),
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = AiSize.SwitchInset)
                .offset(x = thumbX)
                .size(width = thumbWidth, height = AiSize.SwitchThumb)
                .clip(CircleShape)
                .background(thumbColor)
                .border(0.5.dp, scheme.onSurface.copy(alpha = 0.08f), CircleShape),
        )
    }
}

/**
 * 分段选择（2–4 项等分）：轨道 44 高、内边 4、圆角药丸、指示块 240ms EaseOut 滑动。
 * 语义为 Role.RadioButton；也用于「浅/深/跟随系统」等二选一设置。
 */
@Composable
fun AiSegmented(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    AiSlidingTabs(
        options = options,
        selectedIndex = selectedIndex,
        onSelect = onSelect,
        modifier = modifier,
        enabled = enabled,
        role = Role.RadioButton,
    )
}

/** 药丸标签页（高 44）：外观与 [AiSegmented] 同源，语义为 Role.Tab。 */
@Composable
fun AiPillTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    AiSlidingTabs(
        options = tabs,
        selectedIndex = selectedIndex,
        onSelect = onSelect,
        modifier = modifier,
        enabled = enabled,
        role = Role.Tab,
    )
}

@Composable
private fun AiSlidingTabs(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    role: Role,
) {
    if (options.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors()
    val motion = rememberAiMotionScale()
    val dark = scheme.surface.luminance() < 0.5f
    val shape = RoundedCornerShape(AiRadius.Pill)
    val index = selectedIndex.coerceIn(0, options.lastIndex)
    val trackFill = if (dark) scheme.surfaceContainerHigh.copy(alpha = 0.94f) else scheme.surfaceContainerHigh.copy(alpha = 0.82f)
    val trackBorder = codeBorder(scheme, dark)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(AiSize.Segment)
            .clip(shape)
            .background(trackFill)
            .border(1.dp, trackBorder, shape)
            .padding(AiSize.SegmentInset)
            .selectableGroup(),
    ) {
        val segWidth = maxWidth / options.size
        val indicatorX by animateDpAsState(
            targetValue = segWidth * index,
            animationSpec = aiTween(AiDurations.Move, motion),
            label = "aiSegmentIndicatorX",
        )
        Box(
            modifier = Modifier
                .offset(x = indicatorX)
                .width(segWidth)
                .fillMaxHeight()
                .clip(shape)
                .background(
                    if (enabled) scheme.primary else colors.disabledContainer,
                ),
        )
        Row(modifier = Modifier.matchParentSize()) {
            options.forEachIndexed { i, label ->
                val selected = i == index
                val interaction = remember(i) { MutableInteractionSource() }
                val focused by interaction.collectIsFocusedAsState()
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(shape)
                        .then(
                            if (focused && enabled) {
                                Modifier.border(2.dp, colors.focusRing, shape)
                            } else {
                                Modifier
                            },
                        )
                        .selectable(
                            selected = selected,
                            interactionSource = interaction,
                            indication = null,
                            enabled = enabled,
                            role = role,
                            onClick = { if (i != index) onSelect(i) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = AiType.ButtonM,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = when {
                            !enabled -> colors.disabledContent
                            selected -> scheme.onPrimary
                            else -> scheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }
            }
        }
    }
}

private fun codeBorder(
    scheme: androidx.compose.material3.ColorScheme,
    dark: Boolean,
): Color = if (dark) {
    scheme.outlineVariant.copy(alpha = 0.70f)
} else {
    scheme.outlineVariant.copy(alpha = 0.55f)
}

/**
 * 筛选 / 选择 Chip：视觉高 32、热区 48、999 药丸；未选 surface@0.90 + outlineVariant，
 * 选中 primaryContainer + 1dp primary + 14dp 勾；按压缩到 0.94。
 */
@Composable
fun AiChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    shape: Shape = RoundedCornerShape(AiRadius.Pill),
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors()
    val motion = rememberAiMotionScale()
    val dark = scheme.surface.luminance() < 0.5f
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()

    val base by animateColorAsState(
        targetValue = when {
            !enabled -> colors.disabledContainer
            selected -> scheme.primaryContainer
            else -> scheme.surface.copy(alpha = 0.90f)
        },
        animationSpec = aiTween(AiDurations.State, motion),
        label = "aiChipBase",
    )
    val strength = when {
        !enabled -> 0f
        pressed -> if (dark) 0.12f else 0.09f
        hovered -> if (dark) 0.08f else 0.05f
        else -> 0f
    }
    val fill by animateColorAsState(
        targetValue = if (enabled) {
            androidx.compose.ui.graphics.lerp(base, scheme.onSurface, strength)
        } else {
            base
        },
        animationSpec = aiTween(AiDurations.State, motion),
        label = "aiChipFill",
    )
    val contentColor = when {
        !enabled -> colors.disabledContent
        selected -> scheme.onPrimaryContainer
        else -> scheme.onSurfaceVariant
    }
    val borderWidth = if (selected) 1.dp else 0.5.dp
    val borderColor = when {
        !enabled -> Color.Transparent
        selected -> scheme.primary
        else -> scheme.outlineVariant.copy(alpha = 0.75f)
    }
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = AiSize.Touch, minHeight = AiSize.Touch)
            .clip(CircleShape)
            .then(
                if (focused && enabled) Modifier.border(2.dp, colors.focusRing, CircleShape) else Modifier,
            )
            .toggleable(
                value = selected,
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = { onClick() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(AiSize.Chip)
                .clip(shape)
                .background(fill)
                .border(borderWidth, borderColor, shape)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(14.dp),
                )
            } else if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = text,
                style = AiType.Meta,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AiControlsSample() {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(scheme.background)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AiSwitchRow(title = "显示解析步骤", subtitle = "在答案下方展开逐题讲解", checked = true, onCheckedChange = {})
        AiSwitchRow(title = "自动保存检查记录", checked = false, onCheckedChange = {}, isError = true, errorText = "存储空间不足")
        AiSwitch(checked = true, onCheckedChange = {}, contentDescription = "示例开关")
        AiSwitch(checked = false, onCheckedChange = {}, enabled = false)
        AiSegmented(options = listOf("浅色", "深色", "跟随系统"), selectedIndex = 0, onSelect = {})
        AiPillTabs(tabs = listOf("全部", "错题", "收藏"), selectedIndex = 1, onSelect = {})
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AiChip(text = "全部", selected = true, onClick = {})
            AiChip(text = "数学", selected = false, onClick = {})
            AiChip(text = "禁用", selected = false, onClick = {}, enabled = false)
        }
    }
}

@Preview(name = "AiControls · 浅色", showBackground = true, widthDp = 360)
@Composable
private fun AiControlsLightPreview() {
    PalmZZUTheme(darkMode = DarkMode.LIGHT) { AiControlsSample() }
}

@Preview(name = "AiControls · 深色", showBackground = true, widthDp = 360)
@Composable
private fun AiControlsDarkPreview() {
    PalmZZUTheme(darkMode = DarkMode.DARK) { AiControlsSample() }
}