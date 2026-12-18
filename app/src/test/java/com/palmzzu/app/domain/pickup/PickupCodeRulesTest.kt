package com.palmzzu.app.domain.pickup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 取件码提取规则（样本全部为虚构样例）。 */
class PickupCodeRulesTest {

    private val day0 = 1_765_000_000_000L // 固定时间基准，避免依赖系统时钟

    @Test
    fun `菜鸟驿站取件码 完整句式`() {
        val r = PickupCodeRules.extract("【菜鸟驿站】您的包裹已到活动中心驿站，取件码 5-2-0911", day0)
        assertNotNull(r)
        assertEquals("5-2-0911", r!!.code)
        assertEquals("菜鸟驿站", r.station)
        assertEquals("菜鸟驿站", r.carrier)
        assertEquals("${r.code}|${r.station}|${day0 / 86_400_000L}", r.id)
        assertEquals(day0, r.receivedAt)
        assertTrue(r.content.length <= PickupCodeRules.MAX_CONTENT_LEN)
    }

    @Test
    fun `凭码取件句式 驿站与品牌识别`() {
        val r = PickupCodeRules.extract("【顺丰速运】凭 7-3-2204 取件，丰巢智能柜·图书馆东", day0)
        assertNotNull(r)
        assertEquals("7-3-2204", r!!.code)
        assertEquals("丰巢智能柜", r.station)
        assertEquals("顺丰速运", r.carrier)
    }

    @Test
    fun `取件码后跟纯数字 dash 码`() {
        val r = PickupCodeRules.extract("取件码 12-3-4567", day0)
        assertNotNull(r)
        assertEquals("12-3-4567", r!!.code)
        assertEquals("", r.station)
        assertEquals("", r.carrier)
    }

    @Test
    fun `验证码类短信直接丢弃`() {
        assertNull(PickupCodeRules.extract("【菜鸟驿站】您的验证码是 123456，取件码 5-2-0911", day0))
        assertNull(PickupCodeRules.extract("校验码 8899，取件码 1-2-345", day0))
        assertNull(PickupCodeRules.extract("动态码见下，取件码 1-2-345", day0))
    }

    @Test
    fun `长度边界 500 通过 501 拒绝`() {
        val base = "取件码 5-2-0911 "
        val ok = base + "啊".repeat(500 - base.length)
        assertEquals(500, ok.length)
        assertNotNull(PickupCodeRules.extract(ok, day0))
        val tooLong = "${ok}啊"
        assertEquals(501, tooLong.length)
        assertNull(PickupCodeRules.extract(tooLong, day0))
    }

    @Test
    fun `换行折叠为空格 无取件码返回 null`() {
        val r = PickupCodeRules.extract("【菜鸟驿站】\n取件码\n5-2-0911\n请尽快领取", day0)
        assertNotNull(r)
        assertEquals("5-2-0911", r!!.code)
        assertTrue("内容里不应再有换行", !r.content.contains('\n'))
        assertNull(PickupCodeRules.extract("您的包裹已到，请尽快领取", day0))
    }

    @Test
    fun `不含减号又没有取件码句式的编号不当作取件码`() {
        // 第 4 条正则（字母开头编号）没有减号、也没有「取件码」字样 → 拒绝
        assertNull(PickupCodeRules.extract("单号 A123456 已签收", day0))
        // 有「取件码」句式时允许无减号码
        val r = PickupCodeRules.extract("取件码 A123456", day0)
        assertNotNull(r)
        assertEquals("A123456", r!!.code)
    }

    @Test
    fun `品牌表 14 项 按优先级取首个命中`() {
        assertEquals(14, PickupCodeRules.CARRIERS.size)
        assertEquals("顺丰速运", PickupCodeRules.CARRIERS["顺丰"])
        assertEquals("宅急送", PickupCodeRules.CARRIERS["宅急送"])
        // 顺丰在表里排在前面：同时出现中通与顺丰时取顺丰
        val r = PickupCodeRules.extract("中通和中转，顺丰派送，取件码 1-2-345", day0)
        assertEquals("顺丰速运", r!!.carrier)
        // 未知品牌给空串
        assertEquals("", PickupCodeRules.extract("取件码 1-2-345", day0)!!.carrier)
    }

    @Test
    fun `驿站正则覆盖 妈妈驿站 快递点 代收点 便利店 智能柜`() {
        assertEquals("妈妈驿站", PickupCodeRules.extract("【妈妈驿站】取件码 3-1-1234", day0)!!.station)
        assertEquals("南门快递点", PickupCodeRules.extract("取件码 5-2-0911，南门快递点", day0)!!.station)
        assertEquals("东区代收点", PickupCodeRules.extract("东区代收点 取件码 5-2-0911", day0)!!.station)
        assertEquals("楼下便利店", PickupCodeRules.extract("【楼下便利店】取件码 8-1-0001", day0)!!.station)
        assertEquals("丰巢智能柜", PickupCodeRules.extract("【丰巢智能柜】取件码 2-2-3333", day0)!!.station)
    }

    @Test
    fun `通知提取 包名兜底与标题正文拼接`() {
        val pdd = PickupCodeRules.extractFromNotification(
            "com.xunmeng.pinduoduo", "取件通知", "您的包裹已到，取件码 A1-8823", day0,
        )
        assertNotNull(pdd)
        assertEquals("A1-8823", pdd!!.code)
        assertEquals("多多驿站", pdd.station)
        assertEquals("多多驿站", pdd.carrier)

        val fc = PickupCodeRules.extractFromNotification(
            "com.fcbox.hivebox", "", "您的快递已入柜，取件码 2-2-3333", day0,
        )
        assertEquals("丰巢", fc!!.station)
        assertEquals("丰巢", fc.carrier)

        val cainiao = PickupCodeRules.extractFromNotification(
            "com.cainiao.wireless", "取件码通知", "取件码 5-2-0911", day0,
        )
        assertEquals("菜鸟驿站", cainiao!!.station)

        val taobao = PickupCodeRules.extractFromNotification(
            "com.taobao.taobao", "取件码通知", "取件码 5-2-0911", day0,
        )
        assertEquals("菜鸟驿站", taobao!!.station)

        // 正文里已经写明驿站时不覆盖
        val named = PickupCodeRules.extractFromNotification(
            "com.xunmeng.pinduoduo", "取件通知", "【东门驿站】取件码 A1-8823", day0,
        )
        assertEquals("东门驿站", named!!.station)
        // 其他包名不兜底
        val other = PickupCodeRules.extractFromNotification("com.example.other", "取件通知", "取件码 5-2-0911", day0)
        assertEquals("", other!!.station)
        // 空标题空正文 → null
        assertNull(PickupCodeRules.extractFromNotification("com.xunmeng.pinduoduo", "", "  ", day0))
    }

    @Test
    fun `同日同码同驿站 id 相同 跨日不同`() {
        val dayMs = 86_400_000L
        val a = PickupCodeRules.extract("取件码 5-2-0911", day0)!!
        val sameDay = PickupCodeRules.extract("取件码 5-2-0911 请尽快领取", day0 + 3_600_000L)!!
        val nextDay = PickupCodeRules.extract("取件码 5-2-0911", day0 + dayMs)!!
        assertEquals(a.id, sameDay.id)
        assertNotEquals(a.id, nextDay.id)
    }

    @Test
    fun `toPackage 映射状态与摘要`() {
        val r = PickupCodeRules.extract("【顺丰速运】取件码 5-2-0911", day0)!!
        val pkg = r.toPackage(PickupSource.SMS)
        assertEquals(PickupSource.SMS, pkg.source)
        assertEquals(PickupUiStatus.WAIT_PICKUP, pkg.status)
        assertEquals("顺丰速运", pkg.courier)
        assertEquals(day0, pkg.arrivedAt)
        assertEquals(day0, pkg.updatedAt)
        assertEquals(pkg.id, r.id)
    }
}
