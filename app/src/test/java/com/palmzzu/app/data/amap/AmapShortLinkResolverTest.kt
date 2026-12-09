package com.palmzzu.app.data.amap

import com.palmzzu.app.domain.NavParseResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class AmapShortLinkResolverTest {

    /** 实测第一跳的真实结构：p=POIID,纬度,经度,名称,地址（坐标已在这一跳） */
    private val wbWithCoords =
        "https://wb.amap.com/?p=B0FFF340SW%2C34.81705799352497%2C113.535777926445%2C" +
            "%E9%AB%98%E7%AD%89%E6%95%99%E8%82%B2%2C%E7%A7%91%E5%AD%A6%E5%A4%A7%E9%81%93100%E5%8F%B7"

    private val shortUrl = "https://surl.amap.com/hl7YLZIY10S"

    @Test
    fun `第一跳 Location 已含坐标时只发一次 https 请求`() {
        val requests = mutableListOf<String>()
        val result = AmapShortLinkResolver.resolveWith(shortUrl) { url ->
            requests += url
            AmapShortLinkResolver.Hop(302, wbWithCoords)
        }
        assertTrue(result is NavParseResult.Ok)
        val p = (result as NavParseResult.Ok).point
        assertEquals(34.81705799352497, p.lat, 1e-9)
        assertEquals(113.535777926445, p.lng, 1e-9)
        assertEquals(1, requests.size)
        assertTrue(requests.all { it.startsWith("https://") })
    }

    @Test
    fun `多行分享文本也能取出链接并解析`() {
        val text = "高等教育\n科学大道100号郑州大学新校区湖滨路附近\n$shortUrl"
        val requests = mutableListOf<String>()
        val result = AmapShortLinkResolver.resolveWith(text) { url ->
            requests += url
            AmapShortLinkResolver.Hop(302, wbWithCoords)
        }
        assertTrue(result is NavParseResult.Ok)
        assertEquals(1, requests.size)
        assertEquals(shortUrl, requests.single())
    }

    @Test
    fun `第二跳是 http 时强制升级 https，不发任何明文请求`() {
        val requests = mutableListOf<String>()
        var hop = 0
        val result = AmapShortLinkResolver.resolveWith(shortUrl) { url ->
            requests += url
            if (hop++ == 0) {
                AmapShortLinkResolver.Hop(302, "http://m.amap.com/callAPP?ios=poiid&sm=1")
            } else {
                AmapShortLinkResolver.Hop(302, wbWithCoords)
            }
        }
        assertTrue(result is NavParseResult.Ok)
        assertTrue(requests.none { it.startsWith("http://") })
        assertTrue(requests[1].startsWith("https://m.amap.com/callAPP"))
    }

    @Test
    fun `断网时报网络不可用而不是没找到经纬度`() {
        val result = AmapShortLinkResolver.resolveWith(shortUrl) {
            throw IOException("Unable to resolve host \"surl.amap.com\"")
        }
        assertTrue(result is NavParseResult.Failed)
        val reason = (result as NavParseResult.Failed).reason
        assertTrue(reason.contains("网络不可用"))
        assertTrue(!reason.contains("没找到经纬度"))
    }

    @Test
    fun `HTTP 200 但没有坐标时报没有坐标`() {
        val result = AmapShortLinkResolver.resolveWith(shortUrl) { _ ->
            AmapShortLinkResolver.Hop(200, null, "<html>no coordinates here</html>")
        }
        assertTrue(result is NavParseResult.Failed)
        assertTrue((result as NavParseResult.Failed).reason.contains("没有坐标"))
    }

    @Test
    fun `瞬时失败会重试后成功`() {
        val requests = mutableListOf<String>()
        val result = AmapShortLinkResolver.resolveWith(shortUrl) { url ->
            requests += url
            if (requests.size == 1) throw IOException("timeout")
            AmapShortLinkResolver.Hop(302, wbWithCoords)
        }
        assertTrue(result is NavParseResult.Ok)
        assertEquals(2, requests.size)
    }

    @Test
    fun `纯坐标不联网且经度在前也按中国范围纠正`() = runBlocking {
        val result = AmapShortLinkResolver.resolve("113.53578,34.81706")
        assertTrue(result is NavParseResult.Ok)
        val p = (result as NavParseResult.Ok).point
        assertEquals(34.81706, p.lat, 1e-9)
        assertEquals(113.53578, p.lng, 1e-9)
        // 同一个点用「纬度在前」写也应当得到同样的结果
        val swapped = AmapShortLinkResolver.resolve("34.81706,113.53578")
        val q = (swapped as NavParseResult.Ok).point
        assertEquals(p.lat, q.lat, 1e-9)
        assertEquals(p.lng, q.lng, 1e-9)
        assertEquals("https://m.amap.com/x", AmapShortLinkResolver.httpsOnly("http://m.amap.com/x"))
    }
}
