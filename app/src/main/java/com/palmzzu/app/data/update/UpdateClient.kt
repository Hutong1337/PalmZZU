package com.palmzzu.app.data.update

import com.palmzzu.app.core.UpdateEndpoints
import com.palmzzu.app.domain.AppRelease
import com.palmzzu.app.domain.UpdateDownload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * 版本探测与选源：**默认源 GitHub，赞助者默认源 CNB 镜像**。
 *
 * 设计取舍：
 *  · **版本只认一个源**：GitHub Releases 是唯一发版平台，镜像按同名 tag 同步，
 *    所以「哪个版本更新」永远以 GitHub 为准，不使用镜像清单去抬高版本。
 *  · **镜像只对赞助者开放**：`isSponsor == false` 时整条链路不碰 CNB——
 *    不追加镜像下载源，GitHub 失败也不回落镜像清单。
 *  · **GitHub 探测要留兜底**：`api.github.com` 在国内经常不可达，赞助者此时改读镜像
 *    `latest.json`，否则会静默返回 null，用户看到的是「已是最新」（误报）。
 *  · 失败**不抛异常**，只返回 null：这是「有没有新版」的检查，不是关键业务；
 *    静默失败符合既有约定（红点不误报、不弹错误）。
 *  · 不做本地缓存：节流在 [UpdateCenter] 用持久化时间戳做（24 小时），
 *    手动检查必须拿到最新结果，缓存反而会让「我明明发了新版却查不到」。
 */
object UpdateClient {

    private const val USER_AGENT = "PalmZZU-Android"

    private val http = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    /**
     * 拉最新 Release。
     *
     * [isSponsor] 决定默认源：**false → 只用 GitHub**（默认路径）；
     * **true → 下载默认走 CNB 镜像**，GitHub 不可达时探测也回落镜像清单。
     *
     * [preferCnb] 仅本地赞助测试包（`-PsponsorTest=true`）使用：跳过 GitHub 探测、
     * 直接读镜像清单，好让 CNB 链路在没有 GitHub Release 的阶段也能被验证。
     *
     * 网络失败/非 2xx/解析失败都返回 null（调用方保持静默）。
     */
    suspend fun fetch(isSponsor: Boolean, preferCnb: Boolean = false): AppRelease? = withContext(Dispatchers.IO) {
        if (preferCnb && UpdateEndpoints.CNB_ENABLED) {
            val cnb = runCatching { fetchCnbManifest() }.getOrNull()
            if (cnb != null) return@withContext cnb
        }
        val github = runCatching { fetchGithub() }.getOrNull()
        if (github != null) {
            return@withContext if (isSponsor) github.withCnbMirror() else github
        }
        // 默认源是 GitHub：非赞助者到此为止，不碰镜像（强约束）
        if (!isSponsor || !UpdateEndpoints.CNB_ENABLED) return@withContext null
        // 镜像也失败就是 null，由界面走「打开 Releases 页」兜底
        runCatching { fetchCnbManifest() }.getOrNull()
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

    /**
     * 给 GitHub 的 release 追加一条国内镜像下载源（**只对赞助者调用**）。
     *
     * 顺序是**镜像在前**：赞助者的默认源是 CNB，先走国内链路，失败再回 GitHub。
     * 这不违反「不优先」——那条约束讲的是**版本先后**，这里讲的是同一版本从哪条链路
     * 取字节更快。镜像尚未同步该 tag 时是快速 404，下载器会自动换下一个源，
     * 代价远小于国内直连 GitHub 的超时。
     *
     * 附件名固定为 [UpdateEndpoints.CNB_APK_NAME]（不沿用 GitHub 资产名）：
     * 版本是否对得上由 SHA-256 判定，镜像滞后时哈希不匹配即回退 GitHub，
     * 因此镜像仓不需要解析版本号来命名文件。
     */
    private fun AppRelease.withCnbMirror(): AppRelease {
        if (!UpdateEndpoints.CNB_ENABLED || tag.isBlank()) return this
        if (downloads.isEmpty()) return this
        val mirrorUrl = UpdateEndpoints.cnbApkUrl(tag, UpdateEndpoints.CNB_APK_NAME)
        if (downloads.any { it.url == mirrorUrl }) return this
        val mirrored = UpdateDownload(UpdateParsers.labelOf(mirrorUrl), mirrorUrl)
        return copy(downloads = listOf(mirrored) + downloads)
    }
}
