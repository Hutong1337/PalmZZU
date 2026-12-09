package com.palmzzu.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 手动记一笔的纯函数测试：金额解析、保存前校验、空字段兜底。
 *
 * 这些都是「保存之前」的规则，界面只负责把结果画出来；
 * 规则改了这里先红，避免金额被悄悄截断或四舍五入。
 */
class LiuShuiManualTest {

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
        val base = ManualTxnDraft(direction = -1, amountCents = 1200, ts = 1_000L)

        assertEquals("流水类型只能是扣款或收款", ManualTxnRules.validate(base.copy(direction = 0)))
        assertEquals("金额要大于 0", ManualTxnRules.validate(base.copy(amountCents = 0)))
        assertEquals(
            "单笔金额太大了，先核对一下",
            ManualTxnRules.validate(base.copy(amountCents = ManualTxnRules.MAX_AMOUNT_CENTS + 1)),
        )
        assertEquals("交易时间不对，重新选一次", ManualTxnRules.validate(base.copy(ts = 0)))
        assertNull(ManualTxnRules.validate(base))
        assertNull(ManualTxnRules.validate(base.copy(direction = 1, amountCents = 1, ts = 2)))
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
