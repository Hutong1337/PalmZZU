package com.palmzzu.app.data.ai

import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * OpenAI 兼容请求的失败分类与重试策略（纯函数，便于直接单测）。
 *
 * 重试只给「可能自愈」的情况：网络、流式首字/分片空闲超时、429、502/503/504；
 * 非流式整次超时不重试，避免把 150s/180s 的总预算翻倍。
 */
internal object OpenAiFailurePolicy {

    const val MAX_RETRY_AFTER_MS = 2_000L
    const val DEFAULT_RETRY_DELAY_MS = 300L
    private val RETRYABLE_SERVER_CODES = setOf(502, 503, 504)

    fun shouldRetry(error: AiException, streaming: Boolean): Boolean = error.retryable && when (error.kind) {
        AiFailureKind.NETWORK, AiFailureKind.RATE_LIMIT -> true
        AiFailureKind.TIMEOUT -> streaming
        AiFailureKind.SERVER -> error.httpCode in RETRYABLE_SERVER_CODES
        else -> false
    }

    fun mapIoFailure(e: java.io.IOException): AiException {
        val timeout = e is SocketTimeoutException ||
            (e is InterruptedIOException && e.message?.contains("timeout", ignoreCase = true) == true)
        return AiException(
            message = if (timeout) {
                "AI 响应超时，请重试或换更简单的题目"
            } else {
                "无法连接 AI 服务商，请检查网络或 Base URL"
            },
            cause = e,
            kind = if (timeout) AiFailureKind.TIMEOUT else AiFailureKind.NETWORK,
            retryable = true,
        )
    }

    fun httpException(
        code: Int,
        retryAfterHeader: String?,
        raw: String,
        json: Json,
    ): AiException {
        val providerMessage = runCatching {
            json.parseToJsonElement(raw).jsonObject["error"]?.jsonObject
                ?.get("message")?.jsonPrimitive?.content
        }.getOrNull()?.trim().orEmpty()

        val base = when (code) {
            400 -> "请求参数不被服务商接受"
            401 -> "API Key 无效或已过期"
            402 -> "账户余额不足"
            403 -> "无权访问该接口或模型"
            404 -> "接口地址不存在，请检查 Base URL"
            429 -> "请求过于频繁或额度已用尽"
            in 500..599 -> "AI 服务商暂时不可用"
            else -> "请求失败"
        }
        val detail = providerMessage.take(180).takeIf(String::isNotBlank)
        val message = if (detail == null) "$base（HTTP $code）" else "$base（HTTP $code）：$detail"
        val kind = when (code) {
            400 -> AiFailureKind.INPUT_INVALID
            401, 403 -> AiFailureKind.AUTH
            402 -> AiFailureKind.QUOTA
            404 -> AiFailureKind.INVALID_URL
            429 -> AiFailureKind.RATE_LIMIT
            in 500..599 -> AiFailureKind.SERVER
            else -> AiFailureKind.UNKNOWN
        }
        val retryable = code == 429 || code in RETRYABLE_SERVER_CODES
        return AiException(
            message = message,
            kind = kind,
            retryable = retryable,
            retryAfterMs = parseRetryAfterMs(retryAfterHeader),
            httpCode = code,
        )
    }

    /** 只认秒数形式；HTTP-date 对移动端短请求没意义，忽略并按默认退避。 */
    fun parseRetryAfterMs(header: String?): Long? {
        val seconds = header?.trim()?.toLongOrNull() ?: return null
        if (seconds < 0L) return null
        return seconds * 1_000L
    }
}