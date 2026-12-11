package com.palmzzu.app.domain.homework

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebLinkPolicyTest {

    @Test
    fun `http 与 https 留在页面内`() {
        assertEquals(WebLinkTarget.IN_PAGE, WebLinkPolicy.classify("https://i.chaoxing.com"))
        assertEquals(WebLinkTarget.IN_PAGE, WebLinkPolicy.classify("http://i.mooc.chaoxing.com/space/index"))
        assertEquals(WebLinkTarget.IN_PAGE, WebLinkPolicy.classify("HTTPS://WWW.YUKETANG.CN/web"))
    }

    @Test
    fun `第三方登录与外跳协议交给外部应用`() {
        assertEquals(
            WebLinkTarget.EXTERNAL_APP,
            WebLinkPolicy.classify("weixin://dl/business/?t=abc"),
        )
        assertEquals(
            WebLinkTarget.EXTERNAL_APP,
            WebLinkPolicy.classify("alipays://platformapi/startapp?appId=20000067"),
        )
        assertEquals(WebLinkTarget.EXTERNAL_APP, WebLinkPolicy.classify("tel:10086"))
        assertEquals(WebLinkTarget.EXTERNAL_APP, WebLinkPolicy.classify("mailto:a@b.c"))
    }

    @Test
    fun `脚本协议与未知协议不拦截加载`() {
        assertEquals(WebLinkTarget.BLOCKED, WebLinkPolicy.classify("javascript:void(0)"))
        assertEquals(WebLinkTarget.BLOCKED, WebLinkPolicy.classify("about:blank"))
        assertEquals(WebLinkTarget.BLOCKED, WebLinkPolicy.classify("file:///sdcard/x.html"))
        assertEquals(WebLinkTarget.BLOCKED, WebLinkPolicy.classify("someapp://unknown"))
        assertEquals(WebLinkTarget.BLOCKED, WebLinkPolicy.classify(null))
        assertEquals(WebLinkTarget.BLOCKED, WebLinkPolicy.classify("   "))
    }

    @Test
    fun `路径里的冒号不会被当成协议`() {
        // 冒号在路径里，但第一个冒号仍属于 https:，不会被误判成别的协议
        assertEquals("https", WebLinkPolicy.schemeOf("https://host/a:b"))
        assertNull(WebLinkPolicy.schemeOf("/v5/toCustomer"))
        assertEquals("mailto", WebLinkPolicy.schemeOf("mailto:x"))
    }

    @Test
    fun `页面脚本协议不能被 URL 拦截器接管`() {
        assertTrue(WebLinkPolicy.isPageScriptScheme("javascript"))
        assertTrue(WebLinkPolicy.isPageScriptScheme("JavaScript"))
        assertTrue(WebLinkPolicy.isPageScriptScheme("about"))
        assertTrue(WebLinkPolicy.isPageScriptScheme("data"))
        assertTrue(WebLinkPolicy.isPageScriptScheme("blob"))
        assertFalse(WebLinkPolicy.isPageScriptScheme("https"))
        assertFalse(WebLinkPolicy.isPageScriptScheme("weixin"))
        assertFalse(WebLinkPolicy.isPageScriptScheme(null))
    }

    @Test
    fun `学习通域名判定`() {
        assertTrue(WebLinkPolicy.isChaoxingHost("passport2.chaoxing.com"))
        assertTrue(WebLinkPolicy.isChaoxingHost("i.chaoxing.com"))
        assertTrue(WebLinkPolicy.isChaoxingHost("chaoxing.com"))
        assertFalse(WebLinkPolicy.isChaoxingHost("changjiang.yuketang.cn"))
        assertFalse(WebLinkPolicy.isChaoxingHost("notchaoxing.com"))
        assertFalse(WebLinkPolicy.isChaoxingHost(null))
    }

}

class QrPickerTest {

    @Test
    fun `优先选带二维码关键词的图`() {
        val picked = QrPicker.pick(
            listOf(
                QrCandidate("https://a/logo.png", 200, 200, "logo"),
                QrCandidate("https://a/login_qrcode.png", 160, 160, ""),
                QrCandidate("https://a/banner.jpg", 900, 300, "banner"),
            ),
        )
        assertEquals("https://a/login_qrcode.png", picked?.src)
    }

    @Test
    fun `没有关键词时选最大的正方形`() {
        val picked = QrPicker.pick(
            listOf(
                QrCandidate("https://a/wide.png", 600, 120, ""),
                QrCandidate("https://a/code.png", 220, 220, ""),
                QrCandidate("https://a/small.png", 120, 120, ""),
                QrCandidate("https://a/tall.png", 140, 420, ""),
            ),
        )
        assertEquals("https://a/code.png", picked?.src)
    }

    @Test
    fun `过滤掉图标级别的小图和空地址`() {
        assertNull(
            QrPicker.pick(
                listOf(
                    QrCandidate("https://a/icon.png", 40, 40, "qrcode"),
                    QrCandidate("", 300, 300, "qrcode"),
                ),
            ),
        )
        assertNull(QrPicker.pick(emptyList()))
    }

    @Test
    fun `关键词优先于尺寸`() {
        val picked = QrPicker.pick(
            listOf(
                QrCandidate("https://a/big.png", 700, 700, ""),
                QrCandidate("https://a/x.png", 120, 120, "微信二维码"),
            ),
        )
        assertEquals("https://a/x.png", picked?.src)
    }

    @Test
    fun `接近正方形的宽图也能被选中`() {
        val picked = QrPicker.pick(
            listOf(
                QrCandidate("https://a/b.png", 240, 200, ""),
                QrCandidate("https://a/c.png", 300, 90, ""),
            ),
        )
        assertEquals("https://a/b.png", picked?.src)
    }
}
