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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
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
    // 兜底高度：渲染完成、量到真实高度之前先用它占位。
    // 真实高度由 [measureHeight] 从页面里读 —— 公式多的答案用估值一定偏小，
    // 偏小就会把最后几行裁掉（用户截图里的现象）。
    val estimated = remember(text) {
        val lines = (text.length / 18f).coerceAtLeast(1f)
        val formulas = text.split("$$").size / 2
        (lines * 24f + formulas * 30f + 28f)
    }
    // 量到的真实高度（px）；0 = 还没量到
    var measuredPx by remember(text) { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val heightDp = if (measuredPx > 0) {
        with(density) { measuredPx.toDp() }
    } else {
        estimated.dp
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
                // 让外层 Column 滚动：WebView 自己不滚，高度随内容走
                isNestedScrollingEnabled = false
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        pushRender(view, text, color, fontSizeSp)
                        measureHeight(view) { measuredPx = it }
                    }
                }
                loadUrl("file:///android_asset/math/render.html")
            }
        },
        update = { webView ->
            pushRender(webView, text, color, fontSizeSp)
            measureHeight(webView) { measuredPx = it }
        },
        modifier = modifier
            .fillMaxWidth()
            .height(heightDp),
    )
}

/**
 * 读页面的真实高度并回填。
 *
 * 量两次：KaTeX 首帧排版完成后一次，字体加载完再一次（字体换了行高会变）。
 * 高度只增不减 —— 偶尔量到偏小的值把已显示的内容又裁回去，比多留几十 dp 更糟。
 */
private fun measureHeight(webView: WebView?, onMeasured: (Int) -> Unit) {
    if (webView == null) return
    val probe = "(function(){try{" +
        "var r=document.getElementById('root');" +
        "var h=Math.max(document.documentElement.scrollHeight, Math.ceil(r.getBoundingClientRect().height));" +
        "return Math.ceil(h);}catch(e){return 0;}})()"
    fun run() {
        webView.evaluateJavascript(probe) { raw ->
            val px = raw?.trim('"')?.toFloatOrNull()?.toInt() ?: 0
            if (px > 0) onMeasured(px)
        }
    }
    webView.postDelayed({ run() }, 120L)
    webView.postDelayed({ run() }, 600L)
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
