package com.palmzzu.app.domain.homework

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeworkExamPolicyTest {

    @Test
    fun `学习通考试地址按考试处理`() {
        assertTrue(
            HomeworkExamPolicy.isExamPage(
                "https://mooc1.chaoxing.com/mooc-ans/exam/test/reVersionTestStartNew?courseId=1&classId=2",
            ),
        )
        assertTrue(
            HomeworkExamPolicy.isExamPage(
                "https://mooc1-1.chaoxing.com/exam/test?classId=62229118&courseId=228058835&ut=t&enc=x",
            ),
        )
        assertTrue(
            HomeworkExamPolicy.isExamPage(
                "https://mooc1.chaoxing.com/exam-ans/exam/test/exam-list?x=1",
            ),
        )
        assertTrue(
            HomeworkExamPolicy.isExamPage(
                "https://mooc1.chaoxing.com/mooc-ans/paper?EXAMID=123",
            ),
        )
        assertTrue(HomeworkExamPolicy.isExamPage("https://v10615.kaoshi.chaoxing.com/login"))
        assertTrue(HomeworkExamPolicy.isExamPage("https://exam.chaoxing.com/"))
        assertTrue(
            HomeworkExamPolicy.isExamPage(
                "https://mooc1-api.chaoxing.com/examApi/startExam?x=1",
            ),
        )
    }

    @Test
    fun `雨课堂考试地址按考试处理`() {
        assertTrue(HomeworkExamPolicy.isExamPage("https://changjiang.yuketang.cn/v2/web/exam/123"))
        assertTrue(HomeworkExamPolicy.isExamPage("https://www.yuketang.cn/v2/web/exam-list?x=1"))
        assertTrue(HomeworkExamPolicy.isExamPage("https://changjiang.yuketang.cn/v2/web/paper/456"))
        assertTrue(
            HomeworkExamPolicy.isExamPage(
                "https://changjiang.yuketang.cn/v2/web/course/1/paper?paperId=9",
            ),
        )
        assertTrue(HomeworkExamPolicy.isExamPage("https://exam.yuketang.cn/x"))
    }

    @Test
    fun `普通作业地址不受课程名或 Gateway 影响`() {
        // 学习通作业页
        assertFalse(
            HomeworkExamPolicy.isExamPage(
                "https://mooc1.chaoxing.com/mooc-ans/work/doHomeWorkNew?courseId=1&workId=2",
                "作业详情",
            ),
        )
        assertFalse(
            HomeworkExamPolicy.isExamPage(
                "https://mooc2-ans.chaoxing.com/work/view?courseId=1",
                "作业",
            ),
        )
        // 课程名里有「考试」也照常放行明确 work 地址
        assertFalse(
            HomeworkExamPolicy.isExamPage(
                "https://mooc1.chaoxing.com/mooc-ans/work/doHomeWorkNew?courseId=1&workId=2",
                "期末考试 - 作业列表",
            ),
        )
        // 雨课堂普通课程/作业页（SPA 地址不变，标题为课程名或「作业」）
        assertFalse(
            HomeworkExamPolicy.isExamPage(
                "https://changjiang.yuketang.cn/m/v2",
                "2026秋-大学英语四级考试-01",
            ),
        )
        assertFalse(
            HomeworkExamPolicy.isExamPage("https://changjiang.yuketang.cn/m/v2", "作业"),
        )
        assertFalse(
            HomeworkExamPolicy.isExamPage(
                "https://changjiang.yuketang.cn/v2/web/course/123/homework/4",
                "作业详情",
            ),
        )
        assertFalse(
            HomeworkExamPolicy.isExamPage("https://changjiang.yuketang.cn/web", "长江雨课堂"),
        )
        assertFalse(HomeworkExamPolicy.isExamPage("https://i.chaoxing.com", "学习通"))
    }

    @Test
    fun `标题只在出现考试页面级文案时命中`() {
        assertTrue(HomeworkExamPolicy.isExamPage("https://changjiang.yuketang.cn/m/v2", "考试详情"))
        assertTrue(HomeworkExamPolicy.isExamPage("https://changjiang.yuketang.cn/m/v2", "雨课堂 - 试卷"))
        assertTrue(HomeworkExamPolicy.isExamPage("https://changjiang.yuketang.cn/m/v2", "在线考试"))
        assertTrue(HomeworkExamPolicy.isExamPage("https://changjiang.yuketang.cn/m/v2", "线性代数 - 考试"))
        assertTrue(HomeworkExamPolicy.isExamPage("https://changjiang.yuketang.cn/m/v2", "Online Exam"))
        assertTrue(HomeworkExamPolicy.isExamPage("https://changjiang.yuketang.cn/m/v2", "确认交卷"))
        assertFalse(HomeworkExamPolicy.isExamPage("https://changjiang.yuketang.cn/m/v2", "考试学 - 作业列表"))
        assertFalse(HomeworkExamPolicy.isExamPage("https://changjiang.yuketang.cn/m/v2", "四级考试辅导"))
        assertFalse(HomeworkExamPolicy.isExamPage("https://changjiang.yuketang.cn/m/v2", "第3章 作业"))
    }

    @Test
    fun `作业和考试共用网关地址要靠任务类型或标题区分`() {
        val gateway = "https://mooc1-api.chaoxing.com/examApi/intoexamorwork?taskrefId=1"
        assertFalse(HomeworkExamPolicy.isExamPage(gateway, "第3章"))
        assertTrue(HomeworkExamPolicy.isExamPage(gateway, "第3章", examHint = true))
        assertTrue(HomeworkExamPolicy.isExamPage(gateway, "考试详情"))
        assertTrue(HomeworkExamPolicy.isExamPage("$gateway&examOrWork=exam", "第3章"))
        assertFalse(HomeworkExamPolicy.isExamPage("$gateway&examOrWork=work", "第3章"))
    }

    @Test
    fun `通知附件 examOrWork 判定`() {
        assertTrue(HomeworkExamPolicy.isExamTaskKind("exam"))
        assertTrue(HomeworkExamPolicy.isExamTaskKind(" EXAM "))
        assertFalse(HomeworkExamPolicy.isExamTaskKind("work"))
        assertFalse(HomeworkExamPolicy.isExamTaskKind("doc"))
        assertFalse(HomeworkExamPolicy.isExamTaskKind(""))
        assertFalse(HomeworkExamPolicy.isExamTaskKind(null))
    }

    @Test
    fun `异常地址不抛异常`() {
        assertFalse(HomeworkExamPolicy.isExamPage(null, null))
        assertFalse(HomeworkExamPolicy.isExamPage("", ""))
        assertFalse(HomeworkExamPolicy.isExamPage("   "))
        assertFalse(HomeworkExamPolicy.isExamPage("about:blank", "作业"))
        assertFalse(HomeworkExamPolicy.isExamPage("https://example.com/work", "作业"))
        // 非 http(s) 不按 URL 判，但标题仍可给出考试信号
        assertTrue(HomeworkExamPolicy.isExamPage("about:blank", "考试详情"))
    }
}