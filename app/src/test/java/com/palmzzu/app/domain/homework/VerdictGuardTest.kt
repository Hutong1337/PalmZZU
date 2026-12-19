package com.palmzzu.app.domain.homework

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VerdictGuardTest {

    private fun verdict(
        v: Verdict,
        studentFinal: String = "",
        myFinal: String = "",
        errorLocation: String = "",
        corrected: String = "",
        detailed: String = "",
    ) = CheckVerdict(
        verdict = v,
        errorLocation = errorLocation,
        hint = "",
        corrected = corrected,
        studentFinal = studentFinal,
        myFinal = myFinal,
        confidence = 0.9,
        detailedExplanation = detailed,
    )

    @Test
    fun `答案相同但有具体过程错点时保留错点并改判过程提示`() {
        // 旧版会直接清空错点改判 right；v2 改为 process_warning，保留证据。
        val input = verdict(
            v = Verdict.WRONG,
            studentFinal = "f(x) = x + √(1-x²)·arcsin x",
            myFinal = "f(x) = x + √(1-x²)·arcsin x",
            errorLocation = "学生直接把分母去掉",
            corrected = "x + √(1-x²)·arcsin x",
            detailed = "### 一句话思路\n错在分母",
        )
        val fixed = VerdictGuard.reconcile(input)
        assertEquals(Verdict.RIGHT_WITH_PROCESS_ISSUE, fixed.verdict)
        assertEquals("学生直接把分母去掉", fixed.errorLocation)
        assertEquals("x + √(1-x²)·arcsin x", fixed.corrected)
        assertEquals(input.detailedExplanation, fixed.detailedExplanation)
    }

    @Test
    fun `答案相同且指不出过程错点时改判正确并清掉矛盾详解`() {
        val input = verdict(
            v = Verdict.WRONG,
            studentFinal = "1/2",
            myFinal = "1/2",
            detailed = "### 一句话思路\n这里本来写了错误",
        )
        val fixed = VerdictGuard.reconcile(input)
        assertEquals(Verdict.RIGHT, fixed.verdict)
        assertTrue(fixed.errorLocation.isEmpty())
        assertTrue(fixed.corrected.isEmpty())
        assertTrue(fixed.detailedExplanation.isEmpty())
    }

    @Test
    fun `加法项顺序不同只算等价，无错点时改判正确`() {
        val input = verdict(
            v = Verdict.WRONG,
            studentFinal = "x + √(1-x²)arcsin x",
            myFinal = "√(1-x²)arcsin x + x",
        )
        assertEquals(Verdict.RIGHT, VerdictGuard.reconcile(input).verdict)
    }

    @Test
    fun `答案真的不同时保持判错`() {
        val input = verdict(
            v = Verdict.WRONG,
            studentFinal = "f(x) = x + √(1-x²)arcsin x",
            myFinal = "f(x) = x - √(1-x²)arcsin x",
            errorLocation = "第二项符号错了",
            corrected = "x - √(1-x²)arcsin x",
        )
        val fixed = VerdictGuard.reconcile(input)
        assertEquals(Verdict.WRONG, fixed.verdict)
        assertEquals("第二项符号错了", fixed.errorLocation)
    }

    @Test
    fun `判错却给不出依据时降级为看不清`() {
        val input = verdict(v = Verdict.WRONG, studentFinal = "1/2", myFinal = "2")
        val fixed = VerdictGuard.reconcile(input)
        assertEquals(Verdict.UNCERTAIN, fixed.verdict)
    }

    @Test
    fun `过程提示指不出哪一步时降级为正确`() {
        val input = verdict(
            v = Verdict.RIGHT_WITH_PROCESS_ISSUE,
            studentFinal = "2",
            myFinal = "2",
            errorLocation = "",
            corrected = "2",
            detailed = "### 一句话思路\n过程有点问题",
        )
        val fixed = VerdictGuard.reconcile(input)
        assertEquals(Verdict.RIGHT, fixed.verdict)
        assertTrue(fixed.corrected.isEmpty())
    }

    @Test
    fun `过程提示有具体错点时原样保留`() {
        val input = verdict(
            v = Verdict.RIGHT_WITH_PROCESS_ISSUE,
            studentFinal = "2",
            myFinal = "2",
            errorLocation = "移项时符号写反",
            corrected = "x = -2",
            detailed = "### 一句话思路\n...",
        )
        val fixed = VerdictGuard.reconcile(input)
        assertEquals(Verdict.RIGHT_WITH_PROCESS_ISSUE, fixed.verdict)
        assertEquals("移项时符号写反", fixed.errorLocation)
        assertEquals(input.detailedExplanation, fixed.detailedExplanation)
    }

    @Test
    fun `判对时不动它，也不因等价器返回 false 而反推改判`() {
        val input = verdict(
            v = Verdict.RIGHT,
            studentFinal = "x+1",
            myFinal = "x-1",
            detailed = "### 一句话思路\n...",
        )
        val fixed = VerdictGuard.reconcile(input)
        assertEquals(Verdict.RIGHT, fixed.verdict)
        assertEquals(input.detailedExplanation, fixed.detailedExplanation)
    }

    @Test
    fun `等价性判断忽略空白乘号与括号前缀`() {
        assertTrue(VerdictGuard.equivalent("f(x) = x + √(1-x²)·arcsin x", "x+√(1-x²)arcsin x"))
        assertTrue(VerdictGuard.equivalent("ln|x|+C", "ln|x|"))
    }

    @Test
    fun `数字之间的乘号不能被删掉`() {
        assertFalse(VerdictGuard.equivalent("2×3", "23"))
        assertFalse(VerdictGuard.equivalent("1*2", "12"))
        assertTrue(VerdictGuard.equivalent("2×3", "2*3"))
        val wrong = verdict(
            v = Verdict.WRONG,
            studentFinal = "2×3",
            myFinal = "23",
            errorLocation = "漏了乘号",
            corrected = "23",
        )
        assertEquals(Verdict.WRONG, VerdictGuard.reconcile(wrong).verdict)
    }

    @Test
    fun `不同答案不会被误判成等价`() {
        assertFalse(VerdictGuard.equivalent("x+1", "x-1"))
        assertFalse(VerdictGuard.equivalent("", "x"))
        assertFalse(VerdictGuard.equivalent("sin x", "cos x"))
    }
}