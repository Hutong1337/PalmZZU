package com.palmzzu.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.theme.AuiSize
import com.palmzzu.app.ui.theme.PalmZZUTheme

@Composable
fun <T> AuiColorSwatchGrid(
    items: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    color: (T) -> Color,
    modifier: Modifier = Modifier,
    columns: Int = 5,
) {
    val scheme = MaterialTheme.colorScheme
    val safeColumns = columns.coerceAtLeast(1)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.chunked(safeColumns).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rowItems.forEach { item ->
                    val isSelected = item == selected
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = AuiSize.Touch)
                            .clip(RoundedCornerShape(12.dp))
                            .selectable(
                                selected = isSelected,
                                role = Role.RadioButton,
                                onClick = { onSelect(item) },
                            )
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                            if (isSelected) {
                                Box(
                                    Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .border(3.5.dp, scheme.primary, CircleShape),
                                )
                                Box(
                                    Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .border(2.dp, scheme.surface, CircleShape),
                                )
                            }
                            Box(
                                Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(color(item))
                                    .border(
                                        0.5.dp,
                                        scheme.outlineVariant.copy(alpha = 0.5f),
                                        CircleShape,
                                    ),
                            )
                        }
                        Text(
                            text = label(item),
                            style = AuiType.Micro,
                            color = if (isSelected) scheme.onSurface else scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                repeat(safeColumns - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Preview(name = "AuiColorSwatchGrid · 浅色", showBackground = true)
@Composable
private fun AuiColorSwatchGridPreview() {
    PalmZZUTheme {
        val scheme = MaterialTheme.colorScheme
        AuiColorSwatchGrid(
            items = listOf("动态", "紫", "蓝", "青", "绿", "琥珀"),
            selected = "青",
            onSelect = {},
            label = { it },
            color = { name ->
                when (name) {
                    "动态" -> scheme.primary
                    "紫" -> scheme.tertiary
                    "蓝" -> scheme.secondary
                    "青" -> scheme.primary
                    "绿" -> scheme.secondary
                    else -> scheme.tertiary
                }
            },
            modifier = Modifier.padding(16.dp),
        )
    }
}
