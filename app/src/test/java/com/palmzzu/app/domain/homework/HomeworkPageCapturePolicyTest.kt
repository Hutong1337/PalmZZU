package com.palmzzu.app.domain.homework

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeworkPageCapturePolicyTest {

    private fun check(
        url: String? = "https://mooc1.chaoxing.com/mooc-ans/work/doHomeWorkNew?courseId=1",
        title: String? = "作业详情",
        pageError: String? = null,
        width: Int = 1080,
        height: Int = 1800,
        ratio: Float = 0.12f,
    ): CaptureDecision = HomeworkPageCapturePolicy.evaluate(
        url = url,
        title = title,
        pageError = pageError,
        width = width,
        height = height,
        nonBlankRatio = ratio,
    )

    private fun assertBlocked(decision: CaptureDecision, reason: CaptureBlockReason) {
        assertTrue(decision is CaptureDecision.Blocked)
        assertEquals(reason, (decision as CaptureDecision.Blocked).reason)
    }

    @Test
    fun `正常作业页允许截题`() {
        assertEquals(CaptureDecision.Allowed, check())
        assertEquals(
            CaptureDecision.Allowed,
            check(url = "https://changjiang.yuketang.cn/m/v2", title = "线性代数B"),
        )
        assertEquals(
            CaptureDecision.Allowed,
            check(url = "https://mooc2-ans.chaoxing.com/work/view", title = "作业"),
        )
    }

    @Test
    fun `登录与认证页被拦截`() {
        assertBlocked(
            check(url = "https://passport2.chaoxing.com/login?fid=1", title = "学习通"),
            CaptureBlockReason.LOGIN_PAGE,
        )
        assertBlocked(
            check(url = "https://mooc1.chaoxing.com/cas/login?service=x", title = "作业"),
            CaptureBlockReason.LOGIN_PAGE,
        )
        assertBlocked(
            check(url = "https://changjiang.yuketang.cn/m/v2", title = "统一身份认证"),
            CaptureBlockReason.LOGIN_PAGE,
        )
        assertBlocked(
            check(url = "https://passport.yuketang.cn/login", title = "雨课堂"),
            CaptureBlockReason.LOGIN_PAGE,
        )
    }

    @Test
    fun `加载失败与未知页面被拦截`() {
        assertBlocked(check(pageError = "net::ERR_NAME_NOT_RESOLVED"), CaptureBlockReason.PAGE_ERROR)
        assertBlocked(check(url = null), CaptureBlockReason.NOT_TARGET_PAGE)
        assertBlocked(check(url = "about:blank"), CaptureBlockReason.NOT_TARGET_PAGE)
        assertBlocked(check(url = "https://example.com/work"), CaptureBlockReason.NOT_TARGET_PAGE)
    }

    @Test
    fun `未布局与空白页被拦截`() {
        assertBlocked(check(width = 0), CaptureBlockReason.NOT_LAID_OUT)
        assertBlocked(check(height = 0), CaptureBlockReason.NOT_LAID_OUT)
        assertBlocked(check(ratio = 0f), CaptureBlockReason.BLANK)
        assertBlocked(check(ratio = 0.005f), CaptureBlockReason.BLANK)
        assertEquals(CaptureDecision.Allowed, check(ratio = HomeworkPageCapturePolicy.MIN_NON_BLANK_RATIO))
    }

    @Test
    fun `空白采样忽略纯白与透明像素`() {
        val white = 0xFFFFFFFF.toInt()
        val transparent = 0x00000000
        val nearWhite = 0xFFF8F8F8.toInt()
        val darkText = 0xFF222222.toInt()
        assertEquals(0f, HomeworkPageCapturePolicy.nonBlankRatio(intArrayOf(white, transparent, nearWhite)), 0.0001f)
        assertEquals(1f, HomeworkPageCapturePolicy.nonBlankRatio(intArrayOf(darkText, darkText)), 0.0001f)
        assertEquals(0.5f, HomeworkPageCapturePolicy.nonBlankRatio(intArrayOf(white, darkText)), 0.0001f)
    }
}