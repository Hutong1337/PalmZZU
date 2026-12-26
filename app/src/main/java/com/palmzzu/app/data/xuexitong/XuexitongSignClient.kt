package com.palmzzu.app.data.xuexitong

import com.palmzzu.app.domain.xuexitong.AttendStatus
import com.palmzzu.app.domain.xuexitong.SignActiveInfo
import com.palmzzu.app.domain.xuexitong.SignActivity
import com.palmzzu.app.domain.xuexitong.SignCourse
import com.palmzzu.app.domain.xuexitong.SignFetchResult
import com.palmzzu.app.domain.xuexitong.SignKind
import com.palmzzu.app.domain.xuexitong.SignReply
import com.palmzzu.app.domain.xuexitong.XuexitongCoordinates
import com.palmzzu.app.domain.xuexitong.XuexitongSignRules
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 定位签到客户端的测试替身接口（仓库层依赖它，单测可换成假实现）。
 *
 * 所有方法都是 `suspend`：网络调用内部切 `Dispatchers.IO`；解析结果用
 * [SignFetchResult] 分类（Ok / NeedLogin / Ended / NetworkError / ParseFailed /
 * Rejected / RateLimited），调用方据此决定是否标记会话失效或停止。
 */
interface XuexitongSignGateway {
    suspend fun fetchCourses(cookies: String): SignFetchResult<List<SignCourse>>
    suspend fun fetchActiveInfo(cookies: String, activeId: String): SignFetchResult<SignActiveInfo>
    suspend fun fetchActiveList(
        cookies: String,
        courseId: String,
        classId: String,
    ): SignFetchResult<List<SignActivity>>

    /** 查询个人考勤状态（`getAttendInfo`），只读。 */
    suspend fun fetchAttendStatus(cookies: String, activeId: String): SignFetchResult<AttendStatus>

    /** 把最终提交的 BD-09 坐标反地理编码为街道地址（请求腾讯地图，不带学习通 Cookie）。 */
    suspend fun reverseGeocodeAddress(latitude: String, longitude: String): SignFetchResult<String>

    suspend fun preSign(
        cookies: String,
        uid: String,
        courseId: String,
        classId: String,
        activeId: String,
    ): SignFetchResult<String>

    suspend fun runAntiCheat(cookies: String, uid: String, activeId: String): SignFetchResult<String>

    suspend fun submitSign(
        cookies: String,
        uid: String,
        fid: String,
        courseId: String,
        classId: String,
        activeId: String,
        kind: SignKind,
        address: String,
        latitude: String,
        longitude: String,
        name: String = "",
    ): SignFetchResult<SignReply>
}

/**
 * 学习通定位签到 HTTP 客户端。
 *
 * 协议入口与参考项目 `XxtSignApi` 对齐，遵守 PalmZZU 的分层与网络约束：
 * - 复用 `HttpClients.xuexitong`（无 CookieJar、`followRedirects=false`、300ms/主机限速、
 *   debug 下 SafeLog 只打 method/path）；每个请求显式带 `Cookie`、`User-Agent`、`Accept`、
 *   `Referer`（HeaderInterceptor 只补默认值，不覆盖显式 UA）；
 * - 3xx 用 [XuexitongClient.isLoginLocation] 判会话失效，不把 Cookie 带去别的域；
 * - 只读请求（课程 / 签到要求 / 活动列表）网络异常最多重试 1 次；
 *   预签到、反作弊上报链、签到提交**都不自动重试**（仅按协议要求：带中文 `name` 被 WAF
 *   拦成整页 HTML 时去掉 `name` 重试一次）；
 * - 限流文案「您已被限制访问」命中立即停止并返回 [SignFetchResult.RateLimited]。
 */
class XuexitongSignClient(
    private val client: OkHttpClient,
    private val submitDelayMs: Long = DEFAULT_SUBMIT_DELAY_MS,
    private val locationRsaPublicKeyB64: String = XuexitongSignRules.LOCATION_RSA_PUBLIC_KEY_B64,
) : XuexitongSignGateway {

    private data class RawReply(
        val code: Int,
        val body: String,
        val location: String?,
        val error: String?,
        val setCookies: List<String> = emptyList(),
    )

    /** 原生设备鉴权会话：合并 Set-Cookie 后的会话 Cookie + 服务端下发的 cid/sc 与明文姓名。 */
    private data class NativeSession(
        val cookies: String,
        val cid: String,
        val sc: String,
        val name: String,
    )

    private val nativeSessions = ConcurrentHashMap<String, NativeSession>()
    private val nativeDeviceId: String = UUID.randomUUID().toString().replace("-", "")
    private val nativeUniqueId: String = UUID.randomUUID().toString().replace("-", "")
    private val nativeUa: String by lazy { XuexitongSignRules.nativeUserAgent(nativeUniqueId) }

    private data class SignReplyRaw(
        val body: String,
        val isHtml: Boolean,
    )

    // ───────────────────────── 只读接口 ─────────────────────────

    override suspend fun fetchCourses(cookies: String): SignFetchResult<List<SignCourse>> {
        if (cookies.isBlank()) return SignFetchResult.NeedLogin("还没有学习通会话")
        val request = baseRequest(
            url = XuexitongSignRules.coursesUrl(),
            cookies = cookies,
            ua = XuexitongSignRules.WEB_UA,
            referer = XuexitongSignRules.MOOC_REFERER,
        )
        val reply = execute(request, retryReadOnly = true)
        failureOf(reply)?.let { return it }
        val body = reply.body
        if (XuexitongSignRules.isRateLimitedText(body)) {
            return SignFetchResult.RateLimited(RATE_LIMIT_MESSAGE)
        }
        if (XuexitongSignRules.looksLikeHtml(body)) {
            return if (XuexitongParser.isLoginText(body)) {
                SignFetchResult.NeedLogin("课程列表跳到了登录页，登录可能已失效")
            } else {
                SignFetchResult.ParseFailed("课程列表回了网页（可能被风控拦截）")
            }
        }
        return when (val parsed = XuexitongSignRules.parseCourses(body)) {
            is com.palmzzu.app.domain.xuexitong.CourseParseResult.Ok -> SignFetchResult.Ok(parsed.courses)
            is com.palmzzu.app.domain.xuexitong.CourseParseResult.NeedLogin -> SignFetchResult.NeedLogin(parsed.message)
            is com.palmzzu.app.domain.xuexitong.CourseParseResult.ParseFailed -> SignFetchResult.ParseFailed(parsed.reason)
        }
    }

    override suspend fun fetchActiveInfo(
        cookies: String,
        activeId: String,
    ): SignFetchResult<SignActiveInfo> {
        if (cookies.isBlank()) return SignFetchResult.NeedLogin("还没有学习通会话")
        val id = XuexitongSignRules.parseManualInput(activeId).activeId
        if (id.isBlank()) return SignFetchResult.Rejected("活动 ID 需要是数字，或含 activeId= 的分享链接")
        val reply = execute(
            baseRequest(XuexitongSignRules.activeInfoUrl(id), cookies),
            retryReadOnly = true,
        )
        failureOf(reply)?.let { return it }
        val body = reply.body
        if (XuexitongSignRules.isRateLimitedText(body)) {
            return SignFetchResult.RateLimited(RATE_LIMIT_MESSAGE)
        }
        if (XuexitongSignRules.looksLikeHtml(body)) {
            return if (XuexitongParser.isLoginText(body)) {
                SignFetchResult.NeedLogin("签到要求跳到了登录页，登录可能已失效")
            } else {
                SignFetchResult.ParseFailed("签到要求回了网页（可能被风控拦截）")
            }
        }
        val info = XuexitongSignRules.parseActiveInfo(body)
            ?: return SignFetchResult.ParseFailed("签到要求回包不是 JSON（可能接口变了）")
        return SignFetchResult.Ok(info)
    }

    /**
     * 活动列表（两路对照入口）：
     * ① `/v2/apis/active/student/activelist`（原生 UA）；条数为 0 或失败时才走
     * ② `/ppt/activeAPI/taskactivelist`（必须 iOS UA）。返回前只保留签到类活动。
     */
    override suspend fun fetchActiveList(
        cookies: String,
        courseId: String,
        classId: String,
    ): SignFetchResult<List<SignActivity>> {
        if (cookies.isBlank()) return SignFetchResult.NeedLogin("还没有学习通会话")
        val cid = courseId.trim()
        val clid = classId.trim()
        if (cid.isEmpty() || !cid.all { it.isDigit() } || clid.isEmpty() || !clid.all { it.isDigit() }) {
            return SignFetchResult.Rejected("课程 ID / 班级 ID 需要是数字")
        }
        val ts = System.currentTimeMillis()
        val first = execute(
            baseRequest(XuexitongSignRules.activeListUrl1(cid, clid, ts), cookies, XuexitongSignRules.NATIVE_UA),
            retryReadOnly = true,
        )
        var firstFailure: String? = null
        var firstValidEmpty = false
        when (val classified = classifyReadable(first, "活动列表①", cid, clid)) {
            is Readable.Ok -> {
                // 原始条数 > 0 就说明第一条路有数据：哪怕过滤后没有签到活动，也不再打第二条路
                if (classified.activities.isNotEmpty() || classified.rawCount > 0) {
                    return SignFetchResult.Ok(classified.activities)
                }
                firstValidEmpty = true
            }
            is Readable.Stop -> return classified.result
            is Readable.Failed -> firstFailure = classified.message
        }

        // ① 没拿到活动 → 换第二条路（iOS UA）
        val second = execute(
            baseRequest(XuexitongSignRules.activeListUrl2(cid, clid, ts), cookies, XuexitongSignRules.IOS_UA),
            retryReadOnly = true,
        )
        return when (val classified = classifyReadable(second, "活动列表②", cid, clid)) {
            is Readable.Ok -> SignFetchResult.Ok(classified.activities)
            is Readable.Stop -> classified.result
            is Readable.Failed -> {
                if (firstValidEmpty) {
                    SignFetchResult.Ok(emptyList())
                } else {
                    SignFetchResult.ParseFailed(
                        "两条活动列表接口都没成功：① ${firstFailure ?: "无回包"}；② ${classified.message}",
                    )
                }
            }
        }
    }

    override suspend fun fetchAttendStatus(cookies: String, activeId: String): SignFetchResult<AttendStatus> {
        if (cookies.isBlank()) return SignFetchResult.NeedLogin("还没有学习通会话")
        val id = XuexitongSignRules.parseManualInput(activeId).activeId
        if (id.isBlank()) return SignFetchResult.Rejected("活动 ID 需要是数字")
        val reply = execute(
            baseRequest(XuexitongSignRules.attendInfoUrl(id), cookies, XuexitongSignRules.NATIVE_UA),
            retryReadOnly = true,
        )
        failureOf(reply)?.let { return it }
        val body = reply.body
        if (XuexitongSignRules.isRateLimitedText(body)) {
            return SignFetchResult.RateLimited(RATE_LIMIT_MESSAGE)
        }
        if (XuexitongSignRules.looksLikeHtml(body)) {
            return if (XuexitongParser.isLoginText(body)) {
                SignFetchResult.NeedLogin("考勤状态跳到了登录页，登录可能已失效")
            } else {
                SignFetchResult.ParseFailed("考勤状态回了网页（可能被风控拦截）")
            }
        }
        if (XuexitongSignRules.isLoggedOutReply(body)) {
            return SignFetchResult.NeedLogin("考勤状态接口提示未登录，登录可能已失效")
        }
        val status = XuexitongSignRules.parseAttendStatus(body)
            ?: return SignFetchResult.ParseFailed("考勤状态回包格式无法识别")
        return SignFetchResult.Ok(status)
    }

    override suspend fun reverseGeocodeAddress(
        latitude: String,
        longitude: String,
    ): SignFetchResult<String> {
        val lat = latitude.trim().toDoubleOrNull() ?: return SignFetchResult.Rejected("纬度不是有效数字")
        val lon = longitude.trim().toDoubleOrNull() ?: return SignFetchResult.Rejected("经度不是有效数字")
        val (gLat, gLon) = XuexitongCoordinates.bd09ToGcj02(lat, lon)
        val req = Request.Builder()
            .url(XuexitongSignRules.tencentGeocoderUrl(gLat, gLon))
            .get()
            .header("User-Agent", XuexitongSignRules.WEB_UA)
            .header("Accept", "application/json")
            .build()
        val reply = execute(req, retryReadOnly = true)
        if (reply.error != null) return SignFetchResult.NetworkError("地址解析网络异常（${reply.error}）")
        if (reply.code !in 200..299) return SignFetchResult.NetworkError("地址解析服务返回 HTTP ${reply.code}")
        val address = XuexitongSignRules.parseTencentReverseAddress(reply.body)
        if (address != null) return SignFetchResult.Ok(address)
        val reason = XuexitongSignRules.parseTencentGeocoderError(reply.body)
            ?: "未返回有效街道地址"
        return SignFetchResult.ParseFailed("地址解析失败：$reason")
    }

    private sealed interface Readable {
        /** [rawCount] 是回包里原始活动条数（0 表示列表为空，才允许切第二条通道）。 */
        data class Ok(val activities: List<SignActivity>, val rawCount: Int) : Readable
        data class Stop(val result: SignFetchResult<Nothing>) : Readable
        data class Failed(val message: String) : Readable
    }

    private fun classifyReadable(
        reply: RawReply,
        label: String,
        courseId: String,
        classId: String,
    ): Readable {
        if (reply.error != null) return Readable.Failed("网络异常（${reply.error}）")
        if (reply.code == 401 || reply.code == 403) {
            return Readable.Stop(SignFetchResult.NeedLogin("$label 返回 HTTP ${reply.code}，登录可能已失效"))
        }
        if (reply.code in 300..399) {
            return if (XuexitongClient.isLoginLocation(reply.location)) {
                Readable.Stop(SignFetchResult.NeedLogin("$label 跳转到登录页（HTTP ${reply.code}）"))
            } else {
                Readable.Failed("HTTP ${reply.code} 重定向")
            }
        }
        if (reply.code !in 200..299) return Readable.Failed("HTTP ${reply.code}")
        val body = reply.body
        if (XuexitongSignRules.isRateLimitedText(body)) {
            return Readable.Stop(SignFetchResult.RateLimited(RATE_LIMIT_MESSAGE))
        }
        if (XuexitongSignRules.looksLikeHtml(body)) {
            return if (XuexitongParser.isLoginText(body)) {
                Readable.Stop(SignFetchResult.NeedLogin("$label 跳到了登录页，登录可能已失效"))
            } else {
                Readable.Failed("$label 回了网页（可能被风控拦截）")
            }
        }
        val count = XuexitongSignRules.countActivities(body)
        if (count <= 0) {
            // 结构完整但列表为空：算「这条通道正常但没活动」，换下一条路试
            return Readable.Ok(emptyList(), rawCount = 0)
        }
        val all = XuexitongSignRules.parseActivities(body, courseId, classId)
        return Readable.Ok(XuexitongSignRules.signInActivities(all), rawCount = count)
    }

    // ───────────────────────── 预签到 ─────────────────────────

    /**
     * 预签到：先打 PC 入口（能识别「已结束 / 不在签到时间」）；
     * PC 网络/非 2xx/非登录 3xx 失败时兜底老入口 `/newsign/preSign`。
     */
    /**
     * 预签到（不阻断式）：
     * 1) 尽力刷新原生设备鉴权会话（`userLogin4Uname` 换 cid/sc 并合并 Set-Cookie）；
     * 2) 只打手机端 `/newsign/preSign`（不再打 PC 电脑端入口 `pcStuSignController`，位置签到在该入口固定回「请用手机App签到」HTML）；
     * 3) 预签阶段绝不因 HTML/页面文案判「已结束」：实测正常时段结束后 PC/legacy 页在迟到宽限期内也显示「签到已结束」，
     *    提前拦截会把仍可签的活动误杀（2026-12-23 实机教训）。最终是否已结束一律由 `submitSign` 提交回包裁定。
     */
    override suspend fun preSign(
        cookies: String,
        uid: String,
        courseId: String,
        classId: String,
        activeId: String,
    ): SignFetchResult<String> {
        if (cookies.isBlank()) return SignFetchResult.NeedLogin("还没有学习通会话")
        val id = XuexitongSignRules.parseManualInput(activeId).activeId
        if (id.isBlank()) return SignFetchResult.Rejected("活动 ID 需要是数字，或含 activeId= 的分享链接")

        ensureNativeSession(cookies)
        val sessionCookies = nativeSessions[cookies]?.cookies ?: cookies
        val reply = execute(
            baseRequest(
                XuexitongSignRules.preSignLegacyUrl(courseId, classId, id, uid),
                sessionCookies,
                ua = nativeUa,
            ),
            retryReadOnly = true,
        )
        if (reply.error != null) return SignFetchResult.NetworkError("网络异常（${reply.error}）")
        if (reply.code == 401 || reply.code == 403) {
            return SignFetchResult.NeedLogin("预签到返回 HTTP ${reply.code}，登录可能已失效")
        }
        if (reply.code in 300..399 && XuexitongClient.isLoginLocation(reply.location)) {
            return SignFetchResult.NeedLogin("预签到跳转到登录页（HTTP ${reply.code}）")
        }
        val body = reply.body
        if (XuexitongSignRules.isRateLimitedText(body)) {
            return SignFetchResult.RateLimited(RATE_LIMIT_MESSAGE)
        }
        if (!XuexitongSignRules.looksLikeHtml(body) &&
            (XuexitongSignRules.isPreSignLoginText(body) || XuexitongSignRules.isLoggedOutReply(body))
        ) {
            return SignFetchResult.NeedLogin("预签到说没登录（服务器原话：「${body.trim().take(80)}」）")
        }
        if (XuexitongSignRules.looksLikeHtml(body) && XuexitongParser.isLoginText(body)) {
            return SignFetchResult.NeedLogin("预签到跳到了登录页，登录可能已失效")
        }
        return SignFetchResult.Ok("预签到已请求")
    }

    /**
     * 用当前 Cookie 换取原生设备鉴权参数（cid/sc）并同步设备绑定的 Set-Cookie。
     * 缓存以原始 Cookie 为 key；拉取失败返回 null（调用方决定是否允许继续，绝不伪造 cid/sc）。
     */
    private suspend fun ensureNativeSession(rawCookies: String): NativeSession? {
        nativeSessions[rawCookies]?.let { return it }
        val deviceInfo = XuexitongSignRules.buildDeviceInfoJson(nativeDeviceId, System.currentTimeMillis())
        val enc = runCatching { XuexitongSignRules.rsaEncryptChunksBase64(deviceInfo, locationRsaPublicKeyB64) }.getOrNull() ?: return null
        val body = FormBody.Builder().add("data", enc).build()
        val req = Request.Builder()
            .url(XuexitongSignRules.URL_USER_LOGIN_4U)
            .post(body)
            .header("User-Agent", nativeUa)
            .header("Cookie", rawCookies)
            .header("Accept-Language", "zh_CN")
            .header("Referer", XuexitongSignRules.HOST + "/")
            .build()
        val reply = execute(req, retryReadOnly = true)
        if (reply.error != null || reply.code !in 200..299) return null
        val parsed = XuexitongSignRules.parseNativeSession(reply.body, locationRsaPublicKeyB64) ?: return null
        val mergedCookies = XuexitongSignRules.mergeSetCookies(rawCookies, reply.setCookies)
        val session = NativeSession(
            cookies = mergedCookies,
            cid = parsed.first,
            sc = parsed.second,
            name = parsed.third,
        )
        nativeSessions[rawCookies] = session
        return session
    }

    // ───────────────────────── 反作弊上报链 ─────────────────────────

    /**
     * 反作弊上报链：`analysis` 拿 code → `analysis2` 交回去 → 等 [submitDelayMs]。
     * 网络/解析失败不阻断签到（返回 Ok 说明文字）；但跳登录页判 NeedLogin、
     * 限流文案命中判 RateLimited，由仓库层立即停止后续请求。
     */
    override suspend fun runAntiCheat(
        cookies: String,
        uid: String,
        activeId: String,
    ): SignFetchResult<String> {
        val id = activeId.trim()
        val sessionCookies = nativeSessions[cookies]?.cookies ?: cookies
        val analysis = execute(baseRequest(XuexitongSignRules.analysisUrl(id), sessionCookies, ua = nativeUa), retryReadOnly = false)
        stopOf(analysis, "反作弊上报")?.let { return it }
        if (analysis.error != null || analysis.code !in 200..299) {
            return SignFetchResult.Ok("analysis 没跑到（${analysis.error ?: "HTTP ${analysis.code}"}）")
        }
        if (XuexitongSignRules.isRateLimitedText(analysis.body)) {
            return SignFetchResult.RateLimited(RATE_LIMIT_MESSAGE)
        }
        val code = XuexitongSignRules.codeOfAnalysis(analysis.body)
        if (code.isBlank()) return SignFetchResult.Ok("analysis 回包里没有 code")

        val ack = execute(baseRequest(XuexitongSignRules.analysis2Url(code), sessionCookies, ua = nativeUa), retryReadOnly = false)
        stopOf(ack, "反作弊上报")?.let { return it }
        if (ack.error != null || ack.code !in 200..299) {
            return SignFetchResult.Ok("analysis2 没跑到（${ack.error ?: "HTTP ${ack.code}"}）")
        }
        if (XuexitongSignRules.isRateLimitedText(ack.body)) {
            return SignFetchResult.RateLimited(RATE_LIMIT_MESSAGE)
        }
        if (submitDelayMs > 0) delay(submitDelayMs)
        return SignFetchResult.Ok("code 已上报")
    }

    /** 只拦「会话失效」与「限流」两类，供不阻断主流程的上报链使用。 */
    private fun stopOf(reply: RawReply, label: String): SignFetchResult<Nothing>? {
        if (reply.code == 401 || reply.code == 403) {
            return SignFetchResult.NeedLogin("$label 返回 HTTP ${reply.code}，登录可能已失效")
        }
        if (reply.code in 300..399 && XuexitongClient.isLoginLocation(reply.location)) {
            return SignFetchResult.NeedLogin("$label 跳转到登录页（HTTP ${reply.code}）")
        }
        if (reply.error == null && XuexitongSignRules.isRateLimitedText(reply.body)) {
            return SignFetchResult.RateLimited(RATE_LIMIT_MESSAGE)
        }
        return null
    }

    // ───────────────────────── 签到提交 ─────────────────────────

    override suspend fun submitSign(
        cookies: String,
        uid: String,
        fid: String,
        courseId: String,
        classId: String,
        activeId: String,
        kind: SignKind,
        address: String,
        latitude: String,
        longitude: String,
        name: String,
    ): SignFetchResult<SignReply> {
        if (cookies.isBlank()) return SignFetchResult.NeedLogin("还没有学习通会话")
        val invalid = XuexitongSignRules.validateSignInput(activeId, courseId, classId, kind, latitude, longitude)
        if (invalid != null) return SignFetchResult.Rejected(invalid)
        if (fid.isBlank()) return SignFetchResult.Rejected("签到会话缺少 fid，请到作业系统重新登录学习通")
        val id = XuexitongSignRules.parseManualInput(activeId).activeId
        if (kind == SignKind.LOCATION_SUBMIT) {
            return submitLocationSignPost(cookies, uid, courseId, id, address, latitude, longitude, name)
        }

        fun urlWith(nameValue: String): String = XuexitongSignRules.signUrl(
            activeId = id,
            uid = uid,
            courseId = courseId.trim(),
            classId = classId.trim(),
            kind = kind,
            address = XuexitongSignRules.normalizeAddress(address),
            latitude = latitude.trim(),
            longitude = longitude.trim(),
            fid = fid.trim(),
            name = nameValue,
        )

        var reply = submitOnce(urlWith(name), cookies)
        // 带中文 name 时个别网络会被 WAF 拦成整页 HTML：去掉 name 再试一次
        if (reply is SignFetchResult.Ok && reply.data.isHtml && name.isNotBlank()) {
            val again = submitOnce(urlWith(""), cookies)
            if (again is SignFetchResult.Ok && !again.data.isHtml) reply = again
            else if (again !is SignFetchResult.Ok) reply = again
        }
        return when (reply) {
            is SignFetchResult.Ok -> {
                val raw = reply.data
                if (raw.isHtml) {
                    if (XuexitongParser.isLoginText(raw.body)) {
                        SignFetchResult.NeedLogin("签到接口回了登录页，登录可能已失效")
                    } else {
                        SignFetchResult.ParseFailed("签到接口回了网页（可能触发风控），这次没签到")
                    }
                } else {
                    SignFetchResult.Ok(XuexitongSignRules.parseSignReply(raw.body))
                }
            }
            is SignFetchResult.NeedLogin -> reply
            is SignFetchResult.Ended -> reply
            is SignFetchResult.NetworkError -> reply
            is SignFetchResult.ParseFailed -> reply
            is SignFetchResult.Rejected -> reply
            is SignFetchResult.RateLimited -> reply
        }
    }

    /**
     * 位置签到原生 POST 提交（与已实机 Cookie 实测打通防伪鉴权的链路一致）：
     * - 使用 `ensureNativeSession` 提供的合并后 Cookie、明文姓名、`cid`/`sc`；
     * - 经纬度统一 6 位小数（BD-09），表单值与 `locationResult` JSON 及 `signToken` 签名串使用同一字面量；
     * - `fid=0`、`deviceCode` AES 加密、`vpProbability=-1`，附 `locationResult`；
     * - 非幂等写请求绝不自动重试；最终是否已结束以服务器回包文本为准。
     */
    private suspend fun submitLocationSignPost(
        cookies: String,
        uid: String,
        courseId: String,
        activeId: String,
        address: String,
        latitude: String,
        longitude: String,
        name: String,
    ): SignFetchResult<SignReply> {
        val session = ensureNativeSession(cookies)
            ?: return SignFetchResult.ParseFailed("原生设备防伪参数获取失败，本次未提交签到（请确认学习通登录态与网络后重试）")
        val latD = latitude.trim().toDoubleOrNull() ?: return SignFetchResult.Rejected("位置签到缺少有效纬度")
        val lonD = longitude.trim().toDoubleOrNull() ?: return SignFetchResult.Rejected("位置签到缺少有效经度")
        val latText = XuexitongSignRules.sixDecimal(latD)
        val lonText = XuexitongSignRules.sixDecimal(lonD)
        val addr = XuexitongSignRules.normalizeAddress(address)
        val ts = System.currentTimeMillis().toString()
        val locResult = XuexitongSignRules.buildLocationResult(session.cid, ts, latText, lonText, addr, session.sc)
        val realName = session.name.ifBlank { name.trim() }

        val form = FormBody.Builder()
            .add("name", realName)
            .add("address", addr)
            .add("activeId", activeId)
            .add("courseId", courseId.trim())
            .add("uid", uid.trim())
            .add("clientip", "")
            .add("latitude", latText)
            .add("longitude", lonText)
            .add("fid", "0")
            .add("appType", "15")
            .add("ifTiJiao", "1")
            .add("deviceCode", XuexitongSignRules.deviceCodeBase64())
            .add("vpProbability", "-1")
            .add("vpStrategy", "")
            .add("currentFaceId", "")
            .add("ifCFP", "0")
            .add("faceEnc", "")
            .add("locationResult", locResult)
            .build()

        val req = Request.Builder()
            .url(XuexitongSignRules.URL_STU_SIGN_POST)
            .post(form)
            .header("User-Agent", nativeUa)
            .header("Cookie", session.cookies)
            .header("Accept-Language", "zh_CN")
            .header("Referer", XuexitongSignRules.locationSignReferer(activeId))
            .build()

        val reply = execute(req, retryReadOnly = false)
        failureOf(reply)?.let { return it }
        val body = reply.body
        val t = body.trim()
        if (XuexitongSignRules.isRateLimitedText(body)) {
            return SignFetchResult.RateLimited(RATE_LIMIT_MESSAGE)
        }
        if (XuexitongSignRules.isLoggedOutReply(body)) {
            return SignFetchResult.NeedLogin("签到接口说没登录（服务器原话：「${t.take(60)}」）")
        }
        if (XuexitongSignRules.looksLikeHtml(body)) {
            return if (XuexitongParser.isLoginText(body)) {
                SignFetchResult.NeedLogin("签到接口回了登录页，登录可能已失效")
            } else {
                SignFetchResult.ParseFailed("签到接口回了网页（可能触发风控），这次没签到")
            }
        }
        if (XuexitongSignRules.isEndedText(t) ||
            t == "success2" ||
            t.contains("已过教师设置的截止时间") ||
            t.contains("超过教师设置的截止时间")
        ) {
            return SignFetchResult.Ended("服务器返回：${t.take(80)}")
        }
        if (t.startsWith("locationAuthError")) {
            return SignFetchResult.Rejected("位置防伪鉴权未通过（${t.take(40)}），请到作业系统重新登录学习通后再试")
        }
        return SignFetchResult.Ok(XuexitongSignRules.parseSignReply(body))
    }

    /** 只发一次签到请求（不做任何自动重试）。 */
    private suspend fun submitOnce(url: String, cookies: String): SignFetchResult<SignReplyRaw> {
        val reply = execute(baseRequest(url, cookies), retryReadOnly = false)
        failureOf(reply)?.let { return it }
        val body = reply.body
        if (XuexitongSignRules.isRateLimitedText(body)) {
            return SignFetchResult.RateLimited(RATE_LIMIT_MESSAGE)
        }
        if (XuexitongSignRules.isLoggedOutReply(body)) {
            return SignFetchResult.NeedLogin("签到接口说没登录（服务器原话：「${body.trim().take(60)}」）")
        }
        if (XuexitongSignRules.looksLikeHtml(body)) {
            return SignFetchResult.Ok(SignReplyRaw(body = body, isHtml = true))
        }
        return SignFetchResult.Ok(SignReplyRaw(body = body, isHtml = false))
    }

    // ───────────────────────── 内部 HTTP 辅助 ─────────────────────────

    private fun baseRequest(
        url: String,
        cookies: String,
        ua: String = XuexitongSignRules.NATIVE_UA,
        referer: String = XuexitongSignRules.HOST + "/",
    ): Request = Request.Builder()
        .url(url)
        .get()
        .header("User-Agent", ua)
        .header("Cookie", cookies)
        .header("Accept", "*/*")
        .header("Referer", referer)
        .build()

    /** 统一 HTTP 失败归类；成功返回 null。3xx 用 [XuexitongClient.isLoginLocation] 判会话失效。 */
    private fun failureOf(reply: RawReply): SignFetchResult<Nothing>? = when {
        reply.error != null -> SignFetchResult.NetworkError("网络异常（${reply.error}）")
        reply.code == 401 || reply.code == 403 ->
            SignFetchResult.NeedLogin("学习通返回 HTTP ${reply.code}，登录可能已失效")
        reply.code in 300..399 -> if (XuexitongClient.isLoginLocation(reply.location)) {
            SignFetchResult.NeedLogin("学习通跳转到登录页（HTTP ${reply.code}）")
        } else {
            SignFetchResult.NetworkError("HTTP ${reply.code} 重定向")
        }
        reply.code !in 200..299 -> SignFetchResult.NetworkError("HTTP ${reply.code}")
        else -> null
    }

    /**
     * 执行单个请求。[retryReadOnly] 为 true 时，仅网络异常（IOException）最多重试 1 次；
     * 3xx / 4xx / 5xx 一律不重试。
     */
    private suspend fun execute(request: Request, retryReadOnly: Boolean): RawReply =
        withContext(Dispatchers.IO) {
            var attempts = 0
            var reply: RawReply? = null
            while (reply == null) {
                reply = try {
                    client.newCall(request).execute().use { resp ->
                        RawReply(
                            code = resp.code,
                            body = resp.body?.string().orEmpty(),
                            location = resp.header("Location"),
                            error = null,
                            setCookies = resp.headers("Set-Cookie"),
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IOException) {
                    if (retryReadOnly && attempts == 0) {
                        attempts++
                        null
                    } else {
                        RawReply(code = -1, body = "", location = null, error = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName)
                    }
                } catch (e: Exception) {
                    RawReply(code = -1, body = "", location = null, error = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName)
                }
            }
            requireNotNull(reply)
        }

    companion object {
        const val DEFAULT_SUBMIT_DELAY_MS = 500L
        const val RATE_LIMIT_MESSAGE = "学习通提示「您已被限制访问」，请稍后再试"
    }
}