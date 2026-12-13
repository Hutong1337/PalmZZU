package com.palmzzu.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.theme.AuiSize
import com.palmzzu.app.ui.theme.PalmZZUTheme

/**
 * 自绘分段控件：hairline 底 + 3dp 内距 + 选中实底轻影。
 *
 * 不用 M3 SegmentedButton：后者的勾选/间距/高度与样稿差异大。
 */
@Composable
fun AuiSegmented(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val itemShape = RoundedCornerShape(8.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(scheme.outlineVariant.copy(alpha = 0.25f))
            .padding(3.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = AuiSize.Touch)
                    .then(
                        if (selected) {
                            Modifier.shadow(1.dp, itemShape, clip = false)
                        } else {
                            Modifier
                        },
                    )
                    .clip(itemShape)
                    .then(
                        if (selected) {
                            Modifier.background(scheme.surfaceContainerHighest)
                        } else {
                            Modifier
                        },
                    )
                    .selectable(
                        selected = selected,
                        onClick = { onSelect(index) },
                        role = Role.RadioButton,
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = AuiType.Meta,
                    color = if (selected) scheme.onSurface else scheme.onSurfaceVariant,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Preview(name = "AuiSegmented · 浅色", showBackground = true)
@Composable
private fun AuiSegmentedPreview() {
    PalmZZUTheme {
        AuiSegmented(
            options = listOf("标准", "紧凑"),
            selectedIndex = 0,
            onSelect = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}
