package com.palmzzu.app.domain.homework

/** 简评 / 详解两种模式对同一份输入的显式对比摘要。 */
data class CheckVerdictComparison(
    val verdictSame: Boolean,
    val headline: String,
    val conciseTakeaway: String,
    val detailedTakeaway: String,
)

/**
 * 生成简评与详解的对比摘要。
 *
 * 只比较同一次输入分别跑出的两种模式结果，不推断哪个更正确；
 * 重点把「判定是否一致」和「两种模式各自多说了什么」摆出来。
 */
fun compareCheckVerdicts(
    concise: CheckVerdict,
    detailed: CheckVerdict,
): CheckVerdictComparison {
    val verdictSame = concise.verdict == detailed.verdict
    val headline = if (verdictSame) {
        "两种模式判定一致：${concise.verdict.label}"
    } else {
        "判定不一致：简评「${concise.verdict.label}」· 详解「${detailed.verdict.label}」"
    }
    return CheckVerdictComparison(
        verdictSame = verdictSame,
        headline = headline,
        conciseTakeaway = conciseTakeaway(concise),
        detailedTakeaway = detailedTakeaway(detailed),
    )
}

private fun conciseTakeaway(verdict: CheckVerdict): String = when {
    verdict.hint.isNotBlank() -> verdict.hint.trim()
    verdict.errorLocation.isNotBlank() -> "错在哪：${verdict.errorLocation.trim()}"
    verdict.corrected.isNotBlank() -> "关键步骤：${verdict.corrected.trim()}"
    verdict.solution.isNotBlank() -> verdict.solution.trim().lineSequence().first().take(80)
    else -> "简评只给出判定与关键步骤。"
}

private fun detailedTakeaway(verdict: CheckVerdict): String {
    val raw = verdict.detailedExplanation.trim()
    if (raw.isBlank()) return "详解未生成完整，可在详情页重试详解。"
    val lines = raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    val insightIndex = lines.indexOfFirst { it.contains("一句话思路") }
    val chosen = when {
        insightIndex >= 0 -> lines.drop(insightIndex + 1).firstOrNull { !it.startsWith("#") }
        else -> lines.firstOrNull { !it.startsWith("#") }
    }.orEmpty()
    val summary = chosen.ifBlank { raw }.replace(Regex("\\s+"), " ").trim()
    return if (summary.length <= 100) summary else summary.take(100).trimEnd() + "…"
}