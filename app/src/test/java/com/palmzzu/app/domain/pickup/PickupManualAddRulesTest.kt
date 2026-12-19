package com.palmzzu.app.domain.pickup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PickupManualAddRulesTest {

    @Test
    fun `订单号归一化 去空格连字符转大写 支持长订单号并拒绝手机号`() {
        assertEquals("JT5558472700371", PickupManualAddRules.normalizeOrderNo(" jt 5558-4727-00371 "))
        assertEquals("261218187317634662302", PickupManualAddRules.normalizeOrderNo("261218-187317634662302"))
        assertNull(PickupManualAddRules.normalizeOrderNo("abc"))
        assertNull(PickupManualAddRules.normalizeOrderNo("13800000000"))
        assertNull(PickupManualAddRules.normalizeOrderNo(""))
        assertNull(PickupManualAddRules.normalizeOrderNo("订单号：1234567890"))
    }

    @Test
    fun `取件码归一化 去前缀冒号与空白 转大写`() {
        assertEquals("617-4-5403", PickupManualAddRules.normalizePickupCode(" 取件码：617-4-5403 "))
        assertEquals("A1-8823", PickupManualAddRules.normalizePickupCode("a1-8823"))
        assertEquals("", PickupManualAddRules.normalizePickupCode("   "))
    }

    @Test
    fun `按单号前缀识别快递公司`() {
        assertEquals("极兔速递", PickupManualAddRules.detectCourier("JT5558472700371"))
        assertEquals("圆通速递", PickupManualAddRules.detectCourier("yt7663033696189"))
        assertEquals("圆通速递", PickupManualAddRules.detectCourier("YTO1234567890"))
        assertEquals("中通快递", PickupManualAddRules.detectCourier("ZTO79170658606858"))
        assertEquals("申通快递", PickupManualAddRules.detectCourier("STO1234567890"))
        assertEquals("韵达快递", PickupManualAddRules.detectCourier("YD1234567890"))
        assertEquals("顺丰速运", PickupManualAddRules.detectCourier("SF1234567890123"))
        assertEquals("京东物流", PickupManualAddRules.detectCourier("JDVA12345678901"))
        assertEquals("德邦快递", PickupManualAddRules.detectCourier("DPK1234567890"))
        assertEquals("EMS", PickupManualAddRules.detectCourier("EMS1234567890"))
        assertNull(PickupManualAddRules.detectCourier("1234567890123"))
    }

    @Test
    fun `驿站位置 优先用户填写 否则按取件码推导 兜底其他驿站`() {
        assertEquals("菜鸟驿站（东门）", PickupManualAddRules.resolveStation(" 菜鸟驿站（东门） ", "617-4-5403"))
        assertEquals("柳园驿站", PickupManualAddRules.resolveStation("", "617-4-5403"))
        assertEquals("松园驿站", PickupManualAddRules.resolveStation("", "123-1-0001"))
        assertEquals("其他驿站", PickupManualAddRules.resolveStation("", "A1-8823"))
    }

    @Test
    fun `快递公司列表包含极兔圆通等主流公司 来源显示名为自定义包裹`() {
        assertTrue(PickupManualAddRules.COURIERS.contains("极兔速递"))
        assertTrue(PickupManualAddRules.COURIERS.contains("圆通速递"))
        assertTrue(PickupManualAddRules.COURIERS.size >= 8)
        assertEquals("自定义包裹", PickupSource.MANUAL.displayName)
    }
}