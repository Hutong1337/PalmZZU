package com.palmzzu.app.data.update

import com.palmzzu.app.domain.AppRelease
import com.palmzzu.app.domain.UpdateDownload
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/**
 * 把 GitHub `releases/latest` 的响应解析成 [AppRelease]。
 *
 * 为什么单独抽出来：这是整条更新链路里**唯一需要仔细推敲且能纯 JVM 测试**的部分。
 * 网络与安装都要真机，解析可以钉死在单测里（见 `UpdateParsersTest`）。
 *
 * 解析一律「宽进」：字段缺失就留空、类型不对就当没有，绝不抛异常 ——
 * 接口偶尔会多字段/改字段，不能让一次解析失败把整个更新检查变成"永远已是最新"。
 */
object UpdateParsers {

    private val json = Json { ignoreUnknownKeys = true }

    /** 只认 `.apk` 资产；Release 里可能同时挂源码包或 txt */
    private fun JsonObject.apkAssets(): List<JsonObject> {
        val assets = this["assets"] as? JsonArray ?: return emptyList()
        return assets.mapNotNull { it as? JsonObject }
            .filter { (it.str("name") ?: "").endsWith(".apk", ignoreCase = true) }
    }

    /** GitHub `GET /repos/{owner}/{repo}/releases/latest` */
    fun parseGithubRelease(raw: String): AppRelease? {
        val root = rootObject(raw) ?: return null
        val tag = root.str("tag_name")?.trim().orEmpty()
        if (tag.isBlank()) return null
        val apks = root.apkAssets()
        val first = apks.firstOrNull()
        return AppRelease(
            version = cleanVersion(tag),
            notes = root.str("body").orEmpty().trim(),
            pageUrl = root.str("html_url").orEmpty(),
            downloads = apks.mapNotNull { asset ->
                asset.str("browser_download_url")?.let { UpdateDownload(labelOf(it), it) }
            }.distinctBy { it.url },
            // 新版 GitHub API 给 asset digest（形如 "sha256:ab12…"），有就顺手用上
            sha256 = UpdateVerifier.normalizeSha256(first?.str("digest")),
            sizeBytes = first?.long("size"),
        )
    }

    /**
     * 下载源标签。
     *
     * 现在只有 GitHub 一个平台；保留这个函数是为了文案能说清「这一份是从哪儿下的」，
     * 也避免以后加镜像时把标签写死在 UI 里。
     */
    fun labelOf(url: String): String = when {
        url.contains("githubusercontent", ignoreCase = true) -> "GitHub 加速"
        url.contains("github.com", ignoreCase = true) -> "GitHub"
        else -> "备用源"
    }

    /** "v1.1.12" → "1.1.12" */
    private fun cleanVersion(tag: String): String =
        tag.trim().removePrefix("v").removePrefix("V").trim()

    private fun rootObject(raw: String): JsonObject? =
        runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.long(key: String): Long? = str(key)?.trim()?.toLongOrNull()
}
