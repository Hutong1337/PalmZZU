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

    @Test
    fun `取件完成轨迹文案命中`() {
        assertTrue(
            PickupTrackingRules.isPickedUpTransitText(
                "您已在柳园驿站完成取件，感谢使用菜鸟驿站，期待再次为您服务。",
            ),
        )
        assertTrue(PickupTrackingRules.isPickedUpTransitText("您的快件取件成功"))
        assertTrue(PickupTrackingRules.isPickedUpTransitText("已完成取件"))
        assertTrue(PickupTrackingRules.isPickedUpTransitText("包裹已签收"))
    }

    @Test
    fun `未完成取件轨迹文案不误判`() {
        assertFalse(PickupTrackingRules.isPickedUpTransitText("您的快件已由柳园驿站代收。请凭取货码及时取件"))
        assertFalse(PickupTrackingRules.isPickedUpTransitText("请及时取件"))
        assertFalse(PickupTrackingRules.isPickedUpTransitText("待取件"))
        assertFalse(PickupTrackingRules.isPickedUpTransitText("取件码：321-1-7107"))
        assertFalse(PickupTrackingRules.isPickedUpTransitText("快件正在派送中"))
        assertFalse(PickupTrackingRules.isPickedUpTransitText(null))
        assertFalse(PickupTrackingRules.isPickedUpTransitText("  "))
    }

    @Test
    fun `在途件遇取件完成轨迹提升为已签收`() {
        assertEquals(
            PickupUiStatus.PICKED,
            PickupTrackingRules.pickupStatusFromTransit(
                PickupUiStatus.IN_TRANSIT,
                listOf("您已在柳园驿站完成取件，感谢使用菜鸟驿站", "您的快件已由柳园驿站代收。请凭取货码及时取件"),
            ),
        )
    }

    @Test
    fun `在途件无取件完成轨迹保持原状态`() {
        assertEquals(
            PickupUiStatus.IN_TRANSIT,
            PickupTrackingRules.pickupStatusFromTransit(
                PickupUiStatus.IN_TRANSIT,
                listOf("您的快件已由柳园驿站代收。请凭取货码及时取件", "快件正在派送中"),
            ),
        )
    }

    @Test
    fun `非在途状态不受轨迹影响`() {
        val tracks = listOf("您已在柳园驿站完成取件")
        assertEquals(PickupUiStatus.WAIT_PICKUP, PickupTrackingRules.pickupStatusFromTransit(PickupUiStatus.WAIT_PICKUP, tracks))
        assertEquals(PickupUiStatus.PICKED, PickupTrackingRules.pickupStatusFromTransit(PickupUiStatus.PICKED, tracks))
        assertEquals(PickupUiStatus.UNSHIPPED, PickupTrackingRules.pickupStatusFromTransit(PickupUiStatus.UNSHIPPED, tracks))
    }
}