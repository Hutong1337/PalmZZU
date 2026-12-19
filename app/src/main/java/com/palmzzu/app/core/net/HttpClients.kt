package com.palmzzu.app.core.net

import com.palmzzu.app.BuildConfig
import com.palmzzu.app.core.log.AppLog
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * OkHttp 客户端工厂。
 *
 * 关键点：**每个上游系统一个独立 client**。教务与图书馆都依赖 cookie / 令牌，
 * 共用一个 client 会让两套会话互相污染。
 *
 * 全部使用 followRedirects = false 的变体由调用方按需选择：
 * 一卡通拿 tid 必须自己读 Location 头。
 */
object HttpClients {

    private const val UA_DEFAULT = "okhttp/3.12.1"

    /** 请求头复刻：学校服务对 UA / Accept 敏感，缺了可能被拒或被当成爬虫 */
    private class HeaderInterceptor : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            val builder = request.newBuilder()
            // 只补默认值，不覆盖调用方显式设置的 UA
            // （统一认证的登录/MFA 请求要用 SWSuperApp/1.1.1()，取公钥要用 okhttp/3.12.1）
            if (request.header("User-Agent") == null) {
                builder.header("User-Agent", UA_DEFAULT)
            }
            if (request.header("Accept") == null) {
                builder.header("Accept", "application/json, text/plain, */*")
            }
            return chain.proceed(builder.build())
        }
    }

    /**
     * 每主机最小请求间隔。
     *
     * 有实证支撑：旧项目 1 分钟轮询 15 分钟，16 条读数完全相同 —— 高频轮询既无意义
     * 又增加被风控识别的风险。这里从架构上兜住下限。
     */
    private class RateLimitInterceptor(private val minIntervalMs: Long) : Interceptor {
        private val lastCallAt = ConcurrentHashMap<String, Long>()

        override fun intercept(chain: Interceptor.Chain): Response {
            val host = chain.request().url.host
            synchronized(lastCallAt) {
                val now = System.currentTimeMillis()
                val last = lastCallAt[host] ?: 0L
                val wait = minIntervalMs - (now - last)
                if (wait > 0) Thread.sleep(wait)
                lastCallAt[host] = System.currentTimeMillis()
            }
            return chain.proceed(chain.request())
        }
    }

    /**
     * 只记录方法 + 路径 + 状态码（**不含查询参数、请求头与响应体**，避免把 token / 手机号写进日志）。
     * 除 debug 的 logcat 外，同时写入应用内近期日志，供「更多 → 导出日志」导出。
     */
    private class SafeLogInterceptor : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            val path = request.url.encodedPath
            val response = try {
                chain.proceed(request)
            } catch (e: Exception) {
                val line = "${request.method} $path 失败: ${e.javaClass.simpleName}"
                AppLog.behavior("NET", line)
                if (BuildConfig.DEBUG) android.util.Log.w("PalmZZU", line)
                throw e
            }
            val line = "${request.method} $path → ${response.code}"
            AppLog.behavior("NET", line)
            if (BuildConfig.DEBUG) {
                android.util.Log.d(
                    "PalmZZU",
                    "$line (${response.body?.contentLength() ?: -1}B)",
                )
            }
            return response
        }
    }

    /** 网关自动认证（NoxGatewayClient）需要自组 client：跟重定向 + 内存 cookie jar */
    internal fun builder(minIntervalMs: Long) = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .addInterceptor(HeaderInterceptor())
        .addInterceptor(RateLimitInterceptor(minIntervalMs))
        .addInterceptor(SafeLogInterceptor())

    /** CAS 统一认证：不需要 cookie 持久化，不需要跟随重定向 */
    val cas: OkHttpClient by lazy {
        builder(minIntervalMs = 300).followRedirects(false).build()
    }

    /** 一卡通：日常查询（跟随重定向无所谓，但统一关掉更可控） */
    val ecard: OkHttpClient by lazy {
        builder(minIntervalMs = 300).followRedirects(false).build()
    }

    /** 教务 EAS：同样是纯 JSON API，只需要 Authorization 头 */
    val eas: OkHttpClient by lazy {
        builder(minIntervalMs = 300).followRedirects(false).build()
    }

    /**
     * 图书馆空间预约（order.lib.zzu.edu.cn）：校外只能走明文 HTTP:80（已放行白名单）。
     *
     * ⚠️ **不跟随重定向**：请求里手动带了 `Cookie`/`Authorization` 头（OkHttp 对自定义
     * 请求头不做跨域剥离），跟着 302 走到别的域就会把会话凭据带出去。记录接口本身
     * 不跳转；`/v4/login/cas` 那条兑票链是 WebView 的事，不走这个 client。
     */
    val lib: OkHttpClient by lazy {
        builder(minIntervalMs = 300).followRedirects(false).build()
    }

    /**
     * 学习通通知（只读）：会话由作业系统 WebView 捕获后存进 TokenStore，请求时手动带
     * Cookie 头 —— 这个 client **不持有 CookieJar**，也**不跟随重定向**（302 到 passport
     * 登录页要当作"会话过期"，不能把会话 Cookie 带去别的域）。
     */
    val xuexitong: OkHttpClient by lazy {
        builder(minIntervalMs = 300).followRedirects(false).build()
    }

    /**
     * 快递平台账号同步（拼多多 / 顺丰 / 淘宝·菜鸟，仅短信验证码会话）：各平台独立会话与限速，
     * 不跟随重定向、不持 CookieJar，Cookie 由适配器按请求手动带。
     * 平台本身风控严格，主机级最小间隔 300ms 只是底线；适配器内部还会有自己的节流。
     */
    val pickup: OkHttpClient by lazy {
        builder(minIntervalMs = 300).followRedirects(false).build()
    }

    /**
     * 静态资源（页面图片、二维码）：要跟重定向、要带 Referer 才不被图床拒绝。
     * 不挂 cookie —— 这里只下载登录页上的二维码原图，不碰任何账号凭据。
     */
    val asset: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .retryOnConnectionFailure(true)
            .addInterceptor(HeaderInterceptor())
            .addInterceptor(SafeLogInterceptor())
            .build()
    }
}
