package com.palmzzu.app.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.palmzzu.app.R
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 首页 / 流水 / 作业系统 / 更多 四个页面的统一背景。
 *
 * 两种来源：
 *  · **内置织纹壁纸**：按「深浅色 × 横竖屏」选一张。内置只提供 1080×2400（竖）与
 *    2670×1200（横）两种规格；分辨率和宽高比对不上的机型一律按竖屏那张加载，
 *    这样至少不会拉伸变形（背景是按等比铺满裁切的）。
 *  · **用户自定义图**：复制一份进应用私有目录，不记相册 URI —— 原图被删、
 *    换机之后背景会静默变白板。
 *
 * 课表背景仍走 [com.palmzzu.app.ui.schedule.ScheduleBackground]，两者互不影响。
 */
object AppBackground {

    private const val FILE_NAME = "app_bg_custom.jpg"

    /** 自定义图统一缩到这个宽度：够 2K 屏铺满，又不至于吃掉几十兆内存 */
    private const val MAX_WIDTH = 1600

    @Volatile
    private var cache: Pair<Int, ImageBitmap>? = null

    fun file(context: Context): File = File(context.filesDir, FILE_NAME)

    fun exists(context: Context): Boolean = file(context).exists()

    fun save(context: Context, bitmap: Bitmap): Boolean = runCatching {
        val scaled = scaleDown(bitmap, MAX_WIDTH)
        FileOutputStream(file(context)).use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        cache = null
        true
    }.getOrDefault(false)

    fun clear(context: Context) {
        runCatching { file(context).delete() }
        cache = null
    }

    fun load(context: Context, version: Int): ImageBitmap? {
        cache?.let { (cachedVersion, image) -> if (cachedVersion == version) return image }
        val target = file(context)
        if (!target.exists()) return null
        val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
        val bitmap = runCatching { BitmapFactory.decodeFile(target.absolutePath, options) }
            .getOrNull() ?: return null
        val image = bitmap.asImageBitmap()
        cache = version to image
        return image
    }

    /**
     * 内置背景按「深浅 + 横竖」选。
     *
     * 分辨率这一层刻意不做像素级匹配：内置只有两种规格，真正决定构图的是横竖；
     * 屏幕比例接近 20:9 的直接对应，其余（平板、折叠屏、超长屏）统一用竖屏那张，
     * 靠 ContentScale.Crop 裁掉多余部分，不会出现拉伸。
     */
    fun builtInResId(dark: Boolean, landscape: Boolean): Int = when {
        landscape && dark -> R.drawable.app_bg_dark_landscape
        landscape -> R.drawable.app_bg_light_landscape
        dark -> R.drawable.app_bg_dark_portrait
        else -> R.drawable.app_bg_light_portrait
    }

    private fun scaleDown(src: Bitmap, maxWidth: Int): Bitmap {
        if (src.width <= maxWidth) return src
        val height = (src.height.toFloat() * maxWidth / src.width).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, maxWidth, height, true)
    }
}

/** 已加载背景的来源标记：自定义图（resId = 0）或某一张内置图 */
private data class LoadedAppBackground(
    val custom: Boolean,
    val resId: Int,
    val image: ImageBitmap,
)

/**
 * 组合式读取统一背景。
 *
 * - [path] 为 null → 内置图（按深浅/横竖选）；
 * - 自定义图缺失（被清理过）时也回落到内置图，而不是留一块白。
 *
 * 状态只按「path + version」记忆：切深浅/转屏时旧的位图先留在屏幕上，
 * 新图在 IO 解码完成后原地替换，背景层不会先变空再出图（闪断）。
 * 已经加载出自定义图时，fallbackId 变化（切深浅/转屏）不再重读自定义图。
 */
@Composable
fun rememberAppBackground(
    path: String?,
    version: Int,
    dark: Boolean,
): ImageBitmap? {
    val context = LocalContext.current
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val fallbackId = AppBackground.builtInResId(dark = dark, landscape = landscape)
    // 不用 produceState：Lint 的 ProduceStateDoesNotAssignValue 在这个写法上会误报
    // （producer 里确实赋了 value，检测器仍判"未赋值"，直接把 lintDebug 打断）。
    // remember(keys) + LaunchedEffect 等价，且换键时会重建状态。
    val imageKey = listOf<Any?>(path, version)
    val state = remember(imageKey) { mutableStateOf<LoadedAppBackground?>(null) }
    LaunchedEffect(imageKey, fallbackId) {
        val current = state.value
        if (current?.custom == true) return@LaunchedEffect
        if (path != null) {
            val custom = withContext(Dispatchers.IO) { AppBackground.load(context, version) }
            if (custom != null) {
                state.value = LoadedAppBackground(custom = true, resId = 0, image = custom)
                return@LaunchedEffect
            }
        }
        if (current != null && !current.custom && current.resId == fallbackId) return@LaunchedEffect
        val fallback = withContext(Dispatchers.IO) { decodeResource(context, fallbackId) } ?: return@LaunchedEffect
        state.value = LoadedAppBackground(custom = false, resId = fallbackId, image = fallback)
    }
    return state.value?.image
}

private fun decodeResource(context: Context, id: Int): ImageBitmap? = runCatching {
    val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
    BitmapFactory.decodeResource(context.resources, id, options)?.asImageBitmap()
}.getOrNull()
