package com.palmzzu.app.domain.homework

/**
 * 从题目图里识别出的题面。
 *
 * [number] 刻意保留题面里的原始编号：雨课堂页面上同时存在「页面题序」和教材题号，
 * 绑定时用错一个就会把第 3 题传成第 10 题（2026-12 实测踩过）。
 */
data class RecognizedProblem(
    /** 题面内层编号，如 `3.(17)`；没有就空串。 */
    val number: String,
    /** 题干原文（保留 LaTeX，便于后续判题与展示）。 */
    val stem: String,
    /** 题型，如「计算题」；模型没给就空串。 */
    val type: String,
    /** 0–1；低于 0.6 时界面要提示用户核对。 */
    val confidence: Double,
) {
    /** 卡片标题：没有题号时退回题型，再退回「本题」。 */
    val title: String
        get() = when {
            number.isNotBlank() -> "第 $number 题"
            type.isNotBlank() -> type
            else -> "本题"
        }

    /** 题面置信度是否低到需要人工确认。 */
    val needsReview: Boolean get() = confidence < LOW_CONFIDENCE

    companion object {
        const val LOW_CONFIDENCE = 0.6
    }
}
