package com.palmzzu.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 参照卡（赞助者签名卡）的通用版本：渐变描边 + 近实底 + 顶部微光 + 柔和外投影。
 *
 * 用于原来直接铺纯色容器的卡片/弹窗（未登录卡、超支/节俭卡、平台选择框），
 * 只替换材质，文字与排版仍由调用方决定。
 */
@Composable
fun AuiGlassPanel(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(20.dp),
    contentPadding: Dp = 18.dp,
    /** 非空时用该色作卡面底色（如超支的浅红/红），仍保留描边与微光 */
    container: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.background.luminance() < 0.5f
    val alpha = LocalCardAlpha.current.coerceIn(0.35f, 1f)
    val fillAlpha = maxOf(0.92f, alpha)
    Box(
        modifier = modifier
            .auiSoftShadow(20.dp, isDark)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        scheme.primary.copy(alpha = 0.55f),
                        scheme.primary.copy(alpha = 0.10f),
                        scheme.outlineVariant,
                    ),
                ),
            )
            .padding(1.dp),
    ) {
        val fillColor = container ?: scheme.surface
        Box(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(fillColor.copy(alpha = if (container != null) maxOf(0.92f, fillAlpha) else fillAlpha)),
        ) {
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isDark) 0.10f else 0.18f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )
            Column(
                modifier = Modifier.padding(contentPadding),
                content = content,
            )
        }
    }
}
