package com.palmzzu.app.ui.homework

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.dp
import com.palmzzu.app.R

/**
 * 「检查一下」悬浮球图标。
 *
 * 图标源文件是 `检查一下悬浮窗图标方案/svg/check-{light,dark}-detail-normal.svg`。
 * 为避免小尺寸下 Compose Canvas 直接描边/渐变产生的锯齿和发虚，这里改用按密度
 * 预渲染的高分辨率无损 WebP（72dp 母版，覆盖 88dp 球 × 0.80 的最大显示尺寸），
 * 由 Compose 用 [FilterQuality.High] 缩小绘制。
 */
@Composable
fun CheckIcon(
    light: Boolean,
    sizeDp: Float,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    Image(
        bitmap = ImageBitmap.imageResource(checkIconResource(light)),
        contentDescription = contentDescription,
        modifier = modifier.size(sizeDp.dp),
        contentScale = ContentScale.Fit,
        filterQuality = FilterQuality.High,
    )
}

internal fun checkIconUsesLight(luminance: Float): Boolean = luminance > 0.45f

@DrawableRes
internal fun checkIconResource(light: Boolean): Int =
    if (light) R.drawable.check_icon_light else R.drawable.check_icon_dark