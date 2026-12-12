package com.palmzzu.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

/**
 * 照片类背景的通用图层：**统一背景**与**课表壁纸**共用一套配方。
 *
 * 四层自下而上：
 *  ① 图片（浓淡 + 模糊）
 *  ② 底色遮罩：把照片压进主题色调，保证任何浓淡下正文都读得清
 *  ③ 顶/底渐变：顶部栏与底部导航栏那两条带子再多一点底色，文字不用垫实色块
 *  ④ 页面内容（由调用方叠在上面）
 */
@Composable
fun PhotoBackgroundLayers(
    image: ImageBitmap,
    opacity: Float,
    blurDp: Float,
    scrim: Float,
) {
    Box(Modifier.fillMaxSize()) {
        Image(
            bitmap = image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alpha = opacity.coerceIn(0f, 1f),
            modifier = Modifier
                .fillMaxSize()
                // 稍微放大：模糊会把边缘算成半透明，放大后这圈虚边就跑到屏幕外了
                .graphicsLayer {
                    scaleX = 1.06f
                    scaleY = 1.06f
                }
                // 模糊的是静态底图，不是滚动内容，不会掉帧
                .then(
                    if (blurDp > 0f) {
                        Modifier.blur(radius = blurDp.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                    } else {
                        Modifier
                    },
                ),
        )

        val surface = MaterialTheme.colorScheme.surface
        if (scrim > 0f) {
            Box(Modifier.fillMaxSize().background(surface.copy(alpha = scrim.coerceIn(0f, 0.95f))))
        }

        // 顶部（状态栏 + 顶部栏）
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to surface.copy(alpha = 0.55f),
                        0.28f to Color.Transparent,
                    ),
                ),
        )
        // 底部（导航栏那一条）
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.72f to Color.Transparent,
                        1f to surface.copy(alpha = 0.6f),
                    ),
                ),
        )
    }
}
