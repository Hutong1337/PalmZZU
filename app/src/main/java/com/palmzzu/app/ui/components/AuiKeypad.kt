package com.palmzzu.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.palmzzu.app.ui.theme.AuiAlpha
import com.palmzzu.app.ui.theme.AuiRadius
import com.palmzzu.app.ui.theme.AuiSize
import com.palmzzu.app.ui.theme.PalmZZUTheme

private val AuiKeypadRows = listOf(
    listOf("1", "2", "3"),
    listOf("4", "5", "6"),
    listOf("7", "8", "9"),
    listOf(".", "0", "⌫"),
)

@Composable
fun AuiKeypad(
    onKey: (String) -> Unit,
    onBackspace: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(AuiRadius.Tile)
    val keyStyle = AuiType.PageTitle.copy(fontSize = 15.sp)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AuiKeypadRows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                row.forEach { key ->
                    val isBackspace = key == "⌫"
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = AuiSize.Touch)
                            .clip(shape)
                            .background(scheme.onSurface.copy(alpha = 0.06f))
                            .border(
                                0.5.dp,
                                scheme.outlineVariant.copy(alpha = AuiAlpha.Hairline),
                                shape,
                            )
                            .clickable(role = Role.Button) {
                                if (isBackspace) onBackspace() else onKey(key)
                            }
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isBackspace) {
                            Icon(
                                Icons.AutoMirrored.Filled.Backspace,
                                contentDescription = "退格",
                                tint = scheme.onSurface,
                                modifier = Modifier.size(AuiSize.IconAction),
                            )
                        } else {
                            Text(
                                text = key,
                                style = keyStyle,
                                color = scheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(name = "AuiKeypad · 浅色", showBackground = true)
@Composable
private fun AuiKeypadPreview() {
    PalmZZUTheme {
        AuiKeypad(
            onKey = {},
            onBackspace = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}
