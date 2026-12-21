package com.palmzzu.app.ui.homework

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 下拉关闭阈值：按用户截图（1200×2670，正文态浮层顶边拖到 1837px）对齐——
 * 浮层顶边落到屏幕 69% 处及以下（露出高度 ≤ 屏幕 31%）松手才关闭；之前一律弹簧回位。
 */
class HomeworkSearchSheetDismissTest {

    private val screen = 2_670f

    /** 正文态浮层高 65% 屏高（顶边在 35% 处 = 934.5px）。 */
    private val articleVisible = screen * SEARCH_SHEET_HEIGHT_FRACTION

    /** 生成中只包住进度区的矮浮层，约 32% 屏高（顶边本来就贴着屏幕 68% 附近）。 */
    private val compactVisible = screen * 0.32f

    /** 用户截图里浮层顶边所在高度（px）换算出的拖动量：1837 − 934.5 ≈ 902.5px。 */
    private val screenshotOffset = 1_837f - screen * (1f - SEARCH_SHEET_HEIGHT_FRACTION)

    @Test
    fun `正文态要拖到截图这个高度及以下才关闭`() {
        // 还差一点到截图高度：不关，回位
        assertFalse(shouldDismissSearchSheet(screenshotOffset - 1f, articleVisible, screen))
        // 越过截图高度（顶边落到 69% 及以下）：关闭
        assertTrue(shouldDismissSearchSheet(screenshotOffset + 8f, articleVisible, screen))
        // 正好卡在阈值上也算关闭
        val threshold = articleVisible - screen * SHEET_DISMISS_REMAINING_SCREEN_FRACTION
        assertTrue(shouldDismissSearchSheet(threshold, articleVisible, screen))
        assertFalse(shouldDismissSearchSheet(threshold - 0.5f, articleVisible, screen))
    }

    @Test
    fun `旧阈值（30% 浮层高、12% 屏高）不再触发关闭`() {
        assertFalse(shouldDismissSearchSheet(articleVisible * 0.30f, articleVisible, screen))
        assertFalse(shouldDismissSearchSheet(articleVisible * 0.325f, articleVisible, screen))
        assertFalse(shouldDismissSearchSheet(screen * 0.12f, articleVisible, screen))
        // 旧版 19.5% 浮层高就会关闭，现在明显还不够
        assertFalse(shouldDismissSearchSheet(articleVisible * 0.195f, articleVisible, screen))
    }

    @Test
    fun `生成中的矮浮层至少拖动自身高度一半才关闭`() {
        // 矮浮层顶边本来就贴着屏幕 68%，只靠位置阈值会被一碰就关；靠「拖够自身一半」兜底
        assertFalse(shouldDismissSearchSheet(screen * 0.12f, compactVisible, screen))
        assertFalse(shouldDismissSearchSheet(compactVisible * 0.49f, compactVisible, screen))
        assertTrue(shouldDismissSearchSheet(compactVisible * 0.5f, compactVisible, screen))
        assertTrue(shouldDismissSearchSheet(compactVisible, compactVisible, screen))
    }

    @Test
    fun `上拖到 90% 后同样按顶边落到屏幕 69% 判定`() {
        val tall = screen * SEARCH_SHEET_MAX_HEIGHT_FRACTION
        val threshold = tall - screen * SHEET_DISMISS_REMAINING_SCREEN_FRACTION
        assertFalse(shouldDismissSearchSheet(threshold - 1f, tall, screen))
        assertTrue(shouldDismissSearchSheet(threshold + 1f, tall, screen))
    }

    @Test
    fun `没拖动或参数异常时不关闭`() {
        assertFalse(shouldDismissSearchSheet(0f, articleVisible, screen))
        assertFalse(shouldDismissSearchSheet(-10f, articleVisible, screen))
        assertFalse(shouldDismissSearchSheet(100f, 0f, screen))
        assertFalse(shouldDismissSearchSheet(100f, articleVisible, 0f))
    }
}