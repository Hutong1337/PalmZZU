package com.palmzzu.app.ui.liushui

import androidx.compose.runtime.Immutable
import com.palmzzu.app.domain.BudgetLimits
import com.palmzzu.app.domain.BudgetStatus
import com.palmzzu.app.domain.CategoryTotal
import com.palmzzu.app.domain.FlowFilter
import com.palmzzu.app.domain.LiuShuiAnalysis
import com.palmzzu.app.domain.LiuShuiRules
import com.palmzzu.app.domain.LiuShuiTxn
import com.palmzzu.app.domain.PeriodReview
import com.palmzzu.app.domain.SpendingCategory
import com.palmzzu.app.domain.TimeScope
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 明细列表与旧实现一致，只展示最近 300 笔。 */
internal const val LIUSHUI_DETAIL_LIMIT = 300

/**
 * 影响派生结果的 UI 查询条件。
 *
 * [todayEpochDay] 只用于让跨天后的缓存自动失效，不改变任何筛选口径。
 */
@Immutable
internal data class LiuShuiQuery(
    val timeScope: TimeScope = TimeScope.ALL,
    val categoryFilter: SpendingCategory? = null,
    val flowFilter: FlowFilter = FlowFilter.ALL,
    val sourceFilter: SourceFilter = SourceFilter.ALL,
    val sortMode: DetailSort = DetailSort.TIME,
    val todayEpochDay: Long = 0L,
)

/** 一条明细在进入 LazyColumn 前算好的展示数据，避免行内重复格式化/分类。 */
@Immutable
internal data class LiuShuiRow(
    val txn: LiuShuiTxn,
    /** 仅当天第一条记录非空，用于正常主题的日期分组标题。 */
    val dayHeader: String?,
    val title: String,
    /** 正常主题副标题：HH:mm · 状态/类型 · 分类。 */
    val subtitle: String,
    /** 手动/用户来源备注（空串表示不显示）。 */
    val noteText: String,
    val sourceLabel: String,
    val amountText: String,
    /** 掌灯主题副标题：来源 · 相对时间。 */
    val lampSubtitle: String,
    val category: SpendingCategory?,
)

/**
 * 流水页全部派生 UI 数据。
 *
 * 纯计算、不可变；在 [kotlinx.coroutines.Dispatchers.Default] 上生成，切 tab 时
 * 不会在主线程做全表扫描或逐行格式化。
 */
@Immutable
internal data class LiuShuiDerived(
    val summary: LiuShuiViewModel.Summary,
    val statuses: List<BudgetStatus>,
    val reviews: List<PeriodReview>,
    val summaryFiltersActive: Boolean,
    val filtersActive: Boolean,
    val filteredExpenseCents: Long,
    val filteredIncomeCents: Long,
    val filteredCount: Int,
    val categoryTotals: List<CategoryTotal>,
    val evaluation: PeriodReview?,
    val sortedTxns: List<LiuShuiTxn>,
    val rows: List<LiuShuiRow>,
    val hasMore: Boolean,
)

internal object LiuShuiDerivedCalculator {

    fun compute(
        txns: List<LiuShuiTxn>,
        limits: BudgetLimits,
        query: LiuShuiQuery,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): LiuShuiDerived {
        val summary = LiuShuiViewModel.summarize(txns, nowMillis, zone)
        val statuses = LiuShuiAnalysis.statuses(txns, limits, nowMillis, zone)
        val reviews = LiuShuiAnalysis.completedReviews(txns, limits, nowMillis, zone)

        val timeWindow = LiuShuiAnalysis.windowOf(query.timeScope, nowMillis, zone)
        val scopedTxns = LiuShuiAnalysis.filterByWindow(txns, timeWindow, zone)
        val categoryTxns = LiuShuiAnalysis.filterByCategory(scopedTxns, query.categoryFilter)
        val summaryTxns = LiuShuiAnalysis.filterByFlow(categoryTxns, query.flowFilter)
        val visibleTxns = LiuShuiRules.filterBySource(summaryTxns, query.sourceFilter.source)
        val sortedTxns = when (query.sortMode) {
            DetailSort.TIME -> visibleTxns.sortedByDescending { it.ts }
            DetailSort.AMOUNT -> visibleTxns.sortedByDescending { kotlin.math.abs(it.amountCents) }
        }

        val summaryFiltersActive = query.timeScope != TimeScope.ALL ||
            query.categoryFilter != null ||
            query.flowFilter != FlowFilter.ALL
        val filtersActive = summaryFiltersActive || query.sourceFilter != SourceFilter.ALL

        var expenseCents = 0L
        var incomeCents = 0L
        var countedCount = 0
        for (t in summaryTxns) {
            if (!t.counted || t.ts <= 0) continue
            countedCount++
            if (t.direction < 0) expenseCents += t.amountCents
            else if (t.direction > 0) incomeCents += t.amountCents
        }

        val categoryTotals = LiuShuiAnalysis.categoryTotals(summaryTxns)
        val evaluation = if (
            query.timeScope == TimeScope.ALL ||
            query.categoryFilter != null ||
            query.flowFilter == FlowFilter.INCOME
        ) {
            null
        } else {
            timeWindow?.let { (from, to) ->
                LiuShuiAnalysis.reviewOf(
                    txns = summaryTxns,
                    title = query.timeScope.label,
                    start = from,
                    endExclusive = to,
                    limitCents = when (query.timeScope) {
                        TimeScope.TODAY -> limits.dailyCents
                        TimeScope.THIS_WEEK -> limits.weeklyCents
                        TimeScope.LAST_WEEK -> limits.weeklyCents
                        TimeScope.THIS_MONTH -> limits.monthlyCents
                        TimeScope.LAST_MONTH -> limits.monthlyCents
                        TimeScope.ALL -> 0L
                    },
                    zone = zone,
                )
            }
        }

        val rows = buildRows(
            sortedTxns = sortedTxns,
            nowMillis = nowMillis,
            zone = zone,
        )

        return LiuShuiDerived(
            summary = summary,
            statuses = statuses,
            reviews = reviews,
            summaryFiltersActive = summaryFiltersActive,
            filtersActive = filtersActive,
            filteredExpenseCents = expenseCents,
            filteredIncomeCents = incomeCents,
            filteredCount = countedCount,
            categoryTotals = categoryTotals,
            evaluation = evaluation,
            sortedTxns = sortedTxns,
            rows = rows,
            hasMore = sortedTxns.size > LIUSHUI_DETAIL_LIMIT,
        )
    }

    private fun buildRows(
        sortedTxns: List<LiuShuiTxn>,
        nowMillis: Long,
        zone: ZoneId,
    ): List<LiuShuiRow> {
        if (sortedTxns.isEmpty()) return emptyList()
        val dayFormatter = DateTimeFormatter.ofPattern("M月d日 EEEE")
        val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")
        val shortDateFormatter = DateTimeFormatter.ofPattern("M月d日")
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val yesterday = today.minusDays(1)
        val rows = ArrayList<LiuShuiRow>(minOf(sortedTxns.size, LIUSHUI_DETAIL_LIMIT))
        var lastDay: LocalDate? = null
        val limit = minOf(sortedTxns.size, LIUSHUI_DETAIL_LIMIT)
        for (index in 0 until limit) {
            val txn = sortedTxns[index]
            val time = Instant.ofEpochMilli(txn.ts).atZone(zone)
            val day = time.toLocalDate()
            val dayHeader = if (day != lastDay) {
                lastDay = day
                day.format(dayFormatter)
            } else {
                null
            }
            val timeText = time.format(timeFormatter)
            val sourceLabel = LiuShuiRules.sourceLabel(txn.source)
            val category = if (txn.counted && txn.direction < 0) {
                LiuShuiRules.effectiveCategory(txn)
            } else {
                null
            }
            val title = txn.counterpart.ifBlank { txn.type.ifBlank { "未知交易" } }
            val statusOrType = txn.status.ifBlank { txn.type }
            val subtitle = listOf(timeText, statusOrType, category?.label.orEmpty())
                .filter { it.isNotBlank() }
                .joinToString(" · ")
            val lampTime = when (day) {
                today -> timeText
                yesterday -> "昨天 $timeText"
                else -> time.format(shortDateFormatter)
            }
            val lampSubtitle = listOfNotNull(
                sourceLabel.takeIf { it.isNotBlank() },
                lampTime,
            ).joinToString(" · ")
            val sign = when {
                txn.direction < 0 -> "−"
                txn.direction > 0 -> "+"
                else -> ""
            }
            rows += LiuShuiRow(
                txn = txn,
                dayHeader = dayHeader,
                title = title,
                subtitle = subtitle,
                noteText = txn.note.ifBlank { txn.userSource },
                sourceLabel = sourceLabel,
                amountText = sign + formatMoney(txn.amountCents),
                lampSubtitle = lampSubtitle,
                category = category,
            )
        }
        return rows
    }
}