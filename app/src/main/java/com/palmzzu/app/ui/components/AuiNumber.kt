package com.palmzzu.app.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.theme.PalmZZUTheme

@Composable
fun AuiNumber(
    value: String,
    modifier: Modifier = Modifier,
    style: TextStyle = AuiType.Amount,
    suffix: String? = null,
    color: Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(modifier) {
        Text(
            text = value,
            style = numberStyle(style),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.alignByBaseline(),
        )
        if (suffix != null) {
            Text(
                text = suffix,
                style = AuiType.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier
                    .alignByBaseline()
                    .padding(start = 4.dp),
            )
        }
    }
}

@Preview(name = "AuiNumber · 浅色", showBackground = true)
@Composable
private fun AuiNumberPreview() {
    PalmZZUTheme {
        AuiNumber(
            value = "¥1,286.40",
            suffix = "本月",
            modifier = Modifier.padding(16.dp),
        )
    }
}
