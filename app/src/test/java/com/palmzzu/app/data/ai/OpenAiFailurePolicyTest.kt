package com.palmzzu.app.data.ai

import java.net.SocketTimeoutException
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAiFailurePolicyTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `只有可能自愈的失败允许重试 且非流式总超时不重试`() {
        val timeout = AiException("超时", kind = AiFailureKind.TIMEOUT, retryable = true)
        assertTrue(OpenAiFailurePolicy.shouldRetry(timeout, streaming = true))
        assertFalse(OpenAiFailurePolicy.shouldRetry(timeout, streaming = false))

        val network = AiException("断网", kind = AiFailureKind.NETWORK, retryable = true)
        assertTrue(OpenAiFailurePolicy.shouldRetry(network, streaming = false))

        val rate = AiException("限流", kind = AiFailureKind.RATE_LIMIT, retryable = true)
        assertTrue(OpenAiFailurePolicy.shouldRetry(rate, streaming = false))

        val server503 = AiException("503", kind = AiFailureKind.SERVER, retryable = true, httpCode = 503)
        val server500 = AiException("500", kind = AiFailureKind.SERVER, retryable = true, httpCode = 500)
        assertTrue(OpenAiFailurePolicy.shouldRetry(server503, streaming = false))
        assertFalse(OpenAiFailurePolicy.shouldRetry(server500, streaming = true))
    }

    @Test
    fun `HTTP 错误按状态码分类并截取服务商提示 超长 Retry-After 不生效`() {
        val auth = OpenAiFailurePolicy.httpException(401, null, """{"error":{"message":"bad key"}}""", json)
        assertEquals(AiFailureKind.AUTH, auth.kind)
        assertEquals(401, auth.httpCode)
        assertFalse(auth.retryable)
        assertTrue(auth.message.orEmpty().contains("bad key"))

        val rate = OpenAiFailurePolicy.httpException(429, "2", "{}", json)
        assertEquals(AiFailureKind.RATE_LIMIT, rate.kind)
        assertEquals(2_000L, rate.retryAfterMs)
        assertTrue(rate.retryable)

        assertNull(OpenAiFailurePolicy.parseRetryAfterMs("-1"))
        assertNull(OpenAiFailurePolicy.parseRetryAfterMs("Wed, 21 Oct 2026 07:28:00 GMT"))
        assertNull(OpenAiFailurePolicy.parseRetryAfterMs("1.5"))
        assertEquals(3_000L, OpenAiFailurePolicy.parseRetryAfterMs(" 3 "))
    }

    @Test
    fun `IO 失败区分超时与断网并统一中文提示`() {
        val timeout = OpenAiFailurePolicy.mapIoFailure(SocketTimeoutException("read timed out"))
        assertEquals(AiFailureKind.TIMEOUT, timeout.kind)
        assertTrue(timeout.message.orEmpty().contains("超时"))

        val network = OpenAiFailurePolicy.mapIoFailure(java.io.IOException("unexpected end of stream"))
        assertEquals(AiFailureKind.NETWORK, network.kind)
        assertTrue(network.message.orEmpty().contains("无法连接"))
        assertTrue(network.retryable)
    }
}