package com.palmzzu.app.data.amap

import com.palmzzu.app.domain.AmapNav
import com.palmzzu.app.domain.NavParseResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * 高德「位置分享」短链展开。
 *
 * 关键事实（2026-12-09 实测）：`https://surl.amap.com/xxxx` 的第一跳 302 已经指向
 * `https://wb.amap.com/?p=POIID,纬度,经度,名称,地址`——坐标在这一跳就齐了；
 * 后面的 `http://m.amap.com/callAPP?...` 只是「唤起高德 App」的中转页，既不该跟、也过不去
 * （Android 对 `http://` 明文直接抛 `CLEARTEXT ... not permitted`）。
 *
 * 所以本类**不跟随任何重定向**（followRedirects / followSslRedirects 都关）：
 *  1. 发一次 GET，只读 `Location` 头；
 *  2. Location 里能解析出坐标就立刻返回——全程只有 1 个 https 请求，没有任何 http；
 *  3. 解析不到才把 Location 的 `http://` 手动改写成 `https://` 再跟一跳（最多 3 跳）；
 *  4. 网络抖动按 2 次重试 + 退避处理；不以 HTTP 200 判成功，只以「能解析出坐标」为准。
 *
 * 纯解析仍在 domain/AmapNav（可单测），本层只负责网络与跳转。
 */
object AmapShortLinkResolver {

    private const val UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

    /** 一次不跟随重定向的响应：只看状态码、Location 与正文片段 */
    internal data class Hop(val code: Int, val location: String?, val body: String = "")

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    suspend fun resolve(raw: String): NavParseResult = withContext(Dispatchers.IO) {
        val text = raw.trim()
        if (text.isEmpty()) return@withContext NavParseResult.Failed("先粘贴高德里的路径点或分享链接")
        // 本地就能解析的（坐标、带 position= 的完整链接）不联网
        if (!AmapNav.looksLikeShortLink(text)) return@withContext AmapNav.parse(text)
        resolveWith(text) { url -> httpGet(url) }
    }

    /** 可注入 fetch 的核心逻辑，便于单测覆盖跳转/重试/断网分支 */
    internal fun resolveWith(raw: String, get: (String) -> Hop): NavParseResult {
        val text = raw.trim()
        var url = httpsOnly(AmapNav.extractUrl(text) ?: text)
        val visited = LinkedHashSet<String>()
        var hops = 0
        while (hops < MAX_HOPS && visited.add(url)) {
            hops++
            val resp = try {
                getWithRetry(get, url)
            } catch (e: Exception) {
                return NavParseResult.Failed(networkMessage(e))
            }
            val location = resp.location?.trim().orEmpty()
            if (location.isNotEmpty()) {
                // 第一跳 Location 就可能已经带坐标（高德目前就是这样）
                parseAny(location)?.let { return NavParseResult.Ok(it) }
                // 没有坐标才继续，且强制升级 https，绝不去请求 http
                url = httpsOnly(resolveLocation(url, location))
                continue
            }
            // 200 且没有 Location：正文兜底（callAPP 页偶尔内嵌坐标）
            parseAny(resp.body)?.let { return NavParseResult.Ok(it) }
            return NavParseResult.Failed(
                "短链能打开，但里面没有坐标。请在高德地图里打开该地点 → 分享 → 复制链接；" +
                    "或直接粘贴形如 113.531,34.817 的坐标（不联网也能用）",
            )
        }
        return NavParseResult.Failed("短链跳转太多次，没找到坐标；可以改用高德详情页里的坐标直接粘贴")
    }

    private fun getWithRetry(get: (String) -> Hop, url: String): Hop {
        var last: Exception? = null
        repeat(MAX_ATTEMPTS) { attempt ->
            try {
                return get(url)
            } catch (e: Exception) {
                last = e
                if (attempt < MAX_ATTEMPTS - 1) {
                    Thread.sleep(BACKOFF_MS * (attempt + 1))
                }
            }
        }
        throw last ?: IOException("短链请求失败")
    }

    private fun httpGet(url: String): Hop {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .get()
            .build()
        client.newCall(request).execute().use { resp ->
            return Hop(
                code = resp.code,
                location = resp.header("Location"),
                body = runCatching { resp.body?.string().orEmpty().take(120_000) }.getOrDefault(""),
            )
        }
    }

    /** Location 可能套一层/两层 percent-encoding，也可能中文按 latin-1 解出乱码；逐层尝试解析 */
    private fun parseAny(raw: String): com.palmzzu.app.domain.NavPoint? {
        if (raw.isBlank()) return null
        for (candidate in AmapNav.decodedCandidates(raw)) {
            val parsed = AmapNav.parse(candidate)
            if (parsed is NavParseResult.Ok) return parsed.point
        }
        return null
    }

    private fun networkMessage(e: Exception): String {
        val detail = e.message ?: e::class.java.simpleName
        return if (e is IOException) {
            "网络不可用（$detail），短链需要联网解析；也可以直接粘贴 113.531,34.817 这样的坐标"
        } else {
            "短链解析失败：$detail。可以改用高德详情页里的坐标直接粘贴"
        }
    }

    /** 绝不发 http：缺 scheme 补 https，`http://` 一律升级 */
    internal fun httpsOnly(url: String): String {
        val u = url.trim()
        return when {
            u.startsWith("http://", ignoreCase = true) -> "https://" + u.substring(7)
            u.startsWith("https://", ignoreCase = true) -> u
            u.startsWith("//") -> "https:$u"
            u.isEmpty() -> u
            else -> "https://$u"
        }
    }

    private fun resolveLocation(base: String, location: String): String = runCatching {
        URI(base).resolve(location.trim()).toString()
    }.getOrDefault(location.trim())

    private const val MAX_HOPS = 3
    private const val MAX_ATTEMPTS = 3
    private const val BACKOFF_MS = 350L
}
