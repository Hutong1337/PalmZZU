package com.palmzzu.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.theme.AuiSize
import com.palmzzu.app.ui.theme.AuiSpacing
import com.palmzzu.app.ui.theme.PalmZZUTheme

/**
 * 设置开关行：整行可点，右侧是 34×20 的紧凑开关。
 *
 * 不用 M3 Switch（52×32）：样稿是更小的一档；整行 toggleable，
 * 触控高度仍保持 48dp，开关本身不再单独吃点击。
 */
@Composable
fun AuiSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AuiSize.Touch)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(vertical = AuiSpacing.Row),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val titleColor = if (enabled) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        }
        val subtitleColor = if (enabled) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = AuiType.RowTitle,
                color = titleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = AuiType.Meta,
                    color = subtitleColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        AuiSwitchIndicator(checked = checked, enabled = enabled)
    }
}

@Composable
private fun AuiSwitchIndicator(checked: Boolean, enabled: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val track = when {
        !enabled -> scheme.onSurface.copy(alpha = 0.12f)
        checked -> scheme.primary
        else -> scheme.outlineVariant.copy(alpha = 0.6f)
    }
    val thumb = when {
        !enabled -> scheme.surface.copy(alpha = 0.7f)
        checked -> scheme.onPrimary
        else -> scheme.surface
    }
    Box(
        modifier = Modifier
            .size(width = 34.dp, height = 20.dp)
            .clip(CircleShape)
            .background(track)
            .padding(2.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .size(16.dp)
                .clip(CircleShape)
                .background(thumb),
        )
    }
}

@Preview(name = "AuiSwitchRow · 浅色", showBackground = true)
@Composable
private fun AuiSwitchRowPreview() {
    PalmZZUTheme {
        Column(Modifier.padding(16.dp)) {
            AuiSwitchRow(
                title = "显示描述",
                subtitle = "关闭后列表只显示标题",
                checked = true,
                onCheckedChange = {},
            )
            AuiSwitchRow(
                title = "深色保留颜色",
                checked = false,
                onCheckedChange = {},
            )
        }
    }
}
