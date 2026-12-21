package com.palmzzu.app.domain.todo

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

class TodoAiParseException(message: String) : Exception(message)

/**
 * 解析 AI 返回的拆解步骤。
 *
 * 模型优先按要求输出 `{"steps":["..."]}`；如果它不听话，也兜底解析每行一条
 * （自动去掉 `1.` / `-` / `•` 等列表前缀），避免一次格式跑偏就整次失败。
 */
object TodoAiParser {

    private const val MAX_STEPS = 12
    private val prefixRegex = Regex("""^\s*(?:[-*•·]|\d+\s*[.、)）]|[一二三四五六七八九十]+\s*[、.）)])\s*""")
    private val quotedRegex = Regex("""^["“”']+|["“”']+$""")
    private val itemJson = Json { isLenient = true; ignoreUnknownKeys = true }

    fun parseSteps(raw: String): List<String> {
        val text = raw.trim()
        if (text.isEmpty()) throw TodoAiParseException("AI 没有返回内容，请重试")

        val structured = parseStructured(text)
        if (structured == null && (text.contains('{') || text.contains('['))) {
            // 已经像 JSON 但解析不出步骤（例如 {"steps":[]} 或 JSON 写坏了）：
            // 不能退回逐行兜底，否则会把整段 JSON 当成一条步骤。
            throw TodoAiParseException("AI 返回的步骤格式不对，请重试")
        }
        val candidates = structured ?: fallbackLines(text)
        val cleaned = candidates
            .map { clean(it) }
            .filter { it.isNotBlank() }
            .distinct()
            .take(MAX_STEPS)
        if (cleaned.isEmpty()) {
            throw TodoAiParseException("AI 没有给出可用的步骤，请重试")
        }
        return cleaned
    }

    private fun parseStructured(raw: String): List<String>? {
        val start = raw.indexOfFirst { it == '{' || it == '[' }
        if (start < 0) return null
        val closeChar = if (raw[start] == '{') '}' else ']'
        val end = raw.lastIndexOf(closeChar)
        if (end <= start) return null
        // 数组内的对象也可能用 `}`，最后只认外层配对的结束符；从后往前找还能兼容末尾说明文字。
        val slice = raw.substring(start, end + 1)
        val element = runCatching { itemJson.parseToJsonElement(slice) }.getOrNull() ?: return null
        val list = when (element) {
            is JsonObject -> {
                val steps = element["steps"] ?: element["tasks"] ?: element["items"]
                (steps as? JsonArray)?.mapNotNull { item ->
                    (item as? JsonPrimitive)?.contentOrNull ?: (item as? JsonObject)?.get("title")?.let {
                        (it as? JsonPrimitive)?.contentOrNull
                    }
                }
            }
            is JsonArray -> element.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            else -> null
        }
        if (list.isNullOrEmpty()) return null
        return list
    }

    private fun fallbackLines(raw: String): List<String> = raw
        .lineSequence()
        .map { it.trim() }
        .filter { line ->
            line.isNotBlank() &&
                !line.startsWith("```") &&
                !line.startsWith("步骤") &&
                !line.startsWith("拆解") &&
                !line.startsWith("目标")
        }
        .toList()

    private fun clean(raw: String): String {
        val normalized = raw
            .replace("\r", " ")
            .replace("\n", " ")
        var text = normalized
            .replace(prefixRegex, "")
            .trim()
            .trimEnd('。', '；', ';', ',', '，', '.', '!', '！')
            .replace(quotedRegex, "")
            .trim()
            .trimEnd('。', '；', ';', ',', '，', '.', '!', '！')
        return text.take(80).trim()
    }
}