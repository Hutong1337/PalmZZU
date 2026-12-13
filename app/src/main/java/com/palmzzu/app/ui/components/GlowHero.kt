package com.palmzzu.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp

/**
 * 掌灯 Hero：primaryContainer 纯色 + 两枚低透明光斑。
 *
 * 刻意不用多色 container 线性渐变：部分种子色下 onPrimaryContainer 对比度不稳。
 * 深浅色只调整光斑强度，文字始终落在容器角色色上。
 */
@Composable
fun GlowHero(
    dark: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(scheme.primaryContainer),
    ) {
        Canvas(Modifier.matchParentSize()) {
            drawCircle(
                color = scheme.primary.copy(alpha = if (dark) 0.22f else 0.14f),
                radius = size.minDimension * 0.55f,
                center = Offset(size.width * 0.98f, size.height * -0.05f),
            )
            drawCircle(
                color = scheme.tertiary.copy(alpha = if (dark) 0.24f else 0.16f),
                radius = size.minDimension * 0.40f,
                center = Offset(size.width * 0.02f, size.height * 1.02f),
            )
        }
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}
