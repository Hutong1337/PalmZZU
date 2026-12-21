package com.palmzzu.app.domain.todo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TodoAiParserTest {

    @Test
    fun parsesFencedJsonStepsAndCleansPrefixesAndDuplicates() {
        val raw = """
            ```json
            {"steps":["1. 看第一章","- 做笔记","看第一章","• 整理错题"]}
            ```
        """.trimIndent()
        val steps = TodoAiParser.parseSteps(raw)
        assertEquals(listOf("看第一章", "做笔记", "整理错题"), steps)
    }

    @Test
    fun parsesTopLevelArrayWithTrailingText() {
        val raw = """好的，下面是步骤：["查资料","写提纲"] 希望有帮助"""
        assertEquals(listOf("查资料", "写提纲"), TodoAiParser.parseSteps(raw))
    }

    @Test
    fun parsesObjectItemsByTitle() {
        val raw = """{"steps":[{"title":"第一步做什么"},{"title":"第二步做什么"}]}"""
        assertEquals(listOf("第一步做什么", "第二步做什么"), TodoAiParser.parseSteps(raw))
    }

    @Test
    fun fallsBackToNumberedLinesWhenModelIgnoresJson() {
        val raw = """
            步骤：
            1. 先读教材
            2、再做题
            三、最后复盘
        """.trimIndent()
        assertEquals(listOf("先读教材", "再做题", "最后复盘"), TodoAiParser.parseSteps(raw))
    }

    @Test
    fun limitsToTwelveStepsAndEachStepToEightyChars() {
        val raw = (1..20).joinToString("\n") { "$it. 第${it}步" }
        val steps = TodoAiParser.parseSteps(raw)
        assertEquals(12, steps.size)

        val longStep = "很".repeat(120)
        assertEquals(80, TodoAiParser.parseSteps(longStep).single().length)
    }

    @Test(expected = TodoAiParseException::class)
    fun blankResponseThrows() {
        TodoAiParser.parseSteps("   \n ")
    }

    @Test(expected = TodoAiParseException::class)
    fun emptyJsonStepsDoesNotFallBackToRawJsonAsStep() {
        TodoAiParser.parseSteps("""{"steps":[]}""")
    }

    @Test(expected = TodoAiParseException::class)
    fun malformedJsonThrowsInsteadOfUsingRawLine() {
        TodoAiParser.parseSteps("""{"steps":["未闭合"""")
    }

    @Test
    fun trimsTrailingPunctuationAndQuotes() {
        val steps = TodoAiParser.parseSteps("""{"steps":["“复习第三章”。"]}""")
        assertEquals(listOf("复习第三章"), steps)
        assertFalse(steps.single().endsWith("。"))
        assertTrue(steps.single().startsWith("复习"))
    }
}