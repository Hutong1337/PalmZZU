package com.palmzzu.app.ui.schedule

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import com.palmzzu.app.ui.components.PhotoBackgroundLayers
import com.palmzzu.app.domain.UiPrefs

/**
 * 课表壁纸的图层。**画在外壳层**（而不是课表页内部）——
 * 这样它才能铺到顶部栏、周次条、网格，乃至底部导航栏的下面。
 *
 * 四层自下而上：
 *  ① 图片（浓淡 + 模糊）
 *  ② 底色遮罩：把照片统一压进主题色调，保证任何浓淡下正文都读得清
 *  ③ 顶/底渐变：顶部栏和周次条、底部导航栏那两条带子再多一点底色，
 *     文字就不用垫难看的实色块
 *  ④ 页面内容（由调用方叠在上面）
 */
@Composable
fun WallpaperLayers(image: ImageBitmap, prefs: UiPrefs) {
    PhotoBackgroundLayers(
        image = image,
        opacity = prefs.backgroundOpacity,
        blurDp = prefs.backgroundBlur,
        scrim = prefs.backgroundScrim,
    )
}
