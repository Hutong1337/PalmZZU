package com.palmzzu.app.domain.pickup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 驿站取件码解析与驿站归类规则。 */
class PickupStationRulesTest {

    @Test
    fun `货架编号小于等于500归松园驿站`() {
        assertEquals(500, PickupStationRules.shelfNo("500-1-1234"))
        assertEquals("松园驿站", PickupStationRules.stationForPickupCode("500-1-1234"))
        assertEquals("松园驿站", PickupStationRules.stationForPickupCode("001-12-0001"))
        assertEquals("松园驿站", PickupStationRules.stationForPickupCode(" 123-4-5678 "))
    }

    @Test
    fun `货架编号大于500归柳园驿站`() {
        assertEquals(617, PickupStationRules.shelfNo("617-4-5403"))
        assertEquals("柳园驿站", PickupStationRules.stationForPickupCode("617-4-5403"))
        assertEquals("柳园驿站", PickupStationRules.stationForPickupCode("501-1-9999"))
    }

    @Test
    fun `非约定格式不推导驿站`() {
        assertNull(PickupStationRules.stationForPickupCode(""))
        assertNull(PickupStationRules.stationForPickupCode("取件出示单号后五位 00371"))
        assertNull(PickupStationRules.stationForPickupCode("61-4-5403"))
        assertNull(PickupStationRules.stationForPickupCode("617-4-540"))
    }

    @Test
    fun `合并时保留有效取件码并解析驿站`() {
        val base = PickupPackage(
            id = "pdd:JT5558472700371",
            source = PickupSource.PDD,
            code = "取件出示单号后五位 00371",
            summary = "测试商品",
            trackingNo = "JT5558472700371",
            orderNo = "261215-066521689702302",
            arrivedAt = 1000L,
            status = PickupUiStatus.WAIT_PICKUP,
            updatedAt = 1000L,
        )
        val stationPkg = PickupPackage(
            id = "taobao:JT5558472700371",
            source = PickupSource.TAOBAO,
            code = "617-4-5403",
            station = "郑大驿站",
            summary = "承运：HTKY",
            trackingNo = "JT5558472700371",
            arrivedAt = 2000L,
            status = PickupUiStatus.WAIT_PICKUP,
            updatedAt = 2000L,
        )
        val merged = PickupGrouping.mergeByTrackingNo(listOf(base, stationPkg)).single()
        assertEquals("617-4-5403", merged.code)
        assertEquals("柳园驿站", merged.station)
        assertEquals("测试商品", merged.summary)
        assertEquals(PickupUiStatus.WAIT_PICKUP, merged.status)

        // 既有有效码/驿站不被后到的无码拼多多条目覆盖
        val mergedAgain = PickupGrouping.mergeByTrackingNo(listOf(merged, base)).single()
        assertEquals("617-4-5403", mergedAgain.code)
        assertEquals("柳园驿站", mergedAgain.station)
    }
}