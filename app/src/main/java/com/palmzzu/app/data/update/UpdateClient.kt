package com.palmzzu.app.data.update

import com.palmzzu.app.core.RawReleaseNote
import com.palmzzu.app.core.ReleaseNotes
import com.palmzzu.app.core.UpdateEndpoints
import com.palmzzu.app.domain.AppRelease
import com.palmzzu.app.domain.UpdateDownload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * 版本探测与选源：**所有用户默认优先 CNB 镜像，CNB 不可用或失败时自动回退 GitHub**。
 *
 * 设计取舍：
 *  · **探测先走 CNB**：先读镜像 `latest.json`；网络失败、非 2xx、解析失败或清单没有可用安装包时，
 *    自动改读 GitHub `releases/latest`。
 *  · **下载同样镜像优先**：无论版本来自 CNB 清单还是 GitHub 回退，下载列表都把 CNB 镜像直链排在
 *    第一项、GitHub Release 资产排在后面；镜像失败或哈希/签名校验不通过时由 [UpdateDownloader]
 *    自动换下一个源。
 *  · **CNB 只是镜像**：版本仍由 GitHub Releases 发布后同步，镜像不构成第二个发版源，也不抬高版本。
 *  · **探测失败要留兜底**：`api.github.com` 在国内可能不可达或触发限流，所以 CNB 正常时完全
 *    不依赖 GitHub API；CNB 失败时再用 GitHub 兜底，避免静默返回 null。
 *  · 失败**不抛异常**，只返回 null：这是「有没有新版」的检查，不是关键业务；
 *    静默失败符合既有约定（红点不误报、不弹错误）。
 *  · 不做本地缓存：手动检查必须拿到最新结果，缓存反而会让「我明明发了新版却查不到」。
 */
object UpdateClient {

    private const val USER_AGENT = "PalmZZU-Android"

    private val http = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    /**
     * 拉最新 Release：CNB 清单优先，CNB 不可用/请求失败时自动回退 GitHub。
     *
     * 返回的 [AppRelease.downloads] 始终是「CNB 镜像在前、GitHub 在后」：
     * · CNB 清单完整时：清单里的镜像直链 + 按发布约定拼出的 GitHub 资产回退源；
     * · 回退 GitHub API 时：镜像直链（若启用）+ GitHub 资产列表。
     *
     * 网络失败/非 2xx/解析失败都返回 null（调用方保持静默）。
     */
    suspend fun fetch(): AppRelease? = withContext(Dispatchers.IO) {
        resolveLatest(
            fetchCnb = { if (UpdateEndpoints.CNB_ENABLED) fetchCnbManifest() else null },
            fetchGithub = ::fetchGithub,
        )
    }

    /**
     * 渠道选择的纯决策：CNB 清单优先；CNB 抛异常、返回 null 或没有可用安装包时回退 GitHub。
     *
     * 拆出来便于单测覆盖「CNB 成功不请求 GitHub」「CNB 失败自动回退」「两侧都失败」等分支。
     * 返回的下载列表保持「CNB 在前、GitHub 在后」。
     */
    internal fun resolveLatest(
        fetchCnb: () -> AppRelease?,
        fetchGithub: () -> AppRelease?,
    ): AppRelease? {
        val cnb = runCatching(fetchCnb).getOrNull()
        // CNB 清单完整（有版本且有可下载安装包）：直接采用，下载失败时由列表里的 GitHub 源兜底。
        if (cnb != null && cnb.downloads.isNotEmpty()) {
            return cnb.withGithubFallback()
        }
        val github = runCatching(fetchGithub).getOrNull()
        if (github != null) {
            return github.withCnbMirror()
        }
        // GitHub 也失败时，如果 CNB 至少给出了版本信息，仍返回它（界面可展示版本并跳发布页）
        return cnb
    }

    private fun fetchGithub(): AppRelease? {
        val request = Request.Builder()
            .url(UpdateEndpoints.GITHUB_LATEST_API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", USER_AGENT)
            .build()
        return http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string()?.takeIf { it.isNotBlank() } ?: return null
            UpdateParsers.parseGithubRelease(body)
        }
    }

    /** 「更新公告」页用：拉 GitHub 最近 10 条正式 Release 原始条目，失败返回空列表。 */
    fun fetchRecentReleasesRaw(): List<RawReleaseNote> {
        val request = Request.Builder()
            .url(UpdateEndpoints.GITHUB_RELEASES_LIST_API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", USER_AGENT)
            .build()
        return http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return emptyList()
            val body = response.body?.string()?.takeIf { it.isNotBlank() } ?: return emptyList()
            ReleaseNotes.parseGithubRawReleases(body)
        }
    }

    /** 国内镜像清单（raw 文件）；内容缺失或不是 JSON 时由解析器返回 null */
    private fun fetchCnbManifest(): AppRelease? {
        val request = Request.Builder()
            .url(UpdateEndpoints.CNB_MANIFEST)
            .header("User-Agent", USER_AGENT)
            .build()
        return http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string()?.takeIf { it.isNotBlank() } ?: return null
            UpdateParsers.parseCnbManifest(body)
        }
    }
}

/**
 * 给 CNB 清单得到的 release 追加 GitHub Release 资产作为回退源。
 *
 * CNB 清单只带镜像直链，若镜像下载失败/哈希不符，需要同版本的 GitHub 资产兜底；
 * 资产名按 `scripts/release.sh` 的约定拼出（`PalmZZU-{version}.apk`）。
 * 清单里的发布页若指向镜像站（或为空），浏览器兜底也改指 GitHub Release 页面，
 * 避免 CNB 不可用时「浏览器下载」仍跳回镜像站。顺序保持「CNB 在前、GitHub 在后」。
 */
internal fun AppRelease.withGithubFallback(): AppRelease {
    if (tag.isBlank() || version.isBlank()) return this
    val githubUrl = UpdateEndpoints.githubApkUrl(tag, version)
    val fallback = if (downloads.any { it.url == githubUrl }) {
        null
    } else {
        UpdateDownload(UpdateParsers.labelOf(githubUrl), githubUrl)
    }
    val githubPage = UpdateEndpoints.githubReleasePage(tag)
    val preferredPage = pageUrl.takeIf {
        it.isNotBlank() && !it.contains("cnb.cool", ignoreCase = true)
    } ?: githubPage
    return copy(
        pageUrl = preferredPage,
        downloads = if (fallback == null) downloads else downloads + fallback,
    )
}

/**
 * 给 GitHub 探测结果的下载列表前置 CNB 镜像源（**所有用户生效，不再看赞助身份**）。
 *
 * 顺序是**镜像在前**：默认先走国内链路，失败或校验不通过再由下载器换到后面的 GitHub 资产。
 * 附件名固定为 [UpdateEndpoints.CNB_APK_NAME]（不沿用 GitHub 资产名）：
 * 版本是否对得上由 SHA-256 判定，镜像滞后时哈希不匹配即回退 GitHub，
 * 因此镜像仓不需要解析版本号来命名文件。
 */
internal fun AppRelease.withCnbMirror(): AppRelease {
    if (!UpdateEndpoints.CNB_ENABLED || tag.isBlank()) return this
    val mirrorUrl = UpdateEndpoints.cnbApkUrl(tag, UpdateEndpoints.CNB_APK_NAME)
    if (downloads.any { it.url == mirrorUrl }) return this
    val mirrored = UpdateDownload(UpdateParsers.labelOf(mirrorUrl), mirrorUrl)
    return copy(downloads = listOf(mirrored) + downloads)
}