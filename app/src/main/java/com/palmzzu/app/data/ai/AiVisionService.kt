package com.palmzzu.app.data.ai

import java.util.Base64

/**
 * 视觉请求里「是否让模型思考」。
 *
 * 实测 `deepseek-flash` 默认开思考：识别题面这种确定性任务会把 token 全花在
 * reasoning 上（`max_tokens=600` 时正文为空）。因此识别固定用 [DISABLED]，
 * 判题这类需要推理的保持 [AUTO] 并把 maxTokens 提到 1500 以上。
 */
enum class AiThinking { AUTO, DISABLED }

/**
 * 一张待发送的图片。
 *
 * 调用方负责先压缩（长边 ≤1200px、JPEG q85，约 20–40KB）。这里不做缩放：
 * 客户端只负责把字节按 OpenAI 兼容协议组装成 `image_url` 的 data URI。
 */
class AiImage(
    val bytes: ByteArray,
    val mimeType: String = MIME_JPEG,
) {
    /** data URI 只拼一次：9 张图重复调用时没必要反复 base64。 */
    val dataUri: String by lazy {
        "data:$mimeType;base64," + Base64.getEncoder().encodeToString(bytes)
    }

    companion object {
        const val MIME_JPEG = "image/jpeg"
        const val MIME_PNG = "image/png"

        /**
         * 按文件头判断真实格式。
         *
         * 相册导入的 PNG 若按 JPEG 声明，部分服务商会直接 400，所以不信任扩展名。
         */
        fun of(bytes: ByteArray, fallbackMime: String = MIME_JPEG): AiImage {
            val mime = when {
                bytes.isPng() -> MIME_PNG
                bytes.isJpeg() -> MIME_JPEG
                else -> fallbackMime
            }
            return AiImage(bytes, mime)
        }

        private fun ByteArray.isPng(): Boolean = size >= 8 &&
            this[0] == 0x89.toByte() &&
            this[1] == 0x50.toByte() &&
            this[2] == 0x4E.toByte() &&
            this[3] == 0x47.toByte()

        private fun ByteArray.isJpeg(): Boolean = size >= 3 &&
            this[0] == 0xFF.toByte() &&
            this[1] == 0xD8.toByte() &&
            this[2] == 0xFF.toByte()
    }
}

/** 一次视觉补全的完整结果；`finishReason == "length"` 时由调用方决定是否加预算重试。 */
data class AiCompletion(
    val content: String,
    val finishReason: String? = null,
    val reasoningPresent: Boolean = false,
)

/**
 * 流式进度：只上报「是否已经收到首个 token」与「已生成的正文字数」。
 * 不暴露半截 JSON，最终解析仍然等完整内容回来后再做。
 */
data class AiStreamProgress(
    val receivedFirstToken: Boolean = false,
    val generatedChars: Int = 0,
)

/**
 * 图片对话入口（OpenAI 兼容的 `content` 数组 + `image_url`）。
 *
 * 与 [AiSummaryService] 分开：资讯摘要只需要文本，视觉能力目前只服务作业辅助，
 * 不该让新闻链路的实现被迫实现一个用不到的方法。
 */
interface AiVisionService {
    /**
     * @param prompt 用户侧指令（识别题面、判题等）。
     * @param images 至少一张；顺序即模型看到的图 1、图 2……
     * @param system 角色与输出约束；留空则不发送 system 消息。
     * @param thinking 仅对 DeepSeek 生效，见 [AiThinking]。
     * @param timeoutMs 整个请求（含等待模型输出）的超时；识别 45s、简评 150s、详解 180s。
     * @param onProgress 非空且服务商为官方 DeepSeek 时启用流式，只上报首 token/字数进度；
     *   自定义服务忽略进度，保持非流式。
     */
    suspend fun vision(
        config: AiProviderConfig,
        prompt: String,
        images: List<AiImage>,
        system: String = "",
        thinking: AiThinking = AiThinking.AUTO,
        maxTokens: Int = 1_500,
        timeoutMs: Int = 120_000,
        onProgress: ((AiStreamProgress) -> Unit)? = null,
    ): AiCompletion
}
