package com.palmzzu.app.ui.homework

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.WebView
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 把图片写进**系统相册**（`Pictures/PalmZZU`），不是应用私有目录。
 *
 * 存私有目录等于没存：用户在相册里找不到，也就没法拿去提交作业或发给别人。
 * minSdk 31，走 MediaStore 不需要任何存储权限。
 */
internal suspend fun writeImageToGallery(
    context: Context,
    bytes: ByteArray,
    prefix: String,
): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "${prefix}_${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/PalmZZU")
            }
        }
        val uri: Uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@runCatching false
        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return@runCatching false
        true
    }.getOrDefault(false)
}

/** 把素材库里的某张照片另存一份到相册（提交作业时要用）。 */
internal suspend fun saveShotToGallery(context: Context, file: File, prefix: String): Boolean =
    withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext false
        writeImageToGallery(context, file.readBytes(), prefix)
    }

/**
 * 把 WebView 当前可见区域画成 Bitmap（调用方负责 recycle）。
 *
 * 用 `draw(canvas)` 而不是 `PixelCopy`：PixelCopy 只能截窗口区域，
 * 在 Compose 里还得自己算 WebView 在窗口中的偏移，出错时截到的是顶栏和底栏。
 * WebView 只在主线程绘制，因此这里切回 Main。
 */
internal suspend fun captureWebViewBitmap(webView: WebView): Bitmap? =
    withContext(Dispatchers.Main) {
        if (webView.width <= 0 || webView.height <= 0) return@withContext null
        runCatching {
            val target = Bitmap.createBitmap(webView.width, webView.height, Bitmap.Config.ARGB_8888)
            webView.draw(Canvas(target))
            target
        }.getOrNull()
    }

/** 把 WebView 当前可见区域画成 PNG 存进相册（「一键截图」菜单用）。 */
internal suspend fun captureWebViewToGallery(
    context: Context,
    webView: WebView,
    prefix: String = "PalmZZU_screen",
): Boolean {
    val bitmap = captureWebViewBitmap(webView) ?: return false
    return try {
        val bytes = withContext(Dispatchers.IO) {
            ByteArrayOutputStream().use { stream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                stream.toByteArray()
            }
        }
        writeImageToGallery(context, bytes, prefix)
    } finally {
        bitmap.recycle()
    }
}
