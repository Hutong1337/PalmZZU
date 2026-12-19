package com.palmzzu.app.data.update

import com.palmzzu.app.core.UpdateEndpoints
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
            tag = tag,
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
     * 解析国内镜像仓的 `latest.json`（CNB raw 文件）。
     *
     * 客户端默认探测源：CNB 网络失败、非 2xx、内容无效或清单没有可用安装包时，
     * 由 `UpdateClient` 自动回退 GitHub `releases/latest`。镜像按同名 tag 同步 GitHub
     * 上已发布的版本，不构成第二个发版源。
     *
     * 清单格式（发布脚本生成，见 `scripts/sync-cnb.sh`）：
     * ```json
     * {
     *   "version": "1.1.19",
     *   "tag": "v1.1.19",
     *   "notes": "…",
     *   "pageUrl": "https://github.com/Hutong1337/PalmZZU/releases/tag/v1.1.19",
     *   "apk": {"name": "PalmZZU-1.1.19.apk", "sha256": "…", "size": 7341700}
     * }
     * ```
     *
     * 宽进原则不变：`version` 缺失即返回 null（无版本无从比较），其余字段缺失就降级。
     * CNB 对不存在的 raw 文件会返回 **200 + HTML 404 页**，`rootObject` 解析失败即返回 null，
     * 这正是「内容校验」的落点。
     */
    fun parseCnbManifest(raw: String): AppRelease? {
        val root = rootObject(raw) ?: return null
        val rawVersion = root.str("version")?.trim().orEmpty()
        if (rawVersion.isBlank()) return null
        val version = cleanVersion(rawVersion)
        if (version.isBlank()) return null

        val tag = root.str("tag")?.trim().orEmpty().ifBlank { "v$version" }
        val apk = root["apk"] as? JsonObject
        // 清单里给 name 就以清单为准（换名不必发版），否则用镜像仓的固定附件名
        val name = apk?.str("name")?.trim().orEmpty().ifBlank { UpdateEndpoints.CNB_APK_NAME }
        // 清单也可以给绝对地址（换镜像域名时不用发版）
        val explicitUrl = apk?.str("url")?.trim().orEmpty()
        // 没有 apk 节点 = 镜像还没同步这一版，不能凭空拼地址（拼出来必然是 404）
        val url = if (apk == null) {
            ""
        } else {
            explicitUrl.ifBlank {
                if (UpdateEndpoints.CNB_ENABLED) UpdateEndpoints.cnbApkUrl(tag, name) else ""
            }
        }

        return AppRelease(
            version = version,
            tag = tag,
            notes = root.str("notes").orEmpty().trim(),
            pageUrl = root.str("pageUrl").orEmpty(),
            downloads = if (url.isBlank()) {
                emptyList()
            } else {
                listOf(UpdateDownload(labelOf(url), url))
            },
            sha256 = UpdateVerifier.normalizeSha256(apk?.str("sha256")),
            sizeBytes = apk?.long("size"),
        )
    }

    /**
     * 下载源标签。
     *
     * 下载源标签：CNB 国内镜像是所有用户默认优先的更新源，GitHub 是失败时的回退源；
     * 保留这个函数是为了失败提示能说清「从哪儿下的」，也避免把标签写死在 UI 里。
     */
    fun labelOf(url: String): String = when {
        url.contains("cnb.cool", ignoreCase = true) -> "国内镜像"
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
