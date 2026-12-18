package com.palmzzu.app.data.xuexitong

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 学习通会话 Cookie 合并与会话签名（纯函数；TokenStore 依赖 Android 不在此测）。 */
class XuexitongSessionStoreTest {

    @Test
    fun `mergeCookieHeaders 解析 k=v 并拼接`() {
        assertEquals(
            "a=1; b=2",
            XuexitongSessionStore.mergeCookieHeaders(null, listOf("a=1; b=2")),
        )
        assertEquals(
            "a=1; b=2",
            XuexitongSessionStore.mergeCookieHeaders("  a=1 ; b=2  ", emptyList()),
        )
    }

    @Test
    fun `mergeCookieHeaders 同 key 后值覆盖且保留首次出现顺序`() {
        assertEquals(
            "a=1; b=3; c=4",
            XuexitongSessionStore.mergeCookieHeaders("a=1; b=2", listOf("b=3; c=4")),
        )
        // 多个域名返回值拼接：同 key 只留最后一个
        assertEquals(
            "a=1; b=3; c=4",
            XuexitongSessionStore.mergeCookieHeaders(null, listOf("a=1; b=2", "b=3; c=4", "c=4")),
        )
    }

    @Test
    fun `mergeCookieHeaders 忽略空串与畸形段`() {
        val merged = XuexitongSessionStore.mergeCookieHeaders(
            " ; novalue; =v; k=; bad key=1 ; ok=1",
            listOf("", "   ", ";;;", "x=2;; y=3"),
        )
        assertEquals("ok=1; x=2; y=3", merged)
    }

    @Test
    fun `mergeCookieHeaders 值里的等号原样保留`() {
        assertEquals(
            "token=abc==; x=1",
            XuexitongSessionStore.mergeCookieHeaders(null, listOf("token=abc==; x=1")),
        )
    }

    @Test
    fun `mergeCookieHeaders 全空或全畸形返回空串`() {
        assertEquals("", XuexitongSessionStore.mergeCookieHeaders(null, emptyList()))
        assertEquals("", XuexitongSessionStore.mergeCookieHeaders("   ", listOf("bad", "=x", "k=")))
    }

    @Test
    fun `signatureOf 优先取用户标识 Cookie`() {
        assertEquals("uid:12345", XuexitongSessionStore.signatureOf("_d=x; _uid=12345; UID=12345; vc3=y"))
        assertEquals("uid:99", XuexitongSessionStore.signatureOf("UID=99"))
        assertNotEquals(
            XuexitongSessionStore.signatureOf("_uid=1"),
            XuexitongSessionStore.signatureOf("_uid=2"),
        )
    }

    @Test
    fun `signatureOf 没有用户标识时退回整串哈希 且空会话返回 null`() {
        val a = XuexitongSessionStore.signatureOf("route=abc; xxtenc=zzz")
        val b = XuexitongSessionStore.signatureOf("route=abc; xxtenc=zzz")
        val c = XuexitongSessionStore.signatureOf("route=abc; xxtenc=yyy")
        assertEquals(a, b)
        assertNotEquals(a, c)
        assertNull(XuexitongSessionStore.signatureOf(null))
        assertNull(XuexitongSessionStore.signatureOf("  "))
    }
}
