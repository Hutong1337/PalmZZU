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
}