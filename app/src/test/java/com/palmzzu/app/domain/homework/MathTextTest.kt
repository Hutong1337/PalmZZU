package com.palmzzu.app.domain.homework

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MathTextTest {

    @Test
    fun `积分题转成可读文本`() {
        val raw = """$\int \frac{f(x)}{\sqrt{1-x^2}} \, dx = x \arcsin x + C$"""
        val text = MathText.readable(raw)
        assertTrue(text, text.contains("∫"))
        assertTrue(text, text.contains("√(1-x²)"))
        assertTrue(text, text.contains("(f(x))"))
        assertTrue(text, text.contains("arcsin"))
        assertFalse(text, text.contains("\\"))
        assertFalse(text, text.contains("$"))
    }

    @Test
    fun `分式嵌套`() {
        assertEquals("(x+1)/((2x)/(y))", MathText.readable("""\frac{x+1}{\frac{2x}{y}}"""))
    }

    @Test
    fun `根号带次数`() {
        assertEquals("3√(x+1)", MathText.readable("""\sqrt[3]{x+1}"""))
        assertEquals("√(a²+b²)", MathText.readable("""\sqrt{a^{2}+b^{2}}"""))
    }

    @Test
    fun `上下标`() {
        assertEquals("x²+y³", MathText.readable("""x^{2}+y^{3}"""))
        assertEquals("aₙ", MathText.readable("""a_{n}"""))
        // 转不了的复杂上标保留括号写法，至少不丢信息
        assertEquals("e^(x+1)", MathText.readable("""e^{x+1}"""))
    }

    @Test
    fun `希腊字母与运算符`() {
        assertEquals("α+β ≤ π", MathText.readable("""\alpha+\beta \le \pi"""))
        assertEquals("A ∩ B ≠ ∅", MathText.readable("""A \cap B \neq \emptyset"""))
    }

    @Test
    fun `纯中文与普通文本不受影响`() {
        assertEquals("求下列不定积分", MathText.readable("求下列不定积分"))
        assertEquals("第 5.(2) 题", MathText.readable("第 5.(2) 题"))
    }

    @Test
    fun `间距命令与美元符清理`() {
        assertEquals("∫ f(x) dx", MathText.readable("""\int\, f(x)\; dx"""))
        assertEquals("x = 1", MathText.readable("\$\$x = 1\$\$"))
    }

    @Test
    fun `题面里混排中文与公式`() {
        val raw = "已知 \$\\int \\frac{f(x)}{\\sqrt{1-x^2}} dx = x \\arcsin x + C\$，求 \$f(x)\$。"
        val text = MathText.readable(raw)
        assertTrue(text, text.contains("已知"))
        assertTrue(text, text.contains("求"))
        assertTrue(text, text.contains("∫"))
        assertFalse(text, text.contains("$"))
    }

    @Test
    fun `空文本与不完整公式不崩`() {
        assertEquals("", MathText.readable(""))
        assertEquals("frac{a", MathText.readable("\\frac{a"))
    }
}
