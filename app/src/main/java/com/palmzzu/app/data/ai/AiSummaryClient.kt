package com.palmzzu.app.data.ai

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

class AiException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * OpenAI 兼容的对话补全客户端。
 *
 * 隐私边界：
 *  - 使用独立 OkHttpClient，不挂日志拦截器，Key 与正文不进 logcat；
 *  - 只在用户点「AI 提炼 / AI 速览 / 识别 / 检查」时调用，不后台自动请求；
 *  - 请求从设备直连用户配置的服务商，不经过本项目任何服务器。
 *
 * 图片同样只走这条直连链路：作业照片不落本项目服务器、不进云备份。
 */
class AiSummaryClient(
    private val callFactory: Call.Factory = defaultClient(),
) : AiSummaryService, AiVisionService {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    suspend fun test(config: AiProviderConfig): String {
        val content = chat(
            config = config,
            system = "你是连通性测试助手，只回复 OK。",
            user = "ping",
            maxTokens = 8,
        )
        return content.ifBlank { "连接成功" }
    }

    override suspend fun summarize(
        config: AiProviderConfig,
        title: String,
        body: String,
        publisher: String,
        publishedAt: String,
    ): String = chat(
        config = config,
        system = AiPrompts.articleSystem(),
        user = AiPrompts.articleUser(title, body, publisher, publishedAt),
        maxTokens = 500,
    )

    override suspend fun overview(
        config: AiProviderConfig,
        articles: List<AiPrompts.OverviewItem>,
    ): String {
        require(articles.isNotEmpty()) { "没有可速览的资讯" }
        return chat(
            config = config,
            system = AiPrompts.overviewSystem(),
            user = AiPrompts.overviewUser(articles),
            maxTokens = 450,
        )
    }

    /**
     * 图片 + 文本的对话请求。
     *
     * 只负责组装 [VisionRequest]；发图前的压缩、题面是否已渲染（G1）都由调用方把关。
     */
    override suspend fun vision(
        config: AiProviderConfig,
        prompt: String,
        images: List<AiImage>,
        system: String,
        thinking: AiThinking,
        maxTokens: Int,
    ): String {
        // 先做本地校验，避免为一张必然被拒的请求付流量与时间。
        if (images.isEmpty()) throw AiException("没有可发送的图片")
        if (images.size > MAX_VISION_IMAGES) {
            throw AiException("一次最多发送 $MAX_VISION_IMAGES 张图片")
        }
        if (images.any { it.bytes.size > MAX_VISION_IMAGE_BYTES }) {
            throw AiException(
                "单张图片不能超过 ${MAX_VISION_IMAGE_BYTES / (1024 * 1024)}MB，请先压缩",
            )
        }
        if (prompt.isBlank() && system.isBlank()) throw AiException("缺少给模型的提示词")

        val content = buildJsonArray {
            if (prompt.isNotBlank()) {
                addJsonObject {
                    put("type", "text")
                    put("text", prompt)
                }
            }
            images.forEach { image ->
                addJsonObject {
                    put("type", "image_url")
                    putJsonObject("image_url") { put("url", image.dataUri) }
                }
            }
        }

        val messages = buildList {
            if (system.isNotBlank()) add(VisionMessage("system", JsonPrimitive(system)))
            add(VisionMessage("user", content))
        }
        val request = VisionRequest(
            model = config.effectiveModel,
            messages = messages,
            maxTokens = maxTokens.coerceIn(MIN_TOKENS, MAX_TOKENS),
            // thinking 是 DeepSeek 的扩展字段：发给 OpenAI 等兼容服务会被当成未知
            // 参数直接 400。自定义服务商也可能是 DeepSeek 兼容端点，但拿不准时
            // 宁可不发——只损失一次的速度，不会让请求失败。
            thinking = if (thinking == AiThinking.DISABLED && config.provider == AiProvider.DEEPSEEK) {
                ThinkingConfig()
            } else {
                null
            },
        )
        return post(config, json.encodeToString(VisionRequest.serializer(), request))
    }

    private suspend fun chat(
        config: AiProviderConfig,
        system: String,
        user: String,
        maxTokens: Int,
    ): String {
        val payload = ChatRequest(
            model = config.effectiveModel,
            messages = listOf(
                ChatMessage("system", system),
                ChatMessage("user", user),
            ),
            maxTokens = maxTokens,
        )
        return post(config, json.encodeToString(ChatRequest.serializer(), payload))
    }

    /** 统一出口：拼 URL、带 Key、发请求、取消联动。文本与视觉共用。 */
    private suspend fun post(config: AiProviderConfig, body: String): String {
        val key = config.apiKey.trim()
        if (key.isBlank()) throw AiException("还没有配置 API Key")
        val url = runCatching { AiEndpoint.chatUrl(config.effectiveBaseUrl) }
            .getOrElse { throw AiException(it.message ?: "Base URL 不正确") }

        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $key")
            .header("Accept", "application/json")
            .post(body.toRequestBody(JSON_MEDIA))
            .build()

        val call = callFactory.newCall(request)
        return suspendCancellableCoroutine { continuation ->
            // 关闭速览/离开页面会取消协程；必须同时取消底层 HTTP，否则请求
            // 还会继续跑完并可能计费。
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!continuation.isActive) return
                    continuation.resumeWithException(
                        AiException("无法连接 AI 服务商，请检查网络或 Base URL", e),
                    )
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching { response.use(::readResponse) }
                    if (!continuation.isActive) return
                    result.fold(
                        onSuccess = { continuation.resume(it) },
                        onFailure = { continuation.resumeWithException(it) },
                    )
                }
            })
        }
    }

    /** 读取并校验响应；[Response.use] 保证成功/失败/解析异常都会关闭连接。 */
    private fun readResponse(response: Response): String {
        val raw = response.body?.string().orEmpty()
        if (!response.isSuccessful) throw AiException(httpMessage(response.code, raw))
        val choice = runCatching {
            json.decodeFromString(ChatResponse.serializer(), raw).choices.firstOrNull()
        }.getOrElse { throw AiException("AI 返回格式无法解析") }
        val content = choice?.message?.content.orEmpty().trim()
        if (content.isBlank()) throw AiException(emptyContentMessage(choice))
        return content
    }

    /**
     * 空正文不是「服务商出错」：实测 deepseek-flash 开思考时会把 max_tokens
     * 全用在 reasoning 上，正文为空、`finish_reason=length`。直接把原因说出来，
     * 用户才知道该调参而不是重试。
     */
    private fun emptyContentMessage(choice: ChatChoice?): String {
        if (choice == null) return "服务商没有返回结果"
        val hasReasoning = !choice.message?.reasoningContent.isNullOrBlank()
        return when {
            choice.finishReason == "length" && hasReasoning ->
                "模型把 max_tokens 用在了思考过程上，请调大 max_tokens 或关闭思考模式"
            choice.finishReason == "length" -> "输出达到 max_tokens 上限，请调大后重试"
            hasReasoning -> "模型只返回了思考内容，请调大 max_tokens 或关闭思考模式"
            else -> "服务商返回了空内容"
        }
    }

    private fun httpMessage(code: Int, raw: String): String {
        val providerMessage = runCatching {
            json.parseToJsonElement(raw).jsonObject["error"]?.jsonObject
                ?.get("message")?.jsonPrimitive?.content
        }.getOrNull()?.trim().orEmpty()

        val base = when (code) {
            401 -> "API Key 无效或已过期"
            402 -> "账户余额不足"
            403 -> "无权访问该接口或模型"
            404 -> "接口地址不存在，请检查 Base URL"
            429 -> "请求过于频繁或额度已用尽"
            in 500..599 -> "AI 服务商暂时不可用"
            else -> "请求失败"
        }
        val detail = providerMessage.take(180).takeIf(String::isNotBlank)
        return if (detail == null) "$base（HTTP $code）" else "$base（HTTP $code）：$detail"
    }

    private companion object {
        val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        /** 雨课堂单题图片配额就是 9 张，超过这个数目平台也不收。 */
        const val MAX_VISION_IMAGES = 9
        const val MAX_VISION_IMAGE_BYTES = 2 * 1024 * 1024
        const val MIN_TOKENS = 64
        const val MAX_TOKENS = 8_192

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(90, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}

@Serializable
private data class ChatMessage(
    val role: String,
    val content: String,
    /** 只在响应里出现：DeepSeek 开思考时，正文与思考过程分两个字段。 */
    @SerialName("reasoning_content") val reasoningContent: String? = null,
)

@Serializable
private data class ChatRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val temperature: Double = 0.2,
    @SerialName("max_tokens") val maxTokens: Int = 500,
    val stream: Boolean = false,
)

@Serializable
private data class ChatResponse(
    val choices: List<ChatChoice> = emptyList(),
)

@Serializable
private data class ChatChoice(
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
private data class VisionRequest(
    val model: String,
    val messages: List<VisionMessage>,
    val temperature: Double = 0.2,
    @SerialName("max_tokens") val maxTokens: Int = 1_500,
    val stream: Boolean = false,
    val thinking: ThinkingConfig? = null,
)

@Serializable
private data class VisionMessage(
    val role: String,
    val content: JsonElement,
)

@Serializable
private data class ThinkingConfig(
    val type: String = "disabled",
)
