package com.palmzzu.app.ui.components.ai

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.palmzzu.app.domain.DarkMode
import com.palmzzu.app.ui.theme.AiDurations
import com.palmzzu.app.ui.theme.AiRadius
import com.palmzzu.app.ui.theme.AiSize
import com.palmzzu.app.ui.theme.AiType
import com.palmzzu.app.ui.theme.PalmZZUTheme
import com.palmzzu.app.ui.theme.rememberAiColors

/**
 * DUI 输入框：标签在上（12/17/600），输入区高 52、圆角 12，填充 surfaceContainerLow@0.65 + 1dp outlineVariant。
 * 聚焦 1.5dp primary + 4dp halo；错误 1.5dp error + error@14% halo；禁用 onSurface@12% / 内容@38%。
 * 辅助槽始终占位 ≥18dp，出现/消失提示文案时布局不跳。
 */
@Composable
fun AiTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    supportingText: String? = null,
    isError: Boolean = false,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 6,
    leadingIcon: ImageVector? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors()
    val motion = rememberAiMotionScale()
    val dark = scheme.surface.luminance() < 0.5f
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(AiRadius.Sm)

    val container = when {
        !enabled -> colors.disabledContainer
        else -> scheme.surfaceContainerLow.copy(alpha = 0.65f)
    }
    val borderColor by animateColorAsState(
        targetValue = when {
            !enabled -> Color.Transparent
            isError -> colors.danger
            focused -> colors.focusRing
            else -> scheme.outlineVariant.copy(alpha = 0.80f)
        },
        animationSpec = aiTween(AiDurations.State, motion),
        label = "aiFieldBorder",
    )
    val haloColor = when {
        !enabled -> Color.Transparent
        isError -> colors.danger.copy(alpha = 0.14f)
        focused -> colors.focusHalo
        else -> Color.Transparent
    }
    val borderWidth = if (focused || isError) 1.5.dp else 1.dp
    val textColor = if (enabled) scheme.onSurface else colors.disabledContent
    val glyphColor = when {
        !enabled -> colors.disabledContent
        isError -> colors.danger
        else -> scheme.onSurfaceVariant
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
                .drawBehind {
                    if (haloColor != Color.Transparent) {
                        val expand = 3.dp.toPx()
                        drawRoundRect(
                            color = haloColor,
                            topLeft = Offset(-expand, -expand),
                            size = Size(size.width + expand * 2f, size.height + expand * 2f),
                            cornerRadius = CornerRadius(AiRadius.Sm.toPx() + expand, AiRadius.Sm.toPx() + expand),
                        )
                    }
                }
                .clip(shape)
                .background(container)
                .border(borderWidth, borderColor, shape)
                .padding(horizontal = 14.dp)
                .defaultMinSize(minHeight = AiSize.Input),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = glyphColor,
                        modifier = Modifier.size(18.dp),
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier.weight(1f),
                    enabled = enabled,
                    textStyle = AiType.AnswerBody.copy(color = textColor),
                    keyboardOptions = keyboardOptions,
                    singleLine = singleLine,
                    minLines = if (singleLine) 1 else minLines,
                    maxLines = maxLines,
                    visualTransformation = visualTransformation,
                    interactionSource = interaction,
                    cursorBrush = SolidColor(if (isError) colors.danger else scheme.primary),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (value.isEmpty() && placeholder != null) {
                                Text(
                                    text = placeholder,
                                    style = AiType.AnswerBody,
                                    color = if (enabled) scheme.onSurfaceVariant.copy(alpha = 0.75f) else colors.disabledContent,
                                    maxLines = maxLines,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                if (trailingIcon != null) {
                    Box(modifier = Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                        trailingIcon()
                    }
                }
            }
        }
        // 辅助槽常驻：没有文案也占 18dp，避免错误提示出现时整体跳动。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 18.dp)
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

/**
 * DUI 提示词输入框：圆角 16、surface 底、内边 14、15sp/24lh，高 96–240 自适应，
 * 右下角字数 n/4000（tnum），超限变 error 色。
 */
@Composable
fun AiPromptBox(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "输入你想问的问题…",
    maxChars: Int = 4000,
    enabled: Boolean = true,
    footerStart: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors()
    val motion = rememberAiMotionScale()
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(AiRadius.Md)
    val over = value.length > maxChars
    val borderColor by animateColorAsState(
        targetValue = when {
            !enabled -> Color.Transparent
            over -> colors.danger
            focused -> colors.focusRing
            else -> scheme.outlineVariant.copy(alpha = 0.75f)
        },
        animationSpec = aiTween(AiDurations.State, motion),
        label = "aiPromptBorder",
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (enabled) colors.heroFill.copy(alpha = 0.96f) else colors.disabledContainer)
            .border(if (focused || over) 1.5.dp else 1.dp, borderColor, shape)
            .padding(14.dp),
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp, max = AiSize.PromptMax - 40.dp),
            enabled = enabled,
            textStyle = AiType.PromptBody.copy(
                color = if (enabled) scheme.onSurface else colors.disabledContent,
            ),
            interactionSource = interaction,
            cursorBrush = SolidColor(if (over) colors.danger else scheme.primary),
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.TopStart) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = AiType.PromptBody,
                            color = if (enabled) scheme.onSurfaceVariant.copy(alpha = 0.75f) else colors.disabledContent,
                        )
                    }
                    innerTextField()
                }
            },
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(modifier = Modifier.weight(1f)) {
                if (footerStart != null) footerStart()
            }
            Text(
                text = "${value.length}/$maxChars",
                style = AiType.Caption.copy(fontFeatureSettings = "tnum"),
                color = when {
                    over -> colors.danger
                    !enabled -> colors.disabledContent
                    else -> colors.neutral
                },
            )
        }
    }
}

@Composable
private fun AiInputSample() {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(scheme.background)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AiTextField(
            value = "",
            onValueChange = {},
            label = "接口地址",
            placeholder = "https://api.example.com/v1",
        )
        AiTextField(
            value = "sk-xxxx",
            onValueChange = {},
            label = "API Key",
            supportingText = "密钥只保存在本机",
        )
        AiTextField(
            value = "无效内容",
            onValueChange = {},
            label = "模型名称",
            isError = true,
            supportingText = "模型名称不能为空",
        )
        AiTextField(
            value = "禁用状态",
            onValueChange = {},
            label = "已锁定",
            enabled = false,
        )
        AiPromptBox(value = "", onValueChange = {})
        AiPromptBox(value = "这是一段示例提示词。".repeat(4), onValueChange = {})
    }
}

@Preview(name = "AiInput · 浅色", showBackground = true, widthDp = 360, heightDp = 760)
@Composable
private fun AiInputLightPreview() {
    PalmZZUTheme(darkMode = DarkMode.LIGHT) { AiInputSample() }
}

@Preview(name = "AiInput · 深色", showBackground = true, widthDp = 360, heightDp = 760)
@Composable
private fun AiInputDarkPreview() {
    PalmZZUTheme(darkMode = DarkMode.DARK) { AiInputSample() }
}