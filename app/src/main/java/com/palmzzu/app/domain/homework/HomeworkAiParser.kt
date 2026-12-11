package com.palmzzu.app.domain.homework

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject

/**
 * 把模型的「一段话」解析成结构化结果。
 *
 * 模型即使被要求只输出 JSON，也会出现三种偏差，这里都要吃掉：
 *  - 包了 ```json 代码块；
 *  - 前后带一句「好的 / 这是结果」；
 *  - 字段名写成 camelCase 或同义词（error_location / errorLocation / reason）。
 *
 * 解析不出来返回 null，由上层翻译成「换一张更清楚的图」——
 * **不返回「默认正确」**，那是这个功能最危险的失败方式。
 */
object HomeworkAiParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseProblem(raw: String): RecognizedProblem? {
        val root = extractRoot(raw) ?: return null
        val stem = root.text("stem", "problem", "question", "text", "题干").trim()
        if (stem.isBlank()) return null
        return RecognizedProblem(
            number = root.text("number", "no", "题号").trim().take(MAX_NUMBER_CHARS),
            // 模型偶尔仍会回 LaTeX，这里兜底转成可读文本，卡片里就不会出现源码。
            // 含 LaTeX 的原样留给 KaTeX；纯文本才转成可读写法。
            stem = MathText.smart(stem).take(HomeworkPrompts.AiPromptLimits.MAX_STEM_CHARS),
            type = root.text("type", "题型").trim().take(MAX_TYPE_CHARS),
            confidence = root.confidence(),
        )
    }

    fun parseVerdict(raw: String): CheckVerdict? {
        val root = extractRoot(raw) ?: return null
        val verdictRaw = root.text("verdict", "result", "conclusion")
        if (verdictRaw.isBlank()) return null
        // 只写「对/错」也能认：模型有时会忽略英文枚举的约定。
        val verdict = when (verdictRaw.trim()) {
            "对", "正确", "做对了" -> Verdict.RIGHT
            "错", "错误", "做错了" -> Verdict.WRONG
            "看不清", "不确定" -> Verdict.UNCERTAIN
            else -> Verdict.fromRaw(verdictRaw)
        }
        return CheckVerdict(
            verdict = verdict,
            errorLocation = MathText.smart(
                root.text("error_location", "errorLocation", "error", "reason", "错在哪").trim(),
            ).take(MAX_DETAIL_CHARS),
            hint = MathText.smart(
                root.text("hint", "suggestion", "advice", "建议").trim(),
            ).take(MAX_DETAIL_CHARS),
            corrected = MathText.smart(
                root.text("corrected", "correct_answer", "answer", "参考答案").trim(),
            ).take(MAX_DETAIL_CHARS),
            solution = MathText.smart(
                root.text("solution", "steps", "process", "solving", "解法", "步骤").trim(),
            ).take(MAX_SOLUTION_CHARS),
            studentFinal = MathText.readable(
                root.text("student_final", "studentFinal", "学生答案").trim(),
            ).take(MAX_DETAIL_CHARS),
            myFinal = MathText.readable(
                root.text("my_final", "myFinal", "我的答案", "自己的答案").trim(),
            ).take(MAX_DETAIL_CHARS),
            confidence = root.confidence(),
        )
    }

    /** 去掉代码块与前后杂文，取最外层对象。 */
    private fun extractRoot(raw: String): JsonObject? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching {
            json.parseToJsonElement(raw.substring(start, end + 1)).jsonObject
        }.getOrNull()
    }

    /** 按候选键取第一个非空字符串；数字型字段也能取出。 */
    private fun JsonObject.text(vararg keys: String): String {
        keys.forEach { key ->
            val primitive = this[key] as? JsonPrimitive ?: return@forEach
            val value = primitive.contentOrNull?.takeIf { it.isNotBlank() }
            if (value != null) return value
        }
        return ""
    }

    /** 置信度兼容 0–1 与 0–100 两种写法，并钳到合法区间。 */
    private fun JsonObject.confidence(): Double {
        val raw = (this["confidence"] as? JsonPrimitive)?.doubleOrNull ?: return 0.0
        // 只有明显是百分数（≥10）才除以 100；1.8 这种越界值直接钳成 1.0，
        // 不能当成 1.8% —— 否则高置信会被误判成「需要人工复核」。
        val normalized = if (raw >= 10.0) raw / 100.0 else raw
        return normalized.coerceIn(0.0, 1.0)
    }

    private const val MAX_NUMBER_CHARS = 24
    private const val MAX_TYPE_CHARS = 16
    private const val MAX_DETAIL_CHARS = 400
    private const val MAX_SOLUTION_CHARS = 1_600
}
