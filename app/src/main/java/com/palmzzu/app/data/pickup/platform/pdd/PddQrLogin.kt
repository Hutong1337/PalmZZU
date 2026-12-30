package com.palmzzu.app.data.pickup.platform.pdd

import com.palmzzu.app.data.pickup.platform.obj
import com.palmzzu.app.data.pickup.platform.parseJsonObjectOrNull
import com.palmzzu.app.data.pickup.platform.pickupHttp
import com.palmzzu.app.data.pickup.platform.str
import com.palmzzu.app.domain.pickup.PddQrCode
import com.palmzzu.app.domain.pickup.PddQrPollOutcome
import com.palmzzu.app.domain.pickup.PddQrSession
import com.palmzzu.app.domain.pickup.PddQuizQuestion
import com.palmzzu.app.domain.pickup.PddVerifyPlan
import com.palmzzu.app.domain.pickup.PddVerifySubmitResult
import com.palmzzu.app.domain.pickup.PickupCredential
import com.palmzzu.app.domain.pickup.PickupError
import com.palmzzu.app.domain.pickup.PickupSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import org.json.JSONObject
import java.math.BigInteger
import java.net.URLEncoder
import java.security.KeyFactory
import java.security.SecureRandom
import java.security.spec.RSAPublicKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

internal enum class PddQrCheckKind { WAITING, EXPIRED, TICKET }

internal data class PddQrCheckParsed(val kind: PddQrCheckKind, val ticket: String = "")

internal sealed interface PddQrAuthState {
    data class Ok(val credential: PickupCredential) : PddQrAuthState
    data class NeedVerify(val verifyAuthToken: String) : PddQrAuthState
    data class Failed(val message: String) : PddQrAuthState
}

internal fun parsePddQrCode(json: JsonObject?): PddQrCode? {
    if (json == null) return null
    val root = json.obj("result") ?: json
    val secret = root.str("secret_key") ?: json.str("secret_key")
    val content = root.str("data") ?: json.str("data")
    if (secret.isNullOrBlank() || content.isNullOrBlank()) return null
    return PddQrCode(secret, content)
}

internal fun parsePddQrCheckJson(json: JsonObject?): PddQrCheckParsed {
    if (json == null) return PddQrCheckParsed(PddQrCheckKind.WAITING)
    val root = json.obj("result") ?: json
    val ticket = root.str("ticket") ?: json.str("ticket")
    if (!ticket.isNullOrBlank()) return PddQrCheckParsed(PddQrCheckKind.TICKET, ticket)
    val err = root.str("error_code") ?: json.str("error_code")
    if (err == "60020") return PddQrCheckParsed(PddQrCheckKind.EXPIRED)
    return PddQrCheckParsed(PddQrCheckKind.WAITING)
}

internal fun parsePddQrAuthJson(
    json: JsonObject?,
    setCookies: List<String>,
    nowMs: Long,
): PddQrAuthState {
    val cookies = parsePddSetCookies(setCookies)
    val root = json?.obj("result") ?: json
    val token = cookies["PDDAccessToken"]
        ?: root?.str("access_token")
        ?: json?.str("access_token")
    if (!token.isNullOrBlank()) {
        val extra = LinkedHashMap<String, String>()
        (cookies["pdd_user_id"] ?: root?.str("uid") ?: json?.str("uid"))?.takeIf { it.isNotBlank() }?.let {
            extra["pdd_user_id"] = it
        }
        (cookies["pdd_user_uin"] ?: root?.str("uin") ?: json?.str("uin"))?.takeIf { it.isNotBlank() }?.let {
            extra["pdd_uin"] = it
            extra["pdd_user_uin"] = it
        }
        return PddQrAuthState.Ok(PickupCredential(PickupSource.PDD, token, extra, nowMs))
    }
    val err = root?.str("error_code") ?: json?.str("error_code").orEmpty()
    val msg = root?.str("error_msg") ?: json?.str("error_msg").orEmpty()
    if (err == "54002") {
        val vat = root?.str("verify_auth_token") ?: json?.str("verify_auth_token").orEmpty()
        if (vat.isNotBlank()) return PddQrAuthState.NeedVerify(vat)
    }
    if (err == "60020") return PddQrAuthState.Failed("二维码已过期，请刷新后重扫")
    return PddQrAuthState.Failed(msg.ifBlank { "扫码授权未完成（$err）" })
}

/**
 * 拼多多 App 扫码授权登录客户端（协议与 MaShangQu `PddQrClient` 同源）：
 * - genQr：POST /proxy/api/api/cupid/query_qr_code（scene=AUTH_LOGIN, app_id=512）
 * - checkQr：POST /proxy/api/api/cupid/login/check_qr_code（60022 等待 / 60020 过期 / 返回 ticket）
 * - authTicket：POST /proxy/api/api/sigerus/auth/ticket（成功下发 PDDAccessToken；54002 需二次验证）
 *
 * 与官方 App 的关系：由拼多多 App 主动确认授权，凭证走 auth/ticket 票据通道，不经微信 H5 登录接口。
 */
class PddQrLoginClient(private val antiContent: PddAntiContent) {
    private val httpMutex = Mutex()
    private var lastCallAt: Long = 0L

    suspend fun createQr(): PddQrCode {
        val ac = antiContent.generate()
        val body = JSONObject()
            .put("pdd_biz_scene", SCENE)
            .put("anti_content", ac)
            .put("scene_data", JSONObject().put("app_id", QR_APP_ID))
            .toString()
        val resp = post("api/cupid/query_qr_code", body, ac)
        return parsePddQrCode(parseJsonObjectOrNull(resp.body))
            ?: throw PickupError.LoginFailed("生成拼多多二维码失败：${parseMsg(resp.body) ?: "接口异常"}")
    }

    suspend fun poll(session: PddQrSession, nowMs: Long = System.currentTimeMillis()): PddQrPollOutcome {
        if (session.ticket.isNullOrBlank()) {
            val ac = runCatching { antiContent.generate() }.getOrElse { return PddQrPollOutcome.Pending }
            val body = JSONObject()
                .put("secret_key", session.secretKey)
                .put("anti_content", ac)
                .put("pdd_biz_scene", SCENE)
                .toString()
            val resp = try {
                post("api/cupid/login/check_qr_code", body, ac)
            } catch (e: java.io.IOException) {
                return PddQrPollOutcome.Pending
            } catch (_: Exception) {
                return PddQrPollOutcome.Pending
            }
            val check = parsePddQrCheckJson(parseJsonObjectOrNull(resp.body))
            when (check.kind) {
                PddQrCheckKind.WAITING -> return PddQrPollOutcome.Pending
                PddQrCheckKind.EXPIRED -> return PddQrPollOutcome.Expired
                PddQrCheckKind.TICKET -> session.ticket = check.ticket
            }
        }

        // 已拿到 ticket：换登录态
        val vat = session.verifyAuthToken
        val authResp = runCatching {
            val ac = antiContent.generate()
            val payload = JSONObject()
                .put("ticket", session.ticket)
                .put("secret_key", session.secretKey)
                .put("add_cookie", true)
                .put("anti_content", ac)
            if (!vat.isNullOrBlank()) {
                payload.put("verify_auth_token", vat)
                payload.put("status", 1)
            }
            post("api/sigerus/auth/ticket", payload.toString(), ac)
        }.getOrElse { return PddQrPollOutcome.Pending }

        val state = parsePddQrAuthJson(
            parseJsonObjectOrNull(authResp.body),
            authResp.setCookies,
            nowMs,
        )
        return when (state) {
            is PddQrAuthState.Ok -> PddQrPollOutcome.Success(state.credential)
            is PddQrAuthState.NeedVerify -> {
                session.verifyAuthToken = state.verifyAuthToken
                PddQrPollOutcome.NeedVerify(state.verifyAuthToken)
            }
            is PddQrAuthState.Failed -> {
                if (state.message.contains("过期")) PddQrPollOutcome.Expired else PddQrPollOutcome.Failed(state.message)
            }
        }
    }

    /**
     * 54002 二次验证预检与类型分派（协议对齐官方 psnl_verification bundle 与 MaShangQu PddQrClient）：
     * - type=1/2/3：服务端已向绑定手机号下发短信验证码 → 原生输码；
     * - type=101（或拉取到选择题）：原生选择题；
     * - 其余（滑块/拼图等）：带全新 verify_auth_token 的官方 psnl_verification 网页。
     */
    suspend fun prepareVerify(session: PddQrSession): PddVerifyPlan {
        val vat = session.verifyAuthToken
        val ticket = session.ticket
        if (vat.isNullOrBlank() || ticket.isNullOrBlank()) {
            return PddVerifyPlan.WebPage(
                buildPddVerifyPageUrl(vat.orEmpty(), session.secretKey, ticket.orEmpty()),
            )
        }
        return try {
            val pre = vcPreCk(vat)
            session.verifySalt = pre.salt
            val type = obtainCaptcha(vat, pre.salt)
            when {
                type in 1..3 -> PddVerifyPlan.SmsCode
                else -> {
                    val quiz = challengeCaptcha(vat, pre.salt)
                    if (quiz != null) {
                        session.quizOrder = 1
                        PddVerifyPlan.Quiz(quiz)
                    } else {
                        fallbackWebVerifyPlan(session, vat)
                    }
                }
            }
        } catch (e: Exception) {
            fallbackWebVerifyPlan(session, vat)
        }
    }

    private suspend fun fallbackWebVerifyPlan(session: PddQrSession, currentVat: String): PddVerifyPlan {
        val freshVat = runCatching {
            val ac = antiContent.generate()
            val body = JSONObject()
                .put("ticket", session.ticket.orEmpty())
                .put("secret_key", session.secretKey)
                .put("add_cookie", true)
                .put("anti_content", ac)
            val resp = post("api/sigerus/auth/ticket", body.toString(), ac)
            val state = parsePddQrAuthJson(parseJsonObjectOrNull(resp.body), resp.setCookies, System.currentTimeMillis())
            (state as? PddQrAuthState.NeedVerify)?.verifyAuthToken
        }.getOrNull()
        val finalVat = freshVat ?: currentVat
        session.verifyAuthToken = finalVat
        return PddVerifyPlan.WebPage(buildPddVerifyPageUrl(finalVat, session.secretKey, session.ticket.orEmpty()))
    }

    /** 原生提交二次验证短信码：user_verify 通过后 auth/ticket(status=1) 换 Cookie。 */
    suspend fun submitVerifySms(session: PddQrSession, code: String): PddVerifySubmitResult {
        val vat = session.verifyAuthToken ?: return PddVerifySubmitResult.Failed("验证会话已失效，请重新扫码")
        val ok = try {
            userVerify(vat, session.verifySalt, code.trim())
        } catch (e: Exception) {
            return PddVerifySubmitResult.Failed("验证码校验请求失败：${e.message ?: "网络异常"}")
        }
        if (!ok) return PddVerifySubmitResult.Failed("验证码不正确或已过期，请重试")
        return when (val out = finishVerification(session)) {
            is PddQrPollOutcome.Success -> PddVerifySubmitResult.Success(out.credential)
            is PddQrPollOutcome.NeedVerify -> PddVerifySubmitResult.Failed("服务端仍要求安全验证，请换网页验证或重新扫码")
            is PddQrPollOutcome.Failed -> PddVerifySubmitResult.Failed(out.message)
            else -> PddVerifySubmitResult.Failed("登录态换取未完成，请稍后重试")
        }
    }

    /** 原生提交选择题答案：0=通过并收尾登录；3002=答错自动取下一题。 */
    suspend fun submitQuizAnswer(
        session: PddQrSession,
        questionId: Int,
        optionKeys: List<String>,
    ): PddVerifySubmitResult {
        val vat = session.verifyAuthToken ?: return PddVerifySubmitResult.Failed("验证会话已失效，请重新扫码")
        val code = try {
            challengeVerify(vat, session.verifySalt, questionId, optionKeys, session.quizOrder)
        } catch (e: Exception) {
            return PddVerifySubmitResult.Failed("答案提交失败：${e.message ?: "网络异常"}")
        }
        return when (code) {
            0 -> when (val out = finishVerification(session)) {
                is PddQrPollOutcome.Success -> PddVerifySubmitResult.Success(out.credential)
                is PddQrPollOutcome.NeedVerify ->
                    PddVerifySubmitResult.Failed("验证通过但服务端仍要求验证，请重新扫码")
                is PddQrPollOutcome.Failed -> PddVerifySubmitResult.Failed(out.message)
                else -> PddVerifySubmitResult.Failed("登录态换取未完成，请重试")
            }
            3002 -> {
                val next = try {
                    challengeCaptcha(vat, session.verifySalt)
                } catch (_: Exception) {
                    null
                }
                if (next != null) {
                    session.quizOrder += 1
                    PddVerifySubmitResult.NextQuestion(next)
                } else {
                    PddVerifySubmitResult.NextQuestion(null)
                }
            }
            else -> PddVerifySubmitResult.Failed("答案提交未通过（code=$code），请重试")
        }
    }

    suspend fun openWebVerifyPlan(session: PddQrSession): PddVerifyPlan.WebPage {
        val vat = session.verifyAuthToken.orEmpty()
        val plan = fallbackWebVerifyPlan(session, vat)
        return plan as PddVerifyPlan.WebPage
    }

    /** 用户在官方验证流程完成后，用 auth/ticket(status=1) 做最后收尾换 Cookie。 */
    suspend fun finishVerification(session: PddQrSession): PddQrPollOutcome {
        val vat = session.verifyAuthToken ?: return PddQrPollOutcome.Failed("验证会话已失效")
        val ac = antiContent.generate()
        val payload = JSONObject()
            .put("ticket", session.ticket)
            .put("secret_key", session.secretKey)
            .put("verify_auth_token", vat)
            .put("status", 1)
            .put("add_cookie", true)
            .put("anti_content", ac)
        val resp = post("api/sigerus/auth/ticket", payload.toString(), ac)
        val state = parsePddQrAuthJson(
            parseJsonObjectOrNull(resp.body),
            resp.setCookies,
            System.currentTimeMillis(),
        )
        return when (state) {
            is PddQrAuthState.Ok -> PddQrPollOutcome.Success(state.credential)
            is PddQrAuthState.NeedVerify -> PddQrPollOutcome.NeedVerify(state.verifyAuthToken)
            is PddQrAuthState.Failed -> PddQrPollOutcome.Failed(state.message)
        }
    }

    private suspend fun post(api: String, body: String, ac: String) = httpMutex.withLock {
        val since = System.currentTimeMillis() - lastCallAt
        if (since < MIN_INTERVAL_MS) delay(MIN_INTERVAL_MS - since)
        try {
            pickupHttp(
                url = "$PROXY_BASE/$api?pdduid=0",
                method = "POST",
                headers = mapOf(
                    "User-Agent" to UA,
                    "anti-content" to ac,
                    "Referer" to "https://mobile.yangkeduo.com/login.html",
                    "Content-Type" to "application/json;charset=UTF-8",
                ),
                body = body,
            )
        } finally {
            lastCallAt = System.currentTimeMillis()
        }
    }

    private fun parseMsg(raw: String): String? = runCatching {
        JSONObject(raw).optString("error_msg").ifBlank { null }
    }.getOrNull()

    // ---------- 二次验证加密通道（对齐 psnl_verification 页面 bundle） ----------

    private data class PreCk(val salt: String)

    @Volatile
    private var sessionKey: Pair<ByteArray, ByteArray>? = null

    private suspend fun vcPreCk(vat: String): PreCk {
        val ac = antiContent.generate()
        val (key, iv) = randomKeyIv().also { sessionKey = it }
        val params = JSONObject()
            .put("anti_content", ac)
            .put("sdk_type", 1)
            .put("client_time", System.currentTimeMillis())
        val body = JSONObject()
            .put("e", true)
            .put("verify_auth_token", vat)
            .put("content", aesEncrypt(params.toString(), key, iv))
            .put("a", rsaEncryptB64(String(key, Charsets.UTF_8)))
            .put("v", rsaEncryptB64(String(iv, Charsets.UTF_8)))
        val resp = post("api/phantom/vc_pre_ck", body.toString(), ac)
        val outer = runCatching { JSONObject(resp.body) }.getOrNull() ?: error("vc_pre_ck 响应异常")
        val data = decryptResponse(outer, key, iv) ?: error("vc_pre_ck 解密失败")
        return PreCk(salt = data.optString("salt"))
    }

    private suspend fun obtainCaptcha(vat: String, salt: String): Int {
        val (key, iv) = sessionKey ?: return -1
        val ac = antiContent.generate()
        val params = JSONObject()
            .put("anti_content", ac)
            .put("verify_auth_token", vat)
            .put("captcha_collect", "")
            .put("salt", salt)
            .put("wp", false)
        val resp = post("api/phantom/obtain_captcha", encryptBody(params, vat, key, iv).toString(), ac)
        val outer = runCatching { JSONObject(resp.body) }.getOrNull() ?: return -1
        val data = decryptResponse(outer, key, iv) ?: return -1
        return if (data.optInt("code", -1) == 0) data.optInt("type", -1) else -1
    }

    private suspend fun userVerify(vat: String, salt: String, code: String): Boolean {
        val (key, iv) = sessionKey ?: return false
        val ac = antiContent.generate()
        val params = JSONObject()
            .put("anti_content", ac)
            .put("verify_auth_token", vat)
            .put("salt", salt)
            .put("captcha_collect", "")
            .put("verify_code", code)
        val resp = post("api/phantom/user_verify", encryptBody(params, vat, key, iv).toString(), ac)
        val outer = runCatching { JSONObject(resp.body) }.getOrNull() ?: return false
        val data = decryptResponse(outer, key, iv) ?: return false
        return data.optInt("code", -1) == 0
    }

    private suspend fun challengeCaptcha(vat: String, salt: String): PddQuizQuestion? {
        val (key, iv) = sessionKey ?: return null
        val ac = antiContent.generate()
        val params = JSONObject()
            .put("anti_content", ac)
            .put("verify_auth_token", vat)
            .put("salt", salt)
        val resp = post("api/phantom/challenge_captcha", encryptBody(params, vat, key, iv).toString(), ac)
        val rawJson = runCatching { JSONObject(resp.body) }.getOrNull() ?: return null
        val data = decryptResponse(rawJson, key, iv) ?: rawJson
        if (data.optInt("code", -1) != 0) return null
        val opts = data.optJSONObject("options") ?: return null
        val map = LinkedHashMap<String, String>()
        for (k in opts.keys()) map[k] = opts.optString(k)
        if (map.isEmpty()) return null
        return PddQuizQuestion(
            questionId = data.optInt("question_id", -1),
            desc = data.optString("question_desc"),
            options = map,
            correctAnswerCnt = data.optInt("correct_answer_cnt", 1).coerceAtLeast(1),
        )
    }

    private suspend fun challengeVerify(
        vat: String,
        salt: String,
        questionId: Int,
        optionKeys: List<String>,
        orderNumber: Int,
    ): Int {
        val ac = antiContent.generate()
        val arr = org.json.JSONArray()
        optionKeys.forEach { arr.put(it) }
        val body = JSONObject()
            .put("anti_content", ac)
            .put("verify_auth_token", vat)
            .put("useNativeAntiToken", true)
            .put("salt", salt)
            .put("question_id", questionId)
            .put("user_options", arr)
            .put("question_order_number", orderNumber)
        val resp = post("api/phantom/challenge_verify", body.toString(), ac)
        return JSONObject(resp.body).optInt("code", -1)
    }

    private fun aesEncrypt(plain: String, key: ByteArray, iv: ByteArray): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return Base64.getEncoder().encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)))
    }

    private fun aesDecrypt(b64: String, key: ByteArray, iv: ByteArray): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return String(cipher.doFinal(Base64.getDecoder().decode(b64)), Charsets.UTF_8)
    }

    private fun encryptBody(params: JSONObject, vat: String, key: ByteArray, iv: ByteArray): JSONObject =
        JSONObject()
            .put("e", true)
            .put("verify_auth_token", vat)
            .put("content", aesEncrypt(params.toString(), key, iv))

    private fun decryptResponse(outer: JSONObject, key: ByteArray, iv: ByteArray): JSONObject? {
        if (!outer.optBoolean("e", false)) return outer
        val content = outer.optString("content")
        if (content.isBlank()) return null
        return runCatching { JSONObject(aesDecrypt(content, key, iv)) }.getOrNull()
    }

    private fun rsaEncryptB64(plain: String): String {
        val pub = KeyFactory.getInstance("RSA").generatePublic(
            RSAPublicKeySpec(BigInteger(1, hexToBytes(RSA_N_HEX)), BigInteger.valueOf(65537)),
        )
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, pub)
        return Base64.getEncoder().encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)))
    }

    private fun randomKeyIv(): Pair<ByteArray, ByteArray> {
        val rnd = SecureRandom()
        fun rand16(): ByteArray = ByteArray(16) { CRYPTO_CHARSET[rnd.nextInt(CRYPTO_CHARSET.length)].code.toByte() }
        return rand16() to rand16()
    }

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.removePrefix("00")
        val len = clean.length / 2
        return ByteArray(len) { i -> clean.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }

    private companion object {
        const val SCENE = "AUTH_LOGIN"
        const val QR_APP_ID = 512
        const val PROXY_BASE = "https://mobile.yangkeduo.com/proxy/api"
        const val UA = "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/116.0.0.0 Mobile Safari/537.36"
        const val MIN_INTERVAL_MS = 600L
        const val CRYPTO_CHARSET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        const val RSA_N_HEX =
            "00B5F32E7F62AC544E16C185366CC4D743A28C6D23D94648862530A1A984090ED6B59C6C8F04C487424" +
                "5F26C9693C8085AE5E36A411D29D769C2210FFEDFE330254812D88C559E9618AE945FD4AD197FE8E4C148B439F3C277E78B38B90058759C8EAC3E67C7A6EB4B3B76650971BCA6B6E41FC74437A4012ECE410D8B0AD194C1B5CDD8BED891670274A4F88AAA4438361A384A5CA89EA6DBAB27E7934A5B82EFD5854D114803195572EAC50908C9335A523B81AD0C5AFA8E50C626B403965F2622CF38BDD2246A807B552D7344D6EE1A6E30A4E3B3A4A94C6CA76C3A96782639521FF91D3C0C076150F117DEE1E36E0A35E8A50AC1A465686DAD1AB7078592C1"
    }
}

/** 拼多多扫码登录二次验证的官方网页地址（带票据与 verify_auth_token，全部 URL 编码）。 */
internal fun buildPddVerifyPageUrl(vat: String, secretKey: String, ticket: String): String {
    fun q(v: String) = URLEncoder.encode(v, "UTF-8")
    return "https://mobile.yangkeduo.com/psnl_verification.html" +
        "?VerifyAuthToken=${q(vat)}&secret_key=${q(secretKey)}&ticket=${q(ticket)}&from=qr_code_login"
}
