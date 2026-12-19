package com.palmzzu.app.ui.components.ai

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.palmzzu.app.domain.DarkMode
import com.palmzzu.app.ui.components.auiSoftShadow
import com.palmzzu.app.ui.theme.AiDurations
import com.palmzzu.app.ui.theme.AiRadius
import com.palmzzu.app.ui.theme.AiSize
import com.palmzzu.app.ui.theme.AiType
import com.palmzzu.app.ui.theme.PalmZZUTheme
import com.palmzzu.app.ui.theme.rememberAiColors
import kotlinx.coroutines.delay
import androidx.compose.ui.text.TextStyle

enum class AiButtonVariant { Primary, Tonal, Secondary, Ghost, Danger }

enum class AiButtonSize(val height: Dp, val padH: Dp, val textStyle: TextStyle, val iconSize: Dp) {
    L(AiSize.ButtonL, AiSize.ButtonPadL, AiType.Button, 18.dp),
    M(AiSize.ButtonM, AiSize.ButtonPadM, AiType.ButtonM, 18.dp),
    S(AiSize.ButtonS, AiSize.ButtonPadS, AiType.ButtonM, 16.dp),
}

/**
 * DUI 主按钮：999 药丸，五种变体（Primary / Tonal / Secondary / Ghost / Danger）。
 *
 * - 视觉高度 L50 / M44 / S36，热区始终 ≥48dp；
 * - 按压 120ms 缩到 0.97 并用 AiPop 回弹；hover / press 叠色；键盘焦点有 2dp 主色环；
 * - loading 用静态 72° 开环 + 保留文案，按钮宽度不变（不闪、不无限转圈）；
 * - 禁用：onSurface@12% 容器 + onSurface@38% 内容。
 */
@Composable
fun AiButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: AiButtonVariant = AiButtonVariant.Primary,
    size: AiButtonSize = AiButtonSize.M,
    enabled: Boolean = true,
    loading: Boolean = false,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    shape: Shape = RoundedCornerShape(AiRadius.Pill),
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors()
    val dark = scheme.surface.luminance() < 0.5f
    val motion = rememberAiMotionScale()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val interactive = enabled && !loading

    val baseContainer: Color = when (variant) {
        AiButtonVariant.Primary -> scheme.primary
        AiButtonVariant.Tonal -> scheme.primaryContainer
        AiButtonVariant.Secondary -> scheme.surface.copy(alpha = 0.90f)
        AiButtonVariant.Ghost -> Color.Transparent
        AiButtonVariant.Danger -> scheme.errorContainer
    }
    val contentColor: Color = when {
        !enabled -> colors.disabledContent
        variant == AiButtonVariant.Primary -> scheme.onPrimary
        variant == AiButtonVariant.Tonal -> scheme.onPrimaryContainer
        variant == AiButtonVariant.Danger -> scheme.onErrorContainer
        variant == AiButtonVariant.Secondary -> scheme.onSurface
        else -> scheme.primary
    }
    val disabledContainer = colors.disabledContainer
    val overlayStrength = when {
        !interactive -> 0f
        pressed -> if (variant == AiButtonVariant.Primary) 0f else if (dark) 0.12f else 0.09f
        hovered -> if (variant == AiButtonVariant.Primary) 0f else if (dark) 0.08f else 0.05f
        else -> 0f
    }
    val animatedBase by animateColorAsState(
        targetValue = if (enabled) baseContainer else disabledContainer,
        animationSpec = aiTween(AiDurations.State, motion),
        label = "aiButtonBase",
    )
    val animatedOverlay by animateColorAsState(
        targetValue = scheme.onSurface.copy(alpha = overlayStrength),
        animationSpec = aiTween(AiDurations.State, motion),
        label = "aiButtonOverlay",
    )
    val primaryOverlay by animateColorAsState(
        targetValue = scheme.onPrimary.copy(
            alpha = when {
                !interactive -> 0f
                pressed -> 0.16f
                hovered -> 0.10f
                else -> 0f
            },
        ),
        animationSpec = aiTween(AiDurations.State, motion),
        label = "aiButtonPrimaryOverlay",
    )
    val borderModifier = when (variant) {
        AiButtonVariant.Secondary -> Modifier.border(
            width = 1.dp,
            color = if (enabled) scheme.outlineVariant.copy(alpha = 0.70f) else Color.Transparent,
            shape = shape,
        )
        AiButtonVariant.Danger -> Modifier.border(
            width = 1.dp,
            color = if (enabled) scheme.error.copy(alpha = 0.35f) else Color.Transparent,
            shape = shape,
        )
        else -> Modifier
    }
    val focusModifier = if (focused && interactive) {
        Modifier.border(2.dp, colors.focusRing, shape)
    } else {
        Modifier
    }
    val clickModifier = Modifier.clickable(
        interactionSource = interaction,
        indication = null,
        enabled = interactive,
        role = Role.Button,
        onClick = onClick,
    )
    Box(
        modifier = modifier
            .then(if (interactive && variant != AiButtonVariant.Ghost) Modifier.auiSoftShadow(AiRadius.Pill, dark) else Modifier)
            .aiPressScale(interaction, enabled = interactive)
            .defaultMinSize(minWidth = AiSize.Touch, minHeight = AiSize.Touch)
            .then(clickModifier),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(size.height)
                .clip(shape)
                .then(
                    if (variant == AiButtonVariant.Primary && enabled) {
                        Modifier.background(
                            Brush.linearGradient(
                                colors = listOf(
                                    lerp(scheme.primary, scheme.tertiary, 0.28f),
                                    scheme.primary,
                                ),
                            ),
                        )
                    } else {
                        Modifier.background(animatedBase)
                    },
                )
                .then(
                    if (variant == AiButtonVariant.Primary && enabled) {
                        Modifier.background(primaryOverlay)
                    } else {
                        Modifier.background(animatedOverlay)
                    },
                )
                .then(borderModifier)
                .then(focusModifier)
                .padding(horizontal = size.padH),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (loading) {
                AiStaticRing(
                    size = size.iconSize,
                    color = contentColor,
                    strokeWidth = 2.dp,
                )
            } else if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(size.iconSize),
                )
            }
            Text(
                text = text,
                style = size.textStyle,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!loading && trailingIcon != null) {
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(size.iconSize),
                )
            }
        }
    }
}

/**
 * 图标按钮：视觉 40dp 圆形，热区 48dp；默认 Ghost，选中态用 primaryContainer。
 * 也用于表单尾部清空、卡片更多等只有图标的操作。
 */
@Composable
fun AiIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    variant: AiButtonVariant = AiButtonVariant.Ghost,
    enabled: Boolean = true,
    loading: Boolean = false,
    selected: Boolean = false,
    size: Dp = AiSize.IconAction,
    content: (@Composable BoxScope.() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors()
    val motion = rememberAiMotionScale()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val interactive = enabled && !loading

    val baseContainer: Color = when {
        !enabled -> colors.disabledContainer
        selected -> scheme.primaryContainer
        variant == AiButtonVariant.Primary -> scheme.primary
        variant == AiButtonVariant.Tonal -> scheme.primaryContainer
        variant == AiButtonVariant.Secondary -> scheme.surface.copy(alpha = 0.90f)
        variant == AiButtonVariant.Danger -> scheme.errorContainer
        else -> Color.Transparent
    }
    val contentColor: Color = when {
        !enabled -> colors.disabledContent
        selected -> scheme.onPrimaryContainer
        variant == AiButtonVariant.Primary -> scheme.onPrimary
        variant == AiButtonVariant.Tonal -> scheme.onPrimaryContainer
        variant == AiButtonVariant.Danger -> scheme.onErrorContainer
        variant == AiButtonVariant.Secondary -> scheme.onSurface
        else -> scheme.onSurfaceVariant
    }
    val strength = when {
        !interactive -> 0f
        pressed -> if (variant == AiButtonVariant.Primary && !selected) 0f else if (selected) 0.10f else if (scheme.surface.luminance() < 0.5f) 0.12f else 0.09f
        hovered -> if (variant == AiButtonVariant.Primary && !selected) 0f else if (selected) 0.06f else if (scheme.surface.luminance() < 0.5f) 0.08f else 0.05f
        else -> 0f
    }
    val container by animateColorAsState(
        targetValue = baseContainer,
        animationSpec = aiTween(AiDurations.State, motion),
        label = "aiIconButtonContainer",
    )
    val overlay by animateColorAsState(
        targetValue = if (selected && interactive) {
            scheme.onPrimaryContainer.copy(alpha = strength)
        } else {
            scheme.onSurface.copy(alpha = strength)
        },
        animationSpec = aiTween(AiDurations.State, motion),
        label = "aiIconButtonOverlay",
    )
    val clickModifier = Modifier.clickable(
        interactionSource = interaction,
        indication = null,
        enabled = interactive,
        role = Role.Button,
        onClick = onClick,
    )
    Box(
        modifier = modifier
            .aiPressScale(interaction, enabled = interactive)
            .defaultMinSize(minWidth = AiSize.Touch, minHeight = AiSize.Touch)
            .then(clickModifier)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(container)
                .background(overlay)
                .then(
                    if (focused && interactive) {
                        Modifier.border(2.dp, colors.focusRing, CircleShape)
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            when {
                loading -> AiStaticRing(size = 18.dp, color = contentColor, strokeWidth = 2.dp)
                content != null -> content()
                icon != null -> Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(AiSize.IconGlyph),
                )
            }
        }
    }
}

/**
 * 复制按钮：点击把 [text] 写入剪贴板，图标 220ms 交叉切到勾，选中底色 primaryContainer 保留 600ms 后复原。
 * 空内容禁用；`onCopied` 可用来在页面级宿主挂 AiToast("已复制")。
 */
@Composable
fun AiCopyButton(
    text: String,
    modifier: Modifier = Modifier,
    contentDescription: String = "复制",
    onCopied: (() -> Unit)? = null,
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(600)
            copied = false
        }
    }
    AiIconButton(
        onClick = {
            if (text.isNotEmpty()) {
                clipboard.setText(AnnotatedString(text))
                copied = true
                onCopied?.invoke()
            }
        },
        contentDescription = if (copied) "已复制" else contentDescription,
        modifier = modifier,
        icon = if (copied) Icons.Filled.Check else Icons.Outlined.ContentCopy,
        enabled = text.isNotEmpty(),
        selected = copied,
    )
}

@Composable
private fun AiButtonSample() {
    val scheme = MaterialTheme.colorScheme
    androidx.compose.foundation.layout.Column(
        modifier = Modifier
            .background(scheme.background)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AiButton(text = "主要操作", onClick = {}, variant = AiButtonVariant.Primary, size = AiButtonSize.L)
        AiButton(text = "次要操作", onClick = {}, variant = AiButtonVariant.Tonal)
        AiButton(text = "描边操作", onClick = {}, variant = AiButtonVariant.Secondary)
        AiButton(text = "幽灵操作", onClick = {}, variant = AiButtonVariant.Ghost)
        AiButton(text = "危险操作", onClick = {}, variant = AiButtonVariant.Danger)
        AiButton(text = "保存中…", onClick = {}, loading = true)
        AiButton(text = "不可用", onClick = {}, enabled = false)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AiIconButton(onClick = {}, contentDescription = "更多", icon = Icons.Filled.Check)
            AiCopyButton(text = "示例文本")
        }
    }
}

@Preview(name = "AiButton · 浅色", showBackground = true, widthDp = 360)
@Composable
private fun AiButtonLightPreview() {
    PalmZZUTheme(darkMode = DarkMode.LIGHT) { AiButtonSample() }
}

@Preview(name = "AiButton · 深色", showBackground = true, widthDp = 360)
@Composable
private fun AiButtonDarkPreview() {
    PalmZZUTheme(darkMode = DarkMode.DARK) { AiButtonSample() }
}