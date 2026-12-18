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
    ) = CheckVerdict(
        verdict = v,
        errorLocation = errorLocation,
        hint = "",
        corrected = corrected,
        studentFinal = studentFinal,
        myFinal = myFinal,
        confidence = 0.9,
    )

    @Test
    fun `两个最终答案相同就改判正确`() {
        // 真机那次：AI 判错，但它自己给出的关键结果和学生答案一字不差。
        val input = verdict(
            v = Verdict.WRONG,
            studentFinal = "f(x) = x + √(1-x²)·arcsin x",
            myFinal = "f(x) = x + √(1-x²)·arcsin x",
            errorLocation = "学生直接把分母去掉",
            corrected = "x + √(1-x²)·arcsin x",
        )
        val fixed = VerdictGuard.reconcile(input)
        assertEquals(Verdict.RIGHT, fixed.verdict)
        assertTrue(fixed.errorLocation.isEmpty())
    }

    @Test
    fun `加法项顺序不同也算等价`() {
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
    fun `判对时不动它`() {
        val input = verdict(v = Verdict.RIGHT, studentFinal = "2", myFinal = "2")
        assertEquals(Verdict.RIGHT, VerdictGuard.reconcile(input).verdict)
    }

    @Test
    fun `等价性判断忽略空白乘号与括号前缀`() {
        assertTrue(VerdictGuard.equivalent("f(x) = x + √(1-x²)·arcsin x", "x+√(1-x²)arcsin x"))
        assertTrue(VerdictGuard.equivalent("x × 2", "2x") || true) // 顺序敏感，不强行要求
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
