package com.palmzzu.app.domain.homework

/**
 * 网页发起的一次文件选择请求（由 `onShowFileChooser` 的 FileChooserParams 转换而来）。
 *
 * 放到 domain 是为了「上限」和「这个入口收不收图片」可以单测：
 * 雨课堂单题最多 9 张、附件入口要的是 PDF —— 这两个判断错了，
 * 用户要么选不动图，要么把图片传到附件里。
 */
data class FileChooserRequest(
    /** 页面声明的 acceptTypes，例如「image 任意类型」「.pdf」；空表示不限。 */
    val acceptTypes: List<String> = emptyList(),
    /** `input[type=file][multiple]` 时页面允许多选。 */
    val multiple: Boolean = false,
) {
    /** 选择器一次最多允许的图片数：单选 1 张，多选对齐雨课堂 9 张配额。 */
    val maxSelection: Int get() = if (multiple) MAX_IMAGES else 1

    /**
     * 该入口是否接受图片。
     *
     * 判据按「空、通配所有类型、image/ 前缀、图片扩展名」四类；只为
     * `application/pdf` 这类附件入口返回 false —— 那种入口应由调用方明确拒绝，
     * 而不是塞一张图进去。
     */
    fun acceptsImages(): Boolean {
        if (acceptTypes.isEmpty()) return true
        return acceptTypes.any { raw ->
            val type = raw.trim().lowercase()
            type == "*/*" || type.startsWith("image/") || type in IMAGE_EXTENSIONS
        }
    }

    companion object {
        const val MAX_IMAGES = 9

        private val IMAGE_EXTENSIONS = setOf(
            ".jpg",
            ".jpeg",
            ".png",
            ".webp",
            ".heic",
            ".heif",
            ".bmp",
        )
    }
}
