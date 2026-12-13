package com.palmzzu.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/**
 * 「掌灯」的签名元素：一枚带光晕的灯点。
 *
 * 它是整份设计的识别符号，不依赖具体配色；深浅色由主题角色色自动适配。
 * 目前用于赞助页 Hero，后续全局实装时可直接复用。
 */
@Composable
fun LampMark(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .size(46.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(scheme.surface.copy(alpha = 0.55f)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(26.dp)) {
            drawCircle(scheme.primary.copy(alpha = 0.16f), radius = size.minDimension / 2)
            drawCircle(scheme.primary.copy(alpha = 0.35f), radius = size.minDimension / 3.4f)
            drawCircle(scheme.primary, radius = 5.5.dp.toPx())
        }
    }
}
