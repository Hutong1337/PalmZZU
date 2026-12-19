package com.palmzzu.app.data.homework

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 作业素材压缩：长边 1200px、JPEG q85。
 *
 * 这组参数来自 DeepSeek 实测（900–1200px 已能读对公式，再大只增加 tokens 与
 * 传输失败面）。压缩发生在**落盘时**而不是上传时：同一张图可能被上传两次
 * （重传、多题复用），没必要每次都重新编码。
 *
 * 用 [ImageDecoder] 而不是 BitmapFactory：它会自动按 EXIF 方向摆正 —— 相机竖拍
 * 的照片在 BitmapFactory 里是横的（这个坑照片上传类应用几乎都踩过）。
 */
object ImageCompressor {

    const val MAX_EDGE = 1_200
    const val QUALITY = 85

    data class Output(val bytes: ByteArray, val width: Int, val height: Int)

    fun compress(raw: ByteArray, maxEdge: Int = MAX_EDGE, quality: Int = QUALITY): Output {
        val bitmap = decode(raw, maxEdge)
            ?: throw IllegalArgumentException("图片无法解码，可能不是有效的照片")
        return try {
            encode(bitmap, quality)
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * Bitmap 直压重载：自动截题先在内存里拿到 Bitmap，直接缩放 + JPEG 编码，
     * 省掉「先压 PNG 再解码」的一次内存峰值。
     *
     * 不回收传入的 [bitmap]（调用方持有生命周期）；只在需要缩放时回收临时副本。
     */
    fun compress(
        bitmap: Bitmap,
        maxEdge: Int = MAX_EDGE,
        quality: Int = QUALITY,
    ): Output {
        require(maxEdge > 0) { "maxEdge 必须为正" }
        require(!bitmap.isRecycled) { "Bitmap 已回收" }
        val longEdge = max(bitmap.width, bitmap.height)
        var scaled: Bitmap? = null
        val target = if (longEdge > maxEdge) {
            val scale = maxEdge.toFloat() / longEdge
            val width = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
            val height = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(bitmap, width, height, true).also { scaled = it }
        } else {
            bitmap
        }
        return try {
            encode(target, quality)
        } finally {
            scaled?.recycle()
        }
    }

    private fun encode(bitmap: Bitmap, quality: Int): Output {
        val output = ByteArrayOutputStream(max(bitmap.byteCount / 4, 16 * 1024))
        val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)
        if (!ok) throw IllegalArgumentException("图片压缩失败")
        return Output(bytes = output.toByteArray(), width = bitmap.width, height = bitmap.height)
    }

    private fun decode(raw: ByteArray, maxEdge: Int): Bitmap? {
        val viaDecoder = runCatching {
            val source = ImageDecoder.createSource(ByteBuffer.wrap(raw))
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                // 硬件位图不能 compress()，必须强制软件分配。
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                // ImageInfo 只有 size（Size），没有 width/height 两个字段。
                val size = info.size
                val longEdge = max(size.width, size.height)
                if (longEdge > maxEdge) {
                    val scale = maxEdge.toFloat() / longEdge
                    decoder.setTargetSize(
                        (size.width * scale).roundToInt().coerceAtLeast(1),
                        (size.height * scale).roundToInt().coerceAtLeast(1),
                    )
                }
            }
        }.getOrNull()
        if (viaDecoder != null) return viaDecoder
        return decodeWithFactory(raw, maxEdge)
    }

    /** 兜底：极端格式下 ImageDecoder 会抛，BitmapFactory 至少能把图读出来（方向可能不正）。 */
    private fun decodeWithFactory(raw: ByteArray, maxEdge: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxEdge) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, options)
    }.getOrNull()
}
