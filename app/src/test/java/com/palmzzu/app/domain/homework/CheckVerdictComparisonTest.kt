package com.palmzzu.app.domain.homework

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckVerdictComparisonTest {

    private fun verdict(
        verdict: Verdict = Verdict.RIGHT,
        hint: String = "",
        errorLocation: String = "",
        corrected: String = "",
        solution: String = "",
        detailed: String = "",
        mode: CheckMode = CheckMode.CONCISE,
    ) = CheckVerdict(
        verdict = verdict,
        errorLocation = errorLocation,
        hint = hint,
        corrected = corrected,
        solution = solution,
        confidence = 0.9,
        detailedExplanation = detailed,
        mode = mode,
    )

    @Test
    fun `判定一致时摘要指出一致并提取两种模式重点`() {
        val concise = verdict(hint = "先检查换元后的符号。", mode = CheckMode.CONCISE)
        val detailed = verdict(
            detailed = "### 一句话思路\n令 t = 1 - x²，把积分化成幂函数。\n\n### 一步一步想\n...",
            mode = CheckMode.DETAILED,
        )

        val diff = compareCheckVerdicts(concise, detailed)

        assertTrue(diff.verdictSame)
        assertEquals("两种模式判定一致：这题做对了", diff.headline)
        assertEquals("先检查换元后的符号。", diff.conciseTakeaway)
        assertEquals("令 t = 1 - x²，把积分化成幂函数。", diff.detailedTakeaway)
    }

    @Test
    fun `判定不同时明确列出两边结论`() {
        val concise = verdict(verdict = Verdict.RIGHT, errorLocation = "", hint = "")
        val detailed = verdict(
            verdict = Verdict.RIGHT_WITH_PROCESS_ISSUE,
            errorLocation = "第二步符号写错",
            detailed = "没有章节标题的一段说明。",
            mode = CheckMode.DETAILED,
        )

        val diff = compareCheckVerdicts(concise, detailed)

        assertFalse(diff.verdictSame)
        assertEquals("判定不一致：简评「这题做对了」· 详解「答案对了，过程有疑点」", diff.headline)
        assertEquals("简评只给出判定与关键步骤。", diff.conciseTakeaway)
        assertEquals("没有章节标题的一段说明。", diff.detailedTakeaway)
    }

    @Test
    fun `详解缺失或摘要过长时有稳定兜底`() {
        val concise = verdict(
            verdict = Verdict.WRONG,
            solution = "第一行关键步骤\n第二行",
            errorLocation = "最后一步漏了负号",
        )
        val missing = verdict(mode = CheckMode.DETAILED)
        assertEquals("错在哪：最后一步漏了负号", compareCheckVerdicts(concise, missing).conciseTakeaway)
        assertEquals("详解未生成完整，可在详情页重试详解。", compareCheckVerdicts(concise, missing).detailedTakeaway)

        val long = verdict(detailed = "### 一句话思路\n" + "很长的解释".repeat(40), mode = CheckMode.DETAILED)
        val summarized = compareCheckVerdicts(concise, long).detailedTakeaway
        assertTrue(summarized.length <= 101)
        assertTrue(summarized.endsWith("…"))
    }
}