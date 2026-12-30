package com.palmzzu.app.data.pickup.platform

import com.palmzzu.app.data.pickup.platform.pdd.pddResolveStatus
import com.palmzzu.app.data.pickup.platform.taobao.isMultiOneSearchPicked
import com.palmzzu.app.domain.pickup.PickupTrackingRules
import com.palmzzu.app.domain.pickup.PickupUiStatus
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 包裹状态误判回归测试（菜鸟 status=3、拼多多「待签收」子串、人工 vs 自动已取）。 */
class PickupPlatformStatusTest {

    @Test
    fun `签收文案先排除待签收和未签收`() {
        assertTrue(PickupTrackingRules.isPickedStatusText("已签收"))
        assertTrue(PickupTrackingRules.isPickedStatusText("包裹已被本人签收成功"))
        assertTrue(PickupTrackingRules.isPickedStatusText("已完成取件"))
        assertFalse(PickupTrackingRules.isPickedStatusText("待签收"))
        assertFalse(PickupTrackingRules.isPickedStatusText("包裹未签收，请尽快取件"))
        assertFalse(PickupTrackingRules.isPickedStatusText("待取件，凭取件码 6-1-1234 取件"))
        assertFalse(PickupTrackingRules.isPickedStatusText(null))
        assertFalse(PickupTrackingRules.isPickedStatusText(""))
    }

    @Test
    fun `菜鸟 multiOneSearch status=3 一律是在站待取而非已取`() {
        val waitPkg = buildJsonObject {
            put("status", "3")
            put("pickupCode", "617-4-5403")
            put("pickedWaybill", "true") // pickedWaybill 字段不稳定，不能盖过 status=3
        }
        assertFalse(isMultiOneSearchPicked(waitPkg))

        val pickedPkg = buildJsonObject {
            put("status", "4")
        }
        assertTrue(isMultiOneSearchPicked(pickedPkg))

        val signedByTime = buildJsonObject {
            put("status", "1")
            put("signTime", "2026-12-30 10:00:00")
        }
        assertTrue(isMultiOneSearchPicked(signedByTime))

        val fallbackFlag = buildJsonObject {
            put("pickedWaybill", "true")
        }
        assertTrue(isMultiOneSearchPicked(fallbackFlag))
    }

    @Test
    fun `拼多多状态优先识别明确待取 不被签收子串误导`() {
        // 驿站待取文案含「未签收」，且驿站名非空
        assertEquals(
            PickupUiStatus.WAIT_PICKUP,
            pddResolveStatus(null, "包裹已放入驿站，未签收", null, "松园驿站"),
        )
        // 待签收状态文案
        assertEquals(
            PickupUiStatus.WAIT_PICKUP,
            pddResolveStatus(400L, "待取件", "请凭取件码取件", null),
        )
        assertEquals(
            PickupUiStatus.WAIT_PICKUP,
            pddResolveStatus(null, "待签收", "运输中", null),
        )
        // 明确已签收才归已签收
        assertEquals(
            PickupUiStatus.PICKED,
            pddResolveStatus(500L, "已签收", null, null),
        )
        assertEquals(
            PickupUiStatus.PICKED,
            pddResolveStatus(null, "包裹已取件", null, null),
        )
    }
}
