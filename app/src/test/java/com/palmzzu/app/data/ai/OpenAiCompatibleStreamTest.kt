package com.palmzzu.app.data.ai

import java.io.IOException
import java.net.SocketTimeoutException
import kotlinx.coroutines.runBlocking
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** P1-1：官方 DeepSeek 的 SSE 进度、降级与取消/超时边界。 */
class OpenAiCompatibleStreamTest {

    private val config = AiProviderConfig(provider = AiProvider.DEEPSEEK, apiKey = "k")

    @Test
    fun `SSE 分片累计正文 只在首字和每 8 字上报进度`() = runBlocking {
        val sse = listOf(
            """data: {"choices":[{"delta":{"reasoning_content":"先想"}}]}""",
            """data: {"choices":[{"delta":{"content":"你"}}]}""",
            """data: {"choices":[{"delta":{"content":"好"}}]}""",
            """data: {"choices":[{"delta":{"content":"，世界"}}]}""",
            """data: {"choices":[{"delta":{},"finish_reason":"stop"}]}""",
            "data: [DONE]",
        ).joinToString("\n\n") + "\n\n"
        val factory = ScriptedFactory(listOf(Step(code = 200, body = sse, contentType = "text/event-stream; charset=utf-8")))
        val progress = mutableListOf<AiStreamProgress>()

        val result = OpenAiCompatibleTransport(factory).post(
            config = config,
            body = """{"stream":true}""",
            callTimeoutMs = 30_000,
            stream = true,
            fallbackBody = """{"stream":false}""",
            onProgress = { progress += it },
        )

        assertEquals("你好，世界", result.content)
        assertEquals("stop", result.finishReason)
        assertTrue(result.reasoningPresent)
        assertEquals(1, factory.requests.size)
        // 首字来自 reasoning 时字数还是 0；最终补齐到 5 字。
        assertEquals(AiStreamProgress(receivedFirstToken = true, generatedChars = 0), progress.first())
        assertEquals(5, progress.last().generatedChars)
    }

    @Test
    fun `非 SSE 响应降级一次非流式`() = runBlocking {
        val factory = ScriptedFactory(
            listOf(
                Step(code = 200, body = okBody("server ignored stream")),
                Step(code = 200, body = okBody("降级结果")),
            ),
        )
        val progress = mutableListOf<AiStreamProgress>()

        val result = OpenAiCompatibleTransport(factory).post(
            config = config,
            body = """{"stream":true}""",
            stream = true,
            fallbackBody = """{"stream":false}""",
            onProgress = { progress += it },
        )

        assertEquals("降级结果", result.content)
        assertEquals(2, factory.requests.size)
        assertEquals("application/json", factory.requests[1].header("Accept"))
        assertTrue(factory.bodies[1].contains("\"stream\":false"))
        assertTrue(progress.isEmpty())
    }

    @Test
    fun `流式 400 降级一次非流式`() = runBlocking {
        val factory = ScriptedFactory(
            listOf(
                Step(code = 400, body = errorBody("stream not supported")),
                Step(code = 200, body = okBody("非流式成功")),
            ),
        )

        val result = OpenAiCompatibleTransport(factory).post(
            config = config,
            body = """{"stream":true}""",
            stream = true,
            fallbackBody = """{"stream":false}""",
            onProgress = {},
        )

        assertEquals("非流式成功", result.content)
        assertEquals(2, factory.requests.size)
    }

    @Test
    fun `流式首包超时映射 TIMEOUT 并最多重试一次`() = runBlocking {
        val factory = ScriptedFactory(
            listOf(
                Step(failure = SocketTimeoutException("timeout")),
                Step(failure = SocketTimeoutException("timeout")),
            ),
        )
        val error = runCatching {
            OpenAiCompatibleTransport(factory).post(
                config = config,
                body = """{"stream":true}""",
                stream = true,
                fallbackBody = """{"stream":false}""",
                onProgress = {},
            )
        }.exceptionOrNull()

        assertTrue(error is AiException)
        assertEquals(AiFailureKind.TIMEOUT, (error as AiException).kind)
        assertTrue(error.retryable)
        assertEquals(2, factory.requests.size)
    }

    @Test
    fun `只有官方 DeepSeek 且传入进度回调才启用流式`() = runBlocking {
        val sse = """data: {"choices":[{"delta":{"content":"好"},"finish_reason":"stop"}]}""" + "\n\ndata: [DONE]\n\n"
        val deepseek = ScriptedFactory(listOf(Step(code = 200, body = sse, contentType = "text/event-stream")))
        val progress = mutableListOf<AiStreamProgress>()
        val client = AiSummaryClient(callFactory = deepseek)
        val result = client.vision(
            config = AiProviderConfig(provider = AiProvider.DEEPSEEK, apiKey = "k"),
            prompt = "检查",
            images = listOf(AiImage(jpeg)),
            onProgress = { progress += it },
        )
        assertEquals("好", result.content)
        assertTrue(deepseek.bodies.single().contains("\"stream\":true"))
        assertTrue(progress.isNotEmpty())

        val custom = ScriptedFactory(listOf(Step(code = 200, body = okBody("自定义结果"))))
        var customProgressCalled = false
        val customResult = AiSummaryClient(callFactory = custom).vision(
            config = AiProviderConfig(provider = AiProvider.CUSTOM, apiKey = "k"),
            prompt = "检查",
            images = listOf(AiImage(jpeg)),
            onProgress = { customProgressCalled = true },
        )
        assertEquals("自定义结果", customResult.content)
        assertTrue(custom.bodies.single().contains("\"stream\":false"))
        assertFalse(customProgressCalled)
    }

    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0x11)

    private fun okBody(content: String): String =
        """{"choices":[{"message":{"role":"assistant","content":"$content"},"finish_reason":"stop"}]}"""

    private fun errorBody(message: String): String =
        """{"error":{"message":"$message"}}"""

    private data class Step(
        val code: Int = 200,
        val body: String = "",
        val contentType: String = "application/json",
        val retryAfter: String? = null,
        val failure: IOException? = null,
    )

    private class ScriptedFactory(private val script: List<Step>) : Call.Factory {
        val requests = mutableListOf<Request>()
        val bodies = mutableListOf<String>()

        override fun newCall(request: Request): Call = ScriptedCall(request, script, requests, bodies)
    }

    private class ScriptedCall(
        private val original: Request,
        private val script: List<Step>,
        private val requests: MutableList<Request>,
        private val bodies: MutableList<String>,
    ) : Call {
        private var canceled = false

        override fun request(): Request = original

        override fun execute(): Response = throw UnsupportedOperationException("测试只用 enqueue")

        override fun enqueue(responseCallback: Callback) {
            val index = requests.size
            requests += original
            val buffer = Buffer()
            original.body?.writeTo(buffer)
            bodies += buffer.readUtf8()
            val step = script.getOrElse(index) { script.last() }
            if (step.failure != null) {
                responseCallback.onFailure(this, step.failure)
                return
            }
            val builder = Response.Builder()
                .request(original)
                .protocol(Protocol.HTTP_1_1)
                .code(step.code)
                .message(if (step.code in 200..299) "OK" else "Error")
                .body(StringBody(step.body))
            if (step.contentType.isNotBlank()) builder.header("Content-Type", step.contentType)
            if (step.retryAfter != null) builder.header("Retry-After", step.retryAfter)
            responseCallback.onResponse(this, builder.build())
        }

        override fun cancel() {
            canceled = true
        }

        override fun isCanceled(): Boolean = canceled

        override fun isExecuted(): Boolean = true

        override fun timeout(): Timeout = Timeout.NONE

        override fun clone(): Call = this
    }

    private class StringBody(private val text: String) : ResponseBody() {
        override fun contentType(): MediaType? = null

        override fun contentLength(): Long = text.toByteArray(Charsets.UTF_8).size.toLong()

        override fun source(): BufferedSource = Buffer().writeUtf8(text)
    }
}