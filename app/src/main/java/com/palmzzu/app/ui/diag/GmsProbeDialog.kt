package com.palmzzu.app.ui.diag

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.palmzzu.app.AppGraph
import com.palmzzu.app.BuildConfig
import com.palmzzu.app.core.GMS_HOST

/**
 * 研究生系统探测界面：**登录器 + 记录器**。
 *
 * 为什么是 WebView 而不是原生登录：那个系统走学校统一身份认证的 CAS 跳转，
 * 让用户在**学校自己的页面**上输密码/短信码，我们只负责读它登录后自己发出的接口请求 ——
 * 密码不经过我们，令牌也不用我们保管。
 *
 * 记录原理见 GmsProbe：向页面注入脚本钩住 fetch / XHR，通过 console.log 回传。
 *
 * ## 两个踩过的坑（别再改回去）
 * 1. **按钮必须放顶部**。放底部时，用户一输入（键盘弹起）按钮就被顶出屏幕，点不到。
 * 2. **`loadUrl` 必须等视图测量出高度之后再调**。在 `factory` 里直接 load，页面会按
 *    "视口高度=0"完成首屏布局，整条高度链塌成 0，表现是画面异常/空白
 *    （LibraryScreen 里踩过同一个坑，注释也在那儿）。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GmsProbeDialog(
    onDismiss: () -> Unit,
    onReport: (String) -> Unit,
    /** true = 当登录器用（课表页进来），false = 当自检用（诊断页进来） */
    loginMode: Boolean = false,
) {
    val recorder = remember { AppGraph.gmsProbe.newRecorder() }
    val webRef = remember { mutableStateOf<WebView?>(null) }
    val reinjectRef = remember { mutableStateOf<Runnable?>(null) }
    // 对话框关闭时停掉补注入轮询并销毁 WebView，避免已关闭页面继续存活/占 CPU
    DisposableEffect(Unit) {
        onDispose {
            val wv = webRef.value
            reinjectRef.value?.let { wv?.removeCallbacks(it) }
            wv?.stopLoading()
            wv?.destroy()
            webRef.value = null
        }
    }
    // 登录模式直接从 CAS 登录页进：从 /stu 进在部分网络会无限重定向（见 AppGraph.gmsProbe.CAS_SERVICE_ENTRY 注释）
    val entryUrl = if (loginMode) AppGraph.gmsProbe.CAS_SERVICE_ENTRY else AppGraph.gmsProbe.ENTRY
    var shownUrl by remember { mutableStateOf(entryUrl) }
    var hitCount by remember { mutableIntStateOf(0) }
    var navCount by remember { mutableIntStateOf(0) }
    var ready by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }

    /**
     * 只清掉 CAS 与研究生系统的 cookie，不动其它站点：
     * 上次半途而废的登录会留下旧会话导致 CAS ↔ 研究生系统互相重定向（ERR_TOO_MANY_REDIRECTS），
     * 但 removeAllCookies() 会把图书馆、学习通、雨课堂的登录态一起清掉。
     * 研究生系统的会话 Cookie 挂在 `/stu` 路径下，必须把带路径的 URL 一并清。
     */
    fun resetSessions() {
        com.palmzzu.app.ui.web.WebCookieCleaner.clearForUrls(
            "https://cas.s.zzu.edu.cn/",
            "https://cas.s.zzu.edu.cn/authserver/",
            "https://$GMS_HOST/",
            "https://$GMS_HOST/stu/",
        )
        loadError = null
    }

    /** 登录模式不注入探针钩子：它覆盖 fetch/XHR，登录页用不上，反而可能干扰 CAS 前端流程 */
    fun inject(view: WebView?) {
        if (loginMode) return
        view?.evaluateJavascript(AppGraph.gmsProbe.JS_HOOK, null)
    }

    fun snapshotCookies(url: String) {
        runCatching { recorder.noteCookies(url, CookieManager.getInstance().getCookie(url)) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                // ── 顶部：标题 + 进度 + 按钮（按钮放顶部，键盘弹起也点得到）──────
                Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (loginMode) "登录研究生系统" else "研究生系统自检", style = MaterialTheme.typography.titleMedium)
                            // 计数行只在自检模式出现：登录时它纯属噪音
                            if (!loginMode) {
                                Text(
                                    "已记录请求 $hitCount 条 · 跳转 $navCount 次 · ${if (ready) "页面已加载" else "加载中…"}",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "关闭",
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    // 网址行只给自检/排障看：登录时它是一行技术信息，对用户没意义，
                    // 也容易让人误以为"这是个卡片"。登录模式只留标题、按钮与说明。
                    if (!loginMode) {
                        Text(
                            text = shownUrl,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // 登录模式下没有探针钩子可注入（inject 直接 return），别放一个点了没反应的按钮
                        if (!loginMode) {
                            OutlinedButton(
                                onClick = { inject(webRef.value) },
                                modifier = Modifier.weight(1f),
                            ) { Text("补注入") }
                        }
                        // 登录模式下「重新加载」没有意义（点「重新登录」会清会话再来，
                        // 比单纯重载更干净），只留自检模式用
                        if (!loginMode) {
                            OutlinedButton(
                                onClick = { webRef.value?.loadUrl(entryUrl) },
                                modifier = Modifier.weight(1f),
                            ) { Text("重新加载") }
                        }
                        OutlinedButton(
                            onClick = {
                                loadError = null
                                val wv = webRef.value
                                // 登录模式要**真**清一次会话：CAS 上半途而废的会话会让
                                // CAS ↔ 研究生系统互相重定向（实测 ERR_TOO_MANY_REDIRECTS）；
                                // 只清 CAS/研究生系统域名，保留其它站点登录态。
                                resetSessions()
                                if (loginMode) {
                                    if (wv != null) wv.post { wv.loadUrl(entryUrl) }
                                } else {
                                    wv?.loadUrl(AppGraph.gmsProbe.ENTRY)
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text(if (loginMode) "重新登录" else "清会话重试") }
                        Button(
                            onClick = { onReport(recorder.report()) },
                            modifier = Modifier.weight(1.4f),
                        ) { Text(if (loginMode) "完成登录" else "生成报告") }
                    }
                    Text(
                        if (loginMode) {
                            "用你的研究生账号登录 —— 密码在学校自己的页面上输，我们不接触、也不保存。" +
                                "登录成功、回到研究生系统页面之后，点下面的「完成登录」就能拉课表。" +
                                "这页打不开或反复跳转时，点「重新登录」清掉旧会话再试。"
                        } else {
                            "用你自己的研究生账号登录（密码在学校自己的页面上输）。进去后翻到「课表/我的课程」，" +
                                "再点「生成报告」。报告里只有接口路径与字段名，不含令牌、姓名、学号。"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // ── 下方：网页本体 ─────────────────────────────────────────
                AndroidView(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            if (BuildConfig.DEBUG) WebView.setWebContentsDebuggingEnabled(true)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            // ⚠️ WebView 的默认 UA 里带 "; wv" 标记（"内嵌浏览器"特征）。
                            // 实测：同一个 CAS 地址，系统浏览器能打开、我们的 WebView 却报
                            // ERR_TOO_MANY_REDIRECTS —— 去掉这个标记就恢复了正常浏览器身份。
                            settings.userAgentString = settings.userAgentString
                                .replace("; wv", "")
                                .replace(Regex(" Version/\\d+\\.\\d+"), "")
                            android.util.Log.i(
                                AppGraph.gmsProbe.TAG,
                                "UA=" + settings.userAgentString,
                            )
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
                            // 这个站点入口会在 HTTP/HTTPS 之间跳，不放混合内容会白屏
                            settings.mixedContentMode =
                                android.webkit.WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            setBackgroundColor(android.graphics.Color.WHITE)
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                            // ⚠️ 必须等测量出高度再 load（见类注释第 2 条）
                            fun startOnce(how: String) {
                                if (ready || width <= 0 || height <= 0) return
                                ready = true
                                // 清掉上次残留的站点会话，避免 CAS ↔ 研究生系统来回重定向（只清相关域名）
                                resetSessions()
                                loadUrl(entryUrl)
                            }
                            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> startOnce("layout") }
                            post { startOnce("post") }

                            // 周期性补注入：实测只注入一次容易漏（页面自己的脚本可能在
                            // onPageStarted 之后才装上 XHR，SPA/iframe 更明显），
                            // 所以每隔 1.5 秒补一次。hook 里有 __gmsProbeInstalled 幂等保护，
                            // 重复注入不会重复上报。
                            val wv = this
                            val reinject = object : Runnable {
                                override fun run() {
                                    inject(wv)
                                    wv.postDelayed(this, 1500)
                                }
                            }
                            reinjectRef.value = reinject
                            postDelayed(reinject, 800)

                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    url?.let {
                                        recorder.noteNavigation(it)
                                        navCount++
                                        shownUrl = it
                                        snapshotCookies(it)
                                    }
                                    inject(view)
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    url?.let {
                                        recorder.noteNavigation(it)
                                        shownUrl = it
                                        snapshotCookies(it)
                                    }
                                    inject(view)
                                    // 这个 WebView 里 CSS 的 vh 恒等于 0（见
                                    // docs/interfaces/图书馆WebView灰屏.md）：CAS 登录页靠 100vh 布局，
                                    // 不修就会出现「账号密码登录」和「修改安全手机」叠在一起。
                                    com.palmzzu.app.ui.web.WebViewVhFix.install(view)
                                }
                                /**
                                 * 加载失败必须留证：WebView 自带的错误页只会说"网页无法打开"，
 * 不告诉我们是 DNS、超时、证书还是被拦。
                                 */
                                override fun onReceivedError(
                                    view: WebView?,
                                    request: android.webkit.WebResourceRequest?,
                                    error: android.webkit.WebResourceError?,
                                ) {
                                    val code = error?.errorCode ?: 0
                                    val desc = error?.description?.toString().orEmpty()
                                    val url = request?.url?.toString().orEmpty()
                                    val main = request?.isForMainFrame == true
                                    android.util.Log.w(AppGraph.gmsProbe.TAG, "LOAD-ERR code=$code main=$main desc=$desc url=$url")
                                    if (main) loadError = "加载失败 code=$code：$desc"
                                }

                                override fun onReceivedHttpError(
                                    view: WebView?,
                                    request: android.webkit.WebResourceRequest?,
                                    response: android.webkit.WebResourceResponse?,
                                ) {
                                    val status = response?.statusCode ?: 0
                                    val url = request?.url?.toString().orEmpty()
                                    android.util.Log.w(AppGraph.gmsProbe.TAG, "HTTP-ERR $status url=$url")
                                }
                            }

                            webChromeClient = object : WebChromeClient() {
                                override fun onConsoleMessage(msg: ConsoleMessage): Boolean {
                                    if (recorder.recordConsole(msg.message())) {
                                        hitCount = recorder.hitCount()
                                        return true
                                    }
                                    return false
                                }
                            }
                            webRef.value = this
                        }
                    },
                    update = { webRef.value = it },
                )
            }
        }
    }
}
