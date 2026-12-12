package com.palmzzu.app.ui.homework

import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 选择器里的缩略图缓存：24 张足够（一题最多 9 张，翻两题就换一批）。 */
private val thumbnails = LruCache<String, ImageBitmap>(24)

/**
 * 按需解码缩略图（IO 线程，解码结果进 LRU）。
 *
 * 用 [ImageDecoder] 是为了按 EXIF 方向摆正：竖拍照片用 BitmapFactory 解出来是横的，
 * 在选择器里会让人以为拍错了图。sizePx 是目标像素边长（dp 换算后传入）。
 */
@Composable
fun rememberShotThumbnail(file: File?, sizePx: Int): ImageBitmap? {
    if (file == null || sizePx <= 0) return null
    val key = "${file.absolutePath}@$sizePx"
    // 用 remember(key) 而不是 produceState(initialValue = ...)：
    // produceState 内部的 remember 没有键，换文件时状态对象不变，
    // 里面的 `if (value == null)` 会看到上一张图的位图 → 直接跳过解码，
    // 表现就是"换图后预览还是旧图"（第一次上传因为初始为 null 才正常）。
    val state = remember(key) { mutableStateOf(thumbnails.get(key)) }
    LaunchedEffect(key) {
        if (state.value == null) {
            val decoded = withContext(Dispatchers.IO) { decode(file, sizePx) }
            if (decoded != null) thumbnails.put(key, decoded)
            state.value = decoded
        }
    }
    return state.value
}

private fun decode(file: File, targetPx: Int): ImageBitmap? {
    if (!file.exists()) return null
    val viaDecoder = runCatching {
        val source = ImageDecoder.createSource(file)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            // ImageInfo 只有 size（Size），没有 width/height 两个字段。
            val size = info.size
            val longEdge = max(size.width, size.height)
            if (longEdge > targetPx) {
                val scale = targetPx.toFloat() / longEdge
                decoder.setTargetSize(
                    (size.width * scale).roundToInt().coerceAtLeast(1),
                    (size.height * scale).roundToInt().coerceAtLeast(1),
                )
            }
        }.asImageBitmap()
    }.getOrNull()
    if (viaDecoder != null) return viaDecoder

    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0) return@runCatching null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= targetPx) {
            sample *= 2
        }
        BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )?.asImageBitmap()
    }.getOrNull()
}
