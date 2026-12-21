package com.palmzzu.app.data.ai

import kotlinx.serialization.json.Json
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class OpenAiSseReaderTest {

    private val reader = OpenAiSseReader(
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
        },
    )

    private fun delta(content: String?, reasoning: String? = null, finish: String? = null): String {
        val fields = buildList {
            if (content != null) add("\"content\":\"$content\"")
            if (reasoning != null) add("\"reasoning_content\":\"$reasoning\"")
        }.joinToString(",")
        val finishField = finish?.let { ",\"finish_reason\":\"$it\"" }.orEmpty()
        return "data: {\"choices\":[{\"delta\":{$fields}$finishField}]}"
    }

    @Test
    fun `按分片累计正文并只在首字与结尾上报进度`() {
        val source = Buffer().writeUtf8(
            listOf(
                ": keep-alive",
                "",
                delta(content = "1234"),
                delta(content = "5678", reasoning = "想一想"),
                "data: not-json",
                delta(content = "90"),
                "data: [DONE]",
                delta(content = "不会再读"),
            ).joinToString("\n"),
        )
        val progress = mutableListOf<AiStreamProgress>()

        val completion = reader.read(source) { progress += it }

        assertEquals("1234567890", completion.content)
        assertTrue(completion.reasoningPresent)
        assertEquals(listOf(4, 10), progress.map { it.generatedChars })
        assertTrue(progress.all { it.receivedFirstToken })
    }

    @Test
    fun `只有思考内容且正常结束时报错为只返回思考内容`() {
        val source = Buffer().writeUtf8(delta(content = "", reasoning = "我在想", finish = "stop"))
        try {
            reader.read(source) {}
            fail("应当抛出 AiException")
        } catch (error: AiException) {
            assertEquals(AiFailureKind.INVALID_OUTPUT, error.kind)
            assertTrue(error.message.orEmpty().contains("只返回了思考内容"))
            assertFalse(error.retryable)
        }
    }

    @Test
    fun `思考耗尽长度上限时报截断并提示关闭思考`() {
        val source = Buffer().writeUtf8(delta(content = null, reasoning = "很长", finish = "length"))
        try {
            reader.read(source) {}
            fail("应当抛出 AiException")
        } catch (error: AiException) {
            assertEquals(AiFailureKind.TRUNCATED, error.kind)
            assertTrue(error.message.orEmpty().contains("思考过程"))
        }
    }
}