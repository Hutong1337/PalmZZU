package com.palmzzu.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 高德路径点解析与课程键（1.0.9 教室导航）。
 *
 * 真实粘贴来源的几种形态都收进来了：高德分享的 androidamap:// 链接、
 * uri.amap.com 的 position=经度,纬度、POI 页的 lat=/lon= 参数、用户手抄的纯坐标。
 * 高德顺序是「经度在前」，手抄常写成「纬度在前」，两种都要认。
 */
class AmapNavTest {

    private fun ok(raw: String) = (AmapNav.parse(raw) as NavParseResult.Ok).point

    @Test
    fun `parses pure coordinate lng first`() {
        val p = ok("113.531,34.817")
        assertEquals(34.817, p.lat, 1e-9)
        assertEquals(113.531, p.lng, 1e-9)
    }

    @Test
    fun `parses pure coordinate lat first and swaps`() {
        val p = ok("34.817, 113.531")
        assertEquals(34.817, p.lat, 1e-9)
        assertEquals(113.531, p.lng, 1e-9)
    }

    @Test
    fun `parses androidamap navi link`() {
        val p = ok("androidamap://navi?sourceApplication=PalmZZU&lat=34.817&lon=113.531&dev=0&style=2")
        assertEquals(34.817, p.lat, 1e-9)
        assertEquals(113.531, p.lng, 1e-9)
    }

    @Test
    fun `parses uri amap position`() {
        val p = ok("https://uri.amap.com/marker?position=113.531,34.817&name=%E6%95%99%E5%AE%A4&callnative=1")
        assertEquals(34.817, p.lat, 1e-9)
        assertEquals(113.531, p.lng, 1e-9)
    }

    @Test
    fun `parses poi lat lon params`() {
        val p = ok("https://www.amap.com/place/B123?lat=34.8201&lon=113.5402")
        assertEquals(34.8201, p.lat, 1e-9)
        assertEquals(113.5402, p.lng, 1e-9)
    }

    @Test
    fun `rejects empty and garbage`() {
        assertTrue(AmapNav.parse("") is NavParseResult.Failed)
        assertTrue(AmapNav.parse("材料馆 504 五楼东侧") is NavParseResult.Failed)
        assertTrue(AmapNav.parse("0.5,0.5") is NavParseResult.Failed)
    }

    @Test
    fun `class key uses course code then room`() {
        assertEquals("MATH101|材料馆 504", AmapNav.classKey("MATH101", "线性代数B", " 材料馆 504 "))
        assertEquals("线性代数B|", AmapNav.classKey("", "线性代数B", null))
    }

    @Test
    fun `route uris carry coordinates and only ride or walk`() {
        val p = NavPoint(lat = 34.817, lng = 113.531, name = "材料馆 504")
        val ride = AmapNav.amapRouteUri(p, NavMode.RIDE)
        val walk = AmapNav.amapRouteUri(p, NavMode.WALK)
        assertTrue(ride.contains("dlat=34.817"))
        assertTrue(ride.contains("dlon=113.531"))
        assertTrue(ride.contains("t=3"))
        assertTrue(walk.contains("t=2"))
        assertTrue(AmapNav.webNaviUri(p, NavMode.RIDE).contains("mode=ride"))
        assertTrue(AmapNav.webNaviUri(p, NavMode.WALK).contains("mode=walk"))
        assertFalse(AmapNav.webNaviUri(p, NavMode.RIDE).contains("mode=car"))
        assertFalse(ride.contains("androidamap://navi"))
    }

    /**
     * 实机事故回归：旧实现用 `androidamap://route`，高德会忽略 t 直接进驾车页。
     * 官方 Android 入口是 `amapuri://route/plan/`，必须带 plan 路径 + sourceApplication + dev=0。
     */
    @Test
    fun `amap app route uses official plan scheme so t is honored`() {
        val p = NavPoint(lat = 34.817, lng = 113.531, name = "材料馆 504")

        val ride = AmapNav.amapRouteUri(p, NavMode.RIDE)
        assertTrue(ride.startsWith("amapuri://route/plan/?"))
        assertTrue(ride.contains("sourceApplication=PalmZZU"))
        assertTrue(ride.contains("dev=0"))
        assertTrue(ride.contains("t=3"))
        assertFalse(ride.contains("androidamap://route?"))

        val compat = AmapNav.amapRouteUriCompat(p, NavMode.WALK)
        assertTrue(compat.startsWith("androidamap://route/plan/?"))
        assertTrue(compat.contains("t=2"))

        val uris = AmapNav.amapRouteUris(p, NavMode.RIDE)
        assertEquals(2, uris.size)
        assertEquals(ride, uris.first())
        assertEquals(AmapNav.amapRouteUriCompat(p, NavMode.RIDE), uris[1])
    }

    @Test
    fun `detects surl short link but leaves coordinates and marker links alone`() {
        assertTrue(AmapNav.looksLikeShortLink("https://surl.amap.com/hl7YLZIY10S"))
        assertFalse(AmapNav.looksLikeShortLink("113.531,34.817"))
        assertFalse(AmapNav.looksLikeShortLink("https://uri.amap.com/marker?position=113.532,34.818"))
    }

    @Test
    fun `decodes double-encoded mo target of a surl short link`() {
        // 真实样本：surl.amap.com/hl7YLZIY10S 302 到 m.amap.com/callAPP?mo=<两层编码的目标页>
        val inner = "http://m.amap.com/?p=B0FFF340SW,34.81705799352497,113.535777926445," +
            "郑州大学计算机中心实验教学区,科学大道100号郑州大学新校区湖滨路附近"
        val once = java.net.URLEncoder.encode(inner, "UTF-8")
        val twice = java.net.URLEncoder.encode(once, "UTF-8")
        val finalUrl = "https://m.amap.com/callAPP?callapp=amap&sm=1&v=6.6.0&mo=$twice"

        val point = AmapNav.decodedCandidates(finalUrl)
            .map { AmapNav.parse(it) }
            .filterIsInstance<NavParseResult.Ok>()
            .first()
            .point
        assertEquals(34.81705799352497, point.lat, 1e-9)
        assertEquals(113.535777926445, point.lng, 1e-9)
    }

    @Test
    fun `extracts link from a pasted share text`() {
        val share = "高等教育\n科学大道100号郑州大学新校区湖滨路附近\nhttps://surl.amap.com/hl7YLZIY10S"
        assertEquals("https://surl.amap.com/hl7YLZIY10S", AmapNav.extractUrl(share))
        assertTrue(AmapNav.looksLikeShortLink(share))
        // 纯文本分享里没有坐标，本地解析应当失败，交给短链展开
        assertTrue(AmapNav.parse(share) is NavParseResult.Failed)
    }

    @Test
    fun `extract url trims trailing punctuation`() {
        assertEquals(
            "https://surl.amap.com/abc",
            AmapNav.extractUrl("分享：https://surl.amap.com/abc。"),
        )
    }
}
