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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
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
    // 实测高度到手之前，先给一个**足够大**的高度。
    //
    // 这是这个组件最关键的一点：WebView 的视口一旦小于内容，浏览器会把内容压着排版，
    // 量到的 scrollHeight 也跟着偏小 —— 越量越小，最后几行必被裁。
    // 所以首帧给 1600dp（远超任何答案），排完再收回到实测值。
    val fallback = remember(text) {
        val lines = (text.length / 18f).coerceAtLeast(1f)
        val formulas = text.split("$$").size / 2
        (lines * 26f + formulas * 56f + 32f)
    }
    val density = LocalDensity.current
    // 量到的真实高度（px）；0 = 还没量到
    var measuredPx by remember(text) { mutableIntStateOf(0) }
    // JS 桥回报的高度只增不减：偶尔量到偏小值，不能把已显示的内容又裁回去
    // 页面里量到的是 CSS px，乘 density 才是 Compose 的 px
    val scale = density.density
    val onMeasured: (Int) -> Unit = { cssPx ->
        val devicePx = (cssPx * scale).toInt()
        if (devicePx > measuredPx) measuredPx = devicePx
    }
    // 桥没回来（或页面里报错）时兜底：2 秒后按估值收，别让页面一直留一大块空白
    LaunchedEffect(text) {
        delay(2000)
        if (measuredPx == 0) measuredPx = (fallback * scale).toInt()
    }
    // 高度 = 页面里量到的 CSS 高度 × density。
    //
    // 之前直接把 CSS px 当成设备 px 用，差了整整一个 density（模拟器上 419 CSS px
    // 实际约 1150 设备 px），卡片永远比内容矮一截 —— 表现就是"最后几行看不到、
    // 也滑不动"。WebView 内部滚动在 Compose 的 verticalScroll 里会被父级手势抢走，
    // 所以这里不搞内滚，**整段展开**，滚动交给页面。
    val heightDp = if (measuredPx > 0) {
        with(density) { measuredPx.toDp() }
    } else {
        1600.dp
    }

    var articleWebView by remember { mutableStateOf<WebView?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            articleWebView?.let {
                it.stopLoading()
                it.destroy()
            }
            articleWebView = null
        }
    }

    AndroidView(
        factory = { context ->
            WebView(context).apply {
                articleWebView = this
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
                // 不参与内滚：整段展开，滚动交给外层页面
                isNestedScrollingEnabled = false
                // JS 桥在后台线程回调，必须回到主线程改 Compose 状态
                addJavascriptInterface(HeightMeter { px -> post { onMeasured(px) } }, "PalmMeasure")
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        pushRender(view, text, color, fontSizeSp)
                    }
                }
                loadUrl("file:///android_asset/math/render.html")
            }
        },
        update = { webView ->
            pushRender(webView, text, color, fontSizeSp)
        },
        modifier = modifier
            .fillMaxWidth()
            .height(heightDp)
            // 量到真实高度前先隐藏，避免闪一大块空白
            .alpha(if (measuredPx > 0) 1f else 0f),
    )
}

/**
 * 量高度的脚本。
 *
 * 之前用 `evaluateJavascript` 轮询，公式多的答案会量早（KaTeX 还没排完），
 * 拿到偏小的值就把内容裁掉了。改成从页面里主动回报：
 *  ① render() 之后立刻报一次；
 *  ② 字体加载完（document.fonts.ready）再报一次；
 *  ③ 60/400/1200ms 各补一次，覆盖排版抖动。
 * 桥见 [HeightMeter]。
 */
private const val MEASURE_JS = "(function(){try{" +
    "function m(){try{var r=document.getElementById('root');" +
    // 只量 #root 的内容盒：scrollHeight 会把视口高度算进来，
    // 首帧给了 1600dp 就会量回 1600，永远收不回去。
    "var h=r?Math.ceil(r.getBoundingClientRect().height):0;" +
    "if(h>0)window.PalmMeasure.onHeight(h);}catch(e){}}" +
    "m();setTimeout(m,60);setTimeout(m,400);setTimeout(m,1200);" +
    "if(document.fonts&&document.fonts.ready){document.fonts.ready.then(function(){m();setTimeout(m,200);});}" +
    "}catch(e){}})()"

/** WebView → Compose 回填高度 */
private class HeightMeter(private val report: (Int) -> Unit) {
    @android.webkit.JavascriptInterface
    fun onHeight(px: Int) {
        report(px)
    }
}

private fun pushRender(webView: WebView?, text: String, color: Color, fontSizeSp: Float) {
    if (webView == null) return
    val payload = JSONObject().apply {
        put("text", text)
        put("fontSize", fontSizeSp)
        put("color", hexColor(color))
    }.toString()
    // 页面脚本可能还没就绪：render 未定义时稍后重试，别静默失败
    val call = "(function(){try{if(typeof render==='function'){render(${JSONObject.quote(payload)});}" +
        "else{setTimeout(function(){try{render(${JSONObject.quote(payload)});}catch(e){}},150);}}" +
        "catch(e){}})()"
    webView.evaluateJavascript(call, null)
    // 渲染完成后主动回报高度；字体加载完再报一次（KaTeX 字体换了行高会变）
    webView.evaluateJavascript(MEASURE_JS, null)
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
