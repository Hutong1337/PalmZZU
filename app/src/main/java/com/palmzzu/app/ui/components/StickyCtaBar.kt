package com.palmzzu.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp

/**
 * 通用底部操作条：近实底 + 顶部渐隐。
 *
 * 由调用方决定里面放主按钮/次按钮；掌灯赞助页先在用，后续全局页面可复用。
 * 注意：Scaffold 已经处理系统栏内边距，这里不再重复 navigationBarsPadding。
 */
@Composable
fun StickyCtaBar(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to scheme.surface.copy(alpha = 0f),
                    0.38f to scheme.surface.copy(alpha = 0.96f),
                    1f to scheme.surface.copy(alpha = 0.96f),
                ),
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}
