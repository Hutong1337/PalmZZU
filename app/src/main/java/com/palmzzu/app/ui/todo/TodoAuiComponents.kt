package com.palmzzu.app.ui.todo

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.theme.AuiRadius

/**
 * 仅给 AUI-1.0 / AUI-2.0 皮肤使用的旧版控件实现。
 *
 * DUI 主题不会进入这个文件；DUI 分支统一走 ui/components/ai 与 ui/components/dui 下的组件。
 * 单独拆文件是为了让新任务的 DUI 路径保持「零 M3 裸控件」。
 */
@Composable
internal fun TodoAuiTextField(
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
    maxLines: Int = if (singleLine) 1 else 4,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        isError = isError,
        singleLine = singleLine,
        minLines = minLines,
        maxLines = maxLines,
        label = label?.let { text -> { Text(text = text) } },
        placeholder = placeholder?.let { text -> { Text(text = text) } },
        supportingText = supportingText?.let { text -> { Text(text = text) } },
        shape = RoundedCornerShape(12.dp),
        textStyle = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
internal fun TodoAuiButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: TodoButtonStyle = TodoButtonStyle.Primary,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val shown = if (loading) "处理中…" else text
    val effectiveEnabled = enabled && !loading
    val padding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
    val shape = RoundedCornerShape(AuiRadius.Button)
    when (style) {
        TodoButtonStyle.Primary -> Button(
            onClick = onClick,
            modifier = modifier.defaultMinSize(minHeight = 48.dp),
            enabled = effectiveEnabled,
            shape = shape,
            contentPadding = padding,
        ) {
            Text(text = shown, style = AuiType.Button)
        }

        TodoButtonStyle.Secondary -> OutlinedButton(
            onClick = onClick,
            modifier = modifier.defaultMinSize(minHeight = 48.dp),
            enabled = effectiveEnabled,
            shape = shape,
            contentPadding = padding,
        ) {
            Text(text = shown, style = AuiType.Button)
        }

        TodoButtonStyle.Ghost -> TextButton(
            onClick = onClick,
            modifier = modifier.defaultMinSize(minHeight = 48.dp),
            enabled = effectiveEnabled,
            shape = shape,
            contentPadding = padding,
        ) {
            Text(text = shown, style = AuiType.Button)
        }

        TodoButtonStyle.Danger -> Button(
            onClick = onClick,
            modifier = modifier.defaultMinSize(minHeight = 48.dp),
            enabled = effectiveEnabled,
            shape = shape,
            contentPadding = padding,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ),
        ) {
            Text(text = shown, style = AuiType.Button)
        }
    }
}

@Composable
internal fun TodoAuiIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(48.dp),
        enabled = enabled,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
            },
            modifier = Modifier.size(22.dp),
        )
    }
}