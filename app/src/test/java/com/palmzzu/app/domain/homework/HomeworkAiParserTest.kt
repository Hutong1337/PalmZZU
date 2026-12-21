package com.palmzzu.app.domain.homework

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeworkAiParserTest {

    @Test
    fun `识别结果能解析题号与 LaTeX 题面`() {
        val raw = """
            {"number":"3.(17)","stem":"计算 $\int \frac{x-4x^3}{\sqrt{1-x^4}}dx$","type":"计算题","confidence":0.92}
        """.trimIndent().replace("\\", "\\\\")

        val problem = HomeworkAiParser.parseProblem(raw)

        assertEquals("3.(17)", problem?.number)
        // 题面里的 LaTeX 原样保留，由 KaTeX 排版成公式（不再做线性化转换）。
        assertTrue(problem?.stem.orEmpty().contains("\\int"))
        assertEquals("计算题", problem?.type)
        assertEquals(0.92, problem?.confidence ?: -1.0, 0.0001)
        assertFalse(problem?.needsReview ?: true)
    }

    @Test
    fun `代码块与前后废话不影响解析`() {
        val raw = """
            好的，结果如下：
            ```json
            {"number":"12","stem":"若 A 是 n 阶正定矩阵，证明 |A|>0","type":"证明题","confidence":0.8}
            ```
            需要我继续讲吗？
        """.trimIndent()

        val problem = HomeworkAiParser.parseProblem(raw)

        assertEquals("12", problem?.number)
        assertTrue(problem?.stem.orEmpty().startsWith("若 A 是"))
        assertEquals(0.8, problem?.confidence ?: -1.0, 0.0001)
    }

    @Test
    fun `空题面按解析失败处理`() {
        assertNull(HomeworkAiParser.parseProblem("""{"number":"1","stem":"  ","confidence":0.9}"""))
        assertNull(HomeworkAiParser.parseProblem("完全没有 JSON"))
        assertNull(HomeworkAiParser.parseProblem(""))
    }

    @Test
    fun `置信度兼容百分数并钳制到合法区间`() {
        val percent = HomeworkAiParser.parseProblem("""{"stem":"题","confidence":85}""")
        assertEquals(0.85, percent?.confidence ?: -1.0, 0.0001)

        val overflow = HomeworkAiParser.parseProblem("""{"stem":"题","confidence":1.8}""")
        assertEquals(1.0, overflow?.confidence ?: -1.0, 0.0001)

        val missing = HomeworkAiParser.parseProblem("""{"stem":"题"}""")
        assertEquals(0.0, missing?.confidence ?: -1.0, 0.0001)
        assertTrue(missing?.needsReview ?: false)
    }

    @Test
    fun `判题结果解析中英文枚举`() {
        val wrong = HomeworkAiParser.parseVerdict(
            """{"verdict":"wrong","error_location":"换元后化简错误","hint":"检查换元后的微分","corrected":"原式 = π/4","confidence":0.95}""",
        )
        assertEquals(Verdict.WRONG, wrong?.verdict)
        assertEquals("换元后化简错误", wrong?.errorLocation)
        assertEquals("原式 = π/4", wrong?.corrected)

        val chinese = HomeworkAiParser.parseVerdict("""{"verdict":"正确","hint":"思路对"}""")
        assertEquals(Verdict.RIGHT, chinese?.verdict)
    }

    @Test
    fun `看不清不能解析成做对`() {
        val uncertain = HomeworkAiParser.parseVerdict("""{"verdict":"uncertain","hint":"照片太暗"}""")
        assertEquals(Verdict.UNCERTAIN, uncertain?.verdict)

        val unknown = HomeworkAiParser.parseVerdict("""{"verdict":"maybe","hint":""}""")
        assertEquals(Verdict.UNCERTAIN, unknown?.verdict)

        // 连结论字段都没有：直接失败，由上层提示重拍，而不是默认给「对」。
        assertNull(HomeworkAiParser.parseVerdict("""{"hint":"看不懂"}"""))
    }

    @Test
    fun `错在哪与建议过长会截断`() {
        val long = "长".repeat(600)
        val verdict = HomeworkAiParser.parseVerdict("""{"verdict":"wrong","error_location":"$long"}""")
        assertEquals(400, verdict?.errorLocation?.length)
    }

    @Test
    fun `判题提示词会带上题号与题面`() {
        val problem = RecognizedProblem(
            number = "3.(17)",
            stem = "计算积分",
            type = "计算题",
            confidence = 0.9,
        )
        val prompt = HomeworkPrompts.checkUser(problem)
        assertTrue(prompt.contains("3.(17)"))
        assertTrue(prompt.contains("计算积分"))
        assertTrue(prompt.contains("学生的解答"))
    }

    @Test
    fun `置信度兼容字符串与百分号`() {
        val numericString = HomeworkAiParser.parseProblem("""{"stem":"题","confidence":"0.92"}""")
        assertEquals(0.92, numericString?.confidence ?: -1.0, 0.0001)

        val percentString = HomeworkAiParser.parseProblem("""{"stem":"题","confidence":"85%"}""")
        assertEquals(0.85, percentString?.confidence ?: -1.0, 0.0001)

        val badString = HomeworkAiParser.parseProblem("""{"stem":"题","confidence":"高"}""")
        assertEquals(0.0, badString?.confidence ?: -1.0, 0.0001)
    }

    @Test
    fun `process_warning 别名解析为过程有疑点`() {
        val verdict = HomeworkAiParser.parseVerdict(
            """{"verdict":"process_warning","error_location":"去分母时漏乘 2","confidence":"90%"}""",
        )
        assertEquals(Verdict.RIGHT_WITH_PROCESS_ISSUE, verdict?.verdict)
        assertEquals("去分母时漏乘 2", verdict?.errorLocation)
        assertEquals(0.9, verdict?.confidence ?: -1.0, 0.0001)
        assertEquals(CheckMode.CONCISE, verdict?.mode)
    }

    @Test
    fun `详解字段只在详解模式保留`() {
        val raw = """
            {"verdict":"right","solution":"换元","detailed_explanation":"### 一句话思路\n先换元。","confidence":0.9}
        """.trimIndent()
        val concise = HomeworkAiParser.parseVerdict(raw, CheckMode.CONCISE)
        assertFalse(concise?.hasDetailedExplanation ?: true)
        assertEquals("", concise?.detailedExplanation)

        val detailed = HomeworkAiParser.parseVerdict(raw, CheckMode.DETAILED)
        assertTrue(detailed?.hasDetailedExplanation ?: false)
        assertTrue(detailed?.detailedExplanation.orEmpty().contains("### 一句话思路"))
        assertEquals(CheckMode.DETAILED, detailed?.mode)
    }

    @Test
    fun `多段 JSON 会跳到真正包含结果的对象`() {
        val raw = """
            草稿 {"note":"先想想"} 最终：
            {"verdict":"right","solution":"对的","confidence":0.88}
            备注 {"note":"完"}
        """.trimIndent()
        val verdict = HomeworkAiParser.parseVerdict(raw)
        assertEquals(Verdict.RIGHT, verdict?.verdict)
        assertEquals(0.88, verdict?.confidence ?: -1.0, 0.0001)
    }

    @Test
    fun `JSON 字符串里带花括号也能解析`() {
        val raw = """{"verdict":"right","hint":"注意集合 {1,2} 的写法","confidence":0.8}"""
        val verdict = HomeworkAiParser.parseVerdict(raw)
        assertEquals(Verdict.RIGHT, verdict?.verdict)
        assertTrue(verdict?.hint.orEmpty().contains("{1,2}"))
    }

    @Test
    fun `搜题 Markdown 去掉整段代码块包裹并保留公式标题`() {
        val fenced = "```markdown\n### 第 1 题：求最小值\n**答案**：\$x=2\$\n```"
        val text = HomeworkAiParser.parseSearch(fenced)
        assertEquals("### 第 1 题：求最小值\n**答案**：\$x=2\$", text)
        assertNull(HomeworkAiParser.parseSearch("   \n  "))
        assertEquals("### 题干\n正文", HomeworkAiParser.parseSearch("### 题干\n正文"))
    }

    @Test
    fun `选择题解析支持单选多选排序去重与代码块包裹`() {
        val single = HomeworkAiParser.parseChoice(
            """```json
            {"type":"single","answer":"b","confidence":0.92}
            ```""",
        )
        assertEquals(ChoiceSolveResult.Answer("B", 0.92), single)

        val multiple = HomeworkAiParser.parseChoice("""{"type":"multiple","answer":"C, A, c","confidence":"85%"}""")
        assertEquals(ChoiceSolveResult.Answer("AC", 0.85), multiple)
    }

    @Test
    fun `选择题解析把非选择题识别为 NotChoice 而不是猜字母`() {
        val other = HomeworkAiParser.parseChoice("""{"type":"other","answer":"","reason":"选项不完整"}""")
        assertEquals(ChoiceSolveResult.NotChoice("选项不完整"), other)

        val judge = HomeworkAiParser.parseChoice("""{"type":"other","answer":"","reason":"这是判断题"}""")
        assertEquals(ChoiceSolveResult.NotChoice("这是判断题"), judge)

        val chinese = HomeworkAiParser.parseChoice("""{"type":"判断题","answer":"对"}""")
        assertEquals(ChoiceSolveResult.NotChoice("这页不是选择题"), chinese)
    }

    @Test
    fun `选择题解析拒绝越界字母与空答案`() {
        assertNull(HomeworkAiParser.parseChoice("""{"type":"single","answer":"Z","confidence":0.9}"""))
        assertNull(HomeworkAiParser.parseChoice("""{"type":"single","answer":"","confidence":0.9}"""))
        assertNull(HomeworkAiParser.parseChoice("完全不是 JSON"))
        assertNull(HomeworkAiParser.parseChoice("""{"type":"single","answer":"ABCDEFGHI"}"""))

        // 模型偶尔只回一个干净字母（没有 JSON）：仍可用，按 0 置信处理。
        assertEquals(ChoiceSolveResult.Answer("D", 0.0), HomeworkAiParser.parseChoice("D."))
    }
}
