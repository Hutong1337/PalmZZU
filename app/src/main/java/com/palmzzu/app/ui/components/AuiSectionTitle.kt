package com.palmzzu.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.theme.AiSpacing
import com.palmzzu.app.ui.theme.AiType
import com.palmzzu.app.ui.theme.AuiSpacing
import com.palmzzu.app.ui.theme.LocalDuiTheme
import com.palmzzu.app.ui.theme.PalmZZUTheme

@Composable
fun AuiSectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    if (LocalDuiTheme) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(top = 18.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = AiType.SectionTitle,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            trailing?.invoke()
        }
        return
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = AuiType.CardTitle,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

@Composable
fun AuiSectionCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(AuiSpacing.Card),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(AuiSpacing.Section),
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassCard(modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(contentPadding),
            verticalArrangement = verticalArrangement,
        ) {
            if (title != null) AuiSectionTitle(title, trailing = trailing)
            content()
        }
    }
}

@Preview(name = "AuiSectionCard · 浅色", showBackground = true)
@Composable
private fun AuiSectionCardPreview() {
    PalmZZUTheme {
        AuiSectionCard(
            title = "赞助用在哪儿",
            modifier = Modifier.padding(AuiSpacing.Page),
        ) {
            Text("国内镜像与带宽", style = AuiType.RowTitle)
            Text(
                "CNB 镜像仓的存储与下载流量",
                style = AuiType.Body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
