package com.palmzzu.app.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 掌灯的柔和外投影：多层递减透明圆角块叠出软边。
 *
 * 不用 BlurMaskFilter：模糊半径相对卡体太小，实心内部会透过半透明卡面探出，
 * 在密度屏上读成"背后还有一张卡"。多层环只在外侧递减，边缘自然。
 */
internal fun Modifier.auiSoftShadow(cornerRadius: Dp, dark: Boolean): Modifier = drawBehind {
    val r = cornerRadius.toPx()
    val maxExpand = 7.dp.toPx()
    val dy = 2.dp.toPx()
    val layers = 6
    val alpha = if (dark) 0.05f else 0.013f
    for (i in layers downTo 1) {
        val e = maxExpand * i / layers
        drawRoundRect(
            color = Color.Black.copy(alpha = alpha),
            topLeft = Offset(-e, -e + dy),
            size = Size(size.width + 2 * e, size.height + 2 * e),
            cornerRadius = CornerRadius(r + e, r + e),
        )
    }
}
