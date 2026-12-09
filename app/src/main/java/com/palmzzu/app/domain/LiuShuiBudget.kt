package com.palmzzu.app.domain

import com.palmzzu.app.data.db.LiuShuiTxnEntity
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/*
 * 流水的「消费视角」：自动分类、每日/每周/每月额度、周期回顾。
 *
 * 这里全部是纯函数 / 纯数据，不碰 Android、不碰数据库：
 * - 分类规则要能一条条被单测钉死（用户改了规则，测试先红）；
 * - 周期的边界（周一、月初、时区）最容易出错，也必须单测；
 * - 界面只负责把结果画出来，不做任何金额判断。
 *
 * 金额一律是**分**（Long），与实体层一致。
 */

/** 消费分类：规则命中的档位，界面上按这个顺序展示。 */
enum class SpendingCategory(val label: String) {
    FOOD("餐食"),
    SHOPPING("电商购物"),
    DAILY("日用品消费"),
    MEDICAL("医药"),
    UTILITIES("水费"),
    COMMUTE("通勤"),
    OTHER("其他消费"),
}

/**
 * 自动分类规则（用户 2026-12-08 定的口径，按此顺序命中即停）：
 *
 * 0. 商户命中水费平台（UjingDevice / 企鹅科技）→ [SpendingCategory.UTILITIES]；
 * 1. 出现「医药」「医院」「药店」等 → [SpendingCategory.MEDICAL]；
 * 2. 出现「交通」→ [SpendingCategory.COMMUTE]；
 * 3. 出现主流电商平台 → [SpendingCategory.SHOPPING]；
 * 4. 出现「郑州大学」「蜜雪冰城」或炸鸡/鸡腿/烤冷面/面包/铁板烧 → [SpendingCategory.FOOD]；
 * 5. 出现「超市」「便利店」「校园超市」→ [SpendingCategory.DAILY]；
 * 6. 其余 → [SpendingCategory.OTHER]。
 *
 * 顺序是规则的一部分：例如「京东健康买药」按医药优先，「郑州大学超市」按餐食优先，
 * 「天猫超市」仍按电商优先。
 */
object LiuShuiRules {

    /** 主流电商平台关键词。只列会出现在收款方/商品名里的短词，避免误伤。 */
    private val ECOMMERCE_KEYWORDS = listOf(
        "淘宝", "天猫", "京东", "拼多多", "唯品会", "苏宁", "抖音", "快手",
        "得物", "网易严选", "小米有品", "盒马", "美团优选", "多多买菜",
    )

    /** 商户命中即算水费的两个缴费平台（大小写不敏感）。 */
    private val WATER_MERCHANTS = listOf("ujingdevice", "企鹅科技")

    /** 医药相关的商户/商品关键词。 */
    private val MEDICAL_KEYWORDS = listOf("医药", "医院", "药店", "药房")

    /** 通勤关键词：支付宝「交通」类目、地铁/公交订单都会带这个词。 */
    private const val COMMUTE_KEYWORD = "交通"

    /** 校内与餐饮品牌，按商户名命中。 */
    private val FOOD_MERCHANTS = listOf("郑州大学", "蜜雪冰城")

    /** 常见小吃/主食关键词，防止「美团外卖-炸鸡」这类被归到其他。 */
    private val FOOD_KEYWORDS = listOf("炸鸡", "鸡腿", "烤冷面", "面包", "铁板烧")

    /** 日用百货关键词。 */
    private val DAILY_KEYWORDS = listOf("超市", "便利店", "校园超市")

    /** 纯自动分类；[note] 传用户填的用途备注，能帮助把「水果店」这类模糊商户分对。 */
    fun autoCategory(
        counterpart: String,
        goods: String,
        type: String,
        note: String = "",
    ): SpendingCategory {
        val text = listOf(counterpart, goods, type, note).joinToString(" ")
        val lower = text.lowercase()
        return when {
            WATER_MERCHANTS.any { lower.contains(it) } -> SpendingCategory.UTILITIES
            MEDICAL_KEYWORDS.any { text.contains(it) } -> SpendingCategory.MEDICAL
            text.contains(COMMUTE_KEYWORD) -> SpendingCategory.COMMUTE
            ECOMMERCE_KEYWORDS.any { text.contains(it) } -> SpendingCategory.SHOPPING
            FOOD_MERCHANTS.any { text.contains(it) } ||
                FOOD_KEYWORDS.any { text.contains(it) } -> SpendingCategory.FOOD
            DAILY_KEYWORDS.any { text.contains(it) } -> SpendingCategory.DAILY
            else -> SpendingCategory.OTHER
        }
    }

    /** 手动分类优先：存的是枚举名，脏数据（老版本/手改文件）一律降级为自动分类。 */
    fun effectiveCategory(
        manualCategory: String?,
        counterpart: String,
        goods: String,
        type: String,
        note: String = "",
    ): SpendingCategory =
        parseManual(manualCategory) ?: autoCategory(counterpart, goods, type, note)

    fun parseManual(raw: String?): SpendingCategory? =
        raw?.takeIf { it.isNotBlank() }
            ?.let { runCatching { SpendingCategory.valueOf(it) }.getOrNull() }

    /** 账单来源的中文名（明细行里的小字标识）；未知来源返回空串，不显示。 */
    fun sourceLabel(source: String?): String = when (source) {
        "alipay" -> "支付宝"
        "wechat" -> "微信"
        "card" -> "校园卡"
        "manual" -> "手动"
        else -> ""
    }

    /** 「明细」按来源过滤：null = 全部显示。取值与实体 `source` 字段一致。 */
    fun filterBySource(
        txns: List<LiuShuiTxnEntity>,
        source: String?,
    ): List<LiuShuiTxnEntity> = if (source == null) txns else txns.filter { it.source == source }

    /** 实体的便捷入口（展示与统计都走这里，保证「手动优先」只有一处实现）。 */
    fun effectiveCategory(txn: LiuShuiTxnEntity): SpendingCategory =
        effectiveCategory(txn.manualCategory, txn.counterpart, txn.goods, txn.type, txn.note)
}

/** 时间维度：全部 / 当日 / 上一个完整周 / 上一个完整月。 */
enum class TimeScope(val label: String) {
    ALL("全部"),
    TODAY("当日"),
    THIS_WEEK("本周"),
    LAST_WEEK("上周"),
    THIS_MONTH("本月"),
    LAST_MONTH("上月"),
}

/**
 * 收支方向筛选。
 *
 * 「总支出」= 收支都显示（默认口径），汇总里同时给总支出与总收入；名字沿用用户
 * 2026-12-09 定的叫法，界面上不再另外造「全部」这类词。
 */
enum class FlowFilter(val label: String) {
    EXPENSE("仅支出"),
    INCOME("仅收入"),
    ALL("总支出"),
}

/** 额度周期。 */
enum class BudgetPeriod(val label: String) {
    DAY("今日"),
    WEEK("本周"),
    MONTH("本月"),
}

/** 周期评估结论。 */
enum class BudgetVerdict(val label: String) {
    FRUGAL("节俭"),
    NORMAL("正常"),
    OVERSPENT("超支"),
}

/** 用户设的额度（分）；0 = 没设，不参与警示与评估。 */
data class BudgetLimits(
    val dailyCents: Long = 0,
    val weeklyCents: Long = 0,
    val monthlyCents: Long = 0,
) {
    fun limitOf(period: BudgetPeriod): Long = when (period) {
        BudgetPeriod.DAY -> dailyCents
        BudgetPeriod.WEEK -> weeklyCents
        BudgetPeriod.MONTH -> monthlyCents
    }

    val hasAny: Boolean get() = dailyCents > 0 || weeklyCents > 0 || monthlyCents > 0
}

/** 某周期的用量：spent 超过 limit（limit>0）时界面转红。 */
data class BudgetStatus(
    val period: BudgetPeriod,
    val limitCents: Long,
    val spentCents: Long,
) {
    val exceeded: Boolean get() = limitCents > 0 && spentCents > limitCents

    val ratio: Double get() = if (limitCents <= 0) 0.0 else spentCents.toDouble() / limitCents
}

/** 一个**已结束**周期的回顾（上周 / 上月）。 */
data class PeriodReview(
    val title: String,
    val start: LocalDate,
    val endInclusive: LocalDate,
    val totalCents: Long,
    val count: Int,
    /** 按金额从大到小，已剔除 0 元的分类。 */
    val breakdown: List<Pair<SpendingCategory, Long>>,
    val verdict: BudgetVerdict,
    val summary: String,
    val suggestions: List<String>,
)

/** 一个分类在某段时间内的合计（金额单位：分）。 */
data class CategoryTotal(
    val category: SpendingCategory,
    val expenseCents: Long = 0,
    val incomeCents: Long = 0,
    val count: Int = 0,
)

/**
 * 消费统计：额度用量 + 已结束周期的回顾。
 *
 * 统计口径与顶部汇总一致：只算 [LiuShuiTxnEntity.counted] 且 [LiuShuiTxnEntity.ts] > 0 的
 * 支出（direction < 0）。退款已经在导入时冲减成更小的 amountCents，这里不再重复处理。
 */
object LiuShuiAnalysis {

    fun dayStart(date: LocalDate): LocalDate = date

    /** 周一为一周开始（与课表一致，避免用户看到两套「本周」）。 */
    fun weekStart(date: LocalDate): LocalDate =
        date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    fun monthStart(date: LocalDate): LocalDate = date.withDayOfMonth(1)

    /**
     * 时间维度对应的闭开区间 [from, to)；[TimeScope.ALL] 返回 null（不做时间过滤）。
     * 今日 = 当天；上周/上月与「消费回顾」同一口径（周一为一周起点）。
     */
    fun windowOf(
        scope: TimeScope,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Pair<LocalDate, LocalDate>? {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        return when (scope) {
            TimeScope.ALL -> null
            TimeScope.TODAY -> today to today.plusDays(1)
            TimeScope.THIS_WEEK -> {
                val from = weekStart(today)
                from to from.plusWeeks(1)
            }
            TimeScope.LAST_WEEK -> {
                val from = weekStart(today).minusWeeks(1)
                from to from.plusWeeks(1)
            }
            TimeScope.THIS_MONTH -> {
                val from = monthStart(today)
                from to from.plusMonths(1)
            }
            TimeScope.LAST_MONTH -> {
                val from = monthStart(today).minusMonths(1)
                from to from.plusMonths(1)
            }
        }
    }

    /** 只保留落在 [window] 内的流水（闭开区间），不做其他口径过滤。 */
    fun filterByWindow(
        txns: List<LiuShuiTxnEntity>,
        window: Pair<LocalDate, LocalDate>?,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<LiuShuiTxnEntity> {
        if (window == null) return txns
        val (from, to) = window
        return txns.filter { t ->
            t.ts > 0 && Instant.ofEpochMilli(t.ts).atZone(zone).toLocalDate().let { d ->
                !d.isBefore(from) && d.isBefore(to)
            }
        }
    }

    /** 收支方向筛选：EXPENSE 只留 direction<0，INCOME 只留 >0，ALL 原样返回。 */
    fun filterByFlow(
        txns: List<LiuShuiTxnEntity>,
        flow: FlowFilter,
    ): List<LiuShuiTxnEntity> = when (flow) {
        FlowFilter.EXPENSE -> txns.filter { it.direction < 0 }
        FlowFilter.INCOME -> txns.filter { it.direction > 0 }
        FlowFilter.ALL -> txns
    }

    /** 分类筛选：只看支出（收入没有消费分类）；null = 不过滤。 */
    fun filterByCategory(
        txns: List<LiuShuiTxnEntity>,
        category: SpendingCategory?,
    ): List<LiuShuiTxnEntity> = if (category == null) {
        txns
    } else {
        txns.filter { it.counted && it.direction < 0 && LiuShuiRules.effectiveCategory(it) == category }
    }

    fun spentBetween(
        txns: List<LiuShuiTxnEntity>,
        from: LocalDate,
        toExclusive: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long {
        var sum = 0L
        for (t in txns) {
            if (!t.counted || t.ts <= 0 || t.direction >= 0) continue
            val d = Instant.ofEpochMilli(t.ts).atZone(zone).toLocalDate()
            if (!d.isBefore(from) && d.isBefore(toExclusive)) sum += t.amountCents
        }
        return sum
    }

    /** 今日/本周/本月三条额度用量，顺序固定，界面直接按顺序画。 */
    fun statuses(
        txns: List<LiuShuiTxnEntity>,
        limits: BudgetLimits,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<BudgetStatus> {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val weekFrom = weekStart(today)
        val monthFrom = monthStart(today)
        val tomorrow = today.plusDays(1)
        val nextWeek = weekFrom.plusWeeks(1)
        val nextMonth = monthFrom.plusMonths(1)
        return listOf(
            BudgetStatus(BudgetPeriod.DAY, limits.dailyCents, spentBetween(txns, today, tomorrow, zone)),
            BudgetStatus(BudgetPeriod.WEEK, limits.weeklyCents, spentBetween(txns, weekFrom, nextWeek, zone)),
            BudgetStatus(BudgetPeriod.MONTH, limits.monthlyCents, spentBetween(txns, monthFrom, nextMonth, zone)),
        )
    }

    /**
     * 当前周/月都还没结束，所以「评价」只看**上一个完整周期**：上一周（周一~周日）与上一个月。
     * 周期内没有支出则不出卡片（避免新用户看到一排「¥0.00 节俭」）。
     */
    fun completedReviews(
        txns: List<LiuShuiTxnEntity>,
        limits: BudgetLimits,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<PeriodReview> {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val lastWeekStart = weekStart(today).minusWeeks(1)
        val lastMonthStart = monthStart(today).minusMonths(1)
        return listOfNotNull(
            reviewOf(
                txns = txns,
                title = "上周",
                start = lastWeekStart,
                endExclusive = lastWeekStart.plusWeeks(1),
                limitCents = limits.weeklyCents,
                zone = zone,
            ),
            reviewOf(
                txns = txns,
                title = "上月",
                start = lastMonthStart,
                endExclusive = lastMonthStart.plusMonths(1),
                limitCents = limits.monthlyCents,
                zone = zone,
            ),
        )
    }

    /**
     * 单周期回顾。原来只给「上周/上月」用，现在时间维度筛选也要复用
     * （当日也能出评估：额度按日额度判，未结束的周期就按当前累计算）。
     *
     * [title] 直接进摘要文案（当日/上周/上月/筛选口径），[limitCents] = 0 表示不设额度、按结构评估。
     */
    /**
     * 按分类合计支出与收入（1.1.0「按时间段查看各分类」）。
     *
     * 收入也走同一套关键词归类（例如淘宝退款 → 电商购物），这样每个分类既有总支出
     * 也有总收入；[SpendingCategory] 的顺序就是界面展示顺序，没数据的分类不返回。
     */
    fun categoryTotals(txns: List<LiuShuiTxnEntity>): List<CategoryTotal> {
        val acc = LinkedHashMap<SpendingCategory, CategoryTotal>()
        for (t in txns) {
            if (!t.counted || t.ts <= 0 || t.direction == 0) continue
            val category = LiuShuiRules.effectiveCategory(t)
            val current = acc[category] ?: CategoryTotal(category)
            acc[category] = if (t.direction < 0) {
                current.copy(
                    expenseCents = current.expenseCents + t.amountCents,
                    count = current.count + 1,
                )
            } else {
                current.copy(
                    incomeCents = current.incomeCents + t.amountCents,
                    count = current.count + 1,
                )
            }
        }
        return SpendingCategory.entries.mapNotNull { acc[it] }
    }

    fun reviewOf(
        txns: List<LiuShuiTxnEntity>,
        title: String,
        start: LocalDate,
        endExclusive: LocalDate,
        limitCents: Long,
        zone: ZoneId,
    ): PeriodReview? {
        val rows = txns.filter {
            it.counted && it.ts > 0 && it.direction < 0 &&
                Instant.ofEpochMilli(it.ts).atZone(zone).toLocalDate().let { d ->
                    !d.isBefore(start) && d.isBefore(endExclusive)
                }
        }
        if (rows.isEmpty()) return null
        val total = rows.sumOf { it.amountCents }
        val byCategory = rows.groupBy { LiuShuiRules.effectiveCategory(it) }
            .mapValues { (_, list) -> list.sumOf { it.amountCents } }
            .filterValues { it > 0 }
            .toList()
            .sortedByDescending { it.second }
        val verdict = verdictOf(total, byCategory, limitCents)
        return PeriodReview(
            title = title,
            start = start,
            endInclusive = endExclusive.minusDays(1),
            totalCents = total,
            count = rows.size,
            breakdown = byCategory,
            verdict = verdict,
            summary = summaryOf(title, total, rows.size, byCategory, limitCents, verdict),
            suggestions = suggestionsOf(byCategory, limitCents, total, verdict),
        )
    }

    /**
     * 有额度就按额度判：≤70% 节俭、≤100% 正常、>100% 超支。
     * 没额度时退回看结构：非刚需（电商 + 其他）≥60% 记为超支，刚需（餐食/日用/医药/水费/通勤）≥75% 记为节俭。
     */
    fun verdictOf(
        totalCents: Long,
        breakdown: List<Pair<SpendingCategory, Long>>,
        limitCents: Long,
    ): BudgetVerdict {
        if (limitCents > 0) {
            val ratio = totalCents.toDouble() / limitCents
            return when {
                ratio <= 0.7 -> BudgetVerdict.FRUGAL
                ratio <= 1.0 -> BudgetVerdict.NORMAL
                else -> BudgetVerdict.OVERSPENT
            }
        }
        if (totalCents <= 0) return BudgetVerdict.NORMAL
        fun share(c: SpendingCategory): Double =
            (breakdown.firstOrNull { it.first == c }?.second ?: 0L).toDouble() / totalCents
        val nonEssential = share(SpendingCategory.SHOPPING) + share(SpendingCategory.OTHER)
        val essential = share(SpendingCategory.FOOD) + share(SpendingCategory.DAILY) +
            share(SpendingCategory.MEDICAL) + share(SpendingCategory.UTILITIES) +
            share(SpendingCategory.COMMUTE)
        return when {
            nonEssential >= 0.6 -> BudgetVerdict.OVERSPENT
            essential >= 0.75 -> BudgetVerdict.FRUGAL
            else -> BudgetVerdict.NORMAL
        }
    }

    private fun summaryOf(
        title: String,
        totalCents: Long,
        count: Int,
        breakdown: List<Pair<SpendingCategory, Long>>,
        limitCents: Long,
        verdict: BudgetVerdict,
    ): String {
        val head = buildString {
            append(title)
            append("支出 ")
            append(yuan(totalCents))
            append("，共 ")
            append(count)
            append(" 笔")
        }
        val top = breakdown.take(2).joinToString("、") { (c, v) ->
            val pct = if (totalCents <= 0) 0 else (v * 100 / totalCents)
            "${c.label} ${yuan(v)}（$pct%）"
        }
        return when {
            limitCents > 0 && verdict == BudgetVerdict.OVERSPENT ->
                "$head，超出额度 ${yuan(totalCents - limitCents)}。$top。"
            limitCents > 0 ->
                "$head，额度 ${yuan(limitCents)}。$top。"
            else -> "$head。$top。"
        }
    }

    private fun suggestionsOf(
        breakdown: List<Pair<SpendingCategory, Long>>,
        limitCents: Long,
        totalCents: Long,
        verdict: BudgetVerdict,
    ): List<String> {
        val top = breakdown.firstOrNull()?.first
        return when (verdict) {
            BudgetVerdict.OVERSPENT -> buildList {
                if (limitCents > 0) {
                    add("已超额度，下个周期先把非刚需的电商/其他支出压下来，餐食与日用保持正常节奏即可。")
                } else {
                    add("非刚需支出占比偏高，先盯住「${top?.label ?: "其他消费"}」这类可压缩项。")
                }
                if (top == SpendingCategory.SHOPPING) add("电商购物是最大项，下单前可以先放进购物车隔天再看。")
            }
            BudgetVerdict.NORMAL -> listOf(
                "支出结构正常，按现在的节奏走即可；想更省可以留意「${top?.label ?: "其他消费"}」。",
            )
            BudgetVerdict.FRUGAL -> listOf(
                "支出集中在餐食、日用等刚需上，节奏稳，继续保持。",
            )
        }
    }

    private fun yuan(cents: Long): String =
        String.format(java.util.Locale.CHINA, "¥%,.2f", cents / 100.0)
}
