package com.palmzzu.app.domain

import org.junit.Assert.assertEquals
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
    fun `navi uris carry coordinates`() {
        val p = NavPoint(lat = 34.817, lng = 113.531, name = "材料馆 504")
        assertTrue(AmapNav.amapNaviUri(p).contains("lat=34.817"))
        assertTrue(AmapNav.amapNaviUri(p).contains("lon=113.531"))
        assertTrue(AmapNav.webNaviUri(p).contains("to=113.531,34.817"))
    }
}
