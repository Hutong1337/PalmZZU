package com.palmzzu.app.ui.homework

import android.graphics.Bitmap
import android.webkit.WebView
import com.palmzzu.app.domain.homework.CaptureBlockReason
import com.palmzzu.app.domain.homework.CaptureDecision
import com.palmzzu.app.domain.homework.CaptureShot
import com.palmzzu.app.domain.homework.HomeworkPageCapturePolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 自动截题结果：失败只返回给 UI 的文案，不把异常抛到 Compose。 */
sealed interface QuestionCaptureResult {
    data class Success(val shot: CaptureShot) : QuestionCaptureResult
    data class Failure(val message: String) : QuestionCaptureResult
}

/**
 * 触发检查时截取当前作业页可见区，落盘为 `AUTO_QUESTION` 素材。
 *
 * 顺序：页面元数据校验（登录页/错误页/未布局）→ 主线程 WebView.draw →
 * 空白采样校验 → Bitmap 直压落盘 → 回收 Bitmap。全程不调用 WebView JS。
 */
internal suspend fun captureCurrentHomeworkQuestion(
    webView: WebView,
    url: String?,
    title: String?,
    pageError: String?,
    save: suspend (Bitmap) -> CaptureShot,
): QuestionCaptureResult {
    val (width, height) = withContext(Dispatchers.Main) {
        webView.width to webView.height
    }
    val precheck = HomeworkPageCapturePolicy.evaluate(
        url = url,
        title = title,
        pageError = pageError,
        width = width,
        height = height,
        nonBlankRatio = 1f,
    )
    if (precheck is CaptureDecision.Blocked) {
        return QuestionCaptureResult.Failure(precheck.reason.message)
    }

    val bitmap = captureWebViewBitmap(webView)
        ?: return QuestionCaptureResult.Failure(CaptureBlockReason.CAPTURE_FAILED.message)

    return try {
        val ratio = withContext(Dispatchers.Default) { sampleNonBlankRatio(bitmap) }
        val decision = HomeworkPageCapturePolicy.evaluate(
            url = url,
            title = title,
            pageError = pageError,
            width = width,
            height = height,
            nonBlankRatio = ratio,
        )
        if (decision is CaptureDecision.Blocked) {
            QuestionCaptureResult.Failure(decision.reason.message)
        } else {
            QuestionCaptureResult.Success(save(bitmap))
        }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Throwable) {
        QuestionCaptureResult.Failure(error.message ?: CaptureBlockReason.CAPTURE_FAILED.message)
    } finally {
        if (!bitmap.isRecycled) bitmap.recycle()
    }
}

/** 固定网格采样（最多 48×48），按非白/非透明像素占比判断是否空白页。 */
private fun sampleNonBlankRatio(bitmap: Bitmap): Float {
    val width = bitmap.width.coerceAtLeast(1)
    val height = bitmap.height.coerceAtLeast(1)
    val targetWidth = minOf(48, width)
    val targetHeight = minOf(48, height)
    val sample = Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, false)
    return try {
        val pixels = IntArray(targetWidth * targetHeight)
        sample.getPixels(pixels, 0, targetWidth, 0, 0, targetWidth, targetHeight)
        HomeworkPageCapturePolicy.nonBlankRatio(pixels)
    } finally {
        if (sample !== bitmap) sample.recycle()
    }
}