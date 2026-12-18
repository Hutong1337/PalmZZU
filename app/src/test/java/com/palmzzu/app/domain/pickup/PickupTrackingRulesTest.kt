package com.palmzzu.app.domain.pickup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 运单号归一化 / 平台提示 / 手机后四位（报告 v3 §5.1 的 20 组样本）。 */
class PickupTrackingRulesTest {

    @Test
    fun `去空白连字符并转大写`() {
        assertEquals("SF1234567890123", PickupTrackingRules.normalizeTrackingNo(" sf1234-5678 90123 "))
        assertEquals("YT1234567890123", PickupTrackingRules.normalizeTrackingNo("yt-1234-5678-90123"))
    }

    @Test
    fun `中文混排里提取单号`() {
        assertEquals("SF1234567890123", PickupTrackingRules.normalizeTrackingNo("运单号：SF1234567890123，请查收"))
        assertEquals("YT9876543210123", PickupTrackingRules.normalizeTrackingNo("圆通YT9876543210123已发货"))
    }

    @Test
    fun `常见前缀单号可识别`() {
        listOf(
            "JT1234567890",
            "JD1234567890123",
            "ZTO1234567890",
            "STO1234567890",
            "EMS1234567890",
            "77 1234 5678 90",
        ).forEach { raw ->
            assertTrue("应当识别：$raw", PickupTrackingRules.normalizeTrackingNo(raw).isNotEmpty())
        }
    }

    @Test
    fun `无前缀字母数字串 10 到 20 位可识别`() {
        assertEquals("AB12345678", PickupTrackingRules.normalizeTrackingNo("ab12345678"))
        assertEquals("123456123456789012", PickupTrackingRules.normalizeTrackingNo("123456123456789012"))
    }

    @Test
    fun `无效输入返回空串`() {
        assertEquals("", PickupTrackingRules.normalizeTrackingNo(""))
        assertEquals("", PickupTrackingRules.normalizeTrackingNo("   "))
        assertEquals("", PickupTrackingRules.normalizeTrackingNo("取件码 3-2-1024"))
        assertEquals("", PickupTrackingRules.normalizeTrackingNo("12345"))
    }

    @Test
    fun `纯 11 位手机号不当运单号`() {
        assertEquals("", PickupTrackingRules.normalizeTrackingNo("13812345678"))
        assertEquals("", PickupTrackingRules.normalizeTrackingNo("138-1234-5678"))
    }

    @Test
    fun `平台提示 SF 顺丰 YT 淘宝 其它为空`() {
        assertEquals(PickupSource.SF, PickupTrackingRules.hintSource("SF1234567890123"))
        assertEquals(PickupSource.TAOBAO, PickupTrackingRules.hintSource("YT1234567890123"))
        assertNull(PickupTrackingRules.hintSource("JD1234567890123"))
    }

    @Test
    fun `手机后四位校验`() {
        assertTrue(PickupTrackingRules.isPhoneTail("1234"))
        assertFalse(PickupTrackingRules.isPhoneTail("123"))
        assertFalse(PickupTrackingRules.isPhoneTail("12345"))
        assertFalse(PickupTrackingRules.isPhoneTail("12ab"))
    }
}