package com.palmzzu.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.components.ai.AiButton
import com.palmzzu.app.ui.components.ai.AiButtonSize
import com.palmzzu.app.ui.components.ai.AiButtonVariant
import com.palmzzu.app.ui.components.ai.AiEmptyState
import com.palmzzu.app.ui.components.ai.AiErrorCard
import com.palmzzu.app.ui.components.ai.AiMarkPool
import com.palmzzu.app.ui.components.dui.DuiRing72
import com.palmzzu.app.ui.theme.AiRadius
import com.palmzzu.app.ui.theme.AuiSpacing
import com.palmzzu.app.ui.theme.LocalDuiTheme
import com.palmzzu.app.ui.theme.PalmZZUTheme

@Composable
fun AuiEmptyState(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Filled.Info,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    description: String? = null,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    if (LocalDuiTheme) {
        AiEmptyState(
            title = title,
            modifier = modifier,
            description = description,
            compact = true,
            mark = {
                AiMarkPool(size = 72.dp, shape = androidx.compose.foundation.shape.RoundedCornerShape(AiRadius.Card)) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp),
                    )
                }
            },
            action = if (actionText != null && onAction != null) {
                {
                    AiButton(
                        text = actionText,
                        onClick = onAction,
                        variant = AiButtonVariant.Tonal,
                        size = AiButtonSize.M,
                    )
                }
            } else {
                null
            },
        )
        return
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(AuiSpacing.Card),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(34.dp),
        )
        Text(
            text = title,
            style = AuiType.RowTitle,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        if (description != null) {
            Text(
                text = description,
                style = AuiType.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (actionText != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(actionText, style = AuiType.Button)
            }
        }
    }
}

@Composable
fun AuiLoading(
    modifier: Modifier = Modifier,
    message: String? = null,
) {
    if (LocalDuiTheme) {
        Column(
            modifier = modifier.fillMaxWidth().padding(AuiSpacing.Card),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DuiRing72(size = 24.dp)
            if (message != null) {
                Text(
                    text = message,
                    style = com.palmzzu.app.ui.theme.AiType.Meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        return
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(AuiSpacing.Card),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(24.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.primary,
        )
        if (message != null) {
            Text(
                text = message,
                style = AuiType.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun AuiError(
    modifier: Modifier = Modifier,
    title: String = "加载失败",
    message: String? = null,
    onRetry: (() -> Unit)? = null,
) {
    if (LocalDuiTheme) {
        AiErrorCard(
            title = title,
            message = message.orEmpty(),
            modifier = modifier,
            primaryLabel = if (onRetry != null) "重试" else null,
            onPrimary = onRetry,
            compact = true,
        )
        return
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(AuiSpacing.Card),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            Icons.Filled.Warning,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(34.dp),
        )
        Text(
            text = title,
            style = AuiType.RowTitle,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        if (message != null) {
            Text(
                text = message,
                style = AuiType.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (onRetry != null) {
            TextButton(onClick = onRetry) {
                Text("重试", style = AuiType.Button)
            }
        }
    }
}

@Preview(name = "AuiStateViews · 浅色", showBackground = true)
@Composable
private fun AuiStateViewsPreview() {
    PalmZZUTheme {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            AuiEmptyState(
                title = "还没有预约记录",
                description = "去图书馆页选座后，这里会显示预约状态。",
            )
            AuiLoading(message = "正在加载…")
            AuiError(
                title = "没有拿到数据",
                message = "检查网络后重试。",
                onRetry = {},
            )
        }
    }
}
