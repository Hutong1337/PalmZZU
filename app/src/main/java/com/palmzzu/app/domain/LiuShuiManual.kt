package com.palmzzu.app.domain

import java.time.LocalTime

/**
 * 手动记一笔的输入。
 *
 * 与账单导入不同，手动记录没有单号、没有渠道状态，用户填什么就是什么；
 * 但金额仍然统一用**分**（Long），这样汇总、额度、回顾都能和导入的流水混在一起算，
 * 不需要在统计里区分「手动的钱」和「账单的钱」。
 *
 * [direction]：-1 = 扣款（支出），+1 = 收款（收入）。
 * [category]：只对扣款有意义；收款传 null。
 */
data class ManualTxnDraft(
    val direction: Int,
    val amountCents: Long,
    val source: String = "",
    val counterpart: String = "",
    val category: SpendingCategory? = null,
    val ts: Long = 0L,
) {
    val isExpense: Boolean get() = direction < 0
}

/**
 * 手动记录的校验与归一化（纯函数，单测直接钉）。
 *
 * 这里的规则刻意保守：
 * - 金额接受 `12` / `12.3` / `12.34`，最多两位小数，不接受负数和 0；
 * - 单笔上限 100 万元，挡住「多按两个 0」这种误触；
 * - 对方商户允许留空，展示时用 [DEFAULT_COUNTERPART] 兜底，不因为一个空字段拒绝保存。
 */
object ManualTxnRules {

    /** 单笔金额上限：100 万元（分）。 */
    const val MAX_AMOUNT_CENTS = 100_000_000L

    /** 对方商户口袋值：用户没填时用它，明细行不至于空着。 */
    const val DEFAULT_COUNTERPART = "手动记录"

    /** 手动记录的主键前缀：与渠道交易单号（纯数字/字母）区分开，也避免撞主键。 */
    const val ID_PREFIX = "manual-"

    /**
     * 交易时间允许的最大提前误差：用户点「确定」时如果正好在整分钟边界上，
     * 或者设备时钟略快，会把「现在」判定成未来。给 2 分钟容差，避免误报。
     */
    const val TIME_TOLERANCE_MS = 2 * 60 * 1000L

    /** 交易时间下限：2000-01-01（UTC）。再早基本是手滑选到 1900 年代。 */
    const val MIN_TS_MS = 946_684_800_000L


    /** 简易金额解析：只认十进制数字（可带 1~2 位小数），返回分；非法返回 null。 */
    fun parseAmountCents(input: String): Long? {
        val text = input.trim().replace(",", "").replace("，", "")
        if (text.isEmpty()) return null
        if (!Regex("""\d{1,9}(\.\d{1,2})?""").matches(text)) return null
        val parts = text.split('.')
        val yuan = parts[0].toLongOrNull() ?: return null
        val cents = if (parts.size > 1) parts[1].padEnd(2, '0').toLong() else 0L
        val total = yuan * 100 + cents
        return total.takeIf { it in 1..MAX_AMOUNT_CENTS }
    }

    /**
     * 交易时间的校验（与「现在」比较，所以 [nowMs] 可注入，单测不依赖真实时钟）。
     *
     * 规则：必须落在 2000-01-01 之后、且不能晚于现在。
     * 「不能晚于现在」是要挡住把日期选到明天这类误操作 —— 未来的消费一旦计入当日/本周汇总，
     * 额度判断会立刻变成假的超支。
     */
    fun validateTime(ts: Long, nowMs: Long = System.currentTimeMillis()): String? = when {
        ts <= 0L -> "交易时间不对，重新选一次"
        ts < MIN_TS_MS -> "交易时间太早了，先核对一下年份"
        ts > nowMs + TIME_TOLERANCE_MS -> "交易时间不能晚于现在"
        else -> null
    }

    /** 返回第一条错误文案；null = 可以保存。 */
    fun validate(draft: ManualTxnDraft, nowMs: Long = System.currentTimeMillis()): String? = when {
        draft.direction != -1 && draft.direction != 1 -> "流水类型只能是扣款或收款"
        draft.amountCents <= 0 -> "金额要大于 0"
        draft.amountCents > MAX_AMOUNT_CENTS -> "单笔金额太大了，先核对一下"
        else -> validateTime(draft.ts, nowMs)
    }

    fun normalizedCounterpart(raw: String): String = raw.trim().ifEmpty { DEFAULT_COUNTERPART }

    /**
     * 解析「时 : 分」两个输入框（24 小时制）。
     *
     * 允许只填一位（`9` → 09:xx），但超出范围一律返回 null —— 宁可让界面报错，
     * 也不要替用户猜成 09:00 这种悄悄改数据的兜底。
     */
    fun parseClock(hourText: String, minuteText: String): LocalTime? {
        val hour = hourText.trim().toIntOrNull() ?: return null
        val minute = minuteText.trim().toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return LocalTime.of(hour, minute)
    }


    fun normalizedSource(raw: String): String = raw.trim()
}
