package com.palmzzu.app.ui.components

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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/**
 * 赞助者签名卡：1dp 渐变描边 + 一道静态微光 + 略深阴影。
 *
 * 全应用只有赞助者中心用一张，所以不追求通用性；但卡片底色仍尊重
 * [LocalCardAlpha]，只是把下限抬到 0.85，保证身份与到期日始终可读。
 */
@Composable
fun SponsorLightCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.background.luminance() < 0.5f
    val shape = RoundedCornerShape(20.dp)
    val inner = RoundedCornerShape(19.dp)
    val fillAlpha = maxOf(0.85f, LocalCardAlpha.current.coerceIn(0.35f, 1f))

    Box(
        modifier = modifier
            .shadow(if (isDark) 12.dp else 8.dp, shape)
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
        Box(
            Modifier
                .fillMaxWidth()
                .clip(inner)
                .background(scheme.surface.copy(alpha = fillAlpha)),
        ) {
            // 一道从左上向右下的静态微光，只在签名卡出现
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isDark) 0.10f else 0.18f),
                                Color.Transparent,
                            ),
                            start = Offset.Zero,
                            end = Offset(1000f, 1000f),
                        ),
                    ),
            )
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
        }
    }
}
