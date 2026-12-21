package com.palmzzu.app.domain.homework

/** 自动截题被拦下的原因；文案直接给 Snackbar / 检查页用。 */
enum class CaptureBlockReason(val message: String) {
    PAGE_ERROR("页面加载出错，先恢复页面再点检查"),
    NOT_TARGET_PAGE("当前不是作业题目页，先进入题目再点检查"),
    LOGIN_PAGE("当前是登录/认证页，先进入作业题目再点检查"),
    EXAM_PAGE(HomeworkExamPolicy.EXAM_BLOCKED_MESSAGE),
    NOT_LAID_OUT("页面还没显示好，稍等一下再试"),
    BLANK("页面几乎是空白，可能题目还没加载出来"),
    CAPTURE_FAILED("截图失败，请重试"),
}

/** 页面校验结果。 */
sealed interface CaptureDecision {
    data object Allowed : CaptureDecision
    data class Blocked(val reason: CaptureBlockReason) : CaptureDecision
}

/**
 * 自动截题前的纯领域策略：能不能把当前 WebView 可见区当作题目图上传。
 *
 * 隐私与无效费用都靠这一层拦截：登录/认证页、考试页、加载失败页、未布局页面、
 * 几乎全白的页面在发请求前就必须返回 Blocked，而不是截完图再补救。
 */
object HomeworkPageCapturePolicy {

    /** 非纯白/非透明像素占比低于 1% 视为空白页。 */
    const val MIN_NON_BLANK_RATIO = 0.01f

    private val LOGIN_PATH_SEGMENTS = setOf(
        "login", "signin", "passport", "sso", "oauth", "oauth2", "cas",
    )

    private val LOGIN_TITLE_KEYWORDS = listOf(
        "登录", "登陆", "统一身份认证", "扫码登录", "sign in", "log in",
    )

    fun evaluate(
        url: String?,
        title: String?,
        pageError: String?,
        width: Int,
        height: Int,
        nonBlankRatio: Float,
        examHint: Boolean = false,
    ): CaptureDecision {
        if (!pageError.isNullOrBlank()) return blocked(CaptureBlockReason.PAGE_ERROR)
        val target = parseHttpUrl(url) ?: return blocked(CaptureBlockReason.NOT_TARGET_PAGE)
        if (!isHomeworkHost(target.host)) return blocked(CaptureBlockReason.NOT_TARGET_PAGE)
        if (isLoginLike(target.host, target.path, title)) {
            return blocked(CaptureBlockReason.LOGIN_PAGE)
        }
        if (HomeworkExamPolicy.isExamPage(url, title, examHint)) {
            return blocked(CaptureBlockReason.EXAM_PAGE)
        }
        if (width <= 0 || height <= 0) return blocked(CaptureBlockReason.NOT_LAID_OUT)
        if (nonBlankRatio < MIN_NON_BLANK_RATIO) return blocked(CaptureBlockReason.BLANK)
        return CaptureDecision.Allowed
    }

    private fun blocked(reason: CaptureBlockReason): CaptureDecision.Blocked =
        CaptureDecision.Blocked(reason)

    private data class ParsedUrl(val host: String, val path: String)

    private fun parseHttpUrl(raw: String?): ParsedUrl? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val scheme = WebLinkPolicy.schemeOf(text) ?: return null
        if (scheme != "http" && scheme != "https") return null
        val afterScheme = text.substringAfter("://", missingDelimiterValue = "")
        if (afterScheme.isEmpty()) return null
        val authorityAndRest = afterScheme.substringBefore('#')
        val authority = authorityAndRest.substringBefore('/').substringBefore('?')
        val host = authority.substringAfterLast('@').substringBefore(':').lowercase()
        if (host.isEmpty()) return null
        val path = "/" + authorityAndRest.substringAfter('/', missingDelimiterValue = "")
            .substringBefore('?')
            .lowercase()
        return ParsedUrl(host = host, path = path)
    }

    private fun isHomeworkHost(host: String): Boolean =
        WebLinkPolicy.isChaoxingHost(host) || WebLinkPolicy.isYuketangHost(host)

    private fun isLoginLike(host: String, path: String, title: String?): Boolean {
        val hostHead = host.substringBefore('.')
        if (hostHead.startsWith("passport") || hostHead.startsWith("login") ||
            hostHead.startsWith("sso") || hostHead.startsWith("cas")
        ) {
            return true
        }
        val segments = path.split('/').filter { it.isNotBlank() }
        if (segments.any { it in LOGIN_PATH_SEGMENTS }) return true
        val normalizedTitle = title.orEmpty().trim().lowercase()
        return normalizedTitle.isNotEmpty() && LOGIN_TITLE_KEYWORDS.any { normalizedTitle.contains(it) }
    }

    /**
     * 采样像素里「既不完全透明、也不是接近纯白」的占比。
     *
     * 输入是 ARGB_8888 像素；纯白、近白、全透明都算空白，
     * 有文字/图片/色块的像素算非空白。
     */
    fun nonBlankRatio(argbPixels: IntArray): Float {
        if (argbPixels.isEmpty()) return 0f
        var nonBlank = 0
        for (pixel in argbPixels) {
            val alpha = (pixel ushr 24) and 0xFF
            if (alpha < 16) continue
            val red = (pixel ushr 16) and 0xFF
            val green = (pixel ushr 8) and 0xFF
            val blue = pixel and 0xFF
            val maxChannel = maxOf(red, green, blue)
            val minChannel = minOf(red, green, blue)
            if (maxChannel < 245 || maxChannel - minChannel > 12) nonBlank++
        }
        return nonBlank.toFloat() / argbPixels.size.toFloat()
    }
}