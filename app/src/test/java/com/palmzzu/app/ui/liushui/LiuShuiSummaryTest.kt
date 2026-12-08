package com.palmzzu.app.ui.liushui

import com.palmzzu.app.data.db.LiuShuiTxnEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** 汇总口径：只统计「计入」的单子；今日/本月按设备本地时区分组；收入支出分开累加。 */
class LiuShuiSummaryTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun at(month: Int, day: Int, hour: Int, minute: Int): Long =
        LocalDateTime.of(LocalDate.of(2026, month, day), java.time.LocalTime.of(hour, minute))
            .atZone(zone).toInstant().toEpochMilli()

    private fun txn(
        id: String,
        ts: Long,
        direction: Int,
        cents: Long,
        counted: Boolean = true,
    ) = LiuShuiTxnEntity(
        id = id,
        source = "alipay",
        ts = ts,
        direction = direction,
        amountCents = cents,
        counterpart = "对方",
        goods = "商品",
        type = "即时到账交易",
        status = if (counted) "交易成功" else "交易关闭",
        refundCents = 0,
        counted = counted,
        importedAt = 0,
    )

    @Test
    fun `今日与本月分别累加，关闭单不计`() {
        val now = at(12, 8, 20, 0)
        val list = listOf(
            txn("a", at(12, 8, 9, 0), -1, 1800),   // 今日支出
            txn("b", at(12, 8, 12, 0), -1, 1250),  // 今日支出
            txn("c", at(12, 8, 13, 0), 1, 10_000), // 今日收入
            txn("d", at(12, 1, 9, 0), -1, 5_000),  // 本月早些时候
            txn("e", at(11, 30, 9, 0), -1, 7_000), // 上月，不进本月
            txn("f", at(12, 8, 15, 0), -1, 999, counted = false), // 关闭单
        )

        val s = LiuShuiViewModel.summarize(list, now, zone)
        assertEquals(3_050L, s.todayExpenseCents)
        assertEquals(10_000L, s.todayIncomeCents)
        assertEquals(8_050L, s.monthExpenseCents)
        assertEquals(10_000L, s.monthIncomeCents)
    }

    @Test
    fun `跨年时上月不算本月`() {
        val now = at(1, 2, 12, 0)
        val list = listOf(
            txn("a", at(1, 1, 9, 0), -1, 1000),
            txn("b", at(12, 31, 9, 0), -1, 2000),
        )
        val s = LiuShuiViewModel.summarize(list, now, zone)
        assertEquals(1_000L, s.monthExpenseCents)
        assertEquals(0L, s.todayExpenseCents)
    }

    @Test
    fun `解析失败 ts 为 0 的单子不会落到今天`() {
        val now = at(12, 8, 20, 0)
        val s = LiuShuiViewModel.summarize(listOf(txn("a", 0, -1, 1000)), now, zone)
        assertEquals(0L, s.todayExpenseCents)
        assertEquals(0L, s.monthExpenseCents)
    }
}
