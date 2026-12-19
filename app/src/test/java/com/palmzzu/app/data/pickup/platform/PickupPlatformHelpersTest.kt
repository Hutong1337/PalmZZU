package com.palmzzu.app.data.pickup.platform

import com.palmzzu.app.data.pickup.platform.pdd.parsePddLoginPayload
import com.palmzzu.app.data.pickup.platform.pdd.parsePddServerTimeMs
import com.palmzzu.app.data.pickup.platform.sf.SfCrypto
import com.palmzzu.app.data.pickup.platform.sf.SfSigner
import com.palmzzu.app.data.pickup.platform.taobao.MtH5Signer
import com.palmzzu.app.data.pickup.platform.taobao.TaobaoCookieStore
import com.palmzzu.app.data.pickup.platform.taobao.TaobaoLoginClient
import com.palmzzu.app.data.pickup.platform.taobao.isTaobaoHostUrl
import com.palmzzu.app.data.pickup.platform.taobao.normalizeTaobaoRedirectUrl
import com.palmzzu.app.data.pickup.platform.taobao.parseTaobaoLoginReply
import com.palmzzu.app.domain.pickup.PickupCredential
import com.palmzzu.app.domain.pickup.PickupSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.runBlocking
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

class PickupPlatformHelpersTest {

    @Test
    fun sfSigner_producesStableSignature_withoutLeakingOrder() {
        val h1 = SfSigner.signedHeaders(
            method = "post",
            token = "token-1",
            body = "{\"pageNum\":1}",
            query = mapOf("b" to "2", "a" to "1"),
            now = 1_700_000_000_000L,
            nonce = "nonce-fixed",
        )
        val h2 = SfSigner.signedHeaders(
            method = "POST",
            token = "token-1",
            body = "{\"pageNum\":1}",
            query = mapOf("a" to "1", "b" to "2"),
            now = 1_700_000_000_000L,
            nonce = "nonce-fixed",
        )
        assertEquals(h1["X-Ca-Signature"], h2["X-Ca-Signature"])
        assertEquals("token-1", h1["YJY-Auth"])
        assertEquals(32, h1["X-Ca-Signature"]?.length)
        val expected = md5Hex(
            "BODY=${md5Hex("{\"pageNum\":1}")}&METHOD=POST&X-Ca-Nonce=nonce-fixed&" +
                "X-Ca-Sign-Type=MD5&X-Ca-Timestamp=1700000000000&YJY-Auth=token-1&a=1&b=2&key=VMnINXNTHW9ij3Il",
        )
        assertEquals(expected, h1["X-Ca-Signature"])
    }

    @Test
    fun sfTimeSlice_matchesReferenceEpochFormula() {
        assertEquals("1708369990000ACSabc", SfSigner.timeSlice(1_710_010_000_000L, "abc"))
    }

    @Test
    fun sfCrypto_decryptsAesEcbEnvelopeWithDerivedKey() {
        val k = "test-key"
        val key = sha1Bytes("iYsM5rKhgq2NNoMX$k").copyOf(16)
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        val v = java.util.Base64.getEncoder().encodeToString(
            cipher.doFinal("{\"ok\":true}".toByteArray(Charsets.UTF_8)),
        )
        assertEquals("{\"ok\":true}", SfCrypto.decryptKv(k, v))
    }

    @Test
    fun taobaoCookieStore_roundTripsThroughCredentialExtra() {
        val credential = PickupCredential(
            source = PickupSource.TAOBAO,
            token = "unb=2201; cookie2=abc; _m_h5_tk=tk_123",
            extra = mapOf("unb" to "2201"),
            capturedAt = 0L,
        )
        val store = TaobaoCookieStore(credential)
        assertEquals("2201", store.get("unb"))
        assertEquals("abc", store.get("cookie2"))
        store.set("unb", "deleted")
        assertNull(store.get("unb"))
        store.store(listOf("tracknick=alice; Path=/", "cookie2=; Path=/", "newck=v1; HttpOnly"))
        assertEquals("alice", store.get("tracknick"))
        assertNull(store.get("cookie2"))
        assertEquals("v1", store.get("newck"))
        val out = LinkedHashMap<String, String>()
        store.writeTo(out)
        assertEquals("alice", out["ck_tracknick"])
        val restored = TaobaoCookieStore(
            PickupCredential(PickupSource.TAOBAO, "ignored", out, 0L),
        )
        assertEquals("alice", restored.get("tracknick"))
        assertEquals("v1", restored.get("newck"))
        assertNotNull(store.header())
    }

    @Test
    fun taobaoCookieStore_toUpdatedCredential_mergesRotatedCookiesAndRemovesDeleted() {
        val base = PickupCredential(
            source = PickupSource.TAOBAO,
            token = "cookie2=old; _m_h5_tk=tk_1",
            extra = mapOf(
                "unb" to "2201",
                "nick" to "alice",
                "ck_cookie2" to "old",
                "ck__m_h5_tk" to "tk_1",
                "ck_old" to "x",
            ),
            capturedAt = 123L,
        )
        val store = TaobaoCookieStore(base)
        // 初始没有 ck 以外的 Cookie 也能从 token 读入
        assertEquals("old", store.get("cookie2"))
        store.store(listOf("cookie2=new; Path=/", "old=deleted; Path=/", "_m_h5_tk=tk_2; Path=/", "cna=abc; Path=/"))
        val updated = store.toUpdatedCredential(base)
        assertEquals("new", updated.extra["ck_cookie2"])
        assertEquals("tk_2", updated.extra["ck__m_h5_tk"])
        assertEquals("abc", updated.extra["ck_cna"])
        assertNull(updated.extra["ck_old"])
        assertEquals("2201", updated.extra["unb"])
        assertEquals("alice", updated.extra["nick"])
        assertTrue(updated.token.contains("cookie2=new"))
        assertTrue(updated.token.contains("_m_h5_tk=tk_2"))
        assertEquals(123L, updated.capturedAt)
        // 没有变化时原样返回，避免无意义写盘
        assertEquals(updated, store.toUpdatedCredential(updated))
    }

    @Test
    fun mtopSigner_usesDocumentedMd5FormulaAndTimestampFormat() {
        val sign = MtH5Signer.sign("mytoken", "1700000000000", "{\"a\":1}")
        assertEquals(md5Hex("mytoken&1700000000000&12574478&{\"a\":1}"), sign)
        val ts = MtH5Signer.timestamp(0L)
        assertTrue(Regex("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}").matches(ts))
    }

    @Test
    fun taobaoLoginReply_parsesNestedRedirectFromScreenshotShape() {
        val body = """{"hasError":false,"content":{"status":0,"data":{"redirect":true,"redirectUrl":"https:\/\/login.m.taobao.com\/iu\/remote\/h5\/login_check.htm?havana_iv_token=CN-SPLIT-abc"}}}"""
        val reply = parseTaobaoLoginReply(body)
        assertFalse(reply.hasError)
        assertTrue(reply.redirect)
        assertEquals(
            "https://login.m.taobao.com/iu/remote/h5/login_check.htm?havana_iv_token=CN-SPLIT-abc",
            reply.redirectUrl,
        )
        assertTrue(isTaobaoHostUrl(reply.redirectUrl.orEmpty()))
        assertEquals(
            "https://login.m.taobao.com/iu/remote/h5/login_check.htm?x=1",
            normalizeTaobaoRedirectUrl("/iu/remote/h5/login_check.htm?x=1"),
        )
        assertFalse(isTaobaoHostUrl("https://evil.example.com/login_check"))
        assertTrue(isTaobaoHostUrl("https://pass.tmall.com/add"))
        assertFalse(isTaobaoHostUrl("https://evil-tmall.com/login"))
    }

    @Test
    fun taobaoLoginReply_parsesBusinessErrorTitle() {
        val reply = parseTaobaoLoginReply("""{"hasError":false,"titleMsg":"验证码错误"}""")
        assertFalse(reply.hasError)
        assertFalse(reply.redirect)
        assertNull(reply.redirectUrl)
        assertEquals("验证码错误", reply.titleMsg)
    }

    @Test
    fun taobaoCookieStore_mergeAcceptsWebViewCookies() {
        val store = TaobaoCookieStore()
        store.merge(mapOf("unb" to "2201", "cookie2" to "c2", "tracknick" to "alice", "empty" to ""))
        assertEquals("2201", store.get("unb"))
        assertEquals("alice", store.get("tracknick"))
        assertNull(store.get("empty"))
        assertEquals("2201", store.snapshot()["unb"])
    }

    @Test
    fun taobaoLoginClient_completeVerificationBuildsCredential() = runBlocking {
        val client = TaobaoLoginClient()
        val credential = client.completeVerification(
            mapOf("unb" to "2201", "cookie2" to "c2", "tracknick" to "alice"),
        )
        assertEquals(PickupSource.TAOBAO, credential.source)
        assertEquals("2201", credential.extra["unb"])
        assertEquals("alice", credential.extra["nick"])
        assertEquals("c2", credential.extra["ck_cookie2"])
        assertTrue(credential.token.contains("unb=2201"))
        val fresh = TaobaoLoginClient()
        val missing = runCatching { fresh.completeVerification(mapOf("cookie2" to "c2")) }
        assertTrue(missing.isFailure)
    }

    @Test
    fun pddServerTime_parsesJsonAndRawNumber() {
        assertEquals(1797670048444L, parsePddServerTimeMs("""{"server_time":1797670048444}""", 1L))
        assertEquals(1797670048000L, parsePddServerTimeMs("1797670048", 1L))
        assertEquals(42L, parsePddServerTimeMs("not-a-number", 42L))
    }

    @Test
    fun pddLoginPayload_extractsNestedFieldsAndFallsBackToSetCookie() {
        val nested = parseJsonObjectOrNull(
            """{"success":true,"result":{"access_token":"tok-nested","uid":"u1","uin":"u2"}}""",
        )!!
        val p1 = parsePddLoginPayload(nested, emptyList())
        assertEquals("tok-nested", p1.accessToken)
        assertEquals("u1", p1.uid)
        assertEquals("u2", p1.uin)
        assertEquals(true, p1.success)

        val cookieOnly = parseJsonObjectOrNull("""{"success":true}""")!!
        val p2 = parsePddLoginPayload(
            cookieOnly,
            listOf(
                "PDDAccessToken=tok-cookie; Path=/; HttpOnly",
                "pdd_user_id=42; Path=/",
                "pdd_user_uin=99; Path=/",
            ),
        )
        assertEquals("tok-cookie", p2.accessToken)
        assertEquals("42", p2.uid)
        assertEquals("99", p2.uin)
    }
}