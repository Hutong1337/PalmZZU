package com.palmzzu.app.ui.pickup

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.palmzzu.app.domain.pickup.PickupError
import com.palmzzu.app.domain.pickup.PickupSource
import com.palmzzu.app.ui.components.AuiDialog
import com.palmzzu.app.ui.components.AuiType
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private const val WEB_UA =
    "Mozilla/5.0 (Linux; Android 6.0; Nexus 5 Build/MRA58N) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"

private const val DESKTOP_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"

/**
 * 平台安全验证（WebView）弹窗：淘宝 login_check / 拼多多风控验证失败时展示官方 H5 页面，
 * 用户在页面内完成验证或登录，轮询到所需 Cookie 后自动回调 [onVerified]。
 * 拼多多 psnl_verification 页在移动 UA 下会被风控隐藏内容，需用桌面 UA 渲染。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun PickupWebVerificationDialog(
    error: PickupError.NeedsVerification,
    busy: Boolean,
    onCancel: () -> Unit,
    onVerified: (Map<String, String>) -> Unit,
    useDesktopUa: Boolean = false,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val source = error.source
    val isPdd = source == PickupSource.PDD
    val title = if (isPdd) "拼多多安全验证" else "淘宝安全验证"
    val desc = if (isPdd) {
        "拼多多要求完成一次安全验证。请在下方官方页面完成登录/验证，成功后会自动继续登录。"
    } else {
        "短信验证已通过，淘宝要求完成一次安全验证。请在下方页面完成验证，成功后会自动继续登录。"
    }
    val hosts = if (isPdd) {
        listOf("https://mobile.yangkeduo.com", "https://yangkeduo.com")
    } else {
        listOf(
            "https://login.m.taobao.com",
            "https://m.taobao.com",
            "https://www.taobao.com",
            "https://h5.m.taobao.com",
            "https://main.m.taobao.com",
            "https://pass.tmall.com",
            "https://login.tmall.com",
            "https://www.tmall.com",
            "https://m.tmall.com",
        )
    }
    val required = if (isPdd) setOf("PDDAccessToken") else setOf("unb", "cookie2")

    var status by remember { mutableStateOf("正在加载安全验证页面…") }
    val holder = remember { arrayOfNulls<WebView>(1) }

    DisposableEffect(error.verificationUrl) {
        onDispose {
            holder[0]?.stopLoading()
            holder[0]?.destroy()
            holder[0] = null
        }
    }

    LaunchedEffect(error.verificationUrl, source) {
        delay(700)
        while (isActive) {
            val cookies = readPlatformCookies(hosts)
            if (required.all { !cookies[it].isNullOrBlank() }) {
                CookieManager.getInstance().flush()
                onVerified(cookies)
                break
            }
            delay(600)
        }
    }

    AuiDialog(onDismissRequest = { if (!busy) onCancel() }) {
        Text(title, style = AuiType.CardTitle)
        Text(
            text = desc,
            style = AuiType.Meta,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
        )
        Text(
            text = if (busy) "已验证，正在完成登录…" else status,
            style = AuiType.Meta,
            color = if (!busy && status.startsWith("页面加载失败")) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.primary
            },
            modifier = Modifier.padding(bottom = 6.dp),
        )
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .height(440.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White),
            factory = { ctx ->
                val cm = CookieManager.getInstance()
                cm.setAcceptCookie(true)
                if (isPdd) {
                    clearPlatformCookies(cm, hosts, listOf("PDDAccessToken", "pdd_user_id", "pdd_user_uin"), null)
                    error.cookies.forEach { (k, v) ->
                        cm.setCookie("https://mobile.yangkeduo.com", "$k=$v; Path=/")
                    }
                } else {
                    val taobaoHosts = hosts.filter { it.contains("taobao.com") }
                    val tmallHosts = hosts.filter { it.contains("tmall.com") }
                    val cookieNames = listOf("unb", "cookie2", "_nk_", "tracknick", "_m_h5_tk", "_m_h5_tk_enc")
                    if (taobaoHosts.isNotEmpty()) {
                        clearPlatformCookies(cm, taobaoHosts, cookieNames, ".taobao.com")
                    }
                    if (tmallHosts.isNotEmpty()) {
                        clearPlatformCookies(cm, tmallHosts, cookieNames, ".tmall.com")
                    }
                    error.cookies.forEach { (k, v) ->
                        if (taobaoHosts.isNotEmpty()) {
                            cm.setCookie("https://login.m.taobao.com", "$k=$v; Path=/")
                            cm.setCookie("https://www.taobao.com", "$k=$v; Domain=.taobao.com; Path=/")
                        }
                        if (tmallHosts.isNotEmpty()) {
                            cm.setCookie("https://pass.tmall.com", "$k=$v; Path=/")
                            cm.setCookie("https://www.tmall.com", "$k=$v; Domain=.tmall.com; Path=/")
                        }
                    }
                }
                cm.flush()
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    settings.userAgentString = if (
                        useDesktopUa || error.verificationUrl.contains("psnl_verification.html")
                    ) DESKTOP_UA else WEB_UA
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    if (android.os.Build.VERSION.SDK_INT >= 21) {
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    }
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            status = "正在加载安全验证页面…"
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            status = "请在上方页面完成验证，完成后会自动继续登录"
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?,
                        ) {
                            // 只关心主文档加载失败；页面内跳转 App 的自定义 scheme、统计脚本等子资源失败不影响验证
                            val desc = error?.description?.toString().orEmpty()
                            if (request?.isForMainFrame == true && !desc.contains("ERR_ABORTED")) {
                                status = "页面加载失败（${desc.ifBlank { error?.errorCode.toString() }}），请检查网络或取消重试"
                            }
                        }

                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val scheme = request?.url?.scheme?.lowercase()
                            return scheme != "http" && scheme != "https"
                        }
                    }
                    loadUrl(error.verificationUrl)
                    holder[0] = this
                }
            },
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            if (actionLabel != null && onAction != null) {
                TextButton(onClick = onAction, enabled = !busy) {
                    Text(actionLabel, style = AuiType.Meta)
                }
            }
            TextButton(onClick = onCancel, enabled = !busy) {
                Text(if (busy) "正在完成登录…" else "取消")
            }
        }
    }
}

private fun readPlatformCookies(hostUrls: List<String>): Map<String, String> {
    val cm = CookieManager.getInstance()
    val out = LinkedHashMap<String, String>()
    for (base in hostUrls) {
        val raw = cm.getCookie(base) ?: continue
        raw.split(';').forEach { part ->
            val idx = part.indexOf('=')
            if (idx > 0) {
                val key = part.substring(0, idx).trim()
                val value = part.substring(idx + 1).trim()
                if (key.isNotEmpty() && value.isNotEmpty() && value != "deleted") out[key] = value
            }
        }
    }
    return out
}

private fun clearPlatformCookies(
    cm: CookieManager,
    hostUrls: List<String>,
    names: List<String>,
    domain: String?,
) {
    val domainPart = if (domain.isNullOrBlank()) "" else "; Domain=$domain"
    for (base in hostUrls) {
        for (name in names) {
            cm.setCookie(base, "$name=; Path=/$domainPart; Max-Age=0")
        }
    }
}