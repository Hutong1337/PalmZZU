package com.palmzzu.app.data.pickup.platform.taobao

import com.palmzzu.app.data.pickup.platform.PickupFormMedia
import com.palmzzu.app.data.pickup.platform.PickupHttpResponse
import com.palmzzu.app.data.pickup.platform.PickupJson
import com.palmzzu.app.data.pickup.platform.collectSetCookies
import com.palmzzu.app.data.pickup.platform.parseJsonObjectOrNull
import com.palmzzu.app.data.pickup.platform.pickupHttp
import com.palmzzu.app.data.pickup.platform.str
import com.palmzzu.app.data.pickup.platform.urlEncode
import com.palmzzu.app.domain.pickup.PickupCredential
import com.palmzzu.app.domain.pickup.PickupError
import com.palmzzu.app.domain.pickup.PickupSource
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 淘宝 Cookie 容器（与 nigong TaobaoCookieStore 行为一致，可随凭证持久化到 extra.ck_*）。 */
internal class TaobaoCookieStore(source: PickupCredential? = null) {
    private val map = LinkedHashMap<String, String>()

    init {
        source?.extra?.forEach { (k, v) -> if (k.startsWith("ck_")) map[k.removePrefix("ck_")] = v }
        if (map.isEmpty() && source?.token?.isNotBlank() == true) {
            source.token.split(';').forEach { part ->
                val idx = part.indexOf('=')
                if (idx > 0) map[part.substring(0, idx).trim()] = part.substring(idx + 1).trim()
            }
        }
    }

    fun get(name: String): String? = map[name]
    fun set(name: String, value: String) {
        if (value == "deleted" || value.isEmpty()) map.remove(name) else map[name] = value
    }

    fun store(setCookies: List<String>) {
        for (line in setCookies) {
            val first = line.substringBefore(';').trim()
            val idx = first.indexOf('=')
            if (idx > 0) {
                val k = first.substring(0, idx).trim()
                val v = first.substring(idx + 1)
                if (v == "deleted" || v.isEmpty()) map.remove(k) else map[k] = v
            }
        }
    }

    fun header(): String = map.entries.joinToString("; ") { "${it.key}=${it.value}" }

    fun writeTo(extra: MutableMap<String, String>) {
        map.forEach { (k, v) -> extra["ck_$k"] = v }
    }
}

/** MTOP H5 签名：md5(token + "&" + t + "&12574478&" + data)。 */
internal object MtH5Signer {
    const val APP_KEY = "12574478"
    private val timeFormat = ThreadLocal.withInitial { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA) }

    fun timestamp(now: Long = System.currentTimeMillis()): String = timeFormat.get()!!.format(Date(now))

    fun sign(token: String, t: String, data: String): String =
        com.palmzzu.app.data.pickup.platform.md5Hex("$token&$t&$APP_KEY&$data")
}

internal class TaobaoMtopClient {
    private val sessions = java.util.concurrent.ConcurrentHashMap<String, TaobaoCookieStore>()

    fun storeOf(credential: PickupCredential): TaobaoCookieStore {
        val key = credential.extra["unb"].orEmpty() + "|" + credential.token.hashCode()
        return sessions.computeIfAbsent(key) { TaobaoCookieStore(credential) }
    }

    private fun extractToken(store: TaobaoCookieStore): String =
        store.get("_m_h5_tk")?.substringBefore('_').orEmpty()

    suspend fun request(
        credential: PickupCredential,
        api: String,
        version: String,
        data: String,
    ): Map<String, Any?> {
        val store = storeOf(credential)
        var lastBody = ""
        var lastCode: Int = 0
        repeat(2) { attempt ->
            val t = System.currentTimeMillis().toString()
            val token = extractToken(store)
            val sign = MtH5Signer.sign(token, t, data)
            val url = "https://h5api.m.taobao.com/h5/$api/$version/?" +
                "jsv=2.6.1&appKey=${MtH5Signer.APP_KEY}&t=$t&sign=$sign&api=$api&v=$version" +
                "&type=jsonp&dataType=json&callback=mtopjsonp1&data=${data.urlEncode()}"
            val resp: PickupHttpResponse = try {
                pickupHttp(
                    url = url,
                    headers = mapOf(
                        "User-Agent" to TaobaoLoginClient.TB_UA,
                        "Referer" to "https://h5.m.taobao.com/",
                        "Accept" to "application/json, text/plain, */*",
                        "Cookie" to store.header(),
                    ),
                )
            } catch (e: java.io.IOException) {
                throw PickupError.Network(PickupSource.TAOBAO, e)
            }
            lastCode = resp.code
            store.store(resp.setCookies)
            val body = unwrapJsonp(resp.body)
            lastBody = body
            val obj = parseJsonObjectOrNull(body) ?: throw PickupError.Parse(PickupSource.TAOBAO, "MTOP 响应非对象")
            // MTOP 的 ret 是字符串数组，例如 ["SUCCESS::调用成功"] 或 ["FAIL_SYS_TOKEN_EMPTY::令牌为空"]；
            // 原来的 obj.str("ret") 只认字符串，数组永远取不到，导致令牌为空时不重试、业务失败时也不报错。
            val ret = when (val rawRet = obj["ret"]) {
                is JsonArray -> rawRet.firstOrNull()?.let { (it as? JsonPrimitive)?.content }.orEmpty()
                is JsonPrimitive -> rawRet.content
                else -> obj.str("ret").orEmpty()
            }
            val retType = obj.str("retType").orEmpty()
            val tokenEmpty = (ret.uppercase().contains("TOKEN_EMPTY") || ret.uppercase().contains("TOKEN_EXOIRED") ||
                ret.uppercase().contains("TOKEN_EXPIRED") || ret.contains("令牌为空") || ret.contains("令牌过期"))
            if (tokenEmpty && attempt == 0) return@repeat
            if (tokenEmpty) throw PickupError.NeedsRelogin(PickupSource.TAOBAO)
            if (resp.code == 401 || ret.uppercase().contains("SESSION") || ret.uppercase().contains("LOGIN")) {
                throw PickupError.NeedsRelogin(PickupSource.TAOBAO)
            }
            if (ret.isNotBlank() && !ret.uppercase().startsWith("SUCCESS")) {
                throw PickupError.Parse(PickupSource.TAOBAO, "淘宝接口失败：$ret")
            }
            if (retType.isNotBlank() && retType != "0" && retType.uppercase() != "SINGLE") {
                throw PickupError.Parse(PickupSource.TAOBAO, "淘宝接口失败：$body".take(160))
            }
            val dataField = obj["data"]
            return when (dataField) {
                is kotlinx.serialization.json.JsonObject -> jsonToMap(dataField)
                is kotlinx.serialization.json.JsonPrimitive -> {
                    val inner: kotlinx.serialization.json.JsonObject =
                        parseJsonObjectOrNull(dataField.content) ?: kotlinx.serialization.json.JsonObject(emptyMap())
                    jsonToMap(inner)
                }
                else -> emptyMap()
            }
        }
        throw PickupError.Parse(PickupSource.TAOBAO, "MTOP 重试后仍失败（HTTP $lastCode）：${lastBody.take(100)}")
    }

    private fun unwrapJsonp(body: String): String {
        val trimmed = body.trim()
        if (!trimmed.startsWith("mtopjsonp")) return trimmed
        val start = trimmed.indexOf('(')
        val end = trimmed.lastIndexOf(')')
        return if (start >= 0 && end > start) trimmed.substring(start + 1, end) else trimmed
    }

    private fun jsonToMap(obj: kotlinx.serialization.json.JsonObject): Map<String, Any?> =
        obj.mapValues { (_, v) ->
            when (v) {
                is kotlinx.serialization.json.JsonPrimitive -> if (v.isString) v.content else v.content
                else -> v
            }
        }
}

internal class TaobaoLoginClient {
    private val cookie = TaobaoCookieStore()
    private var smsToken: String? = null
    private var smsPhone: String? = null
    private var csrf: String = ""

    private fun commonFields(): List<Pair<String, String>> = listOf(
        "isIframe" to "false",
        "banThirdPartyCookie" to "false",
        "documentReferer" to "",
        "defaultView" to "sms",
        "ua" to "",
        "umidGetStatusVal" to "",
        "screenPixel" to "399x683",
        "navlanguage" to "zh-CN",
        "navUserAgent" to LOGIN_UA,
        "navPlatform" to "Linux armv8l",
        "hitRSA2048Gray" to "true",
        "bizEntrance" to "taobao_h5",
        "bizName" to "taobao",
        "_csrf" to csrf,
        "lang" to "zh_CN",
        "umidToken" to "",
        "umidTag" to "NOT_INIT",
        "weiBoMpBridge" to "",
        "jsVersion" to "0.10.37",
        "deviceId" to (cookie.get("cna") ?: ""),
        "pageTraceId" to "215046e1${System.currentTimeMillis()}a324ad",
    )

    private suspend fun openLoginPage() {
        val resp = httpGet(LOGIN_PAGE)
        val body = resp.body
        val found = Regex("\"csrfId\"\\s*:\\s*\"([0-9a-f]+)\"").find(body)?.groupValues?.getOrNull(1)
            ?: Regex("_csrf[\"'=:\\s]+([0-9a-f]{32})").find(body)?.groupValues?.getOrNull(1)
        if (found.isNullOrBlank()) {
            throw PickupError.Parse(PickupSource.TAOBAO, "登录页未解析到 _csrf（会话级字段禁止写死）")
        }
        csrf = found
    }

    private suspend fun httpGet(url: String, referer: String? = null): PickupHttpResponse {
        val resp = pickupHttp(
            url = url,
            headers = buildMap {
                put("User-Agent", LOGIN_UA)
                if (referer != null) put("Referer", referer)
                val c = cookie.header()
                if (c.isNotBlank()) put("Cookie", c)
            },
        )
        cookie.store(resp.setCookies)
        return resp
    }

    private suspend fun httpPost(url: String, fields: List<Pair<String, String>>, referer: String): PickupHttpResponse {
        val body = fields.joinToString("&") { "${it.first.urlEncode()}=${it.second.urlEncode()}" }
        val resp = try {
            pickupHttp(
                url = url,
                method = "POST",
                headers = buildMap {
                    put("User-Agent", LOGIN_UA)
                    put("Referer", referer)
                    put("Origin", "https://login.m.taobao.com")
                    val c = cookie.header()
                    if (c.isNotBlank()) put("Cookie", c)
                },
                body = body,
                mediaType = PickupFormMedia,
            )
        } catch (e: java.io.IOException) {
            throw PickupError.Network(PickupSource.TAOBAO, e)
        }
        cookie.store(resp.setCookies)
        return resp
    }

    suspend fun sendSms(phone: String) {
        openLoginPage()
        val resp = httpPost(
            SEND_SMS_URL,
            commonFields() + listOf(
                "phoneCode" to "86",
                "loginId" to phone,
                "loginId2" to "",
                "countryCode" to "CN",
                "codeLength" to "4",
            ),
            referer = LOGIN_PAGE,
        )
        val body = resp.body
        val json = parseJsonObjectOrNull(body)
        val token = json?.str("smsToken") ?: Regex("\"smsToken\"\\s*:\\s*\"([^\"]+)\"").find(body)?.groupValues?.getOrNull(1)
        if (token.isNullOrBlank()) {
            val title = json?.str("titleMsg")
                ?: Regex("\"titleMsg\"\\s*:\\s*\"([^\"]+)\"").find(body)?.groupValues?.getOrNull(1)
            throw PickupError.Parse(PickupSource.TAOBAO, "发送验证码失败：${title ?: body.take(100)}")
        }
        smsToken = token
        smsPhone = phone
    }

    suspend fun login(phone: String, code: String): PickupCredential {
        if (!Regex("^\\d{4}$").matches(code.trim())) {
            throw PickupError.Parse(PickupSource.TAOBAO, "验证码须为 4 位数字（codeLength=4）")
        }
        val token = smsToken ?: throw PickupError.Parse(PickupSource.TAOBAO, "smsToken 缺失：sendSmsCode 未执行或会话已丢失")
        if (smsPhone != null && smsPhone != phone) {
            throw PickupError.Parse(PickupSource.TAOBAO, "手机号与发送验证码时不一致，请重新获取验证码")
        }
        val resp = httpPost(
            LOGIN_URL,
            commonFields() + listOf(
                "loginId" to phone,
                "loginId2" to "",
                "phoneCode" to "86",
                "countryCode" to "CN",
                "smsCode" to code.trim(),
                "smsToken" to token,
                "keepLogin" to "false",
                "contextToken" to "",
            ),
            referer = LOGIN_PAGE,
        )
        val body = resp.body
        val json = parseJsonObjectOrNull(body)
        val loginResult = json?.str("loginResult")
            ?: Regex("\"loginResult\"\\s*:\\s*\"([^\"]+)\"").find(body)?.groupValues?.getOrNull(1)
        val hasError = Regex("\"hasError\"\\s*:\\s*(true|false)").find(body)?.groupValues?.getOrNull(1)?.toBoolean()
            ?: false
        // 与上游一致：只有 loginResult 明确非 success 且 hasError 也不为 false 时才直接按"被拒"处理；
        // hasError=false 的业务失败（如“验证码错误”）通过下方 titleMsg 给出准确原因。
        if (loginResult != "success" && hasError) {
            val title = json?.str("titleMsg")
                ?: Regex("\"titleMsg\"\\s*:\\s*\"([^\"]+)\"").find(body)?.groupValues?.getOrNull(1)
                ?: body.take(160)
            throw PickupError.Parse(
                PickupSource.TAOBAO,
                "登录被拒（loginResult=${loginResult ?: "-"} hasError=$hasError）：$title",
            )
        }
        val redirect = json?.str("redirectUrl")
            ?: Regex("\"redirectUrl\"\\s*:\\s*\"([^\"]+)\"").find(body)?.groupValues?.getOrNull(1)
        if (!redirect.isNullOrBlank()) {
            val url = redirect.replace("\\/", "/")
            if (url.contains("multiAccountSelect.htm")) {
                throw PickupError.LoginFailed("该手机号存在多个淘宝账号，请先在淘宝 App 选择默认账号后重试")
            }
            if (url.startsWith("http")) runCatching { httpGet(url, LOGIN_PAGE) }
        }
        val titleMsg = Regex("\"titleMsg\"\\s*:\\s*\"([^\"]+)\"").find(body)?.groupValues?.getOrNull(1)
        if (!titleMsg.isNullOrBlank()) {
            throw PickupError.Parse(PickupSource.TAOBAO, "登录失败：$titleMsg")
        }
        if (cookie.get("unb").isNullOrBlank()) {
            runCatching { httpGet("https://h5.m.taobao.com/mlapp/olist.html", LOGIN_PAGE) }
        }
        val unb = cookie.get("unb").orEmpty()
        val cookie2 = cookie.get("cookie2").orEmpty()
        if (unb.isBlank() || cookie2.isBlank()) {
            throw PickupError.Parse(
                PickupSource.TAOBAO,
                "登录响应成功但 Cookie 缺 cookie2/unb 登录态 | cookies=${cookie.header().take(160)} | body=${body.take(300)}",
            )
        }
        smsToken = null
        val extra = LinkedHashMap<String, String>()
        extra["unb"] = unb
        extra["nick"] = cookie.get("tracknick") ?: cookie.get("_nk_").orEmpty()
        cookie.writeTo(extra)
        return PickupCredential(
            source = PickupSource.TAOBAO,
            token = cookie.header(),
            extra = extra,
            capturedAt = System.currentTimeMillis(),
        )
    }

    companion object {
        const val TB_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/142.0.0.0 Safari/537.36"
        const val LOGIN_UA = "Mozilla/5.0 (Linux; Android 6.0; Nexus 5 Build/MRA58N) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
        private const val LOGIN_PAGE = "https://login.m.taobao.com/havanaone/login/login.htm?bizEntrance=taobao_h5&bizName=taobao&loginFrom=wap_tb"
        private const val SEND_SMS_URL = "https://login.m.taobao.com/havanaone/loginLegacy/sms/sendSms.do?bizEntrance=taobao_h5&bizName=taobao"
        private const val LOGIN_URL = "https://login.m.taobao.com/havanaone/loginLegacy/sms/login.do?bizEntrance=taobao_h5&bizName=taobao"
    }
}
