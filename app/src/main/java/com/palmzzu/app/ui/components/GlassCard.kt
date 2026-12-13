package com.palmzzu.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.palmzzu.app.ui.theme.AuiAlpha
import com.palmzzu.app.ui.theme.AuiRadius
import com.palmzzu.app.ui.theme.AuiSize

/**
 * 全应用统一的「玻璃卡」容器 —— 今天页/更多页/电费/校园卡等所有功能块的底座。
 *
 * 配方沿袭悬浮胶囊 dock（那里是 "重一档"），但 fill 在 0.33.0-rc2 修成**近实底**：
 * rc1 曾用 surface@0.6 直叠在页底上——半透明叠同色底 = 卡面色与页面底一致，
 * 存在感只剩灰描边+影环，读作"凹陷的暗框"；而更多页因为内部 ListItem 自带
 * 不透明 surface 底，天然是"实底白卡+描边"，恰好成为用户认可的那套观感。
 * 所以现在把 fill 提到近实（@0.92），所有页面一张脸；"真透"留给将来的透明方案。
 *
 *  · 0.5dp outlineVariant 细描边 —— 轻浮片的边界，替代实底色块的对撞；
 *  · 1dp 窄软影 —— 比 dock 的 6dp 更轻（卡片多而密，影子重了会成片灰晕）。
 */
/**
 * 全局卡片底色不透明度（外观设置里可调）。
 *
 * 用 CompositionLocal 而不是给每个调用点加参数：卡片散落在十几个页面里，
 * 只在 AppNav 顶层下发一次，所有卡片同时跟随，不会漏。
 */
val LocalCardAlpha = compositionLocalOf { 1f }

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    // 底色用 Box 手绘，不再走 Surface：Surface 带透明度时会叠一层 elevation 染色，
    // 卡片内部会出现一块比边缘更亮的矩形（用户反馈的"白块"）。
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val alpha = LocalCardAlpha.current.coerceIn(0.35f, 1f)
    val shape = RoundedCornerShape(AuiRadius.Card)
    // 深色保持用户 alpha 直出，浅色再叠 0.92 的近实底：深色卡面本来就暗，
    // 再压透明度会与壁纸糊在一起，这是 AUI-0 验收记录里的明确豁免。
    val fill = if (isDark) {
        MaterialTheme.colorScheme.surface.copy(alpha = alpha)
    } else {
        MaterialTheme.colorScheme.surface.copy(alpha = AuiAlpha.Card * alpha)
    }
    // 用 Box 手绘底色，不用 Surface：Surface 在深色/带透明度时会叠一层
    // elevation 染色，卡片内部会出现一块比边缘更亮的矩形（用户反馈的"白块"）。
    Box(
        modifier = modifier
            .shadow(elevation = 1.dp, shape = shape, clip = false)
            .clip(shape)
            .background(fill, shape)
            .border(
                width = AuiSize.CardBorder,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(
                            alpha = if (isDark) AuiAlpha.CardHighlightDark else AuiAlpha.CardHighlight,
                        ),
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = AuiAlpha.Hairline),
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = AuiAlpha.Hairline),
                    ),
                ),
                shape = shape,
            ),
    ) {
        content()
    }
}
