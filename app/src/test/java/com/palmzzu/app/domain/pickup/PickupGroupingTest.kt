package com.palmzzu.app.domain.pickup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 包裹分组 / 合并 / 保留期清理 / 新到判定（纯规则，注入时间与数据）。 */
class PickupGroupingTest {

    private val dayMs = 86_400_000L
    private val now = 1_000 * dayMs

    private fun pkg(
        id: String,
        source: PickupSource = PickupSource.PDD,
        station: String = "菜鸟驿站",
        code: String = "5-2-0911",
        arrivedAt: Long = now - dayMs,
        status: PickupUiStatus = PickupUiStatus.WAIT_PICKUP,
        pickedAt: Long? = null,
        updatedAt: Long = arrivedAt,
        trackingNo: String? = null,
        summary: String? = null,
        orderNo: String? = null,
        detail: PickupDetail? = null,
    ) = PickupPackage(
        id = id,
        source = source,
        code = code,
        station = station,
        summary = summary,
        arrivedAt = arrivedAt,
        status = status,
        pickedAt = pickedAt,
        updatedAt = updatedAt,
        trackingNo = trackingNo,
        orderNo = orderNo,
        detail = detail,
    )

    @Test
    fun `按驿站分组 组间按最新到达倒序 空驿站排最后 组内按到达倒序`() {
        val list = listOf(
            pkg(id = "a1", station = "A驿站", arrivedAt = now - 3 * dayMs),
            pkg(id = "a2", station = "A驿站", arrivedAt = now - 1 * dayMs),
            pkg(id = "b1", station = "B驿站", arrivedAt = now - 2 * dayMs),
            pkg(id = "x1", station = "", arrivedAt = now - 10 * dayMs),
        )
        val groups = PickupGrouping.groupByStation(list)
        assertEquals(listOf("A驿站", "B驿站", ""), groups.map { it.station })
        assertEquals(listOf("a2", "a1"), groups[0].items.map { it.id })
        assertEquals(listOf("b1"), groups[1].items.map { it.id })
        assertEquals(listOf("x1"), groups[2].items.map { it.id })
    }

    @Test
    fun `待取件与已签收计数互不混淆`() {
        val list = listOf(
            pkg(id = "1", status = PickupUiStatus.WAIT_PICKUP),
            pkg(id = "2", status = PickupUiStatus.WAIT_PICKUP),
            pkg(id = "3", status = PickupUiStatus.PICKED, pickedAt = now),
            pkg(id = "4", status = PickupUiStatus.IN_TRANSIT),
        )
        assertEquals(2, PickupGrouping.waitingCount(list))
        assertEquals(1, PickupGrouping.pickedCount(list))
    }

    @Test
    fun `首页最近条目 倒序 同驿站不重复 只看待取件`() {
        val list = listOf(
            pkg(id = "old", station = "A驿站", arrivedAt = now - 5 * dayMs),
            pkg(id = "newA", station = "A驿站", arrivedAt = now - 1 * dayMs),
            pkg(id = "newB", station = "B驿站", arrivedAt = now - 2 * dayMs),
            pkg(id = "picked", station = "C驿站", arrivedAt = now, status = PickupUiStatus.PICKED),
        )
        val recent = PickupGrouping.recentWaiting(list, limit = 2)
        assertEquals(listOf("newA", "newB"), recent.map { it.id })
        assertEquals(0, PickupGrouping.recentWaiting(list, limit = 0).size)
    }

    @Test
    fun `本地已取不被平台待取件回退 且新数据缺字段沿用旧值`() {
        val existing = pkg(
            id = "p1",
            status = PickupUiStatus.PICKED,
            pickedAt = now - 100,
            trackingNo = "SF123",
            detail = PickupDetail(goodsName = "旧详情"),
        ).copy(manualPicked = true)
        val incoming = pkg(id = "p1", status = PickupUiStatus.WAIT_PICKUP, updatedAt = now)
        val merged = PickupGrouping.mergePackage(existing, incoming)
        assertEquals(PickupUiStatus.PICKED, merged.status)
        assertEquals(now - 100, merged.pickedAt)
        assertEquals("SF123", merged.trackingNo)
        assertEquals("旧详情", merged.detail?.goodsName)
        assertEquals(now, merged.updatedAt)
    }

    @Test
    fun `被平台回查误标为已签收的非手动件 可随平台待取件救回`() {
        val wrongPicked = pkg(
            id = "p1",
            source = PickupSource.TAOBAO,
            status = PickupUiStatus.PICKED,
            pickedAt = now - 50,
        ).copy(manualPicked = false)
        val incoming = pkg(
            id = "p1",
            source = PickupSource.TAOBAO,
            status = PickupUiStatus.WAIT_PICKUP,
            code = "617-4-5403",
            updatedAt = now,
        )
        val merged = PickupGrouping.mergePackage(wrongPicked, incoming)
        assertEquals(PickupUiStatus.WAIT_PICKUP, merged.status)
        assertEquals(null, merged.pickedAt)
        assertEquals("617-4-5403", merged.code)
    }

    @Test
    fun `平台返回已签收时覆盖本地状态 并补 pickedAt`() {
        val existing = pkg(id = "p1", status = PickupUiStatus.WAIT_PICKUP)
        val incoming = pkg(id = "p1", status = PickupUiStatus.PICKED, pickedAt = null, updatedAt = now)
        val merged = PickupGrouping.mergePackage(existing, incoming)
        assertEquals(PickupUiStatus.PICKED, merged.status)
        assertEquals(existing.pickedAt, merged.pickedAt)
    }

    @Test
    fun `mergeList 同 id 合并 新 id 追加`() {
        val existing = listOf(pkg(id = "p1", code = "old"), pkg(id = "p2"))
        val incoming = listOf(pkg(id = "p1", code = "new"), pkg(id = "p3"))
        val merged = PickupGrouping.mergeList(existing, incoming)
        assertEquals(listOf("p1", "p2", "p3"), merged.map { it.id })
        assertEquals("new", merged.first { it.id == "p1" }.code)
    }

    @Test
    fun `保留期 本地件 7 天 平台待取件不清理`() {
        val list = listOf(
            pkg(id = "local-old", source = PickupSource.SMS, arrivedAt = now - 8 * dayMs, updatedAt = now - 8 * dayMs),
            pkg(id = "local-new", source = PickupSource.NOTIFICATION, arrivedAt = now - 6 * dayMs, updatedAt = now - 6 * dayMs),
            pkg(id = "platform-wait-old", source = PickupSource.PDD, arrivedAt = now - 100 * dayMs, updatedAt = now - 100 * dayMs),
        )
        val kept = PickupGrouping.cleanup(list, now).map { it.id }
        assertEquals(listOf("local-new", "platform-wait-old"), kept)
    }

    @Test
    fun `保留期 平台已签收与在途 15 天`() {
        val list = listOf(
            pkg(id = "picked-old", status = PickupUiStatus.PICKED, pickedAt = now - 16 * dayMs, updatedAt = now - 16 * dayMs),
            pkg(id = "picked-ok", status = PickupUiStatus.PICKED, pickedAt = now - 14 * dayMs, updatedAt = now - 14 * dayMs),
            pkg(id = "transit-old", status = PickupUiStatus.IN_TRANSIT, updatedAt = now - 16 * dayMs),
            pkg(id = "transit-ok", status = PickupUiStatus.IN_TRANSIT, updatedAt = now - 10 * dayMs),
        )
        val kept = PickupGrouping.cleanup(list, now).map { it.id }
        assertEquals(listOf("picked-ok", "transit-ok"), kept)
    }

    @Test
    fun `保留期 已签收全局最多 50 条 按更新时间先到为准`() {
        val signed = (0 until 51).map { i ->
            pkg(
                id = "s$i",
                source = PickupSource.TAOBAO,
                arrivedAt = now - dayMs,
                status = PickupUiStatus.PICKED,
                pickedAt = now - dayMs,
                updatedAt = now - (51 - i) * 1_000L, // s50 最新
            )
        }
        val kept = PickupGrouping.cleanup(signed, now).map { it.id }
        assertEquals(50, kept.size)
        assertFalse("s0" in kept)
        assertTrue("s50" in kept)
        assertTrue("s1" in kept)
    }

    @Test
    fun `手动件 15 天无更新清理 有更新保留`() {
        val list = listOf(
            pkg(id = "manual-old", source = PickupSource.MANUAL, arrivedAt = now - 20 * dayMs, updatedAt = now - 16 * dayMs),
            pkg(id = "manual-ok", source = PickupSource.MANUAL, arrivedAt = now - 20 * dayMs, updatedAt = now - 14 * dayMs),
        )
        val kept = PickupGrouping.cleanup(list, now).map { it.id }
        assertEquals(listOf("manual-ok"), kept)
    }

    @Test
    fun `新到判定 只算平台新待取件 且未通知过`() {
        val before = listOf(pkg(id = "p-old", source = PickupSource.PDD))
        val after = listOf(
            pkg(id = "p-old", source = PickupSource.PDD),
            pkg(id = "p-new", source = PickupSource.PDD),
            pkg(id = "p-notified", source = PickupSource.TAOBAO),
            pkg(id = "p-picked", source = PickupSource.SF, status = PickupUiStatus.PICKED),
            pkg(id = "local-new", source = PickupSource.SMS),
            pkg(id = "manual-new", source = PickupSource.MANUAL),
        )
        val arrivals = PickupGrouping.newPlatformArrivals(before, after, notifiedIds = setOf("p-notified"))
        assertEquals(listOf("p-new"), arrivals.map { it.id })
    }

    @Test
    fun `已提醒集合随清理瘦身`() {
        val alive = listOf(pkg(id = "a"), pkg(id = "b"))
        assertEquals(setOf("a", "b"), PickupGrouping.pruneIds(setOf("a", "b", "gone"), alive))
    }

    @Test
    fun `有效取件码 不含中文且非空`() {
        assertTrue(PickupGrouping.isValidPickupCode("3-2-1024"))
        assertTrue(PickupGrouping.isValidPickupCode("A1-8823"))
        assertFalse(PickupGrouping.isValidPickupCode(""))
        assertFalse(PickupGrouping.isValidPickupCode("   "))
        assertFalse(PickupGrouping.isValidPickupCode("请到驿站取件"))
        assertFalse(PickupGrouping.isValidPickupCode("A1-取件"))
    }

    @Test
    fun `同单号跨平台去重 保留已有 id 与有效取件码`() {
        val existing = pkg(
            id = "old-id",
            source = PickupSource.TAOBAO,
            code = "3-2-1024",
            station = "菜鸟驿站",
            trackingNo = "YT1234567890123",
            arrivedAt = now - 2 * dayMs,
            updatedAt = now - 2 * dayMs,
            detail = PickupDetail(goodsName = "旧商品"),
        )
        val incoming = pkg(
            id = "new-id",
            source = PickupSource.TAOBAO,
            code = "文字说明不可用",
            station = "菜鸟驿站(东门)",
            trackingNo = "yt-1234-5678-90123",
            arrivedAt = now - dayMs,
            updatedAt = now - dayMs,
            detail = PickupDetail(goodsName = "新商品"),
        )
        val merged = PickupGrouping.mergeByTrackingNo(listOf(existing, incoming))
        assertEquals(1, merged.size)
        assertEquals("old-id", merged[0].id)
        assertEquals("3-2-1024", merged[0].code)
        assertEquals("菜鸟驿站", merged[0].station)
        assertEquals(now - dayMs, merged[0].arrivedAt)
        assertEquals("旧商品", merged[0].detail?.goodsName)
    }

    @Test
    fun `状态优先级 已签收大于待取件 大于在途 来源取有效码方`() {
        val picked = pkg(
            id = "a",
            source = PickupSource.SF,
            status = PickupUiStatus.PICKED,
            code = "",
            trackingNo = "SF1234567890123",
            pickedAt = now - 100,
        )
        val wait = pkg(
            id = "b",
            source = PickupSource.TAOBAO,
            status = PickupUiStatus.WAIT_PICKUP,
            code = "5-2-0911",
            trackingNo = "SF1234567890123",
        )
        val merged = PickupGrouping.mergeByTrackingNo(listOf(picked, wait)).single()
        assertEquals(PickupUiStatus.PICKED, merged.status)
        assertEquals(now - 100, merged.pickedAt)
        assertEquals(PickupSource.TAOBAO, merged.source)
        assertEquals("5-2-0911", merged.code)
    }

    @Test
    fun `未发货状态计数 合并优先级 订单号与标题保留 15 天清理`() {
        val counted = listOf(
            pkg(id = "u", status = PickupUiStatus.UNSHIPPED),
            pkg(id = "t", status = PickupUiStatus.IN_TRANSIT),
        )
        assertEquals(1, PickupGrouping.unshippedCount(counted))

        val transit = pkg(
            id = "order",
            source = PickupSource.TAOBAO,
            status = PickupUiStatus.IN_TRANSIT,
            code = "",
            station = "",
            trackingNo = "YT1234567890123",
            summary = "艾本四六级耳机",
            orderNo = "5127974497251000911",
        )
        val station = pkg(
            id = "station",
            source = PickupSource.TAOBAO,
            status = PickupUiStatus.WAIT_PICKUP,
            trackingNo = "yt-1234-5678-90123",
            code = "3-2-1024",
            station = "菜鸟驿站",
            summary = "承运：圆通",
        )
        val merged = PickupGrouping.mergeByTrackingNo(listOf(transit, station)).single()
        assertEquals(PickupUiStatus.WAIT_PICKUP, merged.status)
        assertEquals("3-2-1024", merged.code)
        assertEquals("5127974497251000911", merged.orderNo)
        assertEquals("艾本四六级耳机", merged.summary)

        val unshipped = pkg(
            id = "order-u",
            source = PickupSource.TAOBAO,
            status = PickupUiStatus.UNSHIPPED,
            code = "",
            station = "",
            trackingNo = "YT9990000000001",
            summary = "未发货商品",
            orderNo = "5127000000000000001",
        )
        val sameNoTransit = pkg(
            id = "transit-u",
            source = PickupSource.TAOBAO,
            status = PickupUiStatus.IN_TRANSIT,
            code = "",
            station = "",
            trackingNo = "YT9990000000001",
        )
        val mergedTransit = PickupGrouping.mergeByTrackingNo(listOf(unshipped, sameNoTransit)).single()
        assertEquals(PickupUiStatus.IN_TRANSIT, mergedTransit.status)
        assertEquals("未发货商品", mergedTransit.summary)
        assertEquals("5127000000000000001", mergedTransit.orderNo)

        val old = pkg(id = "u-old", status = PickupUiStatus.UNSHIPPED, arrivedAt = now - 16 * dayMs, updatedAt = now - 16 * dayMs)
        val ok = pkg(id = "u-ok", status = PickupUiStatus.UNSHIPPED, arrivedAt = now - 10 * dayMs, updatedAt = now - 10 * dayMs)
        assertEquals(listOf("u-ok"), PickupGrouping.cleanup(listOf(old, ok), now).map { it.id })
    }

    @Test
    fun `本地提取件不参与单号合并 无单号件原样保留`() {
        val local = pkg(
            id = "local",
            source = PickupSource.SMS,
            code = "5-2-0911",
            trackingNo = "SF1234567890123",
        )
        val manual = pkg(
            id = "manual",
            source = PickupSource.MANUAL,
            code = "",
            trackingNo = null,
        )
        val platform = pkg(
            id = "pdd",
            source = PickupSource.PDD,
            trackingNo = "SF1234567890123",
        )
        val merged = PickupGrouping.mergeByTrackingNo(listOf(local, manual, platform))
        assertEquals(3, merged.size)
        assertEquals(listOf("local", "manual", "pdd"), merged.map { it.id })
    }
}
