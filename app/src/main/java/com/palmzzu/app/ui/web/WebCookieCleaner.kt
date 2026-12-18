package com.palmzzu.app.ui.web

import android.net.Uri
import android.webkit.CookieManager

/**
 * 按站点清理 WebView Cookie，不动其它站点（学习通 / 雨课堂 / 图书馆）的登录态。
 *
 * Android 的 `getCookie(url)` 只返回匹配该 URL 路径的 Cookie，所以带路径的
 * 会话必须把对应路径的 URL 一并传入（如 `https://host/stu/`）。
 */
object WebCookieCleaner {

    fun clearForUrls(vararg urls: String) {
        val cm = CookieManager.getInstance()
        val expired = "Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT"
        for (url in urls) {
            val raw = runCatching { cm.getCookie(url) }.getOrNull().orEmpty()
            if (raw.isBlank()) continue
            val uri = runCatching { Uri.parse(url) }.getOrNull()
            val host = uri?.host.orEmpty()
            val fullPath = uri?.path.orEmpty().ifBlank { "/" }
            val dirPath = if (fullPath.length > 1 && fullPath.endsWith("/")) {
                fullPath.dropLast(1)
            } else {
                fullPath.substringBeforeLast('/', missingDelimiterValue = "")
                    .ifBlank { "/" }
            }
            raw.split(';').forEach { part ->
                val name = part.substringBefore('=').trim()
                if (name.isEmpty()) return@forEach
                val paths = setOf("/", fullPath, dirPath)
                for (path in paths) {
                    runCatching { cm.setCookie(url, "$name=; $expired; Path=$path") }
                    if (host.isNotEmpty()) {
                        runCatching { cm.setCookie(url, "$name=; $expired; Path=$path; Domain=$host") }
                    }
                    if (host.endsWith(".zzu.edu.cn")) {
                        runCatching { cm.setCookie(url, "$name=; $expired; Path=$path; Domain=.zzu.edu.cn") }
                    }
                }
            }
        }
        runCatching { cm.flush() }
    }
}
