package com.palmzzu.app.data.xuexitong

import com.palmzzu.app.domain.xuexitong.NoticeCategory
import com.palmzzu.app.domain.xuexitong.XuexitongNotice
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** 通知响应解析结果：成功列表 / 登录页（会话失效）/ 失败（带原因，不抛到 UI）。 */
sealed interface NoticeParseResult {
    data class Ok(val notices: List<XuexitongNotice>) : NoticeParseResult
    data object LoginPage : NoticeParseResult
    data class Failed(val reason: String) : NoticeParseResult
}

/**
 * 学习通通知响应解析（容错，纯 JVM 可单测）。
 *
 * 2026-12-17 真机实测的列表接口（`POST /pc/notice/getNoticeList`）结构：
 * `{ "status": true, "notices": { "lastPage": 0, "lastGetId": "…", "list": [ … ] },
 *    "topNotices": [ … ], "urgentNotices": [ … ], "folders": [ … ] }`；
 * 单条通知主要字段：`idCode` / `uuid` / `title` / `content`（`\r` 换行） / `createrName` /
 * `sendTime` / `insertTime`（毫秒时间戳） / `isread`（0 未读、1 已读） /
 * `attachment`（JSON 字符串，内含 `att_web.url` 作业/考试入口）。
 *
 * 保留旧的根数组 / 嵌套 `data.list` 等兜底形状与同义词字段，缺字段落默认值；
 * 只有确实像登录页 / 登录提示时才判 [LoginPage]。
 */
object XuexitongParser {

    private val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    /** 找列表时优先尝试的键（按顺序，旧/兜底形状用）。 */
    private val LIST_KEYS = listOf(
        "notices", "noticeList", "notice_list", "data", "list", "items", "rows", "records", "result", "content",
    )

    /** 顶层「提示文案」字段：只有这些字段里出现登录字样才判登录失效（避免把通知标题误判）。 */
    private val MESSAGE_KEYS = listOf("msg", "message", "error", "errMsg", "errorMsg", "info", "tips", "showMessage")

    private val LOGIN_MARKERS = listOf(
        "passport2.chaoxing.com", "passport.chaoxing.com", "passport2.chaoxing.cn", "用户登录", "请先登录",
        "未登录", "登录超时", "重新登录", "not login",
    )

    private val TIME_PATTERNS = listOf(
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd HH:mm",
        "yyyy-MM-dd",
        "yyyy/MM/dd HH:mm:ss",
        "yyyy/MM/dd HH:mm",
        "yyyy/MM/dd",
    )

    fun parse(body: String): NoticeParseResult {
        val text = body.trim().removePrefix("\uFEFF")
        if (text.isEmpty()) return NoticeParseResult.Failed("空响应")
        if (looksLikeHtml(text)) {
            return if (isLoginText(text)) NoticeParseResult.LoginPage else NoticeParseResult.Failed("返回了 HTML 页面")
        }
        val root = runCatching { json.parseToJsonElement(text) }.getOrElse {
            return if (isLoginText(text)) NoticeParseResult.LoginPage else NoticeParseResult.Failed("不是合法 JSON")
        }
        if (root is JsonObject && isLoginObject(root)) return NoticeParseResult.LoginPage
        if (root is JsonArray) {
            // 根数组直接就是通知列表（空数组 = 合法空列表）
            return NoticeParseResult.Ok(root.mapNotNull { (it as? JsonObject)?.let(::parseNotice) })
        }
        val objects = collectNoticeObjects(root)
            ?: return NoticeParseResult.Failed(failureReason(root))
        return NoticeParseResult.Ok(objects.map(::parseNotice))
    }

    /** 文本是否像学习通登录页 / 登录提示。 */
    fun isLoginText(text: String): Boolean {
        val lower = text.lowercase()
        return LOGIN_MARKERS.any { lower.contains(it) }
    }

    /** 只有正文**开头**就是 HTML 标签才算 HTML 页面（避免 JSON 里的富文本字段误伤）。 */
    private fun looksLikeHtml(text: String): Boolean {
        val head = text.take(300).trimStart().lowercase()
        return head.startsWith("<!doctype") || head.startsWith("<html") ||
            head.startsWith("<head") || head.startsWith("<body") || head.startsWith("<script") ||
            head.startsWith("<div") || head.startsWith("<form")
    }

    private fun isLoginObject(obj: JsonObject): Boolean {
        val code = strField(obj, "code", "status", "errorCode", "errCode")
        if (code == "401" || code == "403") return true
        val msg = MESSAGE_KEYS.firstNotNullOfOrNull { key -> strField(obj, key) } ?: return false
        return isLoginText(msg)
    }

    /**
     * 真实结构：`topNotices`（置顶）+ `urgentNotices`（紧急）+ `notices.list`（主列表），
     * 按网页版渲染顺序收集、按通知身份去重；都没有时退回通用的嵌套数组查找。
     * @return null = 响应里完全没有列表（由调用方判失败）
     */
    private fun collectNoticeObjects(root: JsonElement): List<JsonObject>? {
        if (root !is JsonObject) return findNoticeObjects(root, 0)?.let(::dedupe)
        val collected = ArrayList<JsonObject>()
        var found = false
        fun append(arr: JsonArray?) {
            if (arr == null) return
            found = true
            for (el in arr) (el as? JsonObject)?.let(collected::add)
        }
        append(root["topNotices"] as? JsonArray)
        append(root["urgentNotices"] as? JsonArray)
        when (val notices = root["notices"]) {
            is JsonObject -> append(notices["list"] as? JsonArray)
            is JsonArray -> append(notices)
            else -> Unit
        }
        if (!found) {
            return findNoticeObjects(root, 0)?.let(::dedupe)
        }
        return dedupe(collected)
    }

    private fun dedupe(objects: List<JsonObject>): List<JsonObject> {
        if (objects.size <= 1) return objects
        val seen = HashSet<String>()
        val out = ArrayList<JsonObject>(objects.size)
        for (obj in objects) {
            val key = strField(obj, "idCode", "id", "noticeId", "notice_id", "noticeid", "uuid")
                ?.takeIf { it.isNotBlank() }
                ?: (strField(obj, "title").orEmpty() + "\u0001" + strField(obj, "sendTime", "insertTime").orEmpty())
            if (seen.add(key)) out.add(obj)
        }
        return out
    }

    private fun failureReason(root: JsonElement): String {
        if (root is JsonObject) {
            val msg = MESSAGE_KEYS.firstNotNullOfOrNull { key -> strField(root, key) }
            if (!msg.isNullOrBlank()) return "接口返回：${msg.take(60)}"
        }
        return "响应里没有通知列表"
    }

    /** 通用兜底：在嵌套对象里找「对象数组」或已知列表键。 */
    private fun findNoticeObjects(el: JsonElement, depth: Int): List<JsonObject>? {
        if (depth > 6) return null
        when (el) {
            is JsonArray -> {
                val objs = el.filterIsInstance<JsonObject>()
                return if (objs.isNotEmpty()) objs else null
            }
            is JsonObject -> {
                // 1) 优先按已知键找
                for (key in LIST_KEYS) {
                    val v = el[key] ?: continue
                    if (v is JsonArray) {
                        val objs = v.filterIsInstance<JsonObject>()
                        if (objs.isNotEmpty() || v.isEmpty()) return objs // 空数组 = 合法空列表
                    }
                }
                // 2) 已知键是嵌套对象 → 往里找
                for (key in LIST_KEYS) {
                    val v = el[key] as? JsonObject ?: continue
                    findNoticeObjects(v, depth + 1)?.let { return it }
                }
                // 3) 兜底：任意键下的对象数组 / 嵌套对象
                for ((_, v) in el) {
                    when (v) {
                        is JsonArray -> {
                            val objs = v.filterIsInstance<JsonObject>()
                            if (objs.isNotEmpty()) return objs
                        }
                        is JsonObject -> findNoticeObjects(v, depth + 1)?.let { return it }
                        else -> Unit
                    }
                }
                return null
            }
            else -> return null
        }
    }

    internal fun parseNotice(obj: JsonObject): XuexitongNotice {
        val rawTime = strField(
            obj, "sendTime", "send_time", "timeText", "time_text", "createTime", "create_time",
            "completeTime", "complete_time", "time", "createDate", "create_date",
        )
        val unread = boolField(obj, "serverUnread", "server_unread", "unread", "isUnread", "is_unread")
            ?: boolField(obj, "isread", "read", "isRead", "is_read")?.let { !it }
            ?: true
        val title = strField(obj, "title", "noticeTitle", "notice_title", "name") ?: ""
        val content = normalizeText(
            strField(obj, "content", "noticeContent", "notice_content", "summary", "text", "body"),
        ).ifBlank { htmlToText(strField(obj, "rtf_content", "rtfContent")) }
        val attachment = parseAttachment(obj)
        return XuexitongNotice(
            id = strField(obj, "idCode", "id", "noticeId", "notice_id", "noticeid", "uuid") ?: "",
            title = title,
            content = content,
            sender = strField(
                obj, "createrName", "creater_name", "sender", "sendName", "send_name", "senderName",
                "sender_name", "createName", "create_name", "publisher", "courseName",
            ) ?: "",
            timeText = rawTime ?: "",
            timeMillis = parseTimeMillis(obj, rawTime),
            serverUnread = unread,
            category = categoryOf(
                strField(obj, "category", "noticeType", "notice_type", "type", "cate", "kind") ?: title,
            ),
            deadline = strField(obj, "deadline", "endTime", "end_time", "deadlineText", "deadline_text"),
            attachmentName = attachment.name.ifBlank {
                strField(obj, "attachmentName", "attachment_name", "fileName", "file_name") ?: ""
            },
            attachmentUrl = attachment.url.ifBlank {
                strField(obj, "attachmentUrl", "attachment_url", "fileUrl", "file_url") ?: ""
            },
            attachmentKind = attachment.kind.ifBlank {
                strField(obj, "attachmentKind", "attachment_kind", "fileType", "file_type") ?: ""
            },
            attachmentSize = attachment.size.ifBlank {
                strField(obj, "attachmentSize", "attachment_size", "fileSize", "file_size") ?: ""
            },
        )
    }

    private data class Attachment(
        val name: String = "",
        val url: String = "",
        val kind: String = "",
        val size: String = "",
    )

    /**
     * 收件箱列表里的 `attachment` 是 JSON **字符串**：
     * `[{"attachmentType":25,"att_web":{"url":"…","title":"第9章","examOrWork":"work"}}]`
     * （少数结构里直接是数组）。取第一个带 `att_web.url` 的附件作为「打开任务页」入口；
     * 解析失败不抛异常，退回空。
     */
    private fun parseAttachment(obj: JsonObject): Attachment {
        val el = obj["attachment"] ?: return Attachment()
        val array: JsonArray = when (el) {
            is JsonArray -> el
            is JsonPrimitive -> runCatching {
                json.parseToJsonElement(el.content) as? JsonArray
            }.getOrNull() ?: return Attachment()
            else -> return Attachment()
        }
        for (item in array) {
            val web = (item as? JsonObject)?.get("att_web") as? JsonObject ?: continue
            val url = strField(web, "url").orEmpty()
            if (url.isBlank()) continue
            return Attachment(
                name = strField(web, "title", "atypeName").orEmpty(),
                url = url,
                kind = strField(web, "examOrWork").orEmpty(),
            )
        }
        return Attachment()
    }

    private fun normalizeText(raw: String?): String =
        raw.orEmpty().replace("\r\n", "\n").replace('\r', '\n').trim()

    private fun htmlToText(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val text = raw
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</p>"), "\n")
            .replace(Regex("<[^>]+>"), "")
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&amp;", "&")
        return normalizeText(text)
    }

    private fun strField(obj: JsonObject, vararg keys: String): String? {
        for (key in keys) {
            val el = obj[key] ?: continue
            if (el is JsonNull) continue
            if (el is JsonPrimitive) return el.content
        }
        return null
    }

    private fun boolField(obj: JsonObject, vararg keys: String): Boolean? {
        for (key in keys) {
            val p = obj[key] as? JsonPrimitive ?: continue
            p.content.toBooleanStrictOrNull()?.let { return it }
            when (p.content.trim().lowercase()) {
                "1" -> return true
                "0" -> return false
            }
        }
        return null
    }

    private fun parseTimeMillis(obj: JsonObject, rawTime: String?): Long {
        val direct = longField(
            obj, "insertTime", "insert_time", "timeMillis", "time_millis", "createTimeMillis",
            "create_time_millis", "timestamp", "timeLong",
        )
        if (direct != null && direct > 0L) return normalizeEpoch(direct)
        val text = rawTime?.trim().orEmpty()
        if (text.isEmpty()) return 0L
        text.toLongOrNull()?.let { return normalizeEpoch(it) }
        return parseDateTime(text) ?: 0L
    }

    private fun longField(obj: JsonObject, vararg keys: String): Long? {
        for (key in keys) {
            val p = obj[key] as? JsonPrimitive ?: continue
            p.content.trim().toLongOrNull()?.let { return it }
        }
        return null
    }

    /** 10 位秒级时间戳 → 毫秒；其余原样（毫秒/异常的 0 走调用方判断）。 */
    private fun normalizeEpoch(v: Long): Long = if (v in 1_000_000_000L..9_999_999_999L) v * 1000L else v

    private fun parseDateTime(text: String): Long? {
        val normalized = text.replace('T', ' ').substringBefore('.').trim()
        for (pattern in TIME_PATTERNS) {
            val millis = runCatching {
                LocalDateTime.parse(normalized, DateTimeFormatter.ofPattern(pattern))
                    .atZone(ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli()
            }.getOrNull()
            if (millis != null) return millis
        }
        return null
    }

    private fun categoryOf(raw: String?): NoticeCategory {
        val v = raw?.trim()?.lowercase().orEmpty()
        if (v.isEmpty()) return NoticeCategory.UNKNOWN
        return when {
            v.contains("homework") || v.contains("作业") || v.contains("work") || v.contains("task") ->
                NoticeCategory.HOMEWORK
            v.contains("sign") || v.contains("签到") || v.contains("attendance") || v.contains("checkin") ->
                NoticeCategory.SIGNIN
            v.contains("announce") || v.contains("notice") || v.contains("通知") || v.contains("公告") ||
                v.contains("message") -> NoticeCategory.ANNOUNCEMENT
            v.contains("other") || v.contains("其他") -> NoticeCategory.OTHER
            else -> NoticeCategory.UNKNOWN
        }
    }
}
