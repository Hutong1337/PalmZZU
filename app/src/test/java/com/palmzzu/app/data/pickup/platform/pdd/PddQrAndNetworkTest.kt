package com.palmzzu.app.data.pickup.platform.pdd

import com.palmzzu.app.domain.pickup.PickupError
import com.palmzzu.app.domain.pickup.PickupSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException

class PddQrAndNetworkTest {

    @Test
    fun `二维码生成与轮询响应解析`() {
        val gen = Json.parseToJsonElement("""{"secret_key":"sk123","data":"pdd://qr/abc"}""").jsonObject
        val code = parsePddQrCode(gen)!!
        assertEquals("sk123", code.secretKey)
        assertEquals("pdd://qr/abc", code.content)

        assertEquals(PddQrCheckKind.WAITING, parsePddQrCheckJson(Json.parseToJsonElement("""{"error_code":"60022"}""").jsonObject).kind)
        assertEquals(PddQrCheckKind.EXPIRED, parsePddQrCheckJson(Json.parseToJsonElement("""{"error_code":"60020"}""").jsonObject).kind)
        val ticket = parsePddQrCheckJson(Json.parseToJsonElement("""{"ticket":"T-999"}""").jsonObject)
        assertEquals(PddQrCheckKind.TICKET, ticket.kind)
        assertEquals("T-999", ticket.ticket)
    }

    @Test
    fun `authTicket 返回 Cookie 时组装凭据 54002 时提示二次验证`() {
        val cookies = listOf(
            "PDDAccessToken=tok-xyz; Path=/; HttpOnly",
            "pdd_user_id=8888; Path=/",
            "pdd_user_uin=uin-99; Path=/",
        )
        val ok = parsePddQrAuthJson(Json.parseToJsonElement("""{"error_code":"0"}""").jsonObject, cookies, 1000L)
        assertTrue(ok is PddQrAuthState.Ok)
        val cred = (ok as PddQrAuthState.Ok).credential
        assertEquals("tok-xyz", cred.token)
        assertEquals("8888", cred.extra["pdd_user_id"])
        assertEquals("uin-99", cred.extra["pdd_uin"])

        val needVerify = parsePddQrAuthJson(
            Json.parseToJsonElement("""{"error_code":"54002","verify_auth_token":"vat-1"}""").jsonObject,
            emptyList(),
            1000L,
        )
        assertTrue(needVerify is PddQrAuthState.NeedVerify)
        assertEquals("vat-1", (needVerify as PddQrAuthState.NeedVerify).verifyAuthToken)
    }

    @Test
    fun `网络错误文案可读且明确不影响登录态 不误用 Java 类名`() {
        val err = PickupError.Network(PickupSource.PDD, SocketTimeoutException("timeout"))
        assertTrue(err.message!!.contains("连接超时"))
        assertTrue(err.message!!.contains("登录状态不受影响"))
        assertFalse(err.message!!.contains("SocketTimeoutException"))
        assertEquals(err.cause?.javaClass, SocketTimeoutException::class.java)
        val risk = PickupError.RiskControl(PickupSource.PDD, "HTTP 403")
        assertTrue(risk !is PickupError.NeedsRelogin)
        assertTrue(risk.message!!.contains("不影响已登录状态"))
    }

    @Test
    fun `二次验证官方网页 URL 带完整票据并正确编码`() {
        val url = buildPddVerifyPageUrl("vat+/==", "sk/abc", "tick+et/1")
        assertTrue(url.startsWith("https://mobile.yangkeduo.com/psnl_verification.html?"))
        assertTrue(url.contains("VerifyAuthToken=vat%2B%2F%3D%3D"))
        assertTrue(url.contains("secret_key=sk%2Fabc"))
        assertTrue(url.contains("ticket=tick%2Bet%2F1"))
        assertTrue(url.contains("from=qr_code_login"))
        assertFalse(url.contains("login.html"))
    }

    @Test
    fun `嵌套 result 包裹的二维码与验证响应也能解析`() {
        val gen = Json.parseToJsonElement("""{"result":{"secret_key":"sk-nest","data":"https://mobile.yangkeduo.com/down_scan.html?x=1"}}""").jsonObject
        val code = parsePddQrCode(gen)!!
        assertEquals("sk-nest", code.secretKey)
        val needVerify = parsePddQrAuthJson(
            Json.parseToJsonElement("""{"result":{"error_code":"54002","verify_auth_token":"vat-nest"}}""").jsonObject,
            emptyList(),
            1000L,
        )
        assertTrue(needVerify is PddQrAuthState.NeedVerify)
    }
}
