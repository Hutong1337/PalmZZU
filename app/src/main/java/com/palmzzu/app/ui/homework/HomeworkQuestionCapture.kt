package com.palmzzu.app.ui.homework

import android.graphics.Bitmap
import android.webkit.WebView
import com.palmzzu.app.domain.homework.CaptureBlockReason
import com.palmzzu.app.domain.homework.CaptureDecision
import com.palmzzu.app.domain.homework.CaptureShot
import com.palmzzu.app.domain.homework.HomeworkPageCapturePolicy
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** 自动截题结果：失败只返回给 UI 的文案，不把异常抛到 Compose。 */
sealed interface QuestionCaptureResult {
    data class Success(val shot: CaptureShot) : QuestionCaptureResult
    data class Failure(val message: String) : QuestionCaptureResult
}

/**
 * 选择题截图结果：
 * - [CropReady] 携带整屏截图和页面 DOM 给出的建议选区（可能为空），交给框选层让用户核对/调整；
 *   不直接裁切送 AI，避免一屏多题时模型默默答错另一道题。
 * - [Failure] 只是给 UI 的文案。
 */
internal sealed interface ChoiceCaptureResult {
    data class CropReady(
        val bitmap: Bitmap,
        val suggestedRect: NormalizedCropRect? = null,
    ) : ChoiceCaptureResult
    data class Failure(val message: String) : ChoiceCaptureResult
}

/** 归一化选区（0..1，相对 WebView 截图宽高）。 */
internal data class NormalizedCropRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)

    fun hasUsableSize(): Boolean = width >= MIN_WIDTH && height >= MIN_HEIGHT

    companion object {
        const val MIN_WIDTH = 0.12f
        const val MIN_HEIGHT = 0.06f
        val DefaultFallback = NormalizedCropRect(0.04f, 0.08f, 0.96f, 0.58f)
    }
}

internal data class PixelBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
}

private const val CHOICE_RECT_QUERY_TIMEOUT_MS = 650L

/**
 * 选择题模式截图：
 * 抓当前 WebView 可见区整屏图，并让页面 DOM 给出当前屏幕内某个完整选择题的建议选区；
 * 无论是否取到建议选区都交给 [ChoiceCropOverlay] 让用户核对/拖动后确认，只提交框内单题。
 * 返回 [ChoiceCaptureResult.CropReady] 时，Bitmap 所有权移交给调用方负责回收。
 */
internal suspend fun captureChoiceQuestion(
    webView: WebView,
    url: String?,
    title: String?,
    pageError: String?,
    examHint: Boolean = false,
    /** true 时询问 DOM 给出自动建议选区；手动截取模式传 false，完全交给用户框选。 */
    autoFrame: Boolean = true,
): ChoiceCaptureResult {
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
        examHint = examHint,
    )
    if (precheck is CaptureDecision.Blocked) {
        return ChoiceCaptureResult.Failure(precheck.reason.message)
    }

    val autoRect = if (autoFrame) queryVisibleChoiceRect(webView) else null
    val bitmap = captureWebViewBitmap(webView)
        ?: return ChoiceCaptureResult.Failure(CaptureBlockReason.CAPTURE_FAILED.message)

    try {
        val ratio = withContext(Dispatchers.Default) { sampleNonBlankRatio(bitmap) }
        val decision = HomeworkPageCapturePolicy.evaluate(
            url = url,
            title = title,
            pageError = pageError,
            width = width,
            height = height,
            nonBlankRatio = ratio,
            examHint = examHint,
        )
        if (decision is CaptureDecision.Blocked) {
            bitmap.recycle()
            return ChoiceCaptureResult.Failure(decision.reason.message)
        }
        return ChoiceCaptureResult.CropReady(
            bitmap = bitmap,
            suggestedRect = autoRect?.takeIf { it.hasUsableSize() },
        )
    } catch (cancel: CancellationException) {
        if (!bitmap.isRecycled) bitmap.recycle()
        throw cancel
    } catch (error: Throwable) {
        if (!bitmap.isRecycled) bitmap.recycle()
        return ChoiceCaptureResult.Failure(error.message ?: CaptureBlockReason.CAPTURE_FAILED.message)
    }
}

/** 询问页面 DOM：当前视口内第一道完整可见的选择题题块（返回 CSV，找不到返回空串）。 */
private suspend fun queryVisibleChoiceRect(webView: WebView): NormalizedCropRect? {
    val raw = withContext(Dispatchers.Main) {
        withTimeoutOrNull(CHOICE_RECT_QUERY_TIMEOUT_MS) {
            suspendCancellableCoroutine<String?> { continuation ->
                try {
                    webView.evaluateJavascript(JS_FIND_VISIBLE_CHOICE_QUESTION) { value ->
                        if (continuation.isActive) continuation.resume(value)
                    }
                } catch (error: Throwable) {
                    if (continuation.isActive) continuation.resume(null)
                }
            }
        }
    }
    return parseChoiceRectJs(raw)
}

/**
 * 解析 `JS_FIND_VISIBLE_CHOICE_QUESTION` 的返回值：`l,t,r,b,vw,vh`（CSS px）。
 * 支持 evaluateJavascript 的 JSON 字符串包装（带引号/转义）。
 */
internal fun parseChoiceRectJs(raw: String?): NormalizedCropRect? {
    val text = decodeJsString(raw) ?: return null
    val parts = text.split(',')
    if (parts.size != 6) return null
    val values = parts.map { it.trim().toFloatOrNull() ?: return null }
    if (values.any { !it.isFinite() }) return null
    val left = values[0]
    val top = values[1]
    val right = values[2]
    val bottom = values[3]
    val vw = values[4]
    val vh = values[5]
    if (vw <= 0f || vh <= 0f) return null
    if (right <= left || bottom <= top) return null
    val rect = NormalizedCropRect(
        left = (left / vw).coerceIn(0f, 1f),
        top = (top / vh).coerceIn(0f, 1f),
        right = (right / vw).coerceIn(0f, 1f),
        bottom = (bottom / vh).coerceIn(0f, 1f),
    )
    return rect.takeIf { it.hasUsableSize() }
}

private fun decodeJsString(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    val trimmed = raw.trim()
    if (trimmed == "null") return null
    if (!trimmed.startsWith("\"")) return trimmed
    if (trimmed.length < 2 || !trimmed.endsWith("\"")) return null
    val body = trimmed.substring(1, trimmed.length - 1)
    if ('\\' !in body) return body
    val out = StringBuilder(body.length)
    var index = 0
    while (index < body.length) {
        val ch = body[index++]
        if (ch != '\\') {
            out.append(ch)
            continue
        }
        if (index >= body.length) return null
        when (val escaped = body[index++]) {
            '"' -> out.append('"')
            '\\' -> out.append('\\')
            '/' -> out.append('/')
            'b' -> out.append('\b')
            'f' -> out.append('\u000C')
            'n' -> out.append('\n')
            'r' -> out.append('\r')
            't' -> out.append('\t')
            'u' -> {
                if (index + 4 > body.length) return null
                val code = body.substring(index, index + 4).toIntOrNull(16) ?: return null
                out.append(code.toChar())
                index += 4
            }
            else -> out.append(escaped)
        }
    }
    return out.toString()
}

/** 按归一化选区裁切 Bitmap；选区过小或计算失败返回 null。调用方负责回收原图与结果图。 */
internal fun cropBitmapForChoice(
    source: Bitmap,
    rect: NormalizedCropRect,
    paddingPx: Int = 0,
): Bitmap? {
    val bounds = cropPixelBounds(rect, source.width, source.height, paddingPx) ?: return null
    return runCatching {
        val cropped = Bitmap.createBitmap(
            source,
            bounds.left,
            bounds.top,
            bounds.width,
            bounds.height,
        )
        // createBitmap 请求整图时可能返回原实例；这里复制一份，避免调用方回收结果时误伤原图。
        if (cropped === source) source.copy(Bitmap.Config.ARGB_8888, false) else cropped
    }.getOrNull()
}

internal fun cropPixelBounds(
    rect: NormalizedCropRect,
    width: Int,
    height: Int,
    paddingPx: Int,
): PixelBounds? {
    if (width <= 0 || height <= 0) return null
    val left = (rect.left * width).roundToInt() - paddingPx
    val top = (rect.top * height).roundToInt() - paddingPx
    val right = (rect.right * width).roundToInt() + paddingPx
    val bottom = (rect.bottom * height).roundToInt() + paddingPx
    val l = left.coerceIn(0, width)
    val t = top.coerceIn(0, height)
    val r = right.coerceIn(0, width)
    val b = bottom.coerceIn(0, height)
    if (r - l < 16 || b - t < 16) return null
    return PixelBounds(l, t, r, b)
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
    examHint: Boolean = false,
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
        examHint = examHint,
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
            examHint = examHint,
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