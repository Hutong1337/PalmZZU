package com.palmzzu.app.domain.xuexitong

import java.math.BigInteger
import java.net.URLEncoder
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.X509EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlin.math.abs
import kotlin.math.cos
import kotlin.random.Random
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * 学习通定位签到的纯规则（无 Android / OkHttp 依赖，纯 JVM 可单测）。
 *
 * 协议照参考项目 `XxtSignApi` 逐项对齐：
 * 预签到（PC 入口优先、失败兜底 `/newsign/preSign`）→ `analysis` → `analysis2` → 等待 →
 * `pptSign/stuSignajax` → `getAttendInfo` 核对个人考勤状态。所有 URL / 参数拼装、字段容错、
 * 类型推断、结果判定、坐标抖动都在这里；网络与状态由 data 层负责。
 */
object XuexitongSignRules {

    const val HOST = "https://mobilelearn.chaoxing.com"
    const val MOOC_HOST = "https://mooc1-api.chaoxing.com"
    const val MOOC_REFERER = "https://mooc1.chaoxing.com/"

    const val PATH_PRE_SIGN_PC = "/widget/sign/pcStuSignController/preSign"
    const val PATH_PRE_SIGN_LEGACY = "/newsign/preSign"
    const val PATH_ANALYSIS = "/pptSign/analysis"
    const val PATH_ANALYSIS2 = "/pptSign/analysis2"
    const val PATH_STU_SIGN = "/pptSign/stuSignajax"
    const val PATH_ACTIVE_INFO = "/v2/apis/active/getPPTActiveInfo"
    const val PATH_ACTIVE_LIST = "/v2/apis/active/student/activelist"
    const val PATH_ACTIVE_LIST2 = "/ppt/activeAPI/taskactivelist"
    const val PATH_ATTEND_INFO = "/v2/apis/sign/getAttendInfo"
    const val PATH_COURSES = "/mycourse/backclazzdata"

    const val TENCENT_GEOCODER_URL = "https://apis.map.qq.com/ws/geocoder/v1/"
    const val TENCENT_GEOCODER_KEY = "ATDBZ-MQSLT-RHPXA-LXJ6U-KRVS3-THFLM"

    /** 坐标抖动默认半径（米）。页面只给开关，幅度固定此常量（可注入供单测）。 */
    const val JITTER_RADIUS_M = 8.0

    /** 学习通原生 UA（签到接口要求，逐字抄参考实现）。 */
    const val NATIVE_UA = "Mozilla/5.0 (Linux; Android 14; wv) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Version/4.0 Chrome/127.0.6533.103 Mobile Safari/537.36 " +
        "(schild:c3a2f4e8b1d5a6970e8f2c4b6a9d1e37) (device:Pixel 7) " +
        "Language/zh-CN com.ssreader.ChaoXingStudy/ChaoXingStudy_7.0.4_android_phone"

    /** 备用活动列表接口必须带的学习通 iOS UA（逐字抄参考实现）。 */
    const val IOS_UA = "Mozilla/5.0 (iPhone; CPU iPhone OS 16_0_3 like Mac OS X) " +
        "AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148 " +
        "(schild:eaf4fb193ec970c0a9775e2a27b0232b) (device:iPhone11,2) Language/zh-Hans " +
        "com.ssreader.ChaoXingStudy/ChaoXingStudy_3_6.0.2_ios_phone_202209281930_99 " +
        "(@Kalimdor)_1665876591620212942"

    /** 课程列表接口的普通浏览器 UA（参考实现 `XxtApi.UA`）。 */
    const val WEB_UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

    private const val M_PER_DEG = 111_320.0
    private const val MAX_ANALYSIS_CODE_LEN = 64
    private val json = Json { isLenient = true }

    // ───────────────────────── 会话 ─────────────────────────

    /** 从 Cookie 头里取单个 key 的值；找不到 / 空值返回 null。 */
    fun cookieValue(header: String?, key: String): String? {
        if (header.isNullOrBlank()) return null
        for (raw in header.split(';')) {
            val seg = raw.trim()
            val eq = seg.indexOf('=')
            if (eq <= 0) continue
            val k = seg.substring(0, eq).trim()
            if (k != key) continue
            val v = seg.substring(eq + 1).trim()
            if (v.isNotEmpty()) return v
        }
        return null
    }

    /**
     * 签到会话凭据：Cookie 里必须同时有 `_uid`（或 `UID`）与 `fid`。
     * 缺任何一项都返回 null —— 不拿残缺会话去发请求，交给页面引导重登。
     */
    fun signSessionOf(header: String?): XuexitongSignSession? {
        if (header.isNullOrBlank()) return null
        val uid = cookieValue(header, "_uid") ?: cookieValue(header, "UID") ?: return null
        val fid = cookieValue(header, "fid") ?: return null
        return XuexitongSignSession(cookie = header, uid = uid, fid = fid)
    }

    // ───────────────────────── 输入解析与校验 ─────────────────────────

    /** 把 `"null"` / 空白统一当空串（服务端不少字段会回字面 `"null"`）。 */
    fun normalizeFieldValue(raw: String?): String {
        val t = raw?.trim().orEmpty()
        if (t.isEmpty() || t.equals("null", ignoreCase = true)) return ""
        return t
    }

    /** 地址：过滤字面 `"null"` 与首尾空白。 */
    fun normalizeAddress(raw: String?): String = normalizeFieldValue(raw)

    /**
     * 解析手动输入：`activeId` 可接受纯数字或分享链接文本（`activeId=123456` /
     * `activePrimaryId=123456`）；文本里若带 `courseId` / `classId`（或 `clazzid`）一并取出。
     * 认不出 `activeId` 返回空结果 —— **不猜**。
     */
    fun parseManualInput(text: String): ParsedSignTarget {
        val raw = text.trim()
        if (raw.isEmpty()) return ParsedSignTarget()
        val activeId = when {
            raw.all { it.isDigit() } && raw.length >= 4 -> raw
            else -> Regex("""activeId=(\d{4,})""", RegexOption.IGNORE_CASE).find(raw)?.groupValues?.get(1)
                ?: Regex("""activePrimaryId=(\d{4,})""", RegexOption.IGNORE_CASE).find(raw)?.groupValues?.get(1)
                ?: ""
        }
        if (activeId.isEmpty()) return ParsedSignTarget()
        val courseId = Regex("""courseId=(\d+)""", RegexOption.IGNORE_CASE).find(raw)?.groupValues?.get(1).orEmpty()
        val classId = Regex("""(?:classId|clazzid)=(\d+)""", RegexOption.IGNORE_CASE).find(raw)?.groupValues?.get(1).orEmpty()
        return ParsedSignTarget(activeId = activeId, courseId = courseId, classId = classId)
    }

    /**
     * 提交前的纯参数校验：返回 null 表示通过；否则返回一句给人看的原因（零网络请求）。
     * 定位提交要求经纬度可转 double、|lat| ≤ 90、|lon| ≤ 180 且拒绝 (0, 0)；
     * 定位不提交只校验活动 / 课程 / 班级 id。
     */
    fun validateSignInput(
        activeIdInput: String,
        courseIdInput: String,
        classIdInput: String,
        kind: SignKind,
        latitudeInput: String,
        longitudeInput: String,
    ): String? {
        val activeId = parseManualInput(activeIdInput).activeId
        if (activeId.isEmpty()) return "活动 ID 需要是数字，或含 activeId= 的分享链接"
        val courseId = courseIdInput.trim()
        if (courseId.isEmpty() || !courseId.all { it.isDigit() }) {
            return "课程 ID 需要是数字（可先在上方选课程和活动自动带入）"
        }
        val classId = classIdInput.trim()
        if (classId.isEmpty() || !classId.all { it.isDigit() }) {
            return "班级 ID 需要是数字（可先在上方选课程和活动自动带入）"
        }
        if (!kind.isLocation) return unsupportedReason(kind)
        if (kind == SignKind.LOCATION_SUBMIT) {
            val lat = latitudeInput.trim().toDoubleOrNull()
            val lon = longitudeInput.trim().toDoubleOrNull()
            if (lat == null || !lat.isFinite()) return "纬度需要是数字（可点「读取签到要求」自动带入）"
            if (lon == null || !lon.isFinite()) return "经度需要是数字（可点「读取签到要求」自动带入）"
            if (lat < -90.0 || lat > 90.0) return "纬度需要在 -90 到 90 之间"
            if (lon < -180.0 || lon > 180.0) return "经度需要在 -180 到 180 之间"
            if (abs(lat) < 1e-9 && abs(lon) < 1e-9) return "经纬度不能都是 0（坐标无效）"
        }
        return null
    }

    /** 坐标是否可用于定位提交：有限数字、范围合法且不是 (0, 0)。给「保存为常用地点」按钮状态用。 */
    fun isValidCoordinate(latitudeInput: String, longitudeInput: String): Boolean {
        val lat = latitudeInput.trim().toDoubleOrNull() ?: return false
        val lon = longitudeInput.trim().toDoubleOrNull() ?: return false
        if (!lat.isFinite() || !lon.isFinite()) return false
        if (lat < -90.0 || lat > 90.0) return false
        if (lon < -180.0 || lon > 180.0) return false
        if (abs(lat) < 1e-9 && abs(lon) < 1e-9) return false
        return true
    }

    /** 非定位类型的明确提示（只提示、不代签）。 */
    fun unsupportedReason(kind: SignKind): String = when (kind) {
        SignKind.FACE -> "这条是「人脸签到」，需要在学习通 App 里刷脸完成，本页不支持代签。"
        SignKind.QRCODE -> "这条是「二维码签到」，需要在学习通 App 里扫码完成，本页只支持定位签到。"
        else -> "这条是「${kind.label}」，本页只支持定位签到，请在学通 App 里完成。"
    }

    // ───────────────────────── URL / 参数拼装 ─────────────────────────

    private fun q(s: String): String = URLEncoder.encode(s.trim(), "UTF-8")

    /** PC 入口预签到（能识别「已结束」）。 */
    fun preSignPcUrl(activeId: String): String =
        HOST + PATH_PRE_SIGN_PC + "?activeId=" + q(activeId)

    /** 兜底旧入口预签到。 */
    fun preSignLegacyUrl(courseId: String, classId: String, activeId: String, uid: String): String =
        HOST + PATH_PRE_SIGN_LEGACY +
            "?courseId=" + q(courseId) +
            "&classId=" + q(classId) +
            "&activePrimaryId=" + q(activeId) +
            "&general=1&sys=1&ls=1&appType=15&tid=&uid=" + q(uid) + "&ut=s"

    fun analysisUrl(activeId: String): String =
        HOST + PATH_ANALYSIS + "?vs=1&DB_STRATEGY=RANDOM&aid=" + q(activeId)

    fun analysis2Url(code: String): String =
        HOST + PATH_ANALYSIS2 + "?DB_STRATEGY=RANDOM&code=" + q(code)

    /**
     * 签到提交 URL。
     * - [SignKind.LOCATION_SUBMIT]：`address/latitude/longitude/fid/appType=15/ifTiJiao=1`；
     * - [SignKind.LOCATION_NO_SUBMIT]（及其他）：只带 `clientip=`，不报坐标。
     * 基参始终带 `activeId`，非空时带 `uid/courseId/classId/name`。
     */
    fun signUrl(
        activeId: String,
        uid: String = "",
        courseId: String = "",
        classId: String = "",
        kind: SignKind = SignKind.LOCATION_NO_SUBMIT,
        address: String = "",
        latitude: String = "",
        longitude: String = "",
        fid: String = "",
        name: String = "",
    ): String {
        val sb = StringBuilder(HOST + PATH_STU_SIGN)
        sb.append("?activeId=").append(q(activeId))
        if (uid.isNotBlank()) sb.append("&uid=").append(q(uid))
        if (courseId.isNotBlank()) sb.append("&courseId=").append(q(courseId))
        if (classId.isNotBlank()) sb.append("&classId=").append(q(classId))
        if (name.isNotBlank()) sb.append("&name=").append(q(name))
        if (kind == SignKind.LOCATION_SUBMIT) {
            sb.append("&address=").append(q(normalizeAddress(address)))
            sb.append("&latitude=").append(q(latitude))
            sb.append("&longitude=").append(q(longitude))
            sb.append("&fid=").append(q(fid))
            sb.append("&appType=15&ifTiJiao=1")
        } else {
            sb.append("&clientip=")
        }
        return sb.toString()
    }

    fun activeInfoUrl(activeId: String): String =
        HOST + PATH_ACTIVE_INFO + "?activeId=" + q(activeId)

    fun attendInfoUrl(activeId: String): String =
        HOST + PATH_ATTEND_INFO + "?activeId=" + q(activeId)

    /** 腾讯逆地理编码 URL；入参必须是已换算为 GCJ-02 的经纬度。 */
    fun tencentGeocoderUrl(gcjLat: Double, gcjLon: Double): String =
        "$TENCENT_GEOCODER_URL?location=" + q("${sixDecimal(gcjLat)},${sixDecimal(gcjLon)}") +
            "&key=" + q(TENCENT_GEOCODER_KEY) + "&get_poi=0"

    fun activeListUrl1(courseId: String, classId: String, ts: Long): String =
        HOST + PATH_ACTIVE_LIST +
            "?fid=0&courseId=" + q(courseId) +
            "&classId=" + q(classId) +
            "&showNotStartedActive=0&_=" + ts

    fun activeListUrl2(courseId: String, classId: String, ts: Long): String =
        HOST + PATH_ACTIVE_LIST2 +
            "?courseId=" + q(courseId) +
            "&classId=" + q(classId) +
            "&_=" + ts

    fun coursesUrl(): String = MOOC_HOST + PATH_COURSES + "?view=json&rss=1"

    // ───────────────────────── 回包文本判定 ─────────────────────────

    /** `analysis` 回包 JS 里的 32 位 hex code；认不出回空串（不猜）。 */
    fun codeOfAnalysis(js: String): String {
        if (js.isBlank()) return ""
        Regex("""code\s*=\s*'\s*\+?\s*'([0-9A-Za-z]{8,$MAX_ANALYSIS_CODE_LEN})'""")
            .find(js)?.let { return it.groupValues[1] }
        Regex("""code=([0-9A-Za-z]{8,$MAX_ANALYSIS_CODE_LEN})""")
            .find(js)?.let { return it.groupValues[1] }
        return ""
    }

    /** 活动已结束 / 不在签到时间（预签回包里有明说就停）。仅用于纯文本短回包或已剥离脚本的正文。 */
    fun isEndedText(text: String): Boolean =
        text.contains("已结束") || text.contains("不在签到时间")

    /**
     * 预签到 HTML 里的隐藏状态字段：`id="activeStatus" value="1"`（1=进行中，2=已结束）。
     * 属性顺序可能互换，这里同时兼容 `value` 在前 / `id` 在前两种写法。
     */
    fun preSignHtmlStatus(body: String): String? {
        val tag = Regex("""<input\b[^>]*\bid\s*=\s*["']activeStatus["'][^>]*>""", RegexOption.IGNORE_CASE)
            .find(body)?.value
            ?: Regex("""<input\b[^>]*\bvalue\s*=\s*["']\d+["'][^>]*\bid\s*=\s*["']activeStatus["'][^>]*>""", RegexOption.IGNORE_CASE)
                .find(body)?.value
            ?: return null
        return Regex("""\bvalue\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
            .find(tag)?.groupValues?.get(1)?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    /** 剥离 script / style / HTML 注释与标签后的可见文本（避免 JS 注释「学生端已结束」造成误判）。 */
    fun visibleTextOfHtml(body: String): String = body
        .replace(Regex("""<!--[\s\S]*?-->"""), " ")
        .replace(Regex("""<script\b[^>]*>[\s\S]*?</script\s*>""", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("""<style\b[^>]*>[\s\S]*?</style\s*>""", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("""<[^>]+>"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()

    /** 是否是预签到返回的正常「签到」HTML 页（区别于登录页 / 安全验证页）。 */
    fun isPreSignPageHtml(body: String): Boolean {
        if (!looksLikeHtml(body)) return false
        if (preSignHtmlStatus(body) != null) return true
        val title = Regex("""<title[^>]*>([\s\S]*?)</title\s*>""", RegexOption.IGNORE_CASE)
            .find(body)?.groupValues?.get(1)?.trim().orEmpty()
        return title.startsWith("签到") || body.contains("此签到需要手机提供位置信息")
    }

    /** 服务端明确的截止时间 / 结束提示（纯文本短回包或剥离脚本后的可见正文匹配）。 */
    private fun containsEndedPhrase(text: String): Boolean =
        isEndedText(text) ||
            text.contains("已过教师设置的截止时间") ||
            text.contains("超过教师设置的截止时间") ||
            text.contains("超过截止时间")

    /**
     * 预签到回包是否明确「已结束 / 不在签到时间 / 已过截止时间」。
     * 实测 PC 与 legacy 预签到成功均返回 HTTP 200 的签到 HTML 页，页面 JS 注释固定带有
     * 「学生端已结束」字样，必须优先看 `activeStatus`（1 进行中 / 2 已结束），
     * 无 `activeStatus` 时也只匹配剥离 script/style/注释后的可见文本，不能对整页 HTML 裸 contains。
     */
    fun isPreSignEnded(body: String): Boolean {
        if (!looksLikeHtml(body)) return containsEndedPhrase(body)
        val status = preSignHtmlStatus(body)
        if (status != null) return status == "2"
        return containsEndedPhrase(visibleTextOfHtml(body))
    }

    /** 短文本里明说未登录（200 状态码 + 一句中文，不跳 302）。 */
    fun isLoggedOutReply(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty() || t.length > 80) return false
        return listOf("请先登录", "未登录", "未登陆", "用户未登录", "请登录").any { t.contains(it) }
    }

    /** 旧版 `/newsign/preSign` 的未登录话术（正文里出现且总长 < 200）。 */
    fun isPreSignLoginText(text: String): Boolean {
        val t = text.trim()
        return t.length < 200 && Regex("未登录|请登录|请先登录|重新登录").containsMatchIn(t)
    }

    /** 是不是整页 HTML（WAF 拦截页 / 登录页），而不是业务数据。 */
    fun looksLikeHtml(text: String): Boolean {
        val head = text.trimStart().lowercase()
        return head.startsWith("<!doctype") || head.startsWith("<html") ||
            (head.startsWith("<") && head.contains("<head")) || head.contains("<title>")
    }

    /** 限流文案：命中后立即停止后续请求并提示稍后再试。 */
    fun isRateLimitedText(text: String): Boolean =
        text.contains("您已被限制访问") || text.contains("API_ACCESS_BLOCKED")

    /** 签到回包判定：`success2` 是「已过期」，不能靠 contains("success") 误判成成功。 */
    fun parseSignReply(text: String): SignReply {
        val t = text.trim()
        val ok = Regex("""^(?:success|签到成功)[。！!.]?$""", RegexOption.IGNORE_CASE).matches(t) ||
            t.contains("\"status\":true") || t == "1"
        return SignReply(ok = ok, serverText = t)
    }

    // ───────────────────────── 签到要求 / 类型推断 ─────────────────────────

    /**
     * 解析 `getPPTActiveInfo` 的 JSON（kotlinx 容错；缺字段默认值，`"null"` 当空）。
     * 返回 null 表示回包不是 JSON 对象。
     */
    fun parseActiveInfo(body: String): SignActiveInfo? {
        val root = runCatching { json.parseToJsonElement(body.trim()) }.getOrNull() as? JsonObject ?: return null
        val data = (root["data"] as? JsonObject) ?: root

        fun pick(obj: JsonObject, vararg keys: String): String {
            for (k in keys) {
                val e = obj[k] ?: continue
                if (e is JsonNull) continue
                val s = (e as? JsonPrimitive)?.content ?: continue
                val t = normalizeFieldValue(s)
                if (t.isNotEmpty()) return t
            }
            return ""
        }

        val contentElement = data["content"] ?: root["content"]
        val contentJson = when (contentElement) {
            null, is JsonNull -> ""
            is JsonPrimitive -> contentElement.content
            is JsonObject -> contentElement.toString()
            else -> ""
        }
        val contentObj: JsonObject? = when (contentElement) {
            is JsonObject -> contentElement
            is JsonPrimitive -> {
                val raw = normalizeFieldValue(contentElement.content)
                if (raw.startsWith("{")) {
                    runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
                } else {
                    null
                }
            }
            else -> null
        }
        fun pickIn(vararg keys: String): String = contentObj?.let { pick(it, *keys) }.orEmpty()

        return SignActiveInfo(
            signCode = pick(data, "signcode", "signCode", "code")
                .ifBlank { pickIn("signcode", "signCode", "code", "signId") },
            otherId = pick(data, "otherId", "otherid"),
            ifRefreshEwm = pick(data, "ifRefreshEwm", "ifrefreshewm"),
            contentJson = contentJson,
            ifPhoto = pick(data, "ifPhoto", "ifphoto"),
            activeSort = pick(data, "activeSort", "activesort"),
            locationText = pick(data, "locationText", "locationtext", "address", "location")
                .ifBlank { pickIn("locationText", "address", "location") },
            latitude = pick(data, "locationLatitude", "locationlatitude", "latitude", "lat")
                .ifBlank { pickIn("locationLatitude", "latitude", "lat") }
                .takeUnless { it.toDoubleOrNull() == -1.0 }.orEmpty(),
            longitude = pick(data, "locationLongitude", "locationlongitude", "longitude", "lng", "lon")
                .ifBlank { pickIn("locationLongitude", "longitude", "lng", "lon") }
                .takeUnless { it.toDoubleOrNull() == -1.0 }.orEmpty(),
        )
    }

    /**
     * 从 `getPPTActiveInfo` 字段推断签到类型（对齐参考实现）：
     * `otherId` 2 二维码 / 3 手势 / 4 定位提交 / 5 签到码 / 0 看 `ifPhoto`；
     * 认不出再用 `activeSort`（5 人脸、6/7/8 二维码、9 签到码）；
     * 仍认不出但有 `signCode` 当签到码；都没有回 null（不猜）。
     */
    fun inferKind(info: SignActiveInfo): SignKind? {
        val photo = info.ifPhoto.trim().let { it.isNotEmpty() && it != "0" && !it.equals("false", ignoreCase = true) }
        val byOther: SignKind? = when (info.otherId.trim().toIntOrNull()) {
            2 -> SignKind.QRCODE
            3 -> SignKind.GESTURE
            4 -> SignKind.LOCATION_SUBMIT
            5 -> SignKind.CODE
            0 -> if (photo) SignKind.PHOTO_UPLOAD else SignKind.NORMAL
            else -> null
        }
        if (byOther != null) return byOther
        val bySort: SignKind? = when (info.activeSort.trim().toIntOrNull()) {
            5 -> SignKind.FACE
            6, 7, 8 -> SignKind.QRCODE
            9 -> SignKind.CODE
            else -> null
        }
        if (bySort != null) return bySort
        return if (info.signCode.isNotBlank()) SignKind.CODE else null
    }

    // ───────────────────────── 个人考勤核验与结果 ─────────────────────────

    /**
     * 判定最终结论：[attendAfter] 是提交后 `getAttendInfo` 查到的个人考勤状态（null 表示没查到/查询失败）。
     * 只有考勤明确为已签（`status∈{1,2,3,9}`）才算 `CONFIRMED` / `ALREADY`；绝不拿活动列表 `status` 判断。
     */
    fun verdict(replyOk: Boolean, replyText: String, attendAfter: AttendStatus?): SignVerdict {
        val signedAfter = attendAfter?.state == AttendState.SIGNED
        val alreadyReply = replyText.contains("已签到") || replyText.contains("已签到过")
        return when {
            signedAfter -> if (replyOk) SignVerdict.CONFIRMED else SignVerdict.ALREADY
            !replyOk && alreadyReply && attendAfter?.state != AttendState.NOT_SIGNED -> SignVerdict.ALREADY
            replyOk -> SignVerdict.UNCONFIRMED
            else -> SignVerdict.FAILED
        }
    }

    fun verdictLabel(v: SignVerdict): String = when (v) {
        SignVerdict.CONFIRMED -> "已确认签上"
        SignVerdict.UNCONFIRMED -> "未确认（不算签上）"
        SignVerdict.ALREADY -> "之前已签到"
        SignVerdict.FAILED -> "未签上"
    }

    /** 拼一句给人看的结论；核验失败原因由调用方如实附上，不硬说成功。 */
    fun verdictNote(
        v: SignVerdict,
        kind: SignKind,
        replyText: String = "",
        attendAfter: AttendStatus? = null,
    ): String = when (v) {
        SignVerdict.CONFIRMED ->
            "${kind.label}：已确认签上（已核到学习通个人考勤为「已签到」）"
        SignVerdict.UNCONFIRMED -> when (attendAfter?.state) {
            AttendState.NOT_SIGNED ->
                "${kind.label}：提交后核对学习通考勤仍是「未签到」，本次不算签上；" +
                    "请在学习通 App 签到详情页核对最终结果，不要连续重复提交。"
            AttendState.OTHER ->
                "${kind.label}：提交后学习通考勤返回特殊状态（status=${attendAfter.code}），本次未确认签上；" +
                    "请在学习通 App 内核对。"
            else ->
                "${kind.label}：服务器已受理提交，但没能核到学习通考勤状态——这次暂不算签上；" +
                    "请在学习通 App 签到记录里核对，不要当成已签到。"
        }
        SignVerdict.ALREADY ->
            if (attendAfter?.state == AttendState.SIGNED) "${kind.label}：这条之前就签过了（学习通考勤记录为已签到）"
            else "${kind.label}：这条之前就签过了（服务器提示已签到过，未重复提交）"
        SignVerdict.FAILED -> {
            val trimmed = replyText.trim()
            when {
                trimmed.startsWith("validate") ->
                    "${kind.label}：服务器要求验证码校验，本次没签上；请在学习通 App 内完成验证与签到。"
                trimmed.startsWith("checkFace") ->
                    "${kind.label}：服务器要求人脸验证，本次没签上；请在学习通 App 内完成刷脸签到。"
                else -> {
                    val tail = trimmed.take(80)
                    if (tail.isEmpty()) "${kind.label}：没签上" else "${kind.label}：没签上（服务器原话：$tail）"
                }
            }
        }
    }

    /**
     * 解析 `getAttendInfo` 回包：`result == 1` 且 `data.status` 为整数才认，否则返回 null（不猜）。
     * 状态码：1 签到、2 教师代签、3 公假/补签、9 迟到 → 已签；0 → 未签；其余（4 事假、5 缺勤、10 早退、11 过期等）→ [AttendState.OTHER]。
     */
    fun parseAttendStatus(body: String): AttendStatus? {
        val root = runCatching { json.parseToJsonElement(body.trim()) }.getOrNull() as? JsonObject ?: return null
        if (prim(root["result"]).toIntOrNull() != 1) return null
        val data = root["data"] as? JsonObject ?: return null
        val code = prim(data["status"]).toIntOrNull() ?: return null
        val state = when (code) {
            1, 2, 3, 9 -> AttendState.SIGNED
            0 -> AttendState.NOT_SIGNED
            else -> AttendState.OTHER
        }
        return AttendStatus(state = state, code = code)
    }

    /**
     * 解析腾讯逆地理编码：按官方 App 风格拼 `国家+省+市+区+乡镇+道路+门牌`（相邻去重），
     * 拼不出来退回 `result.address`；不用 `formatted_addresses.recommend`（那是「郑州大学」这类 POI 名）。
     */
    fun parseTencentReverseAddress(body: String): String? {
        val root = runCatching { json.parseToJsonElement(body.trim()) }.getOrNull() as? JsonObject ?: return null
        if (prim(root["status"]).toIntOrNull() != 0) return null
        val result = root["result"] as? JsonObject ?: return null
        val comp = result["address_component"] as? JsonObject
        val town = ((result["address_reference"] as? JsonObject)?.get("town") as? JsonObject)
            ?.let { prim(it["title"]) }.orEmpty()
        val parts = listOf(
            prim(comp?.get("nation")),
            prim(comp?.get("province")),
            prim(comp?.get("city")),
            prim(comp?.get("district")),
            town,
            prim(comp?.get("street")),
            prim(comp?.get("street_number")),
        )
        val assembled = buildString {
            var prev = ""
            for (p in parts) {
                if (p.isBlank() || p == prev) continue
                append(p)
                prev = p
            }
        }
        val hasLocality = prim(comp?.get("district")).isNotBlank() || prim(comp?.get("street")).isNotBlank()
        if (hasLocality && assembled.isNotBlank()) return assembled
        return prim(result["address"]).ifBlank { null }
    }

    /** 腾讯逆地理编码非 0 状态时的 `message`（便于把失败原因直接展示给用户）。 */
    fun parseTencentGeocoderError(body: String): String? {
        val root = runCatching { json.parseToJsonElement(body.trim()) }.getOrNull() as? JsonObject ?: return null
        if (prim(root["status"]).toIntOrNull() == 0) return null
        return prim(root["message"]).ifBlank { null }
    }

    /** 判据算不算「这次真的签上了」。 */
    fun counts(v: SignVerdict): Boolean = v == SignVerdict.CONFIRMED || v == SignVerdict.ALREADY

    // ───────────────────────── 坐标抖动 ─────────────────────────

    /**
     * 在原地约 [radiusM] 米内随机挪一点（默认 8 米），返回保留 6 位小数的 `(lat, lon)`。
     * 不做坐标系转换（服务端要的就是 BD-09）；经度按 `cos(lat)` 收缩。
     */
    fun shiftLocation(
        lat: Double,
        lon: Double,
        radiusM: Double = JITTER_RADIUS_M,
        rnd: Random = Random.Default,
    ): Pair<String, String> {
        if (radiusM <= 0.0 || !lat.isFinite() || !lon.isFinite()) return fmtCoord(lat) to fmtCoord(lon)
        val dLat = rnd.nextDouble(-radiusM, radiusM) / M_PER_DEG
        val scale = cos(Math.toRadians(lat)).let { if (it < 0.1) 0.1 else it }
        val dLon = rnd.nextDouble(-radiusM, radiusM) / (M_PER_DEG * scale)
        return fmtCoord(lat + dLat) to fmtCoord(lon + dLon)
    }

    private fun fmtCoord(v: Double): String = String.format(Locale.US, "%.6f", v)

    // ───────────────────────── 课程 / 活动解析 ─────────────────────────

    private fun prim(el: JsonElement?): String {
        if (el == null || el is JsonNull) return ""
        return normalizeFieldValue((el as? JsonPrimitive)?.content)
    }

    /**
     * 课程列表（`mycourse/backclazzdata`）解析：
     * `channelList[].content = { id: 班级id, course: { data: [{ id: 课程id, name, teacherfactor }] } }`。
     * `result == 0` 且没有 `channelList` → 判未登录；认不出的条目跳过（不猜）。
     */
    fun parseCourses(body: String): CourseParseResult {
        val root = runCatching { json.parseToJsonElement(body.trim()) }.getOrNull() as? JsonObject
            ?: return CourseParseResult.ParseFailed("课程列表回的不是 JSON")
        val channelList = root["channelList"]
        val result = prim(root["result"])
        if (channelList == null && result == "0") {
            val msg = prim(root["msg"])
            return CourseParseResult.NeedLogin(msg.ifBlank { "会话过期了，重新登录一次" })
        }
        val arr = channelList as? JsonArray ?: return CourseParseResult.Ok(emptyList())
        val seen = LinkedHashMap<String, SignCourse>()
        for (el in arr) {
            val ch = el as? JsonObject ?: continue
            val content = ch["content"] as? JsonObject ?: continue
            val courseData = ((content["course"] as? JsonObject)?.get("data")) as? JsonArray
            val first = courseData?.firstOrNull() as? JsonObject
            val courseId = prim(first?.get("id"))
            val classId = prim(content["id"])
            val name = prim(first?.get("name")).ifBlank { prim(content["name"]) }
            val teacher = prim(first?.get("teacherfactor"))
            if (courseId.isBlank() || classId.isBlank()) continue
            seen.putIfAbsent(
                "$courseId#$classId",
                SignCourse(courseId = courseId, classId = classId, name = name, teacher = teacher),
            )
        }
        return CourseParseResult.Ok(seen.values.toList())
    }

    private fun activityArray(root: JsonElement): JsonArray? {
        if (root !is JsonObject) return null
        (root["data"] as? JsonArray)?.let { return it }
        val data = root["data"] as? JsonObject
        if (data != null) {
            (data["activeList"] as? JsonArray)?.let { return it }
            (data["list"] as? JsonArray)?.let { return it }
        }
        (root["activeList"] as? JsonArray)?.let { return it }
        (root["list"] as? JsonArray)?.let { return it }
        return null
    }

    /** 活动列表回包里活动的条数（认不出结构回 0，调用方据此切备用通道）。 */
    fun countActivities(body: String): Int {
        val root = runCatching { json.parseToJsonElement(body.trim()) }.getOrNull() ?: return 0
        return activityArray(root)?.size ?: 0
    }

    /**
     * 解析活动列表回包（兼容 ① `data.activeList[]` 与 ② `data.list[]` / `data[]` / 根数组）。
     * 认不出的条目跳过；活动类型原样保存由 [isSignInActivity] 过滤。
     */
    fun parseActivities(
        body: String,
        courseId: String,
        classId: String,
        courseName: String = "",
    ): List<SignActivity> {
        val root = runCatching { json.parseToJsonElement(body.trim()) }.getOrNull() ?: return emptyList()
        val arr = activityArray(root) ?: return emptyList()
        val out = ArrayList<SignActivity>()
        for (el in arr) {
            val o = el as? JsonObject ?: continue
            val id = prim(o["id"]).ifBlank { prim(o["activeId"]) }
            if (id.isBlank()) continue
            val title = prim(o["nameOne"]).ifBlank { prim(o["name"]) }.ifBlank { prim(o["title"]) }
            val startMs = prim(o["starttime"]).toLongOrNull()
                ?: prim(o["startTime"]).toLongOrNull()
                ?: prim(o["time"]).toLongOrNull()
                ?: 0L
            val timeText = if (startMs > 0L) {
                formatStartTime(startMs)
            } else {
                prim(o["startTime"]).ifBlank { prim(o["time"]) }
            }
            val typeRaw = prim(o["activeType"]).ifBlank { prim(o["type"]) }
            val status = prim(o["status"]).ifBlank { prim(o["state"]) }
            out += SignActivity(
                id = id,
                title = title,
                startMs = startMs,
                timeText = timeText,
                typeRaw = typeRaw,
                status = status,
                courseId = courseId,
                classId = classId,
                courseName = courseName,
            )
        }
        return out
    }

    /** 是不是签到活动：类型码 2（签到）或标题里带「签到」。 */
    fun isSignInActivity(a: SignActivity): Boolean =
        a.typeRaw.trim() == "2" || a.title.contains("签到")

    /** 活动列表 `status` 是活动生命周期（1 进行中 / 2 已结束），不是个人签到状态；其它值不猜。 */
    fun activityLifecycleLabel(rawStatus: String): String = when (rawStatus.trim()) {
        "1" -> "进行中"
        "2" -> "已结束"
        else -> ""
    }

    /** 只留下签到活动，按开始时间新→旧排（没有时间的排后面）。 */
    fun signInActivities(all: List<SignActivity>): List<SignActivity> =
        all.filter(::isSignInActivity).sortedWith(
            compareByDescending<SignActivity> { it.startMs > 0L }.thenByDescending { it.startMs },
        )

    private fun formatStartTime(millis: Long): String =
        runCatching { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(millis)) }.getOrDefault("")

    // ───────────────────────── 原生客户端协议（位置签到防伪签名） ─────────────────────────
    //
    // 协议与 course_helper（实测可用）对齐：
    // 1) UA 用官方 Android 原生网络层 Dalvik UA，schild 由公开盐值 MD5 计算，不能用编造的固定 schild；
    // 2) 先 POST sso userLogin4Uname.do 上传 RSA 加密设备信息，拿到 clientId 解出设备密钥 cid/sc、明文姓名 name，
    //    并必须合并响应 Set-Cookie（新的 vc3/_d 等会话票据与本次设备 cdid 绑定，否则位置鉴权回 locationAuthError_LCR004）；
    // 3) 位置签到 POST /pptSign/stuSignajax 表单，携带 locationResult（含 signToken MD5 签名）与 deviceCode；
    // 4) 截止时间只以 stuSignajax 提交回包为准，预签阶段不因网页文案提前判结束（避免迟到宽限被误杀）。

    const val URL_USER_LOGIN_4U = "https://sso.chaoxing.com/apis/login/userLogin4Uname.do"
    const val URL_STU_SIGN_POST = "$HOST/pptSign/stuSignajax"
    const val LOCATION_RSA_PUBLIC_KEY_B64 =
        "MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQC79d8Ot0hCbxxSISC6x8SCwTBspFSzlLKHJUYqoFNu1TSRaw4hEYkOnvEaL1VyoxV6HXcDrzwYvaFZaZaPQPFnfCHZy5dQwxcmifgSHqS+oKXw40Ys4cVIqnU5d90S7EWSRdBglX489jlqVaNcQSkDx2TYmC+DbAq9FV/BU09ISQIDAQAB"
    const val DEVICE_CODE_AES_KEY = "QrCbNY@MuK1X8HGw"
    private const val NATIVE_UA_SALT = "ipL\$TkeiEmfy1gTXb2XHrdLN0a@7c^vu"

    fun nativeUserAgent(
        uniqueId: String,
        deviceModel: String = "Pixel 9 Pro",
        osRelease: String = "16",
        buildId: String = "BP4A.260205.002",
    ): String {
        val tail = "(device:$deviceModel) Language/zh_CN com.chaoxing.mobile/ChaoXingStudy_3_6.7.4_android_phone_10940_314 (@Kalimdor)_$uniqueId"
        val schild = md5Hex("(schild:$NATIVE_UA_SALT) $tail")
        return "Dalvik/2.1.0 (Linux; U; Android $osRelease; $deviceModel Build/$buildId) (schild:$schild) $tail"
    }

    fun locationSignReferer(activeId: String): String =
        HOST + "/newsign/signDetail?activePrimaryId=" + q(activeId) + "&type=1"

    fun sixDecimal(v: Double): String = String.format(Locale.US, "%.6f", v)

    fun md5Hex(text: String): String =
        MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(Locale.US, it) }

    private fun jsonEscape(raw: String): String = buildString(raw.length + 8) {
        for (c in raw) {
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c.code < 0x20) append("\\u%04x".format(Locale.US, c.code)) else append(c)
            }
        }
    }

    /** 生成 locationResult JSON（locType 默认 161，与已实测通过服务端鉴权的参数一致）。 */
    fun buildLocationResult(
        cxcid: String,
        cxtime: String,
        latText: String,
        lonText: String,
        address: String,
        sc: String,
        locType: Int = 161,
    ): String {
        val dataJson = "{\"latitude\":$latText,\"longitude\":$lonText,\"address\":\"${jsonEscape(address)}\"}"
        val token = md5Hex("cxcid$cxcid" + "cxtime$cxtime" + "data$dataJson" + sc)
        return "{\"result\":1,\"latitude\":$latText,\"longitude\":$lonText," +
            "\"mockData\":{\"strategy\":0,\"probability\":-1},\"locType\":$locType," +
            "\"address\":\"${jsonEscape(address)}\",\"signConfig\":{\"signToken\":\"$token\"," +
            "\"cxcid\":\"${jsonEscape(cxcid)}\",\"cxtime\":\"$cxtime\"}}"
    }

    fun buildDeviceInfoJson(deviceId: String, timeMs: Long): String =
        "{\"app_name\":\"com.chaoxing.mobile\",\"app_ver\":\"6.7.4\",\"board\":\"caiman\",\"brand\":\"google\"," +
            "\"cdid\":\"$deviceId\",\"cdtype\":\"Pixel 9 Pro\",\"cpu_ar\":\"arm64-v8a,armeabi-v7a,armeabi\"," +
            "\"device_id\":\"$deviceId\",\"dpi\":\"440\",\"hardware\":\"caiman\",\"mediaDrmId\":\"\",\"oaid\":\"1004\"," +
            "\"os_lang\":\"\",\"os_name\":\"REL\",\"os_ver\":\"16\",\"platform\":\"android\",\"resolution\":\"1080*2243\"," +
            "\"time_stamp\":$timeMs}"

    private fun loadRsaPublic(keyB64: String): java.security.interfaces.RSAPublicKey {
        val der = Base64.getDecoder().decode(keyB64)
        return KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(der)) as java.security.interfaces.RSAPublicKey
    }

    /** 分块 RSA 公钥加密（PKCS#1 v1.5，每块 ≤117 字节，密文拼接后整体 Base64），纯 BigInteger 实现跨平台稳定。 */
    fun rsaEncryptChunksBase64(plain: String, publicKeyB64: String = LOCATION_RSA_PUBLIC_KEY_B64): String {
        val key = loadRsaPublic(publicKeyB64)
        val n = key.modulus
        val e = key.publicExponent
        val msg = plain.toByteArray(Charsets.UTF_8)
        val rng = SecureRandom()
        val out = ArrayList<ByteArray>()
        var offset = 0
        do {
            val len = minOf(117, msg.size - offset)
            val em = ByteArray(128)
            em[0] = 0; em[1] = 2
            val psEnd = 2 + (128 - len - 3)
            var p = 2
            while (p < psEnd) {
                val b = rng.nextInt(256)
                if (b != 0) { em[p] = b.toByte(); p++ }
            }
            em[psEnd] = 0
            if (len > 0) System.arraycopy(msg, offset, em, psEnd + 1, len)
            val c = BigInteger(1, em).modPow(e, n).toByteArray()
            val block = ByteArray(128)
            val copyLen = minOf(128, c.size)
            System.arraycopy(c, c.size - copyLen, block, 128 - copyLen, copyLen)
            out.add(block)
            offset += len
        } while (offset < msg.size)
        val total = ByteArray(out.size * 128)
        out.forEachIndexed { idx, b -> System.arraycopy(b, 0, total, idx * 128, 128) }
        return Base64.getEncoder().encodeToString(total)
    }

    /** 公钥解开服务端私钥加密的 clientId（分块 128 字节 modPow + 剥离 PKCS#1 填充）。 */
    fun rsaDecryptPublicChunksBase64(b64: String, publicKeyB64: String = LOCATION_RSA_PUBLIC_KEY_B64): String {
        val key = loadRsaPublic(publicKeyB64)
        val n = key.modulus
        val e = key.publicExponent
        val cBytes = Base64.getDecoder().decode(b64)
        val out = ArrayList<Byte>()
        var i = 0
        while (i + 128 <= cBytes.size) {
            val m = BigInteger(1, cBytes.copyOfRange(i, i + 128)).modPow(e, n).toByteArray()
            val em = if (m.size == 128) m else ByteArray(128).also { pad ->
                val startSrc = maxOf(0, m.size - 128)
                System.arraycopy(m, startSrc, pad, maxOf(0, 128 - m.size), minOf(128, m.size))
            }
            var sep = -1
            if (em[0].toInt() == 0 && (em[1].toInt() == 1 || em[1].toInt() == 2)) {
                for (j in 10 until em.size) {
                    if (em[j].toInt() == 0) { sep = j + 1; break }
                }
            }
            require(sep > 0) { "RSA clientId 块填充无法识别" }
            for (j in sep until em.size) out.add(em[j])
            i += 128
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    /** 解析 userLogin4Uname 回包：返回 Triple(cid, sc, 明文姓名)；非成功或缺 clientId 返回 null。 */
    fun parseNativeSession(body: String, publicKeyB64: String = LOCATION_RSA_PUBLIC_KEY_B64): Triple<String, String, String>? {
        val root = runCatching { json.parseToJsonElement(body.trim()) }.getOrNull() as? JsonObject ?: return null
        val resultOk = root["result"]?.jsonPrimitive?.contentOrNull?.let { it == "1" || it.equals("true", true) } ?: false
        if (!resultOk) return null
        val msg = root["msg"] as? JsonObject ?: return null
        val clientId = msg["clientId"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (clientId.isBlank()) return null
        val name = msg["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val decoded = runCatching { rsaDecryptPublicChunksBase64(clientId, publicKeyB64) }.getOrNull() ?: return null
        val dj = runCatching { json.parseToJsonElement(decoded.trim()) }.getOrNull() as? JsonObject ?: return null
        val cid = dj["cid"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val sc = dj["sc"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (cid.isBlank() || sc.isBlank()) return null
        return Triple(cid, sc, name)
    }

    /** deviceCode：随机 UUID 经 AES/ECB/PKCS5 加密后 Base64。 */
    fun deviceCodeBase64(): String {
        val aes = Cipher.getInstance("AES/ECB/PKCS5Padding")
        aes.init(Cipher.ENCRYPT_MODE, SecretKeySpec(DEVICE_CODE_AES_KEY.toByteArray(Charsets.UTF_8), "AES"))
        val enc = aes.doFinal(UUID.randomUUID().toString().toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(enc)
    }

    /** 将响应 Set-Cookie 合并进现有 Cookie 串（同名覆盖；空值/过期值移除）。 */
    fun mergeSetCookies(baseCookies: String, setCookieHeaders: List<String>): String {
        val map = LinkedHashMap<String, String>()
        for (part in baseCookies.split(';')) {
            val p = part.trim()
            val idx = p.indexOf('=')
            if (idx > 0) map[p.substring(0, idx)] = p.substring(idx + 1)
        }
        for (header in setCookieHeaders) {
            val first = header.substringBefore(';').trim()
            val idx = first.indexOf('=')
            if (idx <= 0) continue
            val k = first.substring(0, idx).trim()
            val v = first.substring(idx + 1).trim()
            if (k.isEmpty()) continue
            if (v.isEmpty() || v.equals("deleted", ignoreCase = true) || header.contains("Max-Age=0", ignoreCase = true)) {
                map.remove(k)
            } else {
                map[k] = v
            }
        }
        return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }
}