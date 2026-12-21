package com.palmzzu.app.ui.homework

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeMathDocumentTest {

    @Test
    fun `空文本不产生块`() {
        assertTrue(NativeMathParser.parse("").isEmpty())
        assertTrue(NativeMathParser.parse("  \n\t").isEmpty())
    }

    @Test
    fun `解析标题段落加粗行内公式与行间公式`() {
        val blocks = NativeMathParser.parse(
            """
             ### 解题思路
            已知 ${'$'}x^2+1${'$'}，求 **导函数**。
            ${'$'}${'$'} \frac{d}{dx} x^2 = 2x ${'$'}${'$'}
            """.trimIndent(),
        )

        assertEquals(
            listOf(
                NativeMathBlock.Heading(
                    level = 3,
                    inlines = listOf(NativeMathInline.PlainText("解题思路")),
                ),
                NativeMathBlock.Paragraph(
                    lines = listOf(
                        listOf(
                            NativeMathInline.PlainText("已知 "),
                            NativeMathInline.Formula("x^2+1"),
                            NativeMathInline.PlainText("，求 "),
                            NativeMathInline.PlainText("导函数", bold = true),
                            NativeMathInline.PlainText("。"),
                        ),
                    ),
                ),
                NativeMathBlock.DisplayFormula(""" \frac{d}{dx} x^2 = 2x """),
            ),
            blocks,
        )
    }

    @Test
    fun `解析有序列表起始编号 无序列表和括号公式`() {
        val blocks = NativeMathParser.parse(
            """
            3. 第一步 **先化简**
            4. 第二步 \(a+b\)
            - 无序一
            - 无序二 ${'$'}x_1${'$'}
            """.trimIndent(),
        )

        assertEquals(
            listOf(
                NativeMathBlock.NumberedList(
                    start = 3,
                    items = listOf(
                        listOf(
                            NativeMathInline.PlainText("第一步 "),
                            NativeMathInline.PlainText("先化简", bold = true),
                        ),
                        listOf(
                            NativeMathInline.PlainText("第二步 "),
                            NativeMathInline.Formula("a+b"),
                        ),
                    ),
                ),
                NativeMathBlock.BulletList(
                    items = listOf(
                        listOf(NativeMathInline.PlainText("无序一")),
                        listOf(
                            NativeMathInline.PlainText("无序二 "),
                            NativeMathInline.Formula("x_1"),
                        ),
                    ),
                ),
            ),
            blocks,
        )
    }

    @Test
    fun `段落按行保留换行 未闭合公式与加粗原样保留`() {
        val blocks = NativeMathParser.parse(
            "第一行\n第二行\n价格 ${'$'}5 和 **未闭合",
        )

        assertEquals(
            listOf(
                NativeMathBlock.Paragraph(
                    lines = listOf(
                        listOf(NativeMathInline.PlainText("第一行")),
                        listOf(NativeMathInline.PlainText("第二行")),
                        listOf(NativeMathInline.PlainText("价格 ${'$'}5 和 **未闭合")),
                    ),
                ),
            ),
            blocks,
        )
    }

    @Test
    fun `方括号行间公式独占一行时成为 DisplayFormula`() {
        val blocks = NativeMathParser.parse("前文\n\\[ a^2+b^2=c^2 \\]\n后文")

        assertEquals(
            listOf(
                NativeMathBlock.Paragraph(
                    lines = listOf(listOf(NativeMathInline.PlainText("前文"))),
                ),
                NativeMathBlock.DisplayFormula(" a^2+b^2=c^2 "),
                NativeMathBlock.Paragraph(
                    lines = listOf(listOf(NativeMathInline.PlainText("后文"))),
                ),
            ),
            blocks,
        )
    }

    @Test
    fun `仅公式内含中文时判定为不支持的 CJK 公式`() {
        assertFalse(NativeMathParser.hasCjkFormula("已知 ${'$'}x^2${'$'} 求值"))
        assertFalse(NativeMathParser.hasCjkFormula("${'$'}${'$'}\\frac{1}{2}${'$'}${'$'}"))
        assertTrue(NativeMathParser.hasCjkFormula("${'$'}\\text{当 } x>0${'$'}"))
        assertTrue(NativeMathParser.hasCjkFormula("前文\n${'$'}${'$'}y=\\text{面积}${'$'}${'$'}"))
    }
}