package com.palmzzu.app.data.ai

import kotlinx.serialization.json.Json
import okio.BufferedSource

/**
 * OpenAI 兼容 SSE 响应解析：只累计正文与进度，不提前解析半截 JSON。
 *
 * 由 [OpenAiCompatibleTransport] 的流式请求调用；独立成文件便于单测覆盖
 * 空响应、只有思考内容、截断 finish_reason 等边界。
 */
internal class OpenAiSseReader(
    private val json: Json,
) {

    fun read(
        source: BufferedSource,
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

    private companion object {
        const val STREAM_PROGRESS_STEP = 8
    }
}

/** 模型没有返回正文时，按 finish_reason 与是否只有思考内容给出可操作的中文提示。 */
internal fun emptyContentMessage(choice: ChatChoice, reasoningPresent: Boolean): String =
    when {
        choice.finishReason == "length" && reasoningPresent ->
            "模型把 max_tokens 用在了思考过程上，请调大 max_tokens 或关闭思考模式"
        choice.finishReason == "length" -> "输出达到 max_tokens 上限，请调大后重试"
        reasoningPresent -> "模型只返回了思考内容，请调大 max_tokens 或关闭思考模式"
        else -> "服务商返回了空内容"
    }