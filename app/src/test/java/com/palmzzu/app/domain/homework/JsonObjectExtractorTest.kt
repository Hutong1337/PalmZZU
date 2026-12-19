package com.palmzzu.app.domain.homework

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonObjectExtractorTest {

    @Test
    fun `字符串里的花括号与转义引号不影响配对`() {
        val raw = """{"verdict":"right","hint":"集合 {1,2} 和 \"引号 } 不算结束","x":"a\\"}""" + "}"
        val result = JsonObjectExtractor.extract(raw)
        assertTrue(result is JsonExtractResult.Found)
        val obj = (result as JsonExtractResult.Found).obj
        assertEquals("right", obj["verdict"]?.toString()?.trim('"'))
        assertTrue(obj["hint"]?.toString().orEmpty().contains("{1,2}"))
    }

    @Test
    fun `多个对象时跳过不符合要求的那个`() {
        val raw = """
            先说明一下 {"note":"草稿"}
            ```json
            {"verdict":"wrong","error_location":"移项符号"}
            ```
            再补一句 {"note":"结尾"}
        """.trimIndent()
        val result = JsonObjectExtractor.extract(raw) { it["verdict"] != null }
        assertTrue(result is JsonExtractResult.Found)
        assertEquals("wrong", (result as JsonExtractResult.Found).obj["verdict"]?.toString()?.trim('"'))
    }

    @Test
    fun `截断的 JSON 报告 Truncated`() {
        val result = JsonObjectExtractor.extract("""{"verdict":"right","solution":"先换元""")
        assertEquals(JsonExtractResult.Truncated, result)
    }

    @Test
    fun `完全没有对象报告 Missing`() {
        assertEquals(JsonExtractResult.Missing, JsonObjectExtractor.extract("完全不是 JSON"))
        assertEquals(JsonExtractResult.Missing, JsonObjectExtractor.extract(""))
    }

    @Test
    fun `非 JSON 的花括号文本不会挡住后面的合法对象`() {
        val raw = """结果如下 {见下} 然后 {"verdict":"right","confidence":0.9}"""
        val result = JsonObjectExtractor.extract(raw)
        assertTrue(result is JsonExtractResult.Found)
        val obj = (result as JsonExtractResult.Found).obj
        assertEquals("right", obj["verdict"]?.toString()?.trim('"'))
    }
}