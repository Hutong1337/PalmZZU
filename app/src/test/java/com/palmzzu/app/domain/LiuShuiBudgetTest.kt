package com.palmzzu.app.domain

import com.palmzzu.app.data.db.LiuShuiTxnEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * 流水消费视角的纯函数测试：自动分类、额度用量、周期回顾。
 *
 * 时间统一用虚构的 2026 年 12 月（12-07 是周一），避免测试跟着真实日期漂移。
 */
class LiuShuiBudgetTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun at(date: LocalDate, hour: Int = 12, minute: Int = 0): Long =
        date.atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()

    private fun txn(
        id: String,
        ts: Long,
        cents: Long = 1000,
        direction: Int = -1,
        counterpart: String = "测试商户",
        goods: String = "",
        type: String = "即时到账交易",
        counted: Boolean = true,
        manual: String = "",
        note: String = "",
    ) = LiuShuiTxnEntity(
        id = id,
        source = "alipay",
        ts = ts,
        direction = direction,
        amountCents = cents,
        counterpart = counterpart,
        goods = goods,
        type = type,
        status = "交易成功",
        refundCents = 0,
        counted = counted,
        importedAt = 0,
        userSource = "",
        note = note,
        manualCategory = manual,
    )

    // ── 自动分类规则 ───────────────────────────────────────────────

    @Test
    fun `电商平台关键词命中电商购物`() {
        assertEquals(SpendingCategory.SHOPPING, LiuShuiRules.autoCategory("淘宝", "日用品", ""))
        assertEquals(SpendingCategory.SHOPPING, LiuShuiRules.autoCategory("京东商城", "", ""))
        assertEquals(SpendingCategory.SHOPPING, LiuShuiRules.autoCategory("拼多多", "", ""))
        assertEquals(SpendingCategory.SHOPPING, LiuShuiRules.autoCategory("", "抖音商城订单", ""))
    }

    @Test
    fun `郑州大学归餐食`() {
        assertEquals(SpendingCategory.FOOD, LiuShuiRules.autoCategory("郑州大学后勤集团", "", ""))
        assertEquals(SpendingCategory.FOOD, LiuShuiRules.autoCategory("", "郑州大学第一食堂", ""))
    }

    @Test
    fun `超市归日用品`() {
        assertEquals(SpendingCategory.DAILY, LiuShuiRules.autoCategory("丹尼斯超市", "", ""))
        assertEquals(SpendingCategory.DAILY, LiuShuiRules.autoCategory("", "校园超市", ""))
    }

    @Test
    fun `规则顺序 郑州大学优先于超市`() {
        // 用户口径：先电商、再郑州大学、再超市，命中即停
        assertEquals(SpendingCategory.FOOD, LiuShuiRules.autoCategory("郑州大学超市", "", ""))
        // 电商最优先：天猫超市即使含「超市」也算电商
        assertEquals(SpendingCategory.SHOPPING, LiuShuiRules.autoCategory("天猫超市", "", ""))
    }

    @Test
    fun `无法匹配归其他消费`() {
        assertEquals(SpendingCategory.OTHER, LiuShuiRules.autoCategory("某某打印店", "", ""))
        assertEquals(SpendingCategory.OTHER, LiuShuiRules.autoCategory("", "", ""))
    }

    @Test
    fun `医药关键词归医药`() {
        assertEquals(SpendingCategory.MEDICAL, LiuShuiRules.autoCategory("张仲景大药房", "", ""))
        assertEquals(SpendingCategory.MEDICAL, LiuShuiRules.autoCategory("郑州大学第一附属医院", "", ""))
        assertEquals(SpendingCategory.MEDICAL, LiuShuiRules.autoCategory("", "医药电商-感冒灵", ""))
        // 医药优先于电商：京东健康买药按医药算
        assertEquals(SpendingCategory.MEDICAL, LiuShuiRules.autoCategory("京东健康", "药店配送", ""))
    }

    @Test
    fun `水费平台归水费`() {
        assertEquals(SpendingCategory.UTILITIES, LiuShuiRules.autoCategory("UjingDevice", "", ""))
        assertEquals(SpendingCategory.UTILITIES, LiuShuiRules.autoCategory("企鹅科技", "", ""))
        assertEquals(SpendingCategory.UTILITIES, LiuShuiRules.autoCategory("ujingdevice", "", ""))
    }

    @Test
    fun `交通关键词归通勤`() {
        assertEquals(SpendingCategory.COMMUTE, LiuShuiRules.autoCategory("", "地铁 交通", ""))
        assertEquals(SpendingCategory.COMMUTE, LiuShuiRules.autoCategory("", "", "交通"))
        // 通勤优先于电商：淘宝买地铁票仍按通勤
        assertEquals(SpendingCategory.COMMUTE, LiuShuiRules.autoCategory("淘宝", "交通卡充值", ""))
    }

    @Test
    fun `餐饮关键词与蜜雪冰城归餐食`() {
        listOf("炸鸡", "鸡腿", "烤冷面", "面包", "铁板烧").forEach { kw ->
            assertEquals(SpendingCategory.FOOD, LiuShuiRules.autoCategory("", "外卖-$kw", ""))
        }
        assertEquals(SpendingCategory.FOOD, LiuShuiRules.autoCategory("蜜雪冰城", "", ""))
    }

    @Test
    fun `便利店与校园超市归日用品`() {
        assertEquals(SpendingCategory.DAILY, LiuShuiRules.autoCategory("某某便利店", "", ""))
        assertEquals(SpendingCategory.DAILY, LiuShuiRules.autoCategory("", "校园超市-洗衣液", ""))
    }

    @Test
    fun `手动分类优先于自动规则`() {
        assertEquals(
            SpendingCategory.DAILY,
            LiuShuiRules.effectiveCategory("DAILY", "淘宝", "", ""),
        )
        // 脏值（旧版本/手改文件）退回自动
        assertEquals(
            SpendingCategory.SHOPPING,
            LiuShuiRules.effectiveCategory("NOT_A_CATEGORY", "淘宝", "", ""),
        )
        assertNull(LiuShuiRules.parseManual(""))
        assertNull(LiuShuiRules.parseManual(null))
        assertEquals(SpendingCategory.FOOD, LiuShuiRules.parseManual("FOOD"))
    }

    @Test
    fun `实体入口 respect 手动分类`() {
        val t = txn("x", at(LocalDate.of(2026, 12, 7)), counterpart = "淘宝", manual = "FOOD")
        assertEquals(SpendingCategory.FOOD, LiuShuiRules.effectiveCategory(t))
    }

    // ── 额度用量 ───────────────────────────────────────────────────

    @Test
    fun `今日 本周 本月分别累计 且跳过未计入与非支出`() {
        val now = at(LocalDate.of(2026, 12, 9)) // 周三
        val txns = listOf(
            txn("a", at(LocalDate.of(2026, 12, 9)), cents = 1000),
            txn("b", at(LocalDate.of(2026, 12, 7)), cents = 2000), // 本周一
            txn("c", at(LocalDate.of(2026, 12, 1)), cents = 3000), // 本月
            txn("d", at(LocalDate.of(2026, 11, 30)), cents = 4000), // 上月
            txn("e", at(LocalDate.of(2026, 12, 9)), cents = 5000, counted = false),
            txn("f", at(LocalDate.of(2026, 12, 9)), cents = 6000, direction = 1),
        )
        val statuses = LiuShuiAnalysis.statuses(
            txns = txns,
            limits = BudgetLimits(dailyCents = 5000, weeklyCents = 10000, monthlyCents = 20000),
            nowMillis = now,
            zone = zone,
        )
        val day = statuses.first { it.period == BudgetPeriod.DAY }
        val week = statuses.first { it.period == BudgetPeriod.WEEK }
        val month = statuses.first { it.period == BudgetPeriod.MONTH }
        assertEquals(1000, day.spentCents)
        assertEquals(3000, week.spentCents)
        assertEquals(6000, month.spentCents)
        assertTrue(!day.exceeded && !week.exceeded && !month.exceeded)
    }

    @Test
    fun `超过额度标记 exceeded`() {
        val now = at(LocalDate.of(2026, 12, 9))
        val txns = listOf(txn("a", now, cents = 6000))
        val status = LiuShuiAnalysis.statuses(
            txns, BudgetLimits(dailyCents = 5000), now, zone,
        ).first()
        assertTrue(status.exceeded)
        assertEquals(1.2, status.ratio, 0.0001)
    }

    @Test
    fun `未设额度不算超支`() {
        val now = at(LocalDate.of(2026, 12, 9))
        val status = LiuShuiAnalysis.statuses(
            listOf(txn("a", now, cents = 999999)), BudgetLimits(), now, zone,
        ).first()
        assertTrue(!status.exceeded)
        assertEquals(0.0, status.ratio, 0.0001)
    }

    // ── 周期回顾 ───────────────────────────────────────────────────

    @Test
    fun `上周回顾只含上一周且按分类汇总`() {
        val now = at(LocalDate.of(2026, 12, 9)) // 周三
        val txns = listOf(
            txn("w1", at(LocalDate.of(2026, 12, 2)), cents = 3000, counterpart = "郑州大学食堂"),
            txn("w2", at(LocalDate.of(2026, 12, 4)), cents = 2000, counterpart = "丹尼斯超市"),
            txn("w3", at(LocalDate.of(2026, 12, 5)), cents = 1000, counterpart = "淘宝"),
            txn("cur", at(LocalDate.of(2026, 12, 9)), cents = 9999, counterpart = "淘宝"),
            txn("old", at(LocalDate.of(2026, 11, 20)), cents = 7777),
        )
        val lastWeek = LiuShuiAnalysis.completedReviews(
            txns, BudgetLimits(weeklyCents = 10000), now, zone,
        ).first { it.title == "上周" }
        assertEquals(6000, lastWeek.totalCents)
        assertEquals(3, lastWeek.count)
        assertEquals(
            listOf(
                SpendingCategory.FOOD to 3000L,
                SpendingCategory.DAILY to 2000L,
                SpendingCategory.SHOPPING to 1000L,
            ),
            lastWeek.breakdown,
        )
        // 6000 / 10000 = 60% ≤ 70% → 节俭
        assertEquals(BudgetVerdict.FRUGAL, lastWeek.verdict)
        assertTrue(lastWeek.summary.contains("¥60.00"))
        assertTrue(lastWeek.suggestions.isNotEmpty())
    }

    @Test
    fun `超出额度判定超支`() {
        val now = at(LocalDate.of(2026, 12, 9))
        val txns = listOf(txn("w1", at(LocalDate.of(2026, 12, 3)), cents = 12000, counterpart = "淘宝"))
        val review = LiuShuiAnalysis.completedReviews(
            txns, BudgetLimits(weeklyCents = 10000), now, zone,
        ).first { it.title == "上周" }
        assertEquals(BudgetVerdict.OVERSPENT, review.verdict)
        assertTrue(review.summary.contains("超出额度 ¥20.00"))
    }

    @Test
    fun `未设额度时按结构判定`() {
        // 电商 70% → 非刚需 ≥60% → 超支
        val shoppingHeavy = listOf(
            txn("a", at(LocalDate.of(2026, 12, 3)), cents = 7000, counterpart = "淘宝"),
            txn("b", at(LocalDate.of(2026, 12, 3)), cents = 3000, counterpart = "食堂"),
        )
        assertEquals(
            BudgetVerdict.OVERSPENT,
            LiuShuiAnalysis.verdictOf(10000, listOf(SpendingCategory.SHOPPING to 7000L, SpendingCategory.FOOD to 3000L), 0),
        )
        // 餐食 80% → 刚需 ≥75% → 节俭
        assertEquals(
            BudgetVerdict.FRUGAL,
            LiuShuiAnalysis.verdictOf(10000, listOf(SpendingCategory.FOOD to 8000L, SpendingCategory.OTHER to 2000L), 0),
        )
        // 一半一半 → 正常
        assertEquals(
            BudgetVerdict.NORMAL,
            LiuShuiAnalysis.verdictOf(10000, listOf(SpendingCategory.FOOD to 5000L, SpendingCategory.SHOPPING to 5000L), 0),
        )
        assertTrue(shoppingHeavy.isNotEmpty())
    }

    @Test
    fun `上月回顾按上月区间 空周期不出卡`() {
        val now = at(LocalDate.of(2026, 12, 9))
        val txns = listOf(txn("m1", at(LocalDate.of(2026, 11, 15)), cents = 5000, counterpart = "郑州大学食堂"))
        val reviews = LiuShuiAnalysis.completedReviews(
            txns, BudgetLimits(monthlyCents = 100000), now, zone,
        )
        assertEquals(listOf("上月"), reviews.map { it.title })
        assertEquals(5000, reviews.first().totalCents)
        // 本周、本月都没数据 → 只有上月一张卡
        assertTrue(LiuShuiAnalysis.completedReviews(listOf(txn("n", now)), BudgetLimits(), now, zone).isEmpty())
    }

    @Test
    fun `周起始为周一`() {
        val sunday = LocalDate.of(2026, 12, 13)
        assertEquals(LocalDate.of(2026, 12, 7), LiuShuiAnalysis.weekStart(sunday))
        assertEquals(LocalDate.of(2026, 12, 7), LiuShuiAnalysis.weekStart(LocalDate.of(2026, 12, 7)))
    }

    @Test
    fun `退款后金额变小 按净额统计`() {
        val now = at(LocalDate.of(2026, 12, 9))
        val t = txn("r", now, cents = 500).copy(refundCents = 1000) // 已冲减成 5 元
        val status = LiuShuiAnalysis.statuses(listOf(t), BudgetLimits(dailyCents = 1000), now, zone).first()
        assertEquals(500, status.spentCents)
        assertTrue(!status.exceeded)
    }

    @Test
    fun `来源中文名 未知来源留空`() {
        assertEquals("支付宝", LiuShuiRules.sourceLabel("alipay"))
        assertEquals("微信", LiuShuiRules.sourceLabel("wechat"))
        assertEquals("校园卡", LiuShuiRules.sourceLabel("card"))
        assertEquals("", LiuShuiRules.sourceLabel("unknown"))
        assertEquals("", LiuShuiRules.sourceLabel(null))
    }

    @Test
    fun `明细按来源过滤 null 显示全部`() {
        val now = at(LocalDate.of(2026, 12, 8))
        val a = txn("a", now, cents = 100).copy(source = "alipay")
        val w = txn("w", now, cents = 200).copy(source = "wechat")
        val c = txn("c", now, cents = 300).copy(source = "card")
        val all = listOf(a, w, c)
        assertEquals(3, LiuShuiRules.filterBySource(all, null).size)
        assertEquals(listOf("a"), LiuShuiRules.filterBySource(all, "alipay").map { it.id })
        assertEquals(listOf("w"), LiuShuiRules.filterBySource(all, "wechat").map { it.id })
        assertEquals(listOf("c"), LiuShuiRules.filterBySource(all, "card").map { it.id })
        assertTrue(LiuShuiRules.filterBySource(listOf(a), "wechat").isEmpty())
    }
    // ── 时间维度 / 分类 / 收支筛选 ─────────────────────────────────

    private val now = at(LocalDate.of(2026, 12, 9), 12) // 周三

    @Test
    fun `时间窗口 当日 本周 上周 本月 上月 全部`() {
        assertEquals(
            LocalDate.of(2026, 12, 9) to LocalDate.of(2026, 12, 10),
            LiuShuiAnalysis.windowOf(TimeScope.TODAY, now, zone),
        )
        assertEquals(
            LocalDate.of(2026, 12, 7) to LocalDate.of(2026, 12, 14),
            LiuShuiAnalysis.windowOf(TimeScope.THIS_WEEK, now, zone),
        )
        assertEquals(
            LocalDate.of(2026, 11, 30) to LocalDate.of(2026, 12, 7),
            LiuShuiAnalysis.windowOf(TimeScope.LAST_WEEK, now, zone),
        )
        assertEquals(
            LocalDate.of(2026, 12, 1) to LocalDate.of(2027, 1, 1),
            LiuShuiAnalysis.windowOf(TimeScope.THIS_MONTH, now, zone),
        )
        assertEquals(
            LocalDate.of(2026, 11, 1) to LocalDate.of(2026, 12, 1),
            LiuShuiAnalysis.windowOf(TimeScope.LAST_MONTH, now, zone),
        )
        assertNull(LiuShuiAnalysis.windowOf(TimeScope.ALL, now, zone))
    }

    @Test
    fun `时间窗口过滤按自然日边界`() {
        val txns = listOf(
            txn("today", at(LocalDate.of(2026, 12, 9), 23)),
            txn("yesterday", at(LocalDate.of(2026, 12, 8), 23)),
            txn("lastWeek", at(LocalDate.of(2026, 12, 3))),
            txn("lastMonth", at(LocalDate.of(2026, 11, 15))),
        )
        val today = LiuShuiAnalysis.windowOf(TimeScope.TODAY, now, zone)
        assertEquals(listOf("today"), LiuShuiAnalysis.filterByWindow(txns, today, zone).map { it.id })

        val lastWeek = LiuShuiAnalysis.windowOf(TimeScope.LAST_WEEK, now, zone)
        assertEquals(listOf("lastWeek"), LiuShuiAnalysis.filterByWindow(txns, lastWeek, zone).map { it.id })

        val lastMonth = LiuShuiAnalysis.windowOf(TimeScope.LAST_MONTH, now, zone)
        assertEquals(listOf("lastMonth"), LiuShuiAnalysis.filterByWindow(txns, lastMonth, zone).map { it.id })
    }

    @Test
    fun `收支方向筛选`() {
        val txns = listOf(
            txn("out", at(LocalDate.of(2026, 12, 9)), direction = -1),
            txn("in", at(LocalDate.of(2026, 12, 9)), direction = 1),
        )
        assertEquals(
            listOf("out"),
            LiuShuiAnalysis.filterByFlow(txns, FlowFilter.EXPENSE).map { it.id },
        )
        assertEquals(
            listOf("in"),
            LiuShuiAnalysis.filterByFlow(txns, FlowFilter.INCOME).map { it.id },
        )
        assertEquals(2, LiuShuiAnalysis.filterByFlow(txns, FlowFilter.ALL).size)
    }

    @Test
    fun `分类筛选只保留已计入的支出且手动优先`() {
        val txns = listOf(
            txn("autoShop", at(LocalDate.of(2026, 12, 9)), counterpart = "淘宝"),
            txn("manualShop", at(LocalDate.of(2026, 12, 9)), counterpart = "郑州大学", manual = "SHOPPING"),
            txn("food", at(LocalDate.of(2026, 12, 9)), counterpart = "郑州大学食堂"),
            txn("income", at(LocalDate.of(2026, 12, 9)), direction = 1, counterpart = "淘宝"),
            txn("uncounted", at(LocalDate.of(2026, 12, 9)), counterpart = "淘宝", counted = false),
        )
        assertEquals(
            listOf("autoShop", "manualShop"),
            LiuShuiAnalysis.filterByCategory(txns, SpendingCategory.SHOPPING).map { it.id },
        )
        assertEquals(
            listOf("food"),
            LiuShuiAnalysis.filterByCategory(txns, SpendingCategory.FOOD).map { it.id },
        )
        assertEquals(5, LiuShuiAnalysis.filterByCategory(txns, null).size)
    }

    @Test
    fun `reviewOf 可对任意窗口出评估`() {
        val txns = listOf(
            txn("shop", at(LocalDate.of(2026, 12, 9), 9), cents = 5000, counterpart = "淘宝"),
            txn("food", at(LocalDate.of(2026, 12, 9), 10), cents = 2000, counterpart = "郑州大学食堂"),
            txn("yesterday", at(LocalDate.of(2026, 12, 8), 12), cents = 9900, counterpart = "淘宝"),
        )
        val today = LiuShuiAnalysis.windowOf(TimeScope.TODAY, now, zone)!!
        val review = LiuShuiAnalysis.reviewOf(
            txns = txns,
            title = "当日",
            start = today.first,
            endExclusive = today.second,
            limitCents = 3000, // 7000 / 3000 > 100% → 超支
            zone = zone,
        )!!
        assertEquals(7000, review.totalCents)
        assertEquals(2, review.count)
        assertEquals(2, review.breakdown.size)
        assertEquals(BudgetVerdict.OVERSPENT, review.verdict)
        assertEquals("当日", review.title)
    }

    @Test
    fun `reviewOf 窗口内没有支出返回 null`() {
        val txns = listOf(txn("yesterday", at(LocalDate.of(2026, 12, 8)), cents = 9900))
        val today = LiuShuiAnalysis.windowOf(TimeScope.TODAY, now, zone)!!
        assertNull(
            LiuShuiAnalysis.reviewOf(txns, "当日", today.first, today.second, 0, zone),
        )
    }

    @Test
    fun `category totals keep expense and income separately`() {
        val day = LocalDate.of(2026, 12, 8)
        val totals = LiuShuiAnalysis.categoryTotals(
            listOf(
                txn("a", at(day, 10), cents = 8900, direction = -1, goods = "淘宝订单-蓝牙耳机"),
                txn("b", at(day, 11), cents = 1500, direction = -1, counterpart = "郑州大学"),
                txn("c", at(day, 12), cents = 10000, direction = 1, type = "转账"),
                txn("d", at(day, 13), cents = 8900, direction = 1, goods = "淘宝退款"),
            ),
        )
        val shopping = totals.first { it.category == SpendingCategory.SHOPPING }
        assertEquals(8900, shopping.expenseCents)
        assertEquals(8900, shopping.incomeCents)
        assertEquals(2, shopping.count)
        assertEquals(1500, totals.first { it.category == SpendingCategory.FOOD }.expenseCents)
        assertEquals(10000, totals.first { it.category == SpendingCategory.OTHER }.incomeCents)
        // 按枚举顺序返回，界面才稳定
        assertEquals(
            listOf(SpendingCategory.FOOD, SpendingCategory.SHOPPING, SpendingCategory.OTHER),
            totals.map { it.category },
        )
    }
}
