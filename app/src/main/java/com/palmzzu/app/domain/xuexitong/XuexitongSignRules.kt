package com.palmzzu.app.domain.xuexitong

import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.random.Random
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * 学习通定位签到的纯规则（无 Android / OkHttp 依赖，纯 JVM 可单测）。
 *
 * 协议照参考项目 `XxtSignApi` 逐项对齐：
 * 预签到（PC 入口优先、失败兜底 `/newsign/preSign`）→ `analysis` → `analysis2` → 等待 →
 * `pptSign/stuSignajax` → 重新拉活动列表做两路对照。所有 URL / 参数拼装、字段容错、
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
    const val PATH_COURSES = "/mycourse/backclazzdata"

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

    /** 活动已结束 / 不在签到时间（预签回包里有明说就停）。 */
    fun isEndedText(text: String): Boolean =
        text.contains("已结束") || text.contains("不在签到时间")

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

    /** 签到回包判定：认不出就当失败，不硬说成功。 */
    fun parseSignReply(text: String): SignReply {
        val t = text.trim()
        val ok = t.contains("签到成功") || t.contains("success") ||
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
                .ifBlank { pickIn("locationLatitude", "latitude", "lat") },
            longitude = pick(data, "locationLongitude", "locationlongitude", "longitude", "lng", "lon")
                .ifBlank { pickIn("locationLongitude", "longitude", "lng", "lon") },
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

    // ───────────────────────── 两路对照与结果 ─────────────────────────

    fun verdict(replyOk: Boolean, replyText: String, statusBefore: String, statusAfter: String): SignVerdict {
        val after = statusAfter.contains("已签")
        val before = statusBefore.contains("已签")
        return when {
            replyOk && after -> SignVerdict.CONFIRMED
            replyOk && !after -> SignVerdict.UNCONFIRMED
            !replyOk && (after || replyText.contains("已签到")) -> SignVerdict.ALREADY
            !before && !after && replyText.contains("已签到") -> SignVerdict.ALREADY
            else -> SignVerdict.FAILED
        }
    }

    fun verdictLabel(v: SignVerdict): String = when (v) {
        SignVerdict.CONFIRMED -> "已确认签上"
        SignVerdict.UNCONFIRMED -> "未确认（不算签上）"
        SignVerdict.ALREADY -> "之前已签到"
        SignVerdict.FAILED -> "未签上"
    }

    /** 拼一句给人看的结论；不确定就明说「不算签上」，不写成成功。 */
    fun verdictNote(v: SignVerdict, kind: SignKind, replyText: String = ""): String = when (v) {
        SignVerdict.CONFIRMED -> "${kind.label}：已确认签上（服务器回包与签到列表两路都对上了）"
        SignVerdict.UNCONFIRMED ->
            "${kind.label}：服务器回了成功，但签到列表里还是「待签到」或没查到——这次不算签上；" +
                "请稍后刷新活动列表核对，不要当成已签到。"
        SignVerdict.ALREADY -> "${kind.label}：这条之前就签过了（列表里本来就是已签到）"
        SignVerdict.FAILED -> {
            val tail = replyText.trim().take(80)
            if (tail.isEmpty()) "${kind.label}：没签上" else "${kind.label}：没签上（服务器原话：$tail）"
        }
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

    /** 只留下签到活动，按开始时间新→旧排（没有时间的排后面）。 */
    fun signInActivities(all: List<SignActivity>): List<SignActivity> =
        all.filter(::isSignInActivity).sortedWith(
            compareByDescending<SignActivity> { it.startMs > 0L }.thenByDescending { it.startMs },
        )

    private fun formatStartTime(millis: Long): String =
        runCatching { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(millis)) }.getOrDefault("")
}