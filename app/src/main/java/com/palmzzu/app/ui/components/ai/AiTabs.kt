package com.palmzzu.app.ui.components.ai

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.palmzzu.app.domain.DarkMode
import com.palmzzu.app.ui.theme.AiDurations
import com.palmzzu.app.ui.theme.AiRadius
import com.palmzzu.app.ui.theme.AiType
import com.palmzzu.app.ui.theme.PalmZZUTheme
import com.palmzzu.app.ui.theme.rememberAiColors

/**
 * 下划线标签页：高 46、选中 15sp/600 / 未选 14sp/500，底部 3dp 指示条用
 * primary → tertiary 渐变；横滑时两端保留 16dp 内边距。
 * 语义为 Role.Tab；键盘 ←→/Home/End 由系统焦点遍历 + selectable 语义提供。
 */
@Composable
fun AiUnderlineTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (tabs.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors()
    val index = selectedIndex.coerceIn(0, tabs.lastIndex)
    val scrollState = rememberScrollState()
    Box(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEachIndexed { i, label ->
                val selected = i == index
                val interaction = remember(i) { MutableInteractionSource() }
                val focused by interaction.collectIsFocusedAsState()
                val textColor by animateColorAsState(
                    targetValue = when {
                        !enabled -> colors.disabledContent
                        selected -> scheme.onSurface
                        else -> scheme.onSurfaceVariant
                    },
                    animationSpec = aiTween(AiDurations.State, rememberAiMotionScale()),
                    label = "aiUnderlineTabColor",
                )
                Column(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 46.dp)
                        .clip(RoundedCornerShape(AiRadius.Xs))
                        .then(
                            if (focused && enabled) {
                                Modifier.background(colors.focusHalo)
                            } else {
                                Modifier
                            },
                        )
                        .selectable(
                            selected = selected,
                            interactionSource = interaction,
                            indication = null,
                            enabled = enabled,
                            role = Role.Tab,
                            onClick = { if (i != index) onSelect(i) },
                        )
                        .padding(horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = label,
                        style = if (selected) {
                            AiType.CardTitle
                        } else {
                            AiType.Body.copy(fontWeight = FontWeight.Medium)
                        },
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(5.dp))
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .widthIn(min = 24.dp)
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(AiRadius.Pill))
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(scheme.primary, scheme.tertiary),
                                    ),
                                ),
                        )
                    } else {
                        Spacer(Modifier.height(3.dp))
                    }
                }
            }
        }
    }
}

@Preview(name = "AiTabs · 浅色", showBackground = true, widthDp = 360)
@Composable
private fun AiTabsLightPreview() {
    PalmZZUTheme(darkMode = DarkMode.LIGHT) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AiUnderlineTabs(tabs = listOf("全部", "题目讲解", "易错点"), selectedIndex = 0, onSelect = {})
            AiPillTabs(tabs = listOf("全部", "错题", "收藏"), selectedIndex = 1, onSelect = {})
            AiSegmented(options = listOf("浅色", "深色"), selectedIndex = 1, onSelect = {})
        }
    }
}

@Preview(name = "AiTabs · 深色", showBackground = true, widthDp = 360)
@Composable
private fun AiTabsDarkPreview() {
    PalmZZUTheme(darkMode = DarkMode.DARK) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AiUnderlineTabs(tabs = listOf("全部", "题目讲解", "易错点"), selectedIndex = 0, onSelect = {})
            AiPillTabs(tabs = listOf("全部", "错题", "收藏"), selectedIndex = 1, onSelect = {})
            AiSegmented(options = listOf("浅色", "深色"), selectedIndex = 1, onSelect = {})
        }
    }
}