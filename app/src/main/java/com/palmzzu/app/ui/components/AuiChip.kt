package com.palmzzu.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.components.ai.AiChip
import com.palmzzu.app.ui.components.dui.DuiStatTone
import com.palmzzu.app.ui.components.dui.DuiStatusChip
import com.palmzzu.app.ui.theme.AuiAlpha
import com.palmzzu.app.ui.theme.AuiSize
import com.palmzzu.app.ui.theme.LocalDuiTheme
import com.palmzzu.app.ui.theme.PalmZZUTheme

/**
 * 999 药丸。选中为实心 primary；未选中为近实底 + 0.5dp 描边。
 *
 * 外层做 48dp 触控区，内层保留样稿的紧凑视觉高度；点击指示裁成药丸。
 */
@Composable
fun AuiChip(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    selectable: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
) {
    if (LocalDuiTheme) {
        if (onClick != null) {
            AiChip(
                text = text,
                selected = selected,
                onClick = onClick,
                modifier = modifier,
            )
        } else {
            DuiStatusChip(
                text = text,
                modifier = modifier,
                tone = if (selected) DuiStatTone.Good else DuiStatTone.Neutral,
            )
        }
        return
    }
    val scheme = MaterialTheme.colorScheme
    val motionScale = LocalMotionScale.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val background = if (selected) scheme.primary else scheme.surface.copy(alpha = AuiAlpha.Card)
    val pressedBackground = if (selected) {
        scheme.primary.copy(alpha = 0.85f)
    } else {
        scheme.surface.copy(alpha = 0.75f)
    }
    val animatedBackground by animateColorAsState(
        targetValue = if (pressed) pressedBackground else background,
        animationSpec = motionTween(100, motionScale),
        label = "chipPressBackground",
    )
    val contentColor = if (selected) scheme.onPrimary else scheme.onSurfaceVariant
    val clickModifier = when {
        onClick == null -> Modifier
        selectable -> Modifier.selectable(
            selected = selected,
            interactionSource = interaction,
            indication = null,
            role = Role.RadioButton,
            onClick = onClick,
        )
        else -> Modifier.clickable(
            interactionSource = interaction,
            indication = null,
            role = Role.Button,
            onClick = onClick,
        )
    }
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = AuiSize.Touch)
            .clip(CircleShape)
            .then(clickModifier),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(animatedBackground)
                .then(
                    if (selected) {
                        Modifier
                    } else {
                        Modifier.border(
                            BorderStroke(
                                AuiSize.CardBorder,
                                scheme.outlineVariant.copy(alpha = AuiAlpha.Hairline),
                            ),
                            CircleShape,
                        )
                    },
                )
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            leading?.invoke()
            Text(
                text = text,
                style = AuiType.Meta,
                color = contentColor,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun AuiFilterChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AuiChip(
        text = text,
        selected = selected,
        onClick = onClick,
        selectable = true,
        modifier = modifier,
    )
}

@Preview(name = "AuiChip · 浅色", showBackground = true)
@Composable
private fun AuiChipPreview() {
    PalmZZUTheme {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AuiChip(text = "全部", selected = true, onClick = {})
            AuiChip(text = "仅看关注", onClick = {})
            AuiChip(text = "已完成")
        }
    }
}
