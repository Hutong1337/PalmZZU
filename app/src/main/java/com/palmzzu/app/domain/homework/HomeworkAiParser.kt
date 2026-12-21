package com.palmzzu.app.domain.homework

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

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

    fun parseProblem(raw: String): RecognizedProblem? {
        val root = extractRoot(raw) { candidate ->
            candidate.text("stem", "problem", "question", "text", "题干").isNotBlank()
        } ?: return null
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

    fun parseVerdict(raw: String, mode: CheckMode = CheckMode.CONCISE): CheckVerdict? {
        val root = extractRoot(raw) { candidate ->
            candidate.text("verdict", "result", "conclusion").isNotBlank()
        } ?: return null
        val verdictRaw = root.text("verdict", "result", "conclusion")
        if (verdictRaw.isBlank()) return null
        // 只写「对/错」也能认：模型有时会忽略英文枚举的约定。
        val verdict = when (verdictRaw.trim()) {
            "对", "正确", "做对了" -> Verdict.RIGHT
            "错", "错误", "做错了" -> Verdict.WRONG
            "看不清", "不确定" -> Verdict.UNCERTAIN
            "过程有疑点", "答案对过程有疑点" -> Verdict.RIGHT_WITH_PROCESS_ISSUE
            else -> Verdict.fromRaw(verdictRaw)
        }
        val detailed = root.text(
            "detailed_explanation",
            "detailedExplanation",
            "explanation",
            "详解",
        ).let { rawDetailed ->
            // 简评模式即使模型多写了解释也不展示；详解模式缺失/空串保持空，交给上层降级提示。
            if (mode == CheckMode.DETAILED) MathText.smart(rawDetailed).take(MAX_DETAILED_CHARS) else ""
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
            detailedExplanation = detailed,
            mode = mode,
        )
    }

    /** 搜题/解析的 Markdown 正文：去掉整段代码块包裹，保留公式与标题原样供 MathArticle 渲染。 */
    fun parseSearch(raw: String): String? {
        var text = raw.trim()
        if (text.startsWith("```") && text.endsWith("```")) {
            val firstLineEnd = text.indexOf('\n')
            val lastFence = text.lastIndexOf("```")
            if (firstLineEnd in 1 until lastFence) {
                text = text.substring(firstLineEnd + 1, lastFence).trim()
            }
        }
        return text.take(MAX_SEARCH_CHARS).takeIf { it.isNotBlank() }
    }

    /**
     * 选择题模式的 JSON 解析。
     *
     * 返回 null 表示「模型没按约定给出可用的答案」，由上层提示重试；
     * 返回 [ChoiceSolveResult.NotChoice] 表示确认不是选择题，UI 会显示提示而不是猜一个字母。
     */
    fun parseChoice(raw: String): ChoiceSolveResult? {
        val trimmed = raw.trim()
        // 偶尔模型直接只回一个字母（没有 JSON）：只要足够干净也能用。
        val plain = trimmed.trim('"', '\'', '.', '。', ' ')
        if (PLAIN_LETTERS.matches(plain)) {
            return ChoiceSolveResult.Answer(
                letters = plain.uppercase().toSortedSet().joinToString(""),
                confidence = 0.0,
            )
        }
        val root = extractRoot(trimmed) { candidate ->
            candidate.text("answer", "答案", "letters", "选项").isNotEmpty() ||
                candidate.text("type", "题型").lowercase() in CHOICE_TYPE_KEYS
        } ?: return null

        val type = root.text("type", "题型").trim().lowercase()
        val rawAnswer = root.text("answer", "答案", "letters", "选项").trim()
        val reason = root.text("reason", "message", "说明").trim()
        if (type in NON_CHOICE_TYPES) {
            return ChoiceSolveResult.NotChoice(
                reason.ifBlank { "这页不是选择题" }.take(MAX_NOT_CHOICE_CHARS),
            )
        }
        val normalized = rawAnswer
            .uppercase()
            .replace(CHOICE_SEPARATORS, "")
        if (normalized.isEmpty()) {
            // 给了 other 之外的 type 却没给答案，同时附带原因（如无法看清）→ 当作不可作答说明。
            if (reason.isNotBlank()) {
                return ChoiceSolveResult.NotChoice(reason.take(MAX_NOT_CHOICE_CHARS))
            }
            return null
        }
        if (!CHOICE_LETTERS.matches(normalized)) return null
        val letters = normalized.toSortedSet().joinToString("")
        if (letters.length !in 1..MAX_CHOICE_LETTERS) return null
        return ChoiceSolveResult.Answer(
            letters = letters,
            confidence = root.confidence(),
        )
    }

    /**
     * 在混杂文本里找第一个满足 [accept] 的完整 JSON 对象。
     * 模型输出多个对象（如先备注再结果）时不会把两段拼在一起解析失败；
     * 被截断的 JSON 与完全没 JSON 都返回 null，由上层按 finish_reason 区分提示。
     */
    private fun extractRoot(raw: String, accept: (JsonObject) -> Boolean): JsonObject? =
        when (val result = JsonObjectExtractor.extract(raw, accept)) {
            is JsonExtractResult.Found -> result.obj
            JsonExtractResult.Truncated, JsonExtractResult.Missing -> null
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

    /**
     * 置信度兼容 0–1、百分数字符串（"85%" / "0.92"）与 0–100 数字，并钳到合法区间。
     * 解析不出来按 0.0 处理（触发人工复核），绝不默认成高置信。
     */
    private fun JsonObject.confidence(): Double {
        val primitive = this["confidence"] as? JsonPrimitive ?: return 0.0
        val rawText = primitive.contentOrNull?.trim().orEmpty()
        if (rawText.isEmpty()) return 0.0
        val isPercent = rawText.endsWith("%")
        val raw = rawText.removeSuffix("%").trim().toDoubleOrNull() ?: return 0.0
        if (raw.isNaN() || raw.isInfinite()) return 0.0
        // 只有明显是百分数（≥10）才除以 100；1.8 这种越界值直接钳成 1.0，
        // 不能当成 1.8% —— 否则高置信会被误判成「需要人工复核」。
        val normalized = if (isPercent || raw >= 10.0) raw / 100.0 else raw
        return normalized.coerceIn(0.0, 1.0)
    }

    private const val MAX_NUMBER_CHARS = 24
    private const val MAX_TYPE_CHARS = 16
    private const val MAX_DETAIL_CHARS = 400
    private const val MAX_SOLUTION_CHARS = 1_600
    private const val MAX_DETAILED_CHARS = 6_000
    private const val MAX_SEARCH_CHARS = 16_000
    private const val MAX_NOT_CHOICE_CHARS = 60
    private const val MAX_CHOICE_LETTERS = 8

    private val PLAIN_LETTERS = Regex("^[A-Ha-h]{1,8}$")
    private val CHOICE_LETTERS = Regex("^[A-H]{1,8}$")
    private val CHOICE_SEPARATORS = Regex("""[\s,，、;；/|]+""")
    private val CHOICE_TYPE_KEYS = setOf("single", "multiple", "other")
    private val NON_CHOICE_TYPES = setOf(
        "other", "none", "not_choice", "notchoice", "non_choice",
        "judge", "true_false", "fill", "blank", "subjective",
        "非选择题", "判断题", "填空题", "主观题",
    )
}
