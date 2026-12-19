package com.palmzzu.app.ui.components.dui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.palmzzu.app.ui.components.ai.AiCard
import com.palmzzu.app.ui.theme.AiRadius
import com.palmzzu.app.ui.theme.AiType
import com.palmzzu.app.ui.theme.rememberAiColors

enum class DuiStatTone { Good, Caution, Danger, Neutral }

@Composable
fun DuiStatusChip(
    text: String,
    modifier: Modifier = Modifier,
    tone: DuiStatTone = DuiStatTone.Neutral,
) {
    val scheme = MaterialTheme.colorScheme
    val container: Color
    val content: Color
    when (tone) {
        DuiStatTone.Good -> {
            container = scheme.primaryContainer
            content = scheme.onPrimaryContainer
        }
        DuiStatTone.Caution -> {
            container = scheme.tertiaryContainer
            content = scheme.onTertiaryContainer
        }
        DuiStatTone.Danger -> {
            container = scheme.errorContainer
            content = scheme.onErrorContainer
        }
        DuiStatTone.Neutral -> {
            container = scheme.surfaceVariant
            content = scheme.onSurfaceVariant
        }
    }
    Text(
        text = text,
        modifier = modifier
            .clip(RoundedCornerShape(AiRadius.Pill))
            .background(container)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        style = AiType.Label.copy(fontWeight = FontWeight.SemiBold),
        color = content,
        maxLines = 1,
    )
}

/** 课表课程块：14dp 圆角、容器色、两行课程名 + 一行教室。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DuiCourseBlock(
    courseName: String,
    room: String,
    containerColor: Color,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    conflict: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    minHeight: Dp = 48.dp,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    val contentColor = when (containerColor) {
        scheme.primaryContainer -> scheme.onPrimaryContainer
        scheme.secondaryContainer -> scheme.onSecondaryContainer
        scheme.tertiaryContainer -> scheme.onTertiaryContainer
        else -> scheme.onSurfaceVariant
    }
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = minHeight)
            .clip(shape)
            .background(containerColor)
            .then(if (active) Modifier.border(1.dp, scheme.primary, shape) else Modifier)
            .then(
                if (onClick != null) {
                    Modifier.combinedClickable(
                        interactionSource = interaction,
                        indication = null,
                        onClick = onClick,
                        onLongClick = onLongClick,
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 6.dp, vertical = 5.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = courseName,
                style = AiType.RowTitle.copy(fontSize = 12.5.sp, lineHeight = 16.sp),
                color = contentColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (room.isNotBlank()) {
                Text(
                    text = room,
                    style = AiType.Caption.copy(fontSize = 10.5.sp, lineHeight = 14.sp),
                    color = contentColor.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (active) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(scheme.primary),
            )
        } else if (conflict) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(scheme.error)
                    .border(1.dp, scheme.surface, CircleShape),
            )
        }
    }
}

@Composable
fun DuiDateHeader(
    title: String,
    totalText: String,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = AiType.Meta.copy(fontWeight = FontWeight.SemiBold),
            color = scheme.onSurface,
        )
        Text(
            text = totalText,
            style = AiType.Meta.copy(fontFeatureSettings = "tnum"),
            color = scheme.onSurfaceVariant,
        )
    }
}

/** 流水/校园卡交易行：64dp，支持多选与长按；分隔线从文字起点缩进。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DuiTxnRow(
    title: String,
    subtitle: String,
    amountText: String,
    income: Boolean,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconTone: DuiIconTone = DuiIconTone.Primary,
    selected: Boolean = false,
    selectionMode: Boolean = false,
    showDivider: Boolean = true,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors(minCardAlpha = 0.88f)
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(AiRadius.Md)
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 64.dp)
                .clip(shape)
                .background(if (selected) scheme.primaryContainer else Color.Transparent)
                .then(
                    if (onClick != null) {
                        Modifier.combinedClickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = onClick,
                            onLongClick = onLongClick,
                        )
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectionMode) {
                val selectedShape = CircleShape
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(selectedShape)
                        .background(if (selected) scheme.primary else Color.Transparent)
                        .border(1.5.dp, if (selected) scheme.primary else colors.hairlineStrong, selectedShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = scheme.onPrimary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
            } else {
                DuiIconTile(icon = icon, tone = iconTone, modifier = Modifier.size(36.dp))
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = AiType.RowTitle,
                    color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = AiType.Caption.copy(fontSize = 11.5.sp, lineHeight = 15.sp),
                    color = if (selected) scheme.onPrimaryContainer.copy(alpha = 0.78f) else scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = amountText,
                style = AiType.RowTitle.copy(
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = when {
                    selected -> scheme.onPrimaryContainer
                    income -> scheme.primary
                    else -> scheme.onSurface
                },
                maxLines = 1,
            )
        }
        if (showDivider) {
            Box(
                modifier = Modifier
                    .padding(start = if (selectionMode) 48.dp else 60.dp, end = 12.dp)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.hairline),
            )
        }
    }
}

@Composable
fun DuiRoomRow(
    roomName: String,
    statusText: String,
    available: Boolean,
    capacityText: String,
    modifier: Modifier = Modifier,
    equipment: List<String> = emptyList(),
    onClick: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    AiCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = roomName,
                style = AiType.AmountSm.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold),
                color = scheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            DuiStatusChip(
                text = statusText,
                tone = if (available) DuiStatTone.Good else DuiStatTone.Neutral,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = capacityText,
                style = AiType.Meta,
                color = scheme.onSurfaceVariant,
            )
            if (equipment.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = equipment.joinToString(" · "),
                    style = AiType.Caption,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 电费等双列统计卡：标题 + 状态 chip + 大数字 + 单位 + 可选底部内容。 */
@Composable
fun DuiStatCard(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    unit: String = "",
    statusText: String? = null,
    tone: DuiStatTone = DuiStatTone.Neutral,
    icon: ImageVector? = null,
    content: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    AiCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                DuiIconTile(icon = icon, size = 30.dp, tone = DuiIconTone.Primary)
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = title,
                style = AiType.Meta.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (statusText != null) DuiStatusChip(text = statusText, tone = tone)
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                style = AiType.Amount,
                color = scheme.onSurface,
                maxLines = 1,
            )
            if (unit.isNotBlank()) {
                Spacer(Modifier.width(4.dp))
                Text(
                    text = unit,
                    style = AiType.Meta,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
        if (content != null) content()
    }
}