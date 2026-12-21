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
        examHint: Boolean = false,
    ): CaptureDecision = HomeworkPageCapturePolicy.evaluate(
        url = url,
        title = title,
        pageError = pageError,
        width = width,
        height = height,
        nonBlankRatio = ratio,
        examHint = examHint,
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
    fun `学习通与雨课堂考试页被拦截`() {
        assertBlocked(
            check(
                url = "https://mooc1.chaoxing.com/mooc-ans/exam/test/reVersionTestStartNew?courseId=1&classId=2",
                title = "考试详情",
            ),
            CaptureBlockReason.EXAM_PAGE,
        )
        assertBlocked(
            check(
                url = "https://mooc1-1.chaoxing.com/exam/test?classId=62229118&courseId=228058835",
                title = "学习通",
            ),
            CaptureBlockReason.EXAM_PAGE,
        )
        assertBlocked(
            check(
                url = "https://v10615.kaoshi.chaoxing.com/",
                title = "学习通",
            ),
            CaptureBlockReason.EXAM_PAGE,
        )
        assertBlocked(
            check(
                url = "https://changjiang.yuketang.cn/m/v2",
                title = "考试详情",
            ),
            CaptureBlockReason.EXAM_PAGE,
        )
        assertBlocked(
            check(
                url = "https://www.yuketang.cn/v2/web/exam/123",
                title = "线性代数B",
            ),
            CaptureBlockReason.EXAM_PAGE,
        )
    }

    @Test
    fun `考试任务提示即使网关地址看不出是考试也会拦截`() {
        val gateway = "https://mooc1-api.chaoxing.com/examApi/intoexamorwork?taskrefId=1"
        assertEquals(
            CaptureDecision.Allowed,
            check(url = gateway, title = "第3章"),
        )
        assertBlocked(
            check(url = gateway, title = "第3章", examHint = true),
            CaptureBlockReason.EXAM_PAGE,
        )
        assertBlocked(
            check(url = gateway, title = "考试详情"),
            CaptureBlockReason.EXAM_PAGE,
        )
    }

    @Test
    fun `考试判定优先于布局与空白采样`() {
        assertBlocked(
            check(
                url = "https://mooc1.chaoxing.com/mooc-ans/exam/test/reVersionTestStartNew",
                width = 0,
                height = 0,
                ratio = 0f,
            ),
            CaptureBlockReason.EXAM_PAGE,
        )
    }

    @Test
    fun `普通作业页即使标题带考试字样仍可截题`() {
        // 课程名/标题里带「考试」的普通作业地址：明确 work 路径优先，不误拦
        assertEquals(
            CaptureDecision.Allowed,
            check(
                url = "https://mooc1.chaoxing.com/mooc-ans/work/doHomeWorkNew?courseId=1&workId=2",
                title = "期末考试 - 作业列表",
            ),
        )
        assertEquals(
            CaptureDecision.Allowed,
            check(
                url = "https://mooc1-api.chaoxing.com/examApi/intoexamorwork?taskrefId=1",
                title = "第3章 作业",
            ),
        )
        assertEquals(
            CaptureDecision.Allowed,
            check(
                url = "https://changjiang.yuketang.cn/m/v2",
                title = "2026秋-大学英语四级考试-01",
            ),
        )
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