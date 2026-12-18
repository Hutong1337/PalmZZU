package com.palmzzu.app.data.xuexitong

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient

/**
 * 学习通通知接口自检（对齐 `LibRecordsProbe` / `GmsProbe`，开发期/诊断页用）。
 *
 * 学习通通知的响应结构没有在仓库里证实过（泥工 `oz3` 源码不在），这里用真实会话打一次
 * 接口，把**脱敏后的响应结构**打出来，便于据实修正 [XuexitongParser]：
 *  - 字符串只显示长度（URL 只保留协议+主机）；
 *  - 大数字（ID/时间戳）打码为 `<num>`，小整数（状态码/布尔 0/1）保留；
 *  - 不发任何写请求、不打印 Cookie 与通知正文。
 */
class XuexitongProbe(
    private val session: XuexitongSessionSource,
    private val client: OkHttpClient,
) {
    private val json = Json { isLenient = true }

    suspend fun run(): String = withContext(Dispatchers.IO) {
        val sb = StringBuilder()
        sb.appendLine("=== 学习通通知接口自检 ===")
        sb.appendLine("时间：${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())}")

        val cookies = session.current()
        if (cookies.isNullOrBlank()) {
            sb.appendLine("!! 还没有学习通会话：先在「作业系统」里选学习通并完成登录，")
            sb.appendLine("   登录成功后 App 会自动从 WebView 捕获会话 Cookie，再回来跑本自检。")
            return@withContext sb.toString().trimEnd()
        }
        val pairCount = cookies.split(';').count { it.contains('=') }
        val capAt = session.capturedAt()
        val capText = if (capAt > 0L) {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(capAt))
        } else {
            "未知"
        }
        sb.appendLine("会话：已连接（Cookie $pairCount 项，捕获于 $capText，expired=${session.isExpired()}）")
        sb.appendLine()

        val request = XuexitongClient.listRequest(cookies)
        sb.appendLine("POST ${XuexitongClient.LIST_URL}")
        try {
            client.newCall(request).execute().use { resp ->
                sb.appendLine("→ HTTP ${resp.code} (${resp.header("Content-Type").orEmpty().ifBlank { "无 Content-Type" }})")
                if (resp.isRedirect) {
                    val loc = resp.header("Location").orEmpty()
                    sb.appendLine("→ 3xx Location：${loc.substringBefore('?').take(120)}")
                    sb.appendLine("→ 登录跳转判定：isLoginLocation=${XuexitongClient.isLoginLocation(loc)}")
                    return@withContext sb.toString().trimEnd()
                }
                val body = resp.body?.string().orEmpty()
                sb.appendLine("响应体：${body.length} 字符")
                val parsed = XuexitongParser.parse(body)
                sb.appendLine("解析结果：" + when (parsed) {
                    NoticeParseResult.LoginPage -> "LoginPage（判为登录页 / 会话失效）"
                    is NoticeParseResult.Failed -> "Failed（${parsed.reason}）"
                    is NoticeParseResult.Ok -> "Ok（${parsed.notices.size} 条通知）"
                })
                if (parsed is NoticeParseResult.Ok && parsed.notices.isNotEmpty()) {
                    val first = parsed.notices.first()
                    sb.appendLine(
                        "首条字段长度：id=${first.id.length} title=${first.title.length} content=${first.content.length} " +
                            "sender=${first.sender.length} timeText=${first.timeText.length} timeMillis=${first.timeMillis} " +
                            "serverUnread=${first.serverUnread} category=${first.category} deadline=${first.deadline?.length ?: -1} " +
                            "attachmentUrl=${first.attachmentUrl.length}",
                    )
                }
                sb.appendLine()
                sb.appendLine("========== 响应结构（脱敏：键名 + 类型/长度）==========")
                val trimmed = body.trim()
                val structure = if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
                    runCatching { redact(json.parseToJsonElement(trimmed), 0) }.getOrElse { "<JSON 无法解析>" }
                } else {
                    htmlSummary(trimmed)
                }
                sb.appendLine(structure.take(MAX_OUTPUT_CHARS))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            sb.appendLine("!! 请求异常：${e.javaClass.simpleName}")
        }
        sb.toString().trimEnd()
    }

    private fun htmlSummary(body: String): String {
        val title = Regex("<title[^>]*>(.*?)</title>", RegexOption.IGNORE_CASE)
            .find(body)?.groupValues?.getOrNull(1)?.trim()?.take(60).orEmpty()
        return buildString {
            appendLine("<HTML 页面>")
            appendLine("title：${title.ifEmpty { "（无）" }}")
            appendLine("登录页判定：${XuexitongParser.isLoginText(body)}")
            appendLine("含表单：${body.contains("<form", ignoreCase = true)}")
        }.trimEnd()
    }

    private fun redact(el: JsonElement, depth: Int): String {
        if (depth > 8) return "…"
        return when (el) {
            JsonNull -> "null"
            is JsonPrimitive -> redactPrimitive(el)
            is JsonArray -> {
                val shown = el.take(MAX_ARRAY_ITEMS).joinToString(", ") { redact(it, depth + 1) }
                val more = if (el.size > MAX_ARRAY_ITEMS) ", …(共${el.size}项)" else ""
                "[$shown$more]"
            }
            is JsonObject -> el.entries.joinToString(prefix = "{", postfix = "}", separator = ", ") { (k, v) ->
                "\"$k\": ${redact(v, depth + 1)}"
            }
        }
    }

    private fun redactPrimitive(p: JsonPrimitive): String {
        if (p.isString) {
            val s = p.content
            if (s.startsWith("http://") || s.startsWith("https://")) {
                val host = s.substringAfter("://").substringBefore('/').substringBefore('?')
                return "\"$host/…(${s.length})\""
            }
            return "\"<str:${s.length}>\""
        }
        if (p.content == "true" || p.content == "false") return p.content
        val num = p.content.toLongOrNull()
        return if (num != null && num in -1000L..1000L) p.content else "<num>"
    }

    private companion object {
        const val MAX_ARRAY_ITEMS = 4
        const val MAX_OUTPUT_CHARS = 4000
    }
}
