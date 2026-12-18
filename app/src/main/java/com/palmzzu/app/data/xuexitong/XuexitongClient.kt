package com.palmzzu.app.data.xuexitong

import com.palmzzu.app.domain.xuexitong.XuexitongNotice
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

/** 单次拉取通知的结果（会话失效 / 网络错误 / 解析失败分开，状态机据此决定是否重试或提示重登）。 */
sealed interface NoticeFetchResult {
    data class Success(val notices: List<XuexitongNotice>) : NoticeFetchResult
    data object SessionExpired : NoticeFetchResult
    data class NetworkError(val message: String) : NoticeFetchResult
    data class ParseFailed(val message: String) : NoticeFetchResult
}

/** 通知拉取口（Repository 依赖它，单测可替换成假实现）。 */
interface XuexitongNoticeClient {
    suspend fun fetchNotices(cookies: String): NoticeFetchResult
}

/**
 * 学习通只读 HTTP 客户端。
 *
 * 2026-12-17 真机实测（小米 15 / 登录态来自作业系统 WebView）：
 *  - `GET /pc/notice/myNotice` 是**收件箱网页**（200 HTML，里面带 `passport2Domain`
 *    配置串，会被登录页判定误伤），不是数据接口；
 *  - 网页的列表数据由 `POST /pc/notice/getNoticeList`（表单参数 `type=2` 我接收的）
 *    返回 JSON：`{status, notices:{list, lastPage, lastGetId}, topNotices, urgentNotices, …}`；
 *  - 未登录时该接口 302 到 `passport2.chaoxing.com/login` → 判会话失效。
 *
 * - 只读：这里只发列表查询的 POST，不写任何东西、不自动提交、不碰考试作答。
 * - 会话 Cookie 由 WebView 捕获后经 `XuexitongSessionStore` 传入，client 不持有 CookieJar；
 *   调用方的 OkHttp 必须 `followRedirects = false`（见 `HttpClients.xuexitong`）：
 *   302 到 passport 登录页要当作会话失效，不能把 Cookie 带去别的域。
 * - 日志只有方法 + 路径（`SafeLogInterceptor`），不含 Cookie 与响应体。
 */
class XuexitongClient(private val client: OkHttpClient) : XuexitongNoticeClient {

    override suspend fun fetchNotices(cookies: String): NoticeFetchResult {
        if (cookies.isBlank()) return NoticeFetchResult.SessionExpired
        val request = listRequest(cookies)
        return withContext(Dispatchers.IO) {
            try {
                client.newCall(request).execute().use { resp ->
                    when {
                        resp.code == 401 || resp.code == 403 -> NoticeFetchResult.SessionExpired
                        resp.isRedirect -> {
                            val location = resp.header("Location")
                            if (isLoginLocation(location)) {
                                NoticeFetchResult.SessionExpired
                            } else {
                                NoticeFetchResult.ParseFailed("HTTP ${resp.code} 重定向")
                            }
                        }
                        !resp.isSuccessful -> NoticeFetchResult.ParseFailed("HTTP ${resp.code}")
                        else -> {
                            val body = resp.body?.string().orEmpty()
                            when (val parsed = XuexitongParser.parse(body)) {
                                NoticeParseResult.LoginPage -> NoticeFetchResult.SessionExpired
                                is NoticeParseResult.Failed -> NoticeFetchResult.ParseFailed(parsed.reason)
                                is NoticeParseResult.Ok -> NoticeFetchResult.Success(parsed.notices)
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                NoticeFetchResult.NetworkError(e.javaClass.simpleName)
            } catch (e: Exception) {
                NoticeFetchResult.NetworkError(e.javaClass.simpleName)
            }
        }
    }

    companion object {
        /** 网页版收件箱（只用作 Referer；它返回 HTML，不是数据接口） */
        const val PAGE_URL = "https://notice.chaoxing.com/pc/notice/myNotice"

        /** 收件箱列表数据接口（POST 表单） */
        const val LIST_URL = "https://notice.chaoxing.com/pc/notice/getNoticeList"

        const val MOOC1_BASE = "https://mooc1-api.chaoxing.com"

        /**
         * 列表接口请求（与网页版收件箱首屏加载的参数一致：`type=2` 我接收的）。
         * 探测自检（`XuexitongProbe`）与正式拉取共用，避免两边参数漂移。
         */
        fun listRequest(cookies: String, url: String = LIST_URL): Request = Request.Builder()
            .url(url)
            .header("Cookie", cookies)
            .header("Accept", "application/json, text/javascript, */*; q=0.01")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", PAGE_URL)
            .post(
                FormBody.Builder()
                    .add("type", "2")
                    .add("notice_type", "")
                    .add("lastValue", "")
                    .add("sort", "")
                    .add("folderUUID", "")
                    .add("kw", "")
                    .add("startTime", "")
                    .add("endTime", "")
                    .add("gKw", "")
                    .add("gName", "")
                    .add("year", "")
                    .add("tag", "")
                    .add("fidsCode", "")
                    .add("queryFolderNoticePrevYear", "0")
                    .add("filterSenderPuids", "")
                    .add("filterTags", "")
                    .build(),
            )
            .build()

        /**
         * 路径归一化（复刻泥工 `oz3` 的规则）：
         * `http(s)://` 开头原样；`/` 开头拼 `https://mooc1-api.chaoxing.com`；
         * 其余（相对路径）拼 `https://mooc1-api.chaoxing.com/`。
         */
        fun normalizeUrl(path: String): String {
            val p = path.trim()
            if (p.startsWith("http://") || p.startsWith("https://")) return p
            return if (p.startsWith("/")) MOOC1_BASE + p else "$MOOC1_BASE/$p"
        }

        /** 3xx 的 Location 是否指向登录（passport / login / sso）；没有 Location 的 3xx 也按失效处理。 */
        fun isLoginLocation(location: String?): Boolean {
            val loc = location?.trim()?.lowercase().orEmpty()
            if (loc.isEmpty()) return true
            return loc.contains("passport") || loc.contains("login") || loc.contains("sso")
        }
    }
}
