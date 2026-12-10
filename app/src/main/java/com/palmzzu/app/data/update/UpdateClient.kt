package com.palmzzu.app.data.update

import com.palmzzu.app.core.UpdateEndpoints
import com.palmzzu.app.domain.AppRelease
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * 版本探测：只问 GitHub Releases。
 *
 * 设计取舍：
 *  · 单源：项目只在 GitHub 发版，多源只会带来「哪个源更新」的不一致问题；
 *    兜底不靠第二个源，靠**浏览器打开 Releases 页**（见 `UpdateEndpoints.RELEASES_PAGE`）。
 *  · 失败**不抛异常**，只返回 null：这是"有没有新版"的检查，不是关键业务；
 *    静默失败符合既有约定（红点不误报、不弹错误）。
 *  · 不做本地缓存：节流在 [UpdateCenter] 用持久化时间戳做（24 小时），
 *    手动检查必须拿到最新结果，缓存反而会让"我明明发了新版却查不到"。
 */
object UpdateClient {

    private const val USER_AGENT = "PalmZZU-Android"

    private val http = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    /** 拉最新 Release；网络失败/非 2xx/解析失败都返回 null（调用方保持静默） */
    suspend fun fetch(): AppRelease? = withContext(Dispatchers.IO) {
        runCatching { fetchGithub() }.getOrNull()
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
}
