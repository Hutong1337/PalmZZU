package com.palmzzu.app.data.ai

import java.io.IOException

/** 传输层失败分类；UI 和作业仓库据此决定文案、是否给「重试」以及是否值得自动重试一次。 */
enum class AiFailureKind {
    NOT_CONFIGURED,
    INVALID_URL,
    AUTH,
    QUOTA,
    RATE_LIMIT,
    SERVER,
    TIMEOUT,
    NETWORK,
    TRUNCATED,
    INVALID_OUTPUT,
    INPUT_INVALID,
    UNKNOWN,
}

/**
 * 所有 AI 链路对外的统一异常。
 *
 * 保留旧的 `(message, cause)` 位置参数，避免改动既有调用点；
 * 新代码用命名参数带上 [kind]、[retryable] 等，让上层不再靠猜中文文案。
 */
class AiException(
    message: String,
    cause: Throwable? = null,
    val kind: AiFailureKind = AiFailureKind.UNKNOWN,
    val retryable: Boolean = true,
    val retryAfterMs: Long? = null,
    val httpCode: Int? = null,
) : IOException(message, cause)