package com.palmzzu.app.ui.homework

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONObject

/**
 * 用 KaTeX 把带 `$…$` 的文本排版成公式，效果对齐 DeepSeek 网页版：
 * 行间公式居中成行、分式与根号按数学规范绘制、变量自动斜体。
 *
 * 为什么不自己在 Compose 里画：手写的上下分式只能算「能看懂」，
 * 做不到基线对齐、括号自适应、积分号与上下限的间距 —— 观感割裂。
 *
 * **高度是这个组件最容易踩的坑**：WebView 若一开始就受限于内容实际高度，
 * 浏览器会把内容压着排版，`contentHeight`/`scrollHeight` 全部偏小
 * （实测差三成以上，最后一段公式被裁）。所以先用一个很大的高度
 * （4000dp，靠 requiredHeight 不撑开页面）让 KaTeX 完整排完，
 * 量到真实高度后再收回来；只量一次。
 */
@Composable
fun MathArticle(
    text: String,
    modifier: Modifier = Modifier,
    fontSizeSp: Float = 15f,
) {
    if (text.isBlank()) return

    val color = LocalContentColor.current
    // 高度按内容长度估算：WebView 的高度测量在这个场景下不可靠
    // （受视口限制时 contentHeight/scrollHeight 都会偏小，最后一段公式被裁）。
    // 估算宁大勿小，多出的几十 dp 看不出来，少一行公式却很明显。
    val estimated = remember(text) {
        val lines = (text.length / 18f).coerceAtLeast(1f)
        val formulas = text.split("$$").size / 2
        (lines * 24f + formulas * 30f + 28f)
    }

    AndroidView(
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(AndroidColor.TRANSPARENT)
                settings.javaScriptEnabled = true
                settings.allowFileAccess = true
                // 本地页要引用同目录的 katex.min.css 与 fonts，不打开这两个开关样式会静默失效。
                @Suppress("DEPRECATION")
                settings.allowFileAccessFromFileURLs = true
                @Suppress("DEPRECATION")
                settings.allowUniversalAccessFromFileURLs = true
                settings.blockNetworkLoads = true
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                overScrollMode = WebView.OVER_SCROLL_NEVER

                // 估少了也能滑：WebView 内部保留滚动，内容不会被裁掉。
                isVerticalScrollBarEnabled = false
                webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                        android.util.Log.i(
                            "MathArticle",
                            "${message.message()} @${message.lineNumber()}",
                        )
                        return true
                    }
                }
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        pushRender(view, text, color, fontSizeSp)
                    }
                }
                loadUrl("file:///android_asset/math/render.html")
            }
        },
        update = { webView -> pushRender(webView, text, color, fontSizeSp) },
        modifier = modifier
            .fillMaxWidth()
            .height(estimated.dp),
    )
}

private fun pushRender(webView: WebView?, text: String, color: Color, fontSizeSp: Float) {
    if (webView == null) return
    val payload = JSONObject().apply {
        put("text", text)
        put("fontSize", fontSizeSp)
        put("color", hexColor(color))
    }.toString()
    webView.evaluateJavascript("render(${JSONObject.quote(payload)})", null)
}

private fun hexColor(color: Color): String {
    val argb = color.toArgb()
    // CSS 的 8 位十六进制是 #RRGGBBAA，不是 Android 的 #AARRGGBB，
    // 把 alpha 放前面会让文字整段变透明。
    return String.format(
        "#%02X%02X%02X",
        AndroidColor.red(argb),
        AndroidColor.green(argb),
        AndroidColor.blue(argb),
    )
}
