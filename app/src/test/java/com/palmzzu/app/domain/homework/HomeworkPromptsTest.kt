package com.palmzzu.app.domain.homework

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeworkPromptsTest {

    private val problem = RecognizedProblem(
        number = "3.(17)",
        stem = "计算积分",
        type = "计算题",
        confidence = 0.9,
    )

    @Test
    fun `详解模式提示词包含固定四段与写作约束`() {
        val prompt = HomeworkPrompts.checkSystem(CheckMode.DETAILED)
        assertTrue(prompt.contains("【详解模式】"))
        assertTrue(prompt.contains("### 一句话思路"))
        assertTrue(prompt.contains("### 一步一步想"))
        assertTrue(prompt.contains("### 你的手稿哪里要注意"))
        assertTrue(prompt.contains("### 下次怎么想"))
        assertTrue(prompt.contains("400–900"))
        assertTrue(prompt.contains("理由 → 公式 → 解释"))
        assertTrue(prompt.contains("process_warning"))
        assertFalse(prompt.contains("【简评模式】"))
    }

    @Test
    fun `简评模式不要求详解正文`() {
        val prompt = HomeworkPrompts.checkSystem(CheckMode.CONCISE)
        assertFalse(prompt.contains("【详解模式】"))
        assertTrue(prompt.contains("【简评模式】"))
        assertTrue(prompt.contains("detailed_explanation 必须返回空字符串"))
    }

    @Test
    fun `判题提示词说明两张图与识别稿权威顺序`() {
        val auto = HomeworkPrompts.checkUser(problem, manuallyEdited = false)
        assertTrue(auto.contains("第 1 张图是题目原图"))
        assertTrue(auto.contains("第 2 张图是学生的手稿"))
        assertTrue(auto.contains("自动识别稿"))
        assertTrue(auto.contains("以图 1 原图为准"))

        val edited = HomeworkPrompts.checkUser(problem, manuallyEdited = true)
        assertTrue(edited.contains("已由用户校正"))
        assertTrue(edited.contains("以校正后的文字题面为准"))
    }

    @Test
    fun `多页手稿提示词说明连续页与最终答案位置`() {
        val prompt = HomeworkPrompts.checkUser(problem, answerPages = 3)
        assertTrue(prompt.contains("第 1 张图是题目原图"))
        assertTrue(prompt.contains("第 2~4 张图"))
        assertTrue(prompt.contains("连续页"))
        assertTrue(prompt.contains("最后一页的最后一行"))
        assertFalse(prompt.contains("第 2 张图是学生的手稿"))

        val single = HomeworkPrompts.checkUser(problem, answerPages = 1)
        assertTrue(single.contains("第 2 张图是学生的手稿"))
        assertFalse(single.contains("连续页"))
    }

    @Test
    fun `搜题简评要求人话讲解与答案思路步骤`() {
        val concise = HomeworkPrompts.searchSystem(CheckMode.CONCISE)
        assertTrue(concise.contains("【简评模式】"))
        assertTrue(concise.contains("**答案**"))
        assertTrue(concise.contains("**思路**"))
        assertTrue(concise.contains("**关键步骤**"))
        assertTrue(concise.contains("为什么想到这么做"))
        assertTrue(concise.contains("不要只堆公式"))
        assertFalse(concise.contains("【详解模式】"))
        assertTrue(HomeworkPrompts.searchUser().contains("Markdown"))
    }

    @Test
    fun `搜题详解增加易错点与下次怎么想且不混用简评模板`() {
        val detailed = HomeworkPrompts.searchSystem(CheckMode.DETAILED)
        assertTrue(detailed.contains("【详解模式】"))
        assertTrue(detailed.contains("**易错点**"))
        assertTrue(detailed.contains("**下次怎么想**"))
        assertTrue(detailed.contains("600–1200"))
        assertFalse(detailed.contains("【简评模式】"))
    }

    @Test
    fun `选择题专用提示词只回字母 JSON 且非选择题走 other`() {
        val prompt = HomeworkPrompts.choiceSystem()
        assertTrue(prompt.contains("选择题速解助手"))
        assertTrue(prompt.contains("只输出一个 JSON 对象"))
        assertTrue(prompt.contains("single"))
        assertTrue(prompt.contains("multiple"))
        assertTrue(prompt.contains("other"))
        assertTrue(prompt.contains("A–H") || prompt.contains("ACD"))
        assertTrue(prompt.contains("判断题、填空题、主观题一律判为 other"))
        assertTrue(prompt.contains("升序"))
        assertFalse(prompt.contains("**答案**"))
    }
}