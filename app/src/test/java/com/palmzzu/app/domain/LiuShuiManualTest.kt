package com.palmzzu.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * 手动记一笔的纯函数测试：金额解析、保存前校验、空字段兜底。
 *
 * 这些都是「保存之前」的规则，界面只负责把结果画出来；
 * 规则改了这里先红，避免金额被悄悄截断或四舍五入。
 */
class LiuShuiManualTest {

    /** 固定「现在」，让时间校验的测试不随真实时钟漂移（2027-01-15T08:00Z 附近）。 */
    private val NOW = 1_800_000_000_000L

    @Test
    fun `金额解析支持整数与一两位小数`() {
        assertEquals(1200L, ManualTxnRules.parseAmountCents("12"))
        assertEquals(1230L, ManualTxnRules.parseAmountCents("12.3"))
        assertEquals(1234L, ManualTxnRules.parseAmountCents("12.34"))
        assertEquals(50L, ManualTxnRules.parseAmountCents("0.5"))
        assertEquals(5L, ManualTxnRules.parseAmountCents("0.05"))
        assertEquals(1200L, ManualTxnRules.parseAmountCents(" 12 "))
    }

    @Test
    fun `金额解析容忍千分位逗号`() {
        assertEquals(123_400L, ManualTxnRules.parseAmountCents("1,234"))
        assertEquals(123_456L, ManualTxnRules.parseAmountCents("1,234.56"))
        assertEquals(123_400L, ManualTxnRules.parseAmountCents("1，234"))
    }

    @Test
    fun `非法金额一律返回 null`() {
        assertNull(ManualTxnRules.parseAmountCents(""))
        assertNull(ManualTxnRules.parseAmountCents("   "))
        assertNull(ManualTxnRules.parseAmountCents("abc"))
        assertNull(ManualTxnRules.parseAmountCents("-5"))
        assertNull(ManualTxnRules.parseAmountCents("1.234"))
        assertNull(ManualTxnRules.parseAmountCents(".5"))
        assertNull(ManualTxnRules.parseAmountCents("12."))
        assertNull(ManualTxnRules.parseAmountCents("0"))
        assertNull(ManualTxnRules.parseAmountCents("0.00"))
    }

    @Test
    fun `单笔金额上限是 100 万元`() {
        assertEquals(100_000_000L, ManualTxnRules.parseAmountCents("1000000"))
        assertNull(ManualTxnRules.parseAmountCents("1000000.01"))
    }

    @Test
    fun `校验按顺序给出第一条错误`() {
        val now = NOW
        val base = ManualTxnDraft(direction = -1, amountCents = 1200, ts = now - 60_000L)

        assertEquals("流水类型只能是扣款或收款", ManualTxnRules.validate(base.copy(direction = 0), now))
        assertEquals("金额要大于 0", ManualTxnRules.validate(base.copy(amountCents = 0), now))
        assertEquals(
            "单笔金额太大了，先核对一下",
            ManualTxnRules.validate(base.copy(amountCents = ManualTxnRules.MAX_AMOUNT_CENTS + 1), now),
        )
        assertEquals("交易时间不对，重新选一次", ManualTxnRules.validate(base.copy(ts = 0), now))
        assertNull(ManualTxnRules.validate(base, now))
        assertNull(ManualTxnRules.validate(base.copy(direction = 1, amountCents = 1), now))
    }

    @Test
    fun `交易时间可以是过去，但不能晚于现在`() {
        val now = NOW
        // 用户把时间改成昨天 / 上月：都是合法的手动记账
        assertNull(ManualTxnRules.validateTime(now - 24 * 60 * 60 * 1000L, now))
        assertNull(ManualTxnRules.validateTime(now - 400L * 24 * 60 * 60 * 1000L, now))
        // 点「确定」恰好落在当前分钟，或在容差内，都算合法
        assertNull(ManualTxnRules.validateTime(now, now))
        assertNull(ManualTxnRules.validateTime(now + ManualTxnRules.TIME_TOLERANCE_MS, now))
        // 超过容差的未来时间：挡住（否则当日汇总会立刻变成假超支）
        assertEquals(
            "交易时间不能晚于现在",
            ManualTxnRules.validateTime(now + ManualTxnRules.TIME_TOLERANCE_MS + 1, now),
        )
        assertEquals(
            "交易时间不能晚于现在",
            ManualTxnRules.validateTime(now + 24 * 60 * 60 * 1000L, now),
        )
    }

    @Test
    fun `交易时间下限是 2000 年`() {
        assertNull(ManualTxnRules.validateTime(ManualTxnRules.MIN_TS_MS, NOW))
        assertEquals(
            "交易时间太早了，先核对一下年份",
            ManualTxnRules.validateTime(ManualTxnRules.MIN_TS_MS - 1, NOW),
        )
        assertEquals("交易时间不对，重新选一次", ManualTxnRules.validateTime(0L, NOW))
    }

    @Test
    fun `时分的解析与范围校验`() {
        assertEquals(LocalTime.of(9, 5), ManualTxnRules.parseClock("9", "5"))
        assertEquals(LocalTime.of(0, 0), ManualTxnRules.parseClock("00", "00"))
        assertEquals(LocalTime.of(23, 59), ManualTxnRules.parseClock("23", "59"))
        assertEquals(LocalTime.of(7, 0), ManualTxnRules.parseClock(" 7 ", "00"))
        // 越界一律 null，界面据此报错，不替用户猜
        assertNull(ManualTxnRules.parseClock("24", "00"))
        assertNull(ManualTxnRules.parseClock("-1", "00"))
        assertNull(ManualTxnRules.parseClock("12", "60"))
        assertNull(ManualTxnRules.parseClock("", "30"))
        assertNull(ManualTxnRules.parseClock("ab", "30"))
        assertNull(ManualTxnRules.parseClock("12", ""))
    }

    @Test
    fun `改过时间就用选定的时刻，没改就用现在`() {
        val now = NOW
        val date = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        // 模拟界面：选了 09:05 → 组合出的 ts 应落在当天 09:05
        val picked = LocalDateTime.of(date, ManualTxnRules.parseClock("09", "05")!!)
            .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val local = java.time.Instant.ofEpochMilli(picked).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
        assertEquals(LocalTime.of(9, 5), local)
        assertNull(ManualTxnRules.validateTime(picked, now + 24 * 60 * 60 * 1000L))
    }

    @Test
    fun `对方商户留空用默认名，来源只去首尾空格`() {
        assertEquals(ManualTxnRules.DEFAULT_COUNTERPART, ManualTxnRules.normalizedCounterpart("   "))
        assertEquals("淘宝", ManualTxnRules.normalizedCounterpart(" 淘宝 "))
        assertEquals("", ManualTxnRules.normalizedSource("   "))
        assertEquals("生活费", ManualTxnRules.normalizedSource(" 生活费 "))
    }

    @Test
    fun `手动来源在明细里有中文标识`() {
        assertEquals("手动", LiuShuiRules.sourceLabel("manual"))
        // 未知来源仍不显示，避免历史脏数据在行内出现英文 key
        assertEquals("", LiuShuiRules.sourceLabel("mystery"))
    }
}
