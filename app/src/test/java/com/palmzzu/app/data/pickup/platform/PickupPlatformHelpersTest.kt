package com.palmzzu.app.data.pickup.platform

import com.palmzzu.app.data.pickup.platform.sf.SfCrypto
import com.palmzzu.app.data.pickup.platform.sf.SfSigner
import com.palmzzu.app.data.pickup.platform.taobao.MtH5Signer
import com.palmzzu.app.data.pickup.platform.taobao.TaobaoCookieStore
import com.palmzzu.app.domain.pickup.PickupCredential
import com.palmzzu.app.domain.pickup.PickupSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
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
    fun mtopSigner_usesDocumentedMd5FormulaAndTimestampFormat() {
        val sign = MtH5Signer.sign("mytoken", "1700000000000", "{\"a\":1}")
        assertEquals(md5Hex("mytoken&1700000000000&12574478&{\"a\":1}"), sign)
        val ts = MtH5Signer.timestamp(0L)
        assertTrue(Regex("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}").matches(ts))
    }
}