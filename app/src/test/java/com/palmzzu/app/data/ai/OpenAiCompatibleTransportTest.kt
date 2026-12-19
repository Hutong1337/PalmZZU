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
import okio.Source
import okio.Timeout
import okio.buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 传输层重试/退避边界：只给可能自愈的错误，且全程最多重试 1 次。 */
class OpenAiCompatibleTransportTest {

    private val ok = Outcome.Http(200, okBody("完成"))

    @Test
    fun `503 会重试一次并成功`() = runBlocking {
        val factory = ScriptedFactory(listOf(Outcome.Http(503, errorBody("busy")), ok))
        val result = OpenAiCompatibleTransport(factory).post(AiProviderConfig(apiKey = "k"), "{}")

        assertEquals("完成", result.content)
        assertEquals(2, factory.calls)
    }

    @Test
    fun `连续 503 只重试一次后抛出`() = runBlocking {
        val factory = ScriptedFactory(
            listOf(Outcome.Http(503, errorBody("busy")), Outcome.Http(503, errorBody("busy"))),
        )
        val error = runCatching {
            OpenAiCompatibleTransport(factory).post(AiProviderConfig(apiKey = "k"), "{}")
        }.exceptionOrNull()

        assertTrue(error is AiException)
        assertEquals(AiFailureKind.SERVER, (error as AiException).kind)
        assertEquals(2, factory.calls)
        assertTrue(error.retryable)
    }

    @Test
    fun `429 的 Retry-After 超过阈值时不重试`() = runBlocking {
        val factory = ScriptedFactory(
            listOf(Outcome.Http(429, errorBody("rate"), retryAfter = "5")),
        )
        val error = runCatching {
            OpenAiCompatibleTransport(factory).post(AiProviderConfig(apiKey = "k"), "{}")
        }.exceptionOrNull()

        assertTrue(error is AiException)
        assertEquals(AiFailureKind.RATE_LIMIT, (error as AiException).kind)
        assertEquals(5_000L, error.retryAfterMs)
        assertEquals(1, factory.calls)
    }

    @Test
    fun `429 无 Retry-After 时重试一次`() = runBlocking {
        // Retry-After: 0 保证测试不等待，同时覆盖 429 重试路径。
        val factory = ScriptedFactory(
            listOf(Outcome.Http(429, errorBody("rate"), retryAfter = "0"), ok),
        )
        val result = OpenAiCompatibleTransport(factory).post(AiProviderConfig(apiKey = "k"), "{}")

        assertEquals("完成", result.content)
        assertEquals(2, factory.calls)
    }

    @Test
    fun `参数错误不重试`() = runBlocking {
        val factory = ScriptedFactory(listOf(Outcome.Http(400, errorBody("bad request"))))
        val error = runCatching {
            OpenAiCompatibleTransport(factory).post(AiProviderConfig(apiKey = "k"), "{}")
        }.exceptionOrNull()

        assertTrue(error is AiException)
        assertEquals(AiFailureKind.INPUT_INVALID, (error as AiException).kind)
        assertEquals(1, factory.calls)
    }

    @Test
    fun `网络异常重试一次并成功`() = runBlocking {
        val factory = ScriptedFactory(
            listOf(Outcome.Failure(IOException("connection reset")), ok),
        )
        val result = OpenAiCompatibleTransport(factory).post(AiProviderConfig(apiKey = "k"), "{}")

        assertEquals("完成", result.content)
        assertEquals(2, factory.calls)
    }

    @Test
    fun `返回体无法解析时不重试`() = runBlocking {
        val factory = ScriptedFactory(listOf(Outcome.Http(200, "not json")))
        val error = runCatching {
            OpenAiCompatibleTransport(factory).post(AiProviderConfig(apiKey = "k"), "{}")
        }.exceptionOrNull()

        assertTrue(error is AiException)
        assertEquals(AiFailureKind.INVALID_OUTPUT, (error as AiException).kind)
        assertEquals(1, factory.calls)
    }

    @Test
    fun `思考耗尽预算导致空正文按截断处理且不重试`() = runBlocking {
        val body = """
            {"choices":[{"message":{"role":"assistant","content":"",
            "reasoning_content":"思考中"},"finish_reason":"length"}]}
        """.trimIndent()
        val factory = ScriptedFactory(listOf(Outcome.Http(200, body)))
        val error = runCatching {
            OpenAiCompatibleTransport(factory).post(AiProviderConfig(apiKey = "k"), "{}")
        }.exceptionOrNull()

        assertTrue(error is AiException)
        assertEquals(AiFailureKind.TRUNCATED, (error as AiException).kind)
        assertEquals(1, factory.calls)
    }

    @Test
    fun `非流式总超时不自动重试避免等待时间翻倍`() = runBlocking {
        val factory = ScriptedFactory(
            listOf(Outcome.Failure(SocketTimeoutException("timeout")), ok),
        )
        val error = runCatching {
            OpenAiCompatibleTransport(factory).post(AiProviderConfig(apiKey = "k"), "{}")
        }.exceptionOrNull()

        assertTrue(error is AiException)
        assertEquals(AiFailureKind.TIMEOUT, (error as AiException).kind)
        assertEquals(1, factory.calls)
    }

    @Test
    fun `响应体读到一半断流时按网络错误重试一次并成功`() = runBlocking {
        val factory = ScriptedFactory(listOf(Outcome.BrokenBody, ok))
        val result = OpenAiCompatibleTransport(factory).post(AiProviderConfig(apiKey = "k"), "{}")

        assertEquals("完成", result.content)
        assertEquals(2, factory.calls)
    }

    @Test
    fun `响应体连续断流时不暴露英文异常且给出中文提示`() = runBlocking {
        val factory = ScriptedFactory(listOf(Outcome.BrokenBody, Outcome.BrokenBody))
        val error = runCatching {
            OpenAiCompatibleTransport(factory).post(AiProviderConfig(apiKey = "k"), "{}")
        }.exceptionOrNull()

        assertTrue(error is AiException)
        assertEquals(AiFailureKind.NETWORK, (error as AiException).kind)
        assertTrue(error.retryable)
        assertTrue(error.message.orEmpty().contains("无法连接 AI 服务商"))
        assertEquals(2, factory.calls)
    }

    private fun okBody(content: String): String =
        """{"choices":[{"message":{"role":"assistant","content":"$content"},"finish_reason":"stop"}]}"""

    private fun errorBody(message: String): String =
        """{"error":{"message":"$message"}}"""

    private sealed class Outcome {
        data class Http(val code: Int, val body: String, val retryAfter: String? = null) : Outcome()
        data class Failure(val error: IOException) : Outcome()
        data object BrokenBody : Outcome()
    }

    private class ScriptedFactory(private val script: List<Outcome>) : Call.Factory {
        var calls = 0
            private set

        override fun newCall(request: Request): Call = ScriptedCall(request, script, this)

        fun record() {
            calls++
        }
    }

    private class ScriptedCall(
        private val original: Request,
        private val script: List<Outcome>,
        private val factory: ScriptedFactory,
    ) : Call {
        private var canceled = false

        override fun request(): Request = original

        override fun execute(): Response = throw UnsupportedOperationException("测试只用 enqueue")

        override fun enqueue(responseCallback: Callback) {
            val index = factory.calls
            factory.record()
            val outcome = script.getOrElse(index) { script.last() }
            when (outcome) {
                is Outcome.Failure -> responseCallback.onFailure(this, outcome.error)
                is Outcome.Http -> {
                    val builder = Response.Builder()
                        .request(original)
                        .protocol(Protocol.HTTP_1_1)
                        .code(outcome.code)
                        .message(if (outcome.code in 200..299) "OK" else "Error")
                        .body(StringBody(outcome.body))
                    if (outcome.retryAfter != null) builder.header("Retry-After", outcome.retryAfter)
                    responseCallback.onResponse(this, builder.build())
                }
                Outcome.BrokenBody -> {
                    val response = Response.Builder()
                        .request(original)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(BrokenBody())
                        .build()
                    responseCallback.onResponse(this, response)
                }
            }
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

    /** 模拟响应头已到、正文读到一半连接被掐断。 */
    private class BrokenBody : ResponseBody() {
        override fun contentType(): MediaType? = null

        override fun contentLength(): Long = 64L

        override fun source(): BufferedSource = object : Source {
            override fun read(sink: Buffer, byteCount: Long): Long =
                throw IOException("unexpected end of stream")

            override fun timeout(): Timeout = Timeout.NONE

            override fun close() = Unit
        }.buffer()
    }
}