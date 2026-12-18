package com.palmzzu.app.ui.liushui

import com.palmzzu.app.domain.BudgetLimits
import com.palmzzu.app.domain.FlowFilter
import com.palmzzu.app.domain.LiuShuiTxn
import com.palmzzu.app.domain.TimeScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** 后台派生结果与旧界面内联计算口径保持一致。 */
class LiuShuiDerivedTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun at(month: Int, day: Int, hour: Int, minute: Int): Long =
        LocalDateTime.of(LocalDate.of(2026, month, day), LocalTime.of(hour, minute))
            .atZone(zone).toInstant().toEpochMilli()

    private fun txn(
        id: String,
        ts: Long,
        direction: Int,
        cents: Long,
        source: String = "alipay",
        counterpart: String = "美团外卖",
        counted: Boolean = true,
        note: String = "",
    ) = LiuShuiTxn(
        id = id,
        source = source,
        ts = ts,
        direction = direction,
        amountCents = cents,
        counterpart = counterpart,
        goods = "外卖",
        type = "即时到账交易",
        status = if (counted) "交易成功" else "交易关闭",
        refundCents = 0,
        counted = counted,
        importedAt = 0,
        note = note,
    )

    @Test
    fun `默认查询按时间倒序并预计算行展示数据`() {
        val now = at(12, 8, 20, 0)
        val list = listOf(
            txn("old", at(12, 7, 23, 5), -1, 500),
            txn("a", at(12, 8, 9, 0), -1, 1800, note = "午饭"),
            txn("b", at(12, 8, 12, 0), 1, 10_000, source = "wechat", counterpart = "同学转账"),
        )

        val result = LiuShuiDerivedCalculator.compute(
            txns = list,
            limits = BudgetLimits(),
            query = LiuShuiQuery(todayEpochDay = LocalDate.of(2026, 12, 8).toEpochDay()),
            nowMillis = now,
            zone = zone,
        )

        assertEquals(listOf("b", "a", "old"), result.sortedTxns.map { it.id })
        assertEquals(3, result.rows.size)
        assertFalse(result.hasMore)
        assertTrue(result.filtersActive.not())

        val first = result.rows[0]
        assertEquals("同学转账", first.title)
        assertNotNull(first.dayHeader)
        assertEquals("+100.00", first.amountText)
        assertTrue(first.subtitle.startsWith("12:00 · 交易成功"))
        assertEquals("微信", first.sourceLabel)
        assertEquals("微信 · 12:00", first.lampSubtitle)

        // 同一天第二条不重复生成日期分组标题
        val second = result.rows[1]
        assertNull(second.dayHeader)
        assertEquals("美团外卖", second.title)
        assertEquals("−18.00", second.amountText)
        assertEquals("午饭", second.noteText)
        assertTrue(second.subtitle.startsWith("09:00 · 交易成功"))

        // 跨天重新生成分组标题
        assertNotNull(result.rows[2].dayHeader)
    }

    @Test
    fun `筛选与合计仍按时间分类收支三层汇总且来源只过滤明细`() {
        val now = at(12, 8, 20, 0)
        val list = listOf(
            txn("a", at(12, 8, 9, 0), -1, 1800),
            txn("b", at(12, 8, 12, 0), 1, 10_000, source = "wechat"),
            txn("c", at(12, 7, 9, 0), -1, 5000),
            txn("d", at(12, 8, 15, 0), -1, 999, counted = false),
        )

        val todayExpense = LiuShuiDerivedCalculator.compute(
            txns = list,
            limits = BudgetLimits(),
            query = LiuShuiQuery(
                timeScope = TimeScope.TODAY,
                flowFilter = FlowFilter.EXPENSE,
                sourceFilter = SourceFilter.ALIPAY,
                todayEpochDay = LocalDate.of(2026, 12, 8).toEpochDay(),
            ),
            nowMillis = now,
            zone = zone,
        )
        // 收支筛选与旧口径一致：direction 匹配即可进入明细，关闭单只是不计入合计
        assertEquals(listOf("d", "a"), todayExpense.sortedTxns.map { it.id })
        assertEquals(1800L, todayExpense.filteredExpenseCents)
        assertEquals(0L, todayExpense.filteredIncomeCents)
        assertEquals(1, todayExpense.filteredCount)
        assertTrue(todayExpense.summaryFiltersActive)
        assertTrue(todayExpense.filtersActive)

        val onlyWechat = LiuShuiDerivedCalculator.compute(
            txns = list,
            limits = BudgetLimits(),
            query = LiuShuiQuery(
                sourceFilter = SourceFilter.WECHAT,
                todayEpochDay = LocalDate.of(2026, 12, 8).toEpochDay(),
            ),
            nowMillis = now,
            zone = zone,
        )
        // 来源只作用于明细，顶部合计仍按三层汇总
        assertEquals(listOf("b"), onlyWechat.sortedTxns.map { it.id })
        assertEquals(6800L, onlyWechat.filteredExpenseCents)
        assertEquals(10_000L, onlyWechat.filteredIncomeCents)
        assertEquals(3, onlyWechat.filteredCount)
        assertTrue(onlyWechat.summaryFiltersActive.not())
        assertTrue(onlyWechat.filtersActive)
    }

    @Test
    fun `按金额排序按绝对值从大到小`() {
        val now = at(12, 8, 20, 0)
        val list = listOf(
            txn("small", at(12, 8, 9, 0), -1, 100),
            txn("income", at(12, 8, 10, 0), 1, 5000),
            txn("expense", at(12, 8, 11, 0), -1, 3000),
        )
        val result = LiuShuiDerivedCalculator.compute(
            txns = list,
            limits = BudgetLimits(),
            query = LiuShuiQuery(
                sortMode = DetailSort.AMOUNT,
                todayEpochDay = LocalDate.of(2026, 12, 8).toEpochDay(),
            ),
            nowMillis = now,
            zone = zone,
        )
        assertEquals(listOf("income", "expense", "small"), result.sortedTxns.map { it.id })
    }

    @Test
    fun `超过300笔只预计算前300行并提示还有更多`() {
        val now = at(12, 8, 20, 0)
        val base = at(12, 8, 19, 0)
        val list = (0 until 305).map { index ->
            txn("id$index", base - index * 60_000L, -1, 100L + index)
        }
        val result = LiuShuiDerivedCalculator.compute(
            txns = list,
            limits = BudgetLimits(),
            query = LiuShuiQuery(todayEpochDay = LocalDate.of(2026, 12, 8).toEpochDay()),
            nowMillis = now,
            zone = zone,
        )
        assertEquals(305, result.sortedTxns.size)
        assertEquals(LIUSHUI_DETAIL_LIMIT, result.rows.size)
        assertTrue(result.hasMore)
    }
}