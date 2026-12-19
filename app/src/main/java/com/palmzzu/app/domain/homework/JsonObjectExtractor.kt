package com.palmzzu.app.domain.homework

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** 从混杂文本里找 JSON 对象的结果。 */
sealed interface JsonExtractResult {
    data class Found(val obj: JsonObject) : JsonExtractResult
    data object Truncated : JsonExtractResult
    data object Missing : JsonExtractResult
}

/**
 * 平衡扫描 JSON 对象。
 *
 * 旧版取「第一个 `{` 到最后一个 `}`」，模型输出两句结果、代码块或截断文本时
 * 会把多个对象拼在一起直接解析失败；字符串里的 `{}`、转义引号也会把起止位置骗偏。
 * 这里按字符状态机扫描：只在字符串外统计花括号层级，完整闭合的对象逐个尝试解析，
 * 找不到接受对象但存在未闭合对象时报告 [JsonExtractResult.Truncated]。
 */
object JsonObjectExtractor {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    data class ScanResult(
        val objects: List<JsonObject>,
        val sawTruncated: Boolean,
    )

    fun extract(
        raw: String,
        accept: (JsonObject) -> Boolean = { true },
    ): JsonExtractResult {
        val scan = scan(raw)
        val found = scan.objects.firstOrNull(accept)
        return when {
            found != null -> JsonExtractResult.Found(found)
            scan.sawTruncated -> JsonExtractResult.Truncated
            else -> JsonExtractResult.Missing
        }
    }

    /** 扫描所有顶层完整 `{...}` 候选；解析失败的对象忽略，继续找后面的。 */
    fun scan(raw: String): ScanResult {
        val objects = mutableListOf<JsonObject>()
        var sawTruncated = false
        var index = 0
        while (index < raw.length) {
            if (raw[index] != '{') {
                index++
                continue
            }
            val end = findObjectEnd(raw, index)
            if (end < 0) {
                sawTruncated = true
                index++
                continue
            }
            val candidate = raw.substring(index, end + 1)
            val parsed = runCatching {
                json.parseToJsonElement(candidate).jsonObject
            }.getOrNull()
            if (parsed != null) objects += parsed
            index = end + 1
        }
        return ScanResult(objects = objects, sawTruncated = sawTruncated)
    }

    /**
     * 从 [start] 的 `{` 开始找配对的 `}`；字符串内的花括号与转义引号不算层级。
     * 到文本结尾仍未闭合返回 -1。
     */
    private fun findObjectEnd(raw: String, start: Int): Int {
        var depth = 0
        var inString = false
        var escaped = false
        var index = start
        while (index < raw.length) {
            val ch = raw[index]
            if (inString) {
                when {
                    escaped -> escaped = false
                    ch == '\\' -> escaped = true
                    ch == '"' -> inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) return index
                    }
                }
            }
            index++
        }
        return -1
    }
}