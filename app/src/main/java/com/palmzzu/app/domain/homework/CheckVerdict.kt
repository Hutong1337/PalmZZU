package com.palmzzu.app.domain.homework

/** 判题展示模式：简评给关键步骤与错点，详解用人话把思路讲透。 */
enum class CheckMode {
    CONCISE,
    DETAILED;

    val label: String
        get() = when (this) {
            CONCISE -> "简评"
            DETAILED -> "详解"
        }
}

/** 判题结论。`UNCERTAIN` 不是失败：照片看不清、只写了答案没过程时，诚实说不知道。 */
enum class Verdict {
    RIGHT,
    RIGHT_WITH_PROCESS_ISSUE,
    WRONG,
    UNCERTAIN;

    val label: String
        get() = when (this) {
            RIGHT -> "这题做对了"
            RIGHT_WITH_PROCESS_ISSUE -> "答案对了，过程有疑点"
            WRONG -> "过程/答案有问题"
            UNCERTAIN -> "看不清，没法判断"
        }

    companion object {
        /** 兼容模型可能返回的各种写法；无法识别时按「看不清」处理，绝不猜成对。 */
        fun fromRaw(raw: String): Verdict = when (raw.trim().lowercase()) {
            "right", "correct", "true", "ok", "pass" -> RIGHT
            "process_warning", "process_warnings", "processwarning", "process-issue",
            "right_with_process_issue", "process_issue", "过程有疑点", "答案对过程有疑点",
            -> RIGHT_WITH_PROCESS_ISSUE
            "wrong", "incorrect", "false", "error", "fail" -> WRONG
            else -> UNCERTAIN
        }
    }
}

/**
 * 一次判题的结构化结果。
 *
 * `corrected` 在结论为错或过程有疑点时给出「关键步骤的正确结果」——
 * 直接给完整答案会让这个功能变成抄答案工具，这是刻意约束。
 */
data class CheckVerdict(
    val verdict: Verdict,
    /** 错在哪一步，一句话；没错或看不清时为空。 */
    val errorLocation: String,
    /** 一句话建议。 */
    val hint: String,
    /** 关键步骤的正确结果（WRONG / RIGHT_WITH_PROCESS_ISSUE 时可能非空）。 */
    val corrected: String,
    /**
     * 独立求解的正确思路（3–6 行，可读文本）。
     *
     * 加这个字段的直接原因：只给「错在哪」时，用户看不出 AI 自己有没有算对，
     * 也没法判断它的结论可信不可信。把它的推导摊开，错也错得看得见。
     */
    val solution: String = "",
    /** 学生解答最后一行的最终答案（模型原样抄出）。 */
    val studentFinal: String = "",
    /** 模型自己独立求出的最终答案。 */
    val myFinal: String = "",
    val confidence: Double,
    /** 仅详解模式生成：固定四段人话讲解；简评模式为空串。 */
    val detailedExplanation: String = "",
    val mode: CheckMode = CheckMode.CONCISE,
) {
    val needsReview: Boolean get() = confidence < 0.6
    val hasDetailedExplanation: Boolean get() = detailedExplanation.isNotBlank()
}