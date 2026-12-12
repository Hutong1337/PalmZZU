package com.palmzzu.app.domain.homework

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 双平台默认落点：各存一份、按页面 URL 认课程 */
class HomeworkTargetsTest {

    private val chaoxing = HomeworkTarget("线性代数B", "https://mooc1.chaoxing.com/work/list?courseId=1")
    private val yuketang = HomeworkTarget("微积分B（Ⅰ）", "https://changjiang.yuketang.cn/v2/web/course/123")

    @Test
    fun `两个平台互不覆盖`() {
        val both = HomeworkTargets().with(HomeworkPlatform.CHAOXING, chaoxing)
            .with(HomeworkPlatform.YUKETANG, yuketang)
        assertEquals(chaoxing, both.of(HomeworkPlatform.CHAOXING))
        assertEquals(yuketang, both.of(HomeworkPlatform.YUKETANG))

        // 清掉一个不影响另一个
        val cleared = both.with(HomeworkPlatform.CHAOXING, null)
        assertNull(cleared.of(HomeworkPlatform.CHAOXING))
        assertEquals(yuketang, cleared.of(HomeworkPlatform.YUKETANG))
    }

    @Test
    fun `按域名识别平台`() {
        assertEquals(HomeworkPlatform.CHAOXING, HomeworkPlatform.ofHost("mooc1.chaoxing.com"))
        assertEquals(HomeworkPlatform.CHAOXING, HomeworkPlatform.ofHost("i.chaoxing.com"))
        assertEquals(HomeworkPlatform.YUKETANG, HomeworkPlatform.ofHost("changjiang.yuketang.cn"))
        assertNull(HomeworkPlatform.ofHost("www.zzu.edu.cn"))
        assertNull(HomeworkPlatform.ofHost(null))
    }

    @Test
    fun `同一课程带不同查询串仍算匹配`() {
        assertEquals("线性代数B", HomeworkTargets(chaoxing = chaoxing).matchCourseName(
            "https://mooc1.chaoxing.com/work/list?courseId=1&enc=abc",
        ))
        // 查询串被整个抹掉时无法确认是哪门课 → 宁可不显示，也不能张冠李戴
        assertNull(HomeworkTargets(chaoxing = chaoxing).matchCourseName(
            "https://mooc1.chaoxing.com/work/list/",
        ))
    }

    @Test
    fun `换到别的课程或首页 不匹配`() {
        val targets = HomeworkTargets(chaoxing = chaoxing, yuketang = yuketang)
        assertNull(targets.matchCourseName("https://mooc1.chaoxing.com/work/list?courseId=2"))
        assertNull(targets.matchCourseName("https://i.chaoxing.com"))
        assertNull(targets.matchCourseName("https://changjiang.yuketang.cn/web"))
    }

    @Test
    fun `雨课堂课程页的深层路由仍认得出`() {
        assertTrue(
            HomeworkTargets(yuketang = yuketang).matchCourseName(
                "https://changjiang.yuketang.cn/v2/web/course/123/assignment?x=1",
            ) == "微积分B（Ⅰ）",
        )
    }

    @Test
    fun `页面标题不算课程名`() {
        // 早期版本保存的是 document.title，学习通作业页就是"作业列表"
        assertTrue(HomeworkTarget.looksGeneric("作业列表"))
        assertTrue(HomeworkTarget.looksGeneric("作业"))
        assertTrue(HomeworkTarget.looksGeneric("  "))
        assertTrue(HomeworkTarget.looksGeneric(null))
        assertEquals(false, HomeworkTarget.looksGeneric("线性代数B"))
        assertEquals(false, HomeworkTarget.looksGeneric("微积分B（Ⅰ）"))
    }

    @Test
    fun `课程名为空时不显示`() {
        val blank = HomeworkTarget("  ", "https://changjiang.yuketang.cn/v2/web/course/123")
        assertNull(HomeworkTargets(yuketang = blank).matchCourseName(blank.url))
    }
}
