package com.palmzzu.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.palmzzu.app.ui.theme.AuiRadius
import com.palmzzu.app.ui.theme.PalmZZUTheme

@Composable
fun AuiDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        AuiDialogCard(modifier = modifier, content = content)
    }
}

@Composable
fun AuiDialogCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier
            .padding(horizontal = 24.dp)
            .widthIn(max = 280.dp)
            .fillMaxWidth(),
        shape = RoundedCornerShape(AuiRadius.Dialog),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 12.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
            content = content,
        )
    }
}

@Preview(name = "AuiDialogCard · 浅色", showBackground = true)
@Composable
private fun AuiDialogCardPreview() {
    PalmZZUTheme {
        AuiDialogCard {
            Text("发现新版本", style = AuiType.CardTitle)
            Text(
                "v1.1.19 → v1.2.10",
                style = AuiType.Meta,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}
