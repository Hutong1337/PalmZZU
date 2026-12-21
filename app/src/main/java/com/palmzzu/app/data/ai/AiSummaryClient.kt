package com.palmzzu.app.data.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.Call
import okhttp3.OkHttpClient

/**
 * OpenAI 兼容的对话补全客户端。
 *
 * 隐私边界：
 *  - 使用独立 OkHttpClient，不挂日志拦截器，Key 与正文不进 logcat；
 *  - 只在用户点「AI 提炼 / AI 速览 / 识别 / 检查」时调用，不后台自动请求；
 *  - 请求从设备直连用户配置的服务商，不经过本项目任何服务器。
 *
 * 传输细节（超时/重试/错误分类）统一收在 [OpenAiCompatibleTransport]，
 * 这个类只负责组装文本与视觉请求体，并保持 `callFactory` 构造签名不变。
 */
class AiSummaryClient(
    private val callFactory: Call.Factory = defaultClient(),
) : AiSummaryService, AiVisionService {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }
    private val transport = OpenAiCompatibleTransport(callFactory)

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
        timeoutMs: Int,
        onProgress: ((AiStreamProgress) -> Unit)?,
    ): AiCompletion {
        // 先做本地校验，避免为一张必然被拒的请求付流量与时间。
        if (images.isEmpty()) {
            throw AiException("没有可发送的图片", kind = AiFailureKind.INPUT_INVALID, retryable = false)
        }
        if (images.size > MAX_VISION_IMAGES) {
            throw AiException(
                "一次最多发送 $MAX_VISION_IMAGES 张图片",
                kind = AiFailureKind.INPUT_INVALID,
                retryable = false,
            )
        }
        if (images.any { it.bytes.size > MAX_VISION_IMAGE_BYTES }) {
            throw AiException(
                "单张图片不能超过 ${MAX_VISION_IMAGE_BYTES / (1024 * 1024)}MB，请先压缩",
                kind = AiFailureKind.INPUT_INVALID,
                retryable = false,
            )
        }
        if (prompt.isBlank() && system.isBlank()) {
            throw AiException("缺少给模型的提示词", kind = AiFailureKind.INPUT_INVALID, retryable = false)
        }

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
        val stream = onProgress != null && config.provider == AiProvider.DEEPSEEK
        val request = VisionRequest(
            model = config.effectiveModel,
            messages = messages,
            maxTokens = maxTokens.coerceIn(MIN_TOKENS, MAX_TOKENS),
            stream = stream,
            // thinking 是 DeepSeek 的扩展字段：发给 OpenAI 等兼容服务会被当成未知
            // 参数直接 400。自定义服务商也可能是 DeepSeek 兼容端点，但拿不准时
            // 宁可不发——只损失一次的速度，不会让请求失败。
            thinking = if (thinking == AiThinking.DISABLED && config.provider == AiProvider.DEEPSEEK) {
                ThinkingConfig()
            } else {
                null
            },
        )
        val budgetMs = timeoutMs.coerceIn(MIN_TIMEOUT_MS, MAX_TIMEOUT_MS)
        val body = json.encodeToString(VisionRequest.serializer(), request)
        val fallbackBody = if (stream) {
            json.encodeToString(VisionRequest.serializer(), request.copy(stream = false))
        } else {
            null
        }
        return transport.post(
            config = config,
            body = body,
            readTimeoutMs = budgetMs,
            callTimeoutMs = budgetMs,
            stream = stream,
            fallbackBody = fallbackBody,
            onProgress = onProgress.takeIf { stream },
        )
    }

    /**
     * 任务「AI 帮我拆」：只发送当前正在写的这一条目标标题。
     * 返回模型原文，由调用方用 [com.palmzzu.app.domain.todo.TodoAiParser] 解析并先预览、确认后才入库。
     */
    suspend fun completeTodoSteps(
        config: AiProviderConfig,
        goalTitle: String,
    ): String = chat(
        config = config,
        system = AiTodoPrompts.system(),
        user = AiTodoPrompts.user(goalTitle),
        maxTokens = 600,
    )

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
        return transport.post(
            config = config,
            body = json.encodeToString(ChatRequest.serializer(), payload),
            readTimeoutMs = TEXT_READ_TIMEOUT_MS,
            callTimeoutMs = TEXT_CALL_TIMEOUT_MS,
        ).content
    }

    private companion object {
        /** 雨课堂单题图片配额就是 9 张，超过这个数目平台也不收。 */
        const val MAX_VISION_IMAGES = 9
        const val MAX_VISION_IMAGE_BYTES = 2 * 1024 * 1024
        const val MIN_TOKENS = 64
        const val MAX_TOKENS = 8_192
        const val MIN_TIMEOUT_MS = 5_000
        const val MAX_TIMEOUT_MS = 240_000
        const val TEXT_READ_TIMEOUT_MS = 60_000
        const val TEXT_CALL_TIMEOUT_MS = 90_000

        fun defaultClient(): OkHttpClient = AiHttpClient.shared()
    }
}