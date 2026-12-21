package com.palmzzu.app.domain.homework

/**
 * 作业系统页「检查一下」悬浮入口的位置与大小。
 *
 * 位置存**比例**而不是 dp：同一个比例在窄屏、转屏、分屏下都能落回右侧那片空白；
 * 存 dp 的话换台窄一点的手机就会被挤出屏幕。
 *
 * 比例的含义是「按钮左上角在可移动区间里的占比」：0 = 贴左/贴上，1 = 贴右/贴下，
 * 所以无论按钮调多大，它都完整留在屏幕内。
 */
data class HomeworkFab(
    val xFraction: Float = DEFAULT_X_FRACTION,
    val yFraction: Float = DEFAULT_Y_FRACTION,
    val sizeDp: Float = DEFAULT_SIZE_DP,
    /**
     * 图标不透明度（0.55–1）。
     *
     * 悬浮球没有额外的底圆，调的就是整个立体图标本身的不透明度；
     * 按下或悬停时临时回到 1，避免变淡后看不清反馈。
     */
    val alpha: Float = DEFAULT_ALPHA,
) {

    /** 拖动：按比例增量移动，越界就停在边上（而不是回弹）。 */
    fun movedBy(dxFraction: Float, dyFraction: Float): HomeworkFab = copy(
        xFraction = (xFraction + dxFraction).coerceIn(0f, 1f),
        yFraction = (yFraction + dyFraction).coerceIn(0f, 1f),
    )

    fun resized(sizeDp: Float): HomeworkFab = copy(sizeDp = clampSize(sizeDp))

    fun faded(alpha: Float): HomeworkFab = copy(alpha = clampAlpha(alpha))

    companion object {
        /** 默认落点对着产品图上的红圈：右侧留一指宽、约六成高度（避开底部的提交条）。 */
        const val DEFAULT_X_FRACTION = 0.90f
        const val DEFAULT_Y_FRACTION = 0.78f
        const val DEFAULT_SIZE_DP = 56f

        /** 立体图标占触控热区的比例；热区仍是整个 sizeDp×sizeDp，不画底圆。 */
        const val ICON_RATIO = 0.80f

        /** 再小就点不准，再大就盖住答题区。 */
        const val MIN_SIZE_DP = 44f
        const val MAX_SIZE_DP = 88f

        /** 默认完整显示立体图标，用户嫌挡再自己调淡。 */
        const val DEFAULT_ALPHA = 1f

        /** 再淡图标就看不清了，所以留一条下限。 */
        const val MIN_ALPHA = 0.55f
        const val MAX_ALPHA = 1f

        fun clampSize(v: Float) = v.coerceIn(MIN_SIZE_DP, MAX_SIZE_DP)

        fun clampAlpha(v: Float) = v.coerceIn(MIN_ALPHA, MAX_ALPHA)

        /** 选择题答案字母的字号：随悬浮球一起放大缩小，保证 A/B/C/D 在球上清晰可读。 */
        fun answerFontSizeSp(sizeDp: Float): Float =
            (sizeDp * 0.40f).coerceIn(16f, 30f)

        /**
         * 选择题答案胶囊的宽度：单个字母仍是圆球；多选按字母数横向紧凑展开，
         * 但最多占满可用宽度（容器宽减两侧安全边距），不会撑出屏幕。
         */
        fun answerPillWidthDp(sizeDp: Float, letterCount: Int, availableWidthDp: Float): Float {
            val count = letterCount.coerceIn(1, MAX_ANSWER_LETTERS)
            if (count <= 1) return sizeDp
            val font = answerFontSizeSp(sizeDp)
            // ExtraBold 大写字母实测接近 0.78–0.80 个字号宽；留足两侧圆弧内边距，
            // 否则紧凑胶囊里最后一个字母会被圆角裁掉（模拟器实测 ACD 的 D 被切）。
            val letterWidth = font * 0.78f
            val spacing = 1.5f
            val horizontalPadding = sizeDp * 0.22f
            val natural = count * letterWidth + (count - 1) * spacing + horizontalPadding * 2f
            return natural.coerceAtLeast(sizeDp).coerceAtMost(availableWidthDp.coerceAtLeast(sizeDp))
        }

        /**
         * 答案胶囊左边界：以原圆球中心为锚点向两侧展开，再夹回容器内；
         * 这样默认落在右侧的球多选时向左长，不会把字母截掉。
         */
        fun answerPillLeftDp(
            rawLeftDp: Float,
            sizeDp: Float,
            pillWidthDp: Float,
            availableWidthDp: Float,
        ): Float {
            val centered = rawLeftDp + (sizeDp - pillWidthDp) / 2f
            val maxLeft = (availableWidthDp - pillWidthDp).coerceAtLeast(0f)
            return centered.coerceIn(0f, maxLeft)
        }

        const val MAX_ANSWER_LETTERS = 8

        /**
         * 偏好里读出来的值统一夹一遍。
         *
         * 可能是旧版本写的、也可能被手改过；`coerceIn` 对 NaN 不作处理，
         * 所以先挡掉 NaN，免得悬浮球跑到屏幕外再也点不到。
         */
        fun sanitized(x: Float, y: Float, size: Float, alpha: Float): HomeworkFab = HomeworkFab(
            xFraction = x.takeIf { !it.isNaN() }?.coerceIn(0f, 1f) ?: DEFAULT_X_FRACTION,
            yFraction = y.takeIf { !it.isNaN() }?.coerceIn(0f, 1f) ?: DEFAULT_Y_FRACTION,
            sizeDp = size.takeIf { !it.isNaN() }?.let(::clampSize) ?: DEFAULT_SIZE_DP,
            alpha = alpha.takeIf { !it.isNaN() }?.let(::clampAlpha) ?: DEFAULT_ALPHA,
        )
    }
}
