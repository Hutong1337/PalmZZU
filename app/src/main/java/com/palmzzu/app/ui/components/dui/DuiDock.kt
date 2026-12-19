package com.palmzzu.app.ui.components.dui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.palmzzu.app.ui.components.ai.aiTween
import com.palmzzu.app.ui.components.ai.rememberAiMotionScale
import com.palmzzu.app.ui.components.auiSoftShadow
import com.palmzzu.app.ui.theme.AiDurations
import com.palmzzu.app.ui.theme.AiRadius
import com.palmzzu.app.ui.theme.AiSize
import com.palmzzu.app.ui.theme.rememberAiColors

data class DuiDockItem(
    val label: String,
    val icon: ImageVector,
    val outlinedIcon: ImageVector,
    val contentDescription: String,
    val badge: Boolean = false,
)

/** DUI-2.0 全站悬浮底栏：62dp 胶囊，静态棱镜边，选中药丸 180ms 位移，不做液体回弹。 */
@Composable
fun DuiDock(
    items: List<DuiDockItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    showLabels: Boolean = true,
    enabled: Boolean = true,
) {
    if (items.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors(minCardAlpha = 0.88f)
    val dark = scheme.surface.luminance() < 0.5f
    val motion = rememberAiMotionScale()
    val shape = RoundedCornerShape(AiRadius.Pill)
    val safeIndex = selectedIndex.coerceIn(0, items.lastIndex)

    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        BoxWithConstraints(
            modifier = Modifier
                .widthIn(max = AiSize.DockMax)
                .fillMaxWidth()
                .height(AiSize.Dock),
            contentAlignment = Alignment.Center,
        ) {
            val itemWidth = if (items.isNotEmpty()) (maxWidth - 8.dp) / items.size else 0.dp
            val indicatorX by animateDpAsState(
                targetValue = 4.dp + itemWidth * safeIndex,
                animationSpec = aiTween(180, motion),
                label = "duiDockIndicator",
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(AiSize.Dock)
                    .auiSoftShadow(AiRadius.Pill, dark)
                    .clip(shape)
                    .background(colors.heroFill)
                    .border(1.dp, Brush.linearGradient(colors.rimSoft), shape),
            ) {
                Box(
                    modifier = Modifier
                        .offset(x = indicatorX)
                        .padding(top = 8.dp)
                        .width(itemWidth)
                        .height(46.dp)
                        .clip(RoundedCornerShape(AiRadius.Pill))
                        .background(scheme.primaryContainer)
                        .border(
                            width = 1.dp,
                            brush = Brush.linearGradient(
                                listOf(
                                    scheme.primary.copy(alpha = 0.70f),
                                    scheme.tertiary.copy(alpha = 0.45f),
                                    scheme.outlineVariant.copy(alpha = 0.50f),
                                ),
                            ),
                            shape = RoundedCornerShape(AiRadius.Pill),
                        ),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(AiSize.Dock)
                        .padding(4.dp)
                        .selectableGroup(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items.forEachIndexed { index, item ->
                        val selected = index == safeIndex
                        val interaction = remember(item) { MutableInteractionSource() }
                        val hovered by interaction.collectIsHoveredAsState()
                        val pressed by interaction.collectIsPressedAsState()
                        val focused by interaction.collectIsFocusedAsState()
                        val overlay = when {
                            pressed -> colors.pressOverlay
                            hovered -> colors.hoverOverlay
                            else -> Color.Transparent
                        }
                        val iconTint by animateColorAsState(
                            targetValue = if (selected) scheme.primary else scheme.onSurfaceVariant,
                            animationSpec = aiTween(AiDurations.State, motion),
                            label = "duiDockIcon",
                        )
                        val labelTint by animateColorAsState(
                            targetValue = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                            animationSpec = aiTween(AiDurations.State, motion),
                            label = "duiDockLabel",
                        )
                        val desc = buildString {
                            append(item.contentDescription)
                            if (selected) append("，已选中")
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(18.dp))
                                .background(overlay)
                                .then(
                                    if (focused) {
                                        Modifier.border(2.dp, colors.focusRing, RoundedCornerShape(18.dp))
                                    } else {
                                        Modifier
                                    },
                                )
                                .selectable(
                                    selected = selected,
                                    enabled = enabled,
                                    role = Role.Tab,
                                    interactionSource = interaction,
                                    indication = null,
                                    onClick = { onSelect(index) },
                                )
                                .semantics { contentDescription = desc },
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                            ) {
                                Box {
                                    Icon(
                                        imageVector = if (selected) item.icon else item.outlinedIcon,
                                        contentDescription = null,
                                        tint = iconTint,
                                        modifier = Modifier
                                            .size(22.dp)
                                            .graphicsLayer {
                                                val target = if (selected) 1.08f else 1f
                                                scaleX = target
                                                scaleY = target
                                            },
                                    )
                                    if (item.badge) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .offset(x = 3.dp, y = (-2).dp)
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(scheme.surface)
                                                .padding(1.5.dp)
                                                .clip(CircleShape)
                                                .background(scheme.error),
                                        )
                                    }
                                }
                                if (showLabels) {
                                    Text(
                                        text = item.label,
                                        style = androidx.compose.ui.text.TextStyle(
                                            fontSize = 10.5.sp,
                                            lineHeight = 13.sp,
                                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                        ),
                                        color = labelTint,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}