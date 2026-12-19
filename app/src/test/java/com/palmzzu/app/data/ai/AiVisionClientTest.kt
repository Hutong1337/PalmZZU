package com.palmzzu.app.data.ai

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.Timeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 视觉链路的请求组装与错误映射。
 *
 * 这里不连真实服务商：断言只覆盖「发出去的 JSON 长什么样」和「失败怎么翻译」，
 * 真实模型能力已用 `deepseek-flash` 实测过（见 2026-12-11 记忆）。
 */
class AiVisionClientTest {

    /** 带真实文件头，用来验证 [AiImage.of] 的格式嗅探，而不是只看扩展名。 */
    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0x11)
    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    @Test
    fun `多张图片按顺序组装成 content 数组`() = runBlocking {
        val factory = RecordingFactory(200, okBody("识别完成"))
        val client = AiSummaryClient(callFactory = factory)

        val result = client.vision(
            config = AiProviderConfig(apiKey = "test-key"),
            prompt = "读出题号与题面",
            system = "只输出题面文本",
            images = listOf(AiImage.of(jpeg), AiImage.of(png)),
        )

        assertEquals("识别完成", result.content)
        assertEquals("stop", result.finishReason)
        assertTrue(!result.reasoningPresent)
        val payload = Json.parseToJsonElement(factory.bodies.single()).jsonObject
        assertEquals("deepseek-chat", payload["model"]!!.jsonPrimitive.content)

        val messages = payload["messages"]!!.jsonArray
        assertEquals(2, messages.size)
        assertEquals("system", messages[0].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals(
            "只输出题面文本",
            messages[0].jsonObject["content"]!!.jsonPrimitive.content,
        )

        val content = messages[1].jsonObject["content"]!!.jsonArray
        assertEquals(3, content.size)
        assertEquals("text", content[0].jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("读出题号与题面", content[0].jsonObject["text"]!!.jsonPrimitive.content)

        val first = content[1].jsonObject["image_url"]!!.jsonObject["url"]!!.jsonPrimitive.content
        assertTrue(first.startsWith("data:image/jpeg;base64,"))
        val second = content[2].jsonObject["image_url"]!!.jsonObject["url"]!!.jsonPrimitive.content
        // 仅靠扩展名会把相册导入的 PNG 声明成 JPEG，进而被服务商 400。
        assertTrue(second.startsWith("data:image/png;base64,"))
    }

    @Test
    fun `只有 DeepSeek 才发送关闭思考参数`() = runBlocking {
        val deepseek = RecordingFactory(200, okBody("ok"))
        AiSummaryClient(callFactory = deepseek).vision(
            config = AiProviderConfig(provider = AiProvider.DEEPSEEK, apiKey = "k"),
            prompt = "识别",
            images = listOf(AiImage(jpeg)),
            thinking = AiThinking.DISABLED,
        )
        val payload = Json.parseToJsonElement(deepseek.bodies.single()).jsonObject
        assertEquals(
            "disabled",
            payload["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content,
        )
        // 开思考时的默认预算必须够用，否则 600 tokens 会被 reasoning 吃光。
        assertEquals("1500", payload["max_tokens"]!!.jsonPrimitive.content)
        assertTrue(deepseek.bodies.single().contains("\"stream\":false"))

        val auto = RecordingFactory(200, okBody("ok"))
        AiSummaryClient(callFactory = auto).vision(
            config = AiProviderConfig(apiKey = "k"),
            prompt = "识别",
            images = listOf(AiImage(jpeg)),
        )
        assertNull(Json.parseToJsonElement(auto.bodies.single()).jsonObject["thinking"])

        val custom = RecordingFactory(200, okBody("ok"))
        AiSummaryClient(callFactory = custom).vision(
            config = AiProviderConfig(provider = AiProvider.CUSTOM, apiKey = "k"),
            prompt = "识别",
            images = listOf(AiImage(jpeg)),
            thinking = AiThinking.DISABLED,
        )
        // 自定义服务商不一定是 DeepSeek 兼容端点，未知参数会被直接拒绝。
        assertNull(Json.parseToJsonElement(custom.bodies.single()).jsonObject["thinking"])
    }

    @Test
    fun `视觉请求的 HTTP 错误与文本链路同一套映射`() = runBlocking {
        val factory = RecordingFactory(429, """{"error":{"message":"rate limited"}}""")
        val error = runCatching {
            AiSummaryClient(callFactory = factory).vision(
                config = AiProviderConfig(apiKey = "k"),
                prompt = "识别",
                images = listOf(AiImage(jpeg)),
            )
        }.exceptionOrNull()

        assertTrue(error is AiException)
        val message = error.orEmptyMessage()
        assertTrue(message.contains("请求过于频繁"))
        assertTrue(message.contains("rate limited"))
    }

    @Test
    fun `只有思考没有正文时给出可操作的错误`() = runBlocking {
        val body = """
            {"choices":[{"message":{"role":"assistant","content":"",
            "reasoning_content":"先判断题型……"},"finish_reason":"length"}]}
        """.trimIndent()
        val error = runCatching {
            AiSummaryClient(callFactory = RecordingFactory(200, body)).vision(
                config = AiProviderConfig(apiKey = "k"),
                prompt = "识别",
                images = listOf(AiImage(jpeg)),
            )
        }.exceptionOrNull()

        assertTrue(error is AiException)
        val message = error.orEmptyMessage()
        assertTrue(message.contains("max_tokens"))
        assertTrue(message.contains("思考"))
    }

    @Test
    fun `超过图片数量或体积上限时不发请求`() = runBlocking {
        val tooMany = RecordingFactory(200, okBody("ok"))
        val manyError = runCatching {
            AiSummaryClient(callFactory = tooMany).vision(
                config = AiProviderConfig(apiKey = "k"),
                prompt = "识别",
                images = List(10) { AiImage(jpeg) },
            )
        }.exceptionOrNull()
        assertTrue(manyError is AiException)
        assertTrue(manyError.orEmptyMessage().contains("最多"))
        assertTrue(tooMany.bodies.isEmpty())

        val tooBig = RecordingFactory(200, okBody("ok"))
        val bigError = runCatching {
            AiSummaryClient(callFactory = tooBig).vision(
                config = AiProviderConfig(apiKey = "k"),
                prompt = "识别",
                images = listOf(AiImage(ByteArray(2 * 1024 * 1024 + 1))),
            )
        }.exceptionOrNull()
        assertTrue(bigError is AiException)
        assertTrue(bigError.orEmptyMessage().contains("压缩"))
        assertTrue(tooBig.bodies.isEmpty())
    }

    private fun okBody(content: String): String =
        """{"choices":[{"message":{"role":"assistant","content":"$content"},"finish_reason":"stop"}]}"""

    private fun Throwable?.orEmptyMessage(): String = this?.message.orEmpty()

    /** 记录请求体；响应按固定 code/body 立即回调。 */
    private class RecordingFactory(
        private val code: Int,
        private val body: String,
    ) : Call.Factory {
        val bodies = mutableListOf<String>()

        override fun newCall(request: Request): Call = RecordingCall(request, code, body, bodies)
    }

    private class RecordingCall(
        private val original: Request,
        private val code: Int,
        private val body: String,
        private val bodies: MutableList<String>,
    ) : Call {
        override fun request(): Request = original

        override fun execute(): Response = throw UnsupportedOperationException("测试只用 enqueue")

        override fun enqueue(responseCallback: Callback) {
            val buffer = Buffer()
            original.body?.writeTo(buffer)
            bodies += buffer.readUtf8()
            val response = Response.Builder()
                .request(original)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code in 200..299) "OK" else "Error")
                .body(StringBody(body))
                .build()
            responseCallback.onResponse(this, response)
        }

        override fun cancel() = Unit

        override fun isCanceled(): Boolean = false

        override fun isExecuted(): Boolean = false

        override fun timeout(): Timeout = Timeout.NONE

        override fun clone(): Call = this
    }

    private class StringBody(private val text: String) : ResponseBody() {
        override fun contentType(): MediaType? = null

        override fun contentLength(): Long = text.toByteArray(Charsets.UTF_8).size.toLong()

        override fun source(): BufferedSource = Buffer().writeUtf8(text)
    }
}
