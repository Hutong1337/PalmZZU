package com.palmzzu.app.data.ai

import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * OpenAI 兼容 Chat Completions 的传输层：拼请求、分阶段超时、错误分类、一次重试。
 *
 * 重试只给「可能自愈」的情况：网络/超时、429、502/503/504，且全程最多重试 1 次；
 * 参数错误（400/401/402/403/404）、取消、JSON 解析失败、截断都不自动重试，
 * 避免把一次必然失败的请求重复计费，也避免把取消操作变成后台继续跑。
 */
internal class OpenAiCompatibleTransport(
    private val callFactory: Call.Factory,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    suspend fun post(
        config: AiProviderConfig,
        body: String,
        readTimeoutMs: Int = 60_000,
        callTimeoutMs: Int = 90_000,
        stream: Boolean = false,
        fallbackBody: String? = null,
        onProgress: ((AiStreamProgress) -> Unit)? = null,
    ): AiCompletion {
        val key = config.apiKey.trim()
        if (key.isBlank()) {
            throw AiException(
                "还没有配置 API Key",
                kind = AiFailureKind.NOT_CONFIGURED,
                retryable = false,
            )
        }
        val url = runCatching { AiEndpoint.chatUrl(config.effectiveBaseUrl) }
            .getOrElse {
                throw AiException(
                    it.message ?: "Base URL 不正确",
                    cause = it,
                    kind = AiFailureKind.INVALID_URL,
                    retryable = false,
                )
            }
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $key")
            .header("Accept", if (stream) "text/event-stream" else "application/json")
            .post(body.toRequestBody(JSON_MEDIA))
            .build()

        var streaming = stream && onProgress != null
        var activeRequest = request
        var retried = false
        while (true) {
            try {
                return if (streaming) {
                    executeStreamOnce(activeRequest, callTimeoutMs, onProgress!!)
                } else {
                    executeOnce(activeRequest, readTimeoutMs, callTimeoutMs)
                }
            } catch (fallback: StreamFallbackException) {
                // 非 SSE 响应或官方 400：只降级一次非流式，之后按普通请求的规则处理。
                streaming = false
                val nonStreamBody = fallbackBody
                    ?: body.replace("\"stream\":true", "\"stream\":false")
                activeRequest = request.newBuilder()
                    .header("Accept", "application/json")
                    .post(nonStreamBody.toRequestBody(JSON_MEDIA))
                    .build()
            } catch (error: AiException) {
                if (retried || !shouldRetry(error, streaming)) throw error
                val waitMs = error.retryAfterMs
                if (waitMs != null && waitMs > MAX_RETRY_AFTER_MS) throw error
                retried = true
                delay((waitMs ?: DEFAULT_RETRY_DELAY_MS).coerceAtLeast(0L))
            }
        }
    }

    private fun shouldRetry(error: AiException, streaming: Boolean): Boolean = error.retryable && when (error.kind) {
        AiFailureKind.NETWORK, AiFailureKind.RATE_LIMIT -> true
        // 流式的 20s 首字/分片空闲超时重试一次无伤大雅；非流式的 45/150/180s 是整次总预算，
        // 再重试一次等于让用户最多等 2 倍（详解会到 6 分钟），直接交给用户点「重试」。
        AiFailureKind.TIMEOUT -> streaming
        AiFailureKind.SERVER -> error.httpCode in RETRYABLE_SERVER_CODES
        else -> false
    }

    private suspend fun executeOnce(
        request: Request,
        readTimeoutMs: Int,
        callTimeoutMs: Int,
    ): AiCompletion {
        val call = try {
            newCall(request, readTimeoutMs, callTimeoutMs)
        } catch (error: Exception) {
            throw AiException(
                "无法创建 AI 请求：${error.message ?: "未知错误"}",
                cause = error,
                kind = AiFailureKind.INVALID_URL,
                retryable = false,
            )
        }
        return suspendCancellableCoroutine { continuation ->
            // 关闭页面/取消检查会取消协程；必须同时取消底层 HTTP，避免继续计费。
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: java.io.IOException) {
                    if (!continuation.isActive) return
                    continuation.resumeWithException(mapIoFailure(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching { response.use { readCompletion(it) } }
                    if (!continuation.isActive) return
                    result.fold(
                        onSuccess = { continuation.resume(it) },
                        onFailure = { error ->
                            // 响应头到了但读正文时断流也会抛 IOException；必须和连接失败一样
                            // 归一成中文网络错误，不能把 "unexpected end of stream" 直接露给用户。
                            val mapped = if (error is java.io.IOException && error !is AiException) {
                                mapIoFailure(error)
                            } else {
                                error
                            }
                            continuation.resumeWithException(mapped)
                        },
                    )
                }
            })
        }
    }

    /**
     * 官方 DeepSeek 的 SSE 流式请求（手写 `readUtf8Line()`，不引 okhttp-sse）：
     * 读超时 20s 同时充当「首字超时 / 分片空闲超时」，总时长仍由 callTimeout 控制；
     * 分片只累计正文与进度，不提前解析半截 JSON；最终结果仍交给同一套解析与 Guard。
     */
    private suspend fun executeStreamOnce(
        request: Request,
        callTimeoutMs: Int,
        onProgress: (AiStreamProgress) -> Unit,
    ): AiCompletion {
        val call = try {
            newCall(request, STREAM_IDLE_TIMEOUT_MS, callTimeoutMs)
        } catch (error: Exception) {
            throw AiException(
                "无法创建 AI 请求：${error.message ?: "未知错误"}",
                cause = error,
                kind = AiFailureKind.INVALID_URL,
                retryable = false,
            )
        }
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: java.io.IOException) {
                    if (!continuation.isActive) return
                    continuation.resumeWithException(mapIoFailure(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    if (!continuation.isActive) {
                        response.close()
                        return
                    }
                    try {
                        val completion = response.use { resp ->
                            if (resp.code == 400) {
                                resp.body?.string()
                                throw StreamFallbackException()
                            }
                            if (!resp.isSuccessful) {
                                throw httpException(
                                    resp.code,
                                    resp.header("Retry-After"),
                                    resp.body?.string().orEmpty(),
                                )
                            }
                            val contentType = resp.header("Content-Type").orEmpty()
                            if (!contentType.contains("text/event-stream", ignoreCase = true)) {
                                throw StreamFallbackException()
                            }
                            val source = resp.body?.source()
                                ?: throw AiException(
                                    "服务商返回了空内容",
                                    kind = AiFailureKind.INVALID_OUTPUT,
                                    retryable = false,
                                )
                            readSse(source, onProgress)
                        }
                        if (continuation.isActive) continuation.resume(completion)
                    } catch (fallback: StreamFallbackException) {
                        if (continuation.isActive) continuation.resumeWithException(fallback)
                    } catch (error: AiException) {
                        if (continuation.isActive) continuation.resumeWithException(error)
                    } catch (error: java.io.IOException) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(mapIoFailure(error))
                        }
                    } catch (error: Exception) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(
                                AiException(
                                    "AI 返回格式无法解析",
                                    cause = error,
                                    kind = AiFailureKind.INVALID_OUTPUT,
                                    retryable = false,
                                ),
                            )
                        }
                    }
                }
            })
        }
    }

    private fun readSse(
        source: okio.BufferedSource,
        onProgress: (AiStreamProgress) -> Unit,
    ): AiCompletion {
        val content = StringBuilder()
        var reasoning = false
        var finishReason: String? = null
        var receivedFirstToken = false
        var lastReported = 0
        while (true) {
            val line = source.readUtf8Line() ?: break
            val trimmed = line.trim()
            if (trimmed.isEmpty() || !trimmed.startsWith("data:")) continue
            val data = trimmed.removePrefix("data:").trim()
            if (data == "[DONE]") break
            val chunk = runCatching {
                json.decodeFromString(StreamChunk.serializer(), data)
            }.getOrNull() ?: continue
            val choice = chunk.choices.firstOrNull() ?: continue
            val delta = choice.delta
            val text = delta?.content.orEmpty()
            val thought = delta?.reasoningContent.orEmpty()
            if (text.isNotEmpty() || thought.isNotEmpty()) {
                val wasFirst = receivedFirstToken
                receivedFirstToken = true
                if (thought.isNotEmpty()) reasoning = true
                if (text.isNotEmpty()) content.append(text)
                val generated = content.length
                if (!wasFirst || generated - lastReported >= STREAM_PROGRESS_STEP) {
                    lastReported = generated
                    onProgress(AiStreamProgress(receivedFirstToken = true, generatedChars = generated))
                }
            }
            if (!choice.finishReason.isNullOrBlank()) finishReason = choice.finishReason
        }
        val finalContent = content.toString().trim()
        if (finalContent.isBlank()) {
            val truncated = finishReason == "length"
            val emptyChoice = ChatChoice(
                message = if (reasoning) ChatMessage("assistant", "", "reasoning") else null,
                finishReason = finishReason,
            )
            throw AiException(
                message = emptyContentMessage(emptyChoice, reasoning),
                kind = if (truncated) AiFailureKind.TRUNCATED else AiFailureKind.INVALID_OUTPUT,
                retryable = false,
            )
        }
        if (lastReported != finalContent.length) {
            onProgress(AiStreamProgress(receivedFirstToken = true, generatedChars = finalContent.length))
        }
        return AiCompletion(
            content = finalContent,
            finishReason = finishReason,
            reasoningPresent = reasoning,
        )
    }

    private fun mapIoFailure(e: java.io.IOException): AiException {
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

    private class StreamFallbackException : Exception()

    /**
     * 分阶段超时：连接 15s、写 30s 固定；读与总时长按请求类型调整
     * （识别 45s、简评 150s、详解 180s、文本摘要 90s）。
     * 自定义的 okhttp 客户端只通过 newBuilder 复制派生，保留连接池与调度器；
     * 单测里的假 Call.Factory 不受影响。
     */
    private fun newCall(request: Request, readTimeoutMs: Int, callTimeoutMs: Int): Call {
        val factory = callFactory
        if (factory is OkHttpClient) {
            val client = factory.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(readTimeoutMs.toLong().coerceAtLeast(1_000L), TimeUnit.MILLISECONDS)
                .callTimeout(callTimeoutMs.toLong().coerceAtLeast(1_000L), TimeUnit.MILLISECONDS)
                .build()
            return client.newCall(request)
        }
        return factory.newCall(request)
    }

    private fun readCompletion(response: Response): AiCompletion {
        val raw = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
            throw httpException(response.code, response.header("Retry-After"), raw)
        }
        val choice = runCatching {
            json.decodeFromString(ChatResponse.serializer(), raw).choices.firstOrNull()
        }.getOrElse {
            throw AiException(
                "AI 返回格式无法解析",
                cause = it,
                kind = AiFailureKind.INVALID_OUTPUT,
                retryable = false,
            )
        } ?: throw AiException(
            "服务商没有返回结果",
            kind = AiFailureKind.INVALID_OUTPUT,
            retryable = false,
        )
        val content = choice.message?.content.orEmpty().trim()
        val reasoningPresent = !choice.message?.reasoningContent.isNullOrBlank()
        if (content.isBlank()) {
            val truncated = choice.finishReason == "length"
            throw AiException(
                message = emptyContentMessage(choice, reasoningPresent),
                kind = if (truncated) AiFailureKind.TRUNCATED else AiFailureKind.INVALID_OUTPUT,
                retryable = false,
            )
        }
        return AiCompletion(
            content = content,
            finishReason = choice.finishReason,
            reasoningPresent = reasoningPresent,
        )
    }

    private fun httpException(code: Int, retryAfterHeader: String?, raw: String): AiException {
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
        val retryAfterMs = parseRetryAfterMs(retryAfterHeader)
        return AiException(
            message = message,
            kind = kind,
            retryable = retryable,
            retryAfterMs = retryAfterMs,
            httpCode = code,
        )
    }

    /** 只认秒数形式；HTTP-date 对移动端短请求没意义，忽略并按默认退避。 */
    private fun parseRetryAfterMs(header: String?): Long? {
        val seconds = header?.trim()?.toLongOrNull() ?: return null
        if (seconds < 0L) return null
        return seconds * 1_000L
    }

    private fun emptyContentMessage(choice: ChatChoice, reasoningPresent: Boolean): String =
        when {
            choice.finishReason == "length" && reasoningPresent ->
                "模型把 max_tokens 用在了思考过程上，请调大 max_tokens 或关闭思考模式"
            choice.finishReason == "length" -> "输出达到 max_tokens 上限，请调大后重试"
            reasoningPresent -> "模型只返回了思考内容，请调大 max_tokens 或关闭思考模式"
            else -> "服务商返回了空内容"
        }

    private companion object {
        val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        const val CONNECT_TIMEOUT_SECONDS = 15L
        const val WRITE_TIMEOUT_SECONDS = 30L
        const val MAX_RETRY_AFTER_MS = 2_000L
        const val DEFAULT_RETRY_DELAY_MS = 300L
        const val STREAM_IDLE_TIMEOUT_MS = 20_000
        const val STREAM_PROGRESS_STEP = 8
        val RETRYABLE_SERVER_CODES = setOf(502, 503, 504)
    }
}