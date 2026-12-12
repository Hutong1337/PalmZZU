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
     * 背景不透明度（0.35–1）。
     *
     * 只降**背景**，图标本身保持不透明：整块一起变透明时，
     * 浅色网页上会连图标一起糊掉，用户就不知道那是个按钮了。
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
        const val DEFAULT_Y_FRACTION = 0.57f
        const val DEFAULT_SIZE_DP = 56f

        /** 再小就点不准，再大就盖住答题区。 */
        const val MIN_SIZE_DP = 44f
        const val MAX_SIZE_DP = 88f

        /** 默认接近不透明：先让人看见，用户嫌挡再自己调淡。 */
        const val DEFAULT_ALPHA = 0.92f

        /** 再淡就分不清按钮和网页正文了，所以留一条下限。 */
        const val MIN_ALPHA = 0.35f
        const val MAX_ALPHA = 1f

        fun clampSize(v: Float) = v.coerceIn(MIN_SIZE_DP, MAX_SIZE_DP)

        fun clampAlpha(v: Float) = v.coerceIn(MIN_ALPHA, MAX_ALPHA)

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
