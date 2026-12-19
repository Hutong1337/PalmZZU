package com.palmzzu.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.components.ai.AiSwitchRow
import com.palmzzu.app.ui.theme.AuiSize
import com.palmzzu.app.ui.theme.AuiSpacing
import com.palmzzu.app.ui.theme.LocalDuiTheme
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
    if (LocalDuiTheme) {
        AiSwitchRow(
            title = title,
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            subtitle = subtitle,
            enabled = enabled,
        )
        return
    }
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
    val motionScale = LocalMotionScale.current
    val trackTarget = when {
        !enabled -> scheme.onSurface.copy(alpha = 0.12f)
        checked -> scheme.primary
        else -> scheme.outlineVariant.copy(alpha = 0.6f)
    }
    val thumbTarget = when {
        !enabled -> scheme.surface.copy(alpha = 0.7f)
        checked -> scheme.onPrimary
        else -> scheme.surface
    }
    val progress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = motionTween(160, motionScale),
        label = "switchThumb",
    )
    val track by animateColorAsState(trackTarget, motionTween(140, motionScale), label = "switchTrack")
    val thumb by animateColorAsState(thumbTarget, motionTween(140, motionScale), label = "switchThumbColor")
    Box(
        modifier = Modifier
            .size(width = 34.dp, height = 20.dp)
            .clip(CircleShape)
            .background(track),
    ) {
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .padding(start = 2.dp)
                .size(16.dp)
                .graphicsLayer { translationX = 14.dp.toPx() * progress }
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
