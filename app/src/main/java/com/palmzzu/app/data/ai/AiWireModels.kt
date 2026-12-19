package com.palmzzu.app.data.ai

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
internal data class ChatMessage(
    val role: String,
    val content: String,
    /** 只在响应里出现：DeepSeek 开思考时，正文与思考过程分两个字段。 */
    @SerialName("reasoning_content") val reasoningContent: String? = null,
)

@Serializable
internal data class ChatRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val temperature: Double = 0.2,
    @SerialName("max_tokens") val maxTokens: Int = 500,
    val stream: Boolean = false,
)

@Serializable
internal data class ChatResponse(
    val choices: List<ChatChoice> = emptyList(),
)

@Serializable
internal data class ChatChoice(
    val message: ChatMessage? = null,
    /** `length` 表示被 max_tokens 截断；用于区分「空回复」和「被截断」。 */
    @SerialName("finish_reason") val finishReason: String? = null,
)

/**
 * 视觉请求体。
 *
 * `content` 在协议里既可以是字符串也可以是数组，用 [JsonElement] 承载：
 * system 用字符串（兼容性最好），user 用 `[{type:text},{type:image_url}]`。
 */
@Serializable
internal data class VisionRequest(
    val model: String,
    val messages: List<VisionMessage>,
    val temperature: Double = 0.2,
    @SerialName("max_tokens") val maxTokens: Int = 1_500,
    val stream: Boolean = false,
    val thinking: ThinkingConfig? = null,
)

@Serializable
internal data class VisionMessage(
    val role: String,
    val content: JsonElement,
)

@Serializable
internal data class ThinkingConfig(
    val type: String = "disabled",
)

/** SSE 流式分片：`data: {...}` 里只取 choices[0].delta 与 finish_reason。 */
@Serializable
internal data class StreamChunk(
    val choices: List<StreamChoice> = emptyList(),
)

@Serializable
internal data class StreamChoice(
    val delta: StreamDelta? = null,
    @SerialName("finish_reason") val finishReason: String? = null,
)

@Serializable
internal data class StreamDelta(
    val content: String? = null,
    @SerialName("reasoning_content") val reasoningContent: String? = null,
)