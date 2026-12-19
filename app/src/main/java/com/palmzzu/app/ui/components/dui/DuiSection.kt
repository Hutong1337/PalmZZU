package com.palmzzu.app.ui.components.dui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.components.ai.AiButton
import com.palmzzu.app.ui.components.ai.AiButtonSize
import com.palmzzu.app.ui.components.ai.AiButtonVariant
import com.palmzzu.app.ui.theme.AiSize
import com.palmzzu.app.ui.theme.AiSpacing
import com.palmzzu.app.ui.theme.AiType

/** 全站 DUI 页面容器：透明底露出全局背景，顶栏由各页传入。 */
@Composable
fun DuiPage(
    topBar: @Composable () -> Unit = {},
    modifier: Modifier = Modifier,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        topBar = topBar,
    ) { inner -> content(inner) }
}

/** 页面内容的居中宽度约束：手机 16/24dp 边距，大屏最大 720/960dp。 */
@Composable
fun DuiCentered(
    modifier: Modifier = Modifier,
    maxWidth: Dp = AiSize.ContentWide,
    horizontalPadding: Dp = AiSpacing.Page,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = maxWidth)
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(horizontal = horizontalPadding),
            content = content,
        )
    }
}

@Composable
fun DuiSectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 18.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = text,
            style = AiType.SectionTitle,
            color = MaterialTheme.colorScheme.primary,
        )
        if (actionLabel != null && onAction != null) {
            AiButton(
                text = actionLabel,
                onClick = onAction,
                variant = AiButtonVariant.Ghost,
                size = AiButtonSize.S,
            )
        }
    }
}

@Composable
fun DuiSection(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        DuiSectionTitle(text = title, actionLabel = actionLabel, onAction = onAction)
        content()
    }
}