package com.palmzzu.app.domain.homework

/**
 * 页面里一张可能是二维码的图。
 *
 * 雨课堂/学习通的扫码登录只在网页里画一张二维码，手机自己扫不了自己 ——
 * 用户现在的做法是截图再进微信扫相册，图糊、还夹着半屏别的内容。
 * 把这张图找出来、原图存进相册，微信「扫一扫 → 相册」就能一次识别成功。
 */
data class QrCandidate(
    val src: String,
    val width: Int,
    val height: Int,
    val hint: String = "",
)

object QrPicker {
    /** 小于这个边长基本是 logo、图标、二维码中间的小方块，不当作登录码。 */
    private const val MIN_EDGE = 80

    private val HINT_WORDS = listOf("qrcode", "qr_code", "qr", "二维码", "erweima", "weixin", "wx")

    /**
     * 挑最像登录二维码的一张。
     *
     * 排序依据（依次比较）：命中关键词 > 是否接近正方形 > 面积。
     * 只做「挑」，不猜内容 —— 挑错了用户会在相册里一眼看出来，代价只是重选。
     */
    fun pick(candidates: List<QrCandidate>): QrCandidate? {
        val usable = candidates.filter { it.src.isNotBlank() && it.width >= MIN_EDGE && it.height >= MIN_EDGE }
        if (usable.isEmpty()) return null
        return usable.maxWithOrNull(
            compareBy<QrCandidate>(
                { hintScore(it) },
                { if (isSquare(it)) 1 else 0 },
                { it.width.toLong() * it.height },
            ),
        )
    }

    private fun hintScore(candidate: QrCandidate): Int {
        val text = (candidate.hint + " " + candidate.src).lowercase()
        return if (HINT_WORDS.any { text.contains(it) }) 1 else 0
    }

    /** 二维码基本都是正方形，允许 12% 的排版误差。 */
    private fun isSquare(candidate: QrCandidate): Boolean {
        val edge = maxOf(candidate.width, candidate.height)
        return kotlin.math.abs(candidate.width - candidate.height) <= (edge * 0.12).toInt().coerceAtLeast(6)
    }
}
