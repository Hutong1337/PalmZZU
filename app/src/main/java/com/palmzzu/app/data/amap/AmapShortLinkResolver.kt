package com.palmzzu.app.data.amap

import com.palmzzu.app.domain.AmapNav
import com.palmzzu.app.domain.NavParseResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.util.concurrent.TimeUnit

/**
 * 高德「位置分享」短链展开（1.1.0）。
 *
 * 现状：高德 App 里「分享 → 复制链接」给出的是 `https://surl.amap.com/xxxx` 短链，
 * 本身不含坐标。打开它会被 302 到 `https://m.amap.com/callAPP?...`，重定向后的 URL 里带着
 *
 *   ...&mo=http%3A%2F%2Fm.amap.com%2F%3Fp%3DB0FFF340SW%2C34.81705799352497%2C113.535777926445%2C郑州大学…
 *
 * 也就是 `p=POIID,纬度,经度,名称,地址`。所以这里只做两件事：跟随重定向拿到最终 URL，
 * 再把 URL（以及页面正文兜底）交给 [AmapNav.parse] 做坐标提取与方向纠正。
 *
 * 纯解析仍留在 domain/AmapNav（可单测）；网络只在这一层，超时 15s，失败给可操作的提示。
 */
object AmapShortLinkResolver {

    private const val UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    /**
     * 解析用户粘贴的内容：本地能解析就直接用，短链才联网展开。
     *
     * 注意：不要在网络线程外调用；本函数自己切到 IO。
     */
    suspend fun resolve(raw: String): NavParseResult = withContext(Dispatchers.IO) {
        val text = raw.trim()
        if (text.isEmpty()) return@withContext NavParseResult.Failed("先粘贴高德里的路径点或分享链接")
        if (!AmapNav.looksLikeShortLink(text)) return@withContext AmapNav.parse(text)

        // 用户常把整段分享文本贴进来（地点名/地址/链接），请求只能用其中的 URL。
        val target = AmapNav.extractUrl(text) ?: text
        val request = Request.Builder()
            .url(target)
            .header("User-Agent", UA)
            .get()
            .build()
        runCatching {
            client.newCall(request).execute().use { resp -> expand(resp) }
        }.getOrElse { err ->
            val detail = err.message ?: err::class.java.simpleName
            val reason = if (detail.contains("CLEARTEXT", ignoreCase = true)) {
                "高德短链跳到了明文 http 页面，系统不允许连接。"
            } else {
                "短链联网解析失败：$detail。"
            }
            NavParseResult.Failed("$reason 可以改用高德详情页里的「经度,纬度」直接粘贴")
        }
    }

    /** 重定向后的最终 URL / 页面正文里找坐标；先 URL 后正文，都是本地纯解析。 */
    private fun expand(resp: Response): NavParseResult {
        if (!resp.isSuccessful) {
            return NavParseResult.Failed("短链打开失败（HTTP ${resp.code}），稍后再试或换「分享 → 复制链接」")
        }
        val finalUrl = resp.request.url.toString()
        val body = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
        // 高德把参数套了两层 URL 编码；正文里也可能直接带 lat/lon，作为最后兜底。
        val candidates = AmapNav.decodedCandidates(finalUrl) + body.take(300_000)
        for (candidate in candidates) {
            when (val r = AmapNav.parse(candidate)) {
                is NavParseResult.Ok -> return r
                is NavParseResult.Failed -> Unit
            }
        }
        return NavParseResult.Failed(
            "短链能打开，但里面没有坐标。请在高德地图里打开该地点 → 分享 → 复制链接；" +
                "或直接粘贴形如 113.531,34.817 的坐标",
        )
    }
}
