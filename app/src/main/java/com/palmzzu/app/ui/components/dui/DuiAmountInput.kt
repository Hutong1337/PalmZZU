package com.palmzzu.app.ui.components.dui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.palmzzu.app.ui.theme.AiRadius
import com.palmzzu.app.ui.theme.AiSize
import com.palmzzu.app.ui.theme.AiType
import com.palmzzu.app.ui.theme.rememberAiColors

private val AmountPattern = Regex("^\\d{0,8}(\\.\\d{0,2})?$")

/** 记一笔大金额输入：¥ 前缀 + tnum 大数字 + 就地错误提示。 */
@Composable
fun DuiAmountInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "0.00",
    isError: Boolean = false,
    errorText: String? = null,
    supportingText: String? = null,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors(minCardAlpha = 0.88f)
    val focused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(AiRadius.Md)
    val borderColor = when {
        isError -> scheme.error
        focused -> scheme.primary
        else -> colors.hairlineStrong
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 72.dp)
                .clip(shape)
                .background(colors.sunkenFill)
                .border(if (focused || isError) 1.5.dp else 1.dp, borderColor, shape)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "¥",
                style = AiType.Amount.copy(fontSize = 18.sp, lineHeight = 24.sp),
                color = scheme.onSurfaceVariant,
            )
            BasicTextField(
                value = value,
                onValueChange = { raw ->
                    val normalized = raw.replace('。', '.')
                    if (normalized.isEmpty() || AmountPattern.matches(normalized)) {
                        onValueChange(normalized)
                    }
                },
                modifier = Modifier.weight(1f),
                enabled = enabled,
                singleLine = true,
                textStyle = AiType.Amount.copy(fontSize = 36.sp, lineHeight = 44.sp).copy(
                    color = if (enabled) scheme.onSurface else colors.disabledContent,
                ),
                cursorBrush = SolidColor(scheme.primary),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Done,
                ),
                interactionSource = interactionSource,
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) {
                            Text(
                                text = placeholder,
                                style = AiType.Amount.copy(fontSize = 36.sp, lineHeight = 44.sp),
                                color = scheme.onSurfaceVariant.copy(alpha = 0.55f),
                            )
                        }
                        inner()
                    }
                },
            )
        }
        val helper = when {
            isError && !errorText.isNullOrBlank() -> errorText
            !supportingText.isNullOrBlank() -> supportingText
            else -> null
        }
        if (helper != null) {
            Text(
                text = helper,
                style = AiType.Caption,
                color = if (isError) scheme.error else scheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 6.dp),
            )
        }
    }
}