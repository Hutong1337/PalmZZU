package com.palmzzu.app.ui.homework

import android.graphics.Color as AndroidColor
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.palmzzu.app.BuildConfig
import kotlinx.coroutines.delay
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * 用 KaTeX 把带 `$…$`、`$$…$$` 的文本排版成公式；正文支持轻量 Markdown
 * （`###` 标题、有序/无序列表、`**加粗**`、段落换行），效果对齐 DeepSeek 网页版。
 *
 * 高度策略（这个组件最容易踩的坑）：
 * - 首帧用估算高度（限制在 96–420dp），绝不再给 1600dp 的超大占位；
 * - 页面里用 ResizeObserver + document.fonts.ready + 一次 rAF 主动回报高度；
 * - 每次渲染带递增 seq，旧 seq 的迟到回报直接忽略；
 * - 高度变大立即更新，缩小只在 stable=true（字体/布局已稳定）时接受，避免闪跳或裁切。
 */
@Composable
fun MathArticle(
    text: String,
    modifier: Modifier = Modifier,
    fontSizeSp: Float = 15f,
    useNativeMath: Boolean = BuildConfig.NATIVE_MATH,
) {
    if (text.isBlank()) return

    // 原生公式 PoC：默认关闭；-PnativeMath=true 时优先走 JLatexMath，
    // 含 CJK 的公式（JLatexMath-Android 0.2.0 无中文字体）仍回退 WebView+KaTeX。
    if (useNativeMath) {
        val blocks = remember(text) { NativeMathParser.parse(text) }
        if (!NativeMathParser.hasCjkFormula(blocks)) {
            NativeMathArticle(blocks = blocks, modifier = modifier, fontSizeSp = fontSizeSp)
            return
        }
    }

    val color = LocalContentColor.current
    val density = LocalDensity.current
    val densityRef = rememberUpdatedState(density)
    val payload = remember(text, color, fontSizeSp) {
        JSONObject().apply {
            put("text", text)
            put("fontSize", fontSizeSp)
            put("color", hexColor(color))
        }.toString()
    }
    val latestPayload by rememberUpdatedState(payload)
    val latestText by rememberUpdatedState(text)

    val fallbackDp = remember(text) { MathArticleHeightPolicy.estimateHeightDp(text) }

    // 以下状态都不带 key：JS 桥与 WebView 回调只创建一次，必须始终读写同一组状态对象。
    var measuredPx by remember { mutableIntStateOf(0) }
    var measuredText by remember { mutableStateOf<String?>(null) }
    var revealFallback by remember { mutableStateOf(false) }
    var pageReady by remember { mutableStateOf(false) }
    var lastPushed by remember { mutableStateOf<String?>(null) }
    var currentSeq by remember { mutableIntStateOf(0) }
    val seqCounter = remember { intArrayOf(0) }
    var articleWebView by remember { mutableStateOf<WebView?>(null) }

    // 测量前透明；超过 2 秒仍没回报（JS 异常等）则按估值显示，避免整块内容一直隐身。
    LaunchedEffect(text) {
        delay(2_000)
        if (measuredText != text || measuredPx == 0) revealFallback = true
    }

    // 只有当前文本对应的测量值才生效；换文本后先按 fallback 展示，等新 seq 回报。
    val hasMeasurement = measuredText == text && measuredPx > 0
    val heightDp = if (hasMeasurement) {
        with(density) { measuredPx.toDp() }
    } else {
        fallbackDp.dp
    }

    fun push(webView: WebView, force: Boolean = false) {
        if (!force && (!pageReady || lastPushed == latestPayload)) return
        val nextSeq = seqCounter[0] + 1
        seqCounter[0] = nextSeq
        currentSeq = nextSeq
        measuredText = latestText
        measuredPx = 0
        revealFallback = false
        lastPushed = latestPayload
        val quotedPayload = JSONObject.quote(latestPayload)
        val call = "(function(){try{" +
            "var p=$quotedPayload;" +
            "if(typeof window.__palmRender==='function'){window.__palmRender(p,$nextSeq);}" +
            "else if(typeof window.render==='function'){window.render(p,$nextSeq);}" +
            "}catch(e){}})()"
        webView.evaluateJavascript(call, null)
    }

    DisposableEffect(Unit) {
        onDispose {
            articleWebView?.let {
                // 先摘掉 JS bridge 再销毁，避免 WebView 析构期间仍有脚本回调进 Compose 状态。
                it.removeJavascriptInterface("PalmMeasure")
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
                // 本地页要引用同目录的 katex.min.css / fonts / render.js。
                @Suppress("DEPRECATION")
                settings.allowFileAccessFromFileURLs = true
                // 页面只加载本地资产：禁止跨源访问与 content:// 访问，并封死网络加载。
                @Suppress("DEPRECATION")
                settings.allowUniversalAccessFromFileURLs = false
                settings.allowContentAccess = false
                settings.blockNetworkLoads = true
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                overScrollMode = WebView.OVER_SCROLL_NEVER
                isNestedScrollingEnabled = false

                webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                        // 只记录行号，不打印 message 正文，避免题面/公式进 logcat。
                        android.util.Log.i("MathArticle", "JS console @${message.lineNumber()}")
                        return true
                    }
                }
                // 桥在后台线程回调，post 回主线程再改 Compose 状态。
                addJavascriptInterface(
                    HeightMeter { reportSeq, cssPx, stable ->
                        post {
                            if (!MathArticleHeightPolicy.isCurrentSeq(reportSeq, currentSeq)) {
                                return@post
                            }
                            if (cssPx <= 0) return@post
                            val devicePx = (cssPx * densityRef.value.density)
                                .roundToInt()
                                .coerceAtLeast(1)
                            measuredPx = MathArticleHeightPolicy.decide(
                                currentPx = measuredPx,
                                incomingPx = devicePx,
                                stable = stable,
                            )
                        }
                    },
                    "PalmMeasure",
                )
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        pageReady = true
                        if (view != null) push(view, force = true)
                    }
                }
                loadUrl("file:///android_asset/math/render.html")
            }
        },
        update = { webView ->
            push(webView)
        },
        modifier = modifier
            .fillMaxWidth()
            .height(heightDp)
            .alpha(if (hasMeasurement || revealFallback) 1f else 0f),
    )
}

/** 高度策略纯函数：可单测，不依赖 WebView/Compose。 */
internal object MathArticleHeightPolicy {
    /** 首帧估算高度（dp）：限制在 96–420dp，避免超大空白。 */
    fun estimateHeightDp(text: String): Float {
        val lines = (text.length / 20f).coerceAtLeast(1f)
        val formulas = text.split("$$").size / 2
        return (lines * 24f + formulas * 44f + 32f).coerceIn(96f, 420f)
    }

    /** 只接受当前渲染 seq 的回报，旧渲染的迟到回报丢弃。 */
    fun isCurrentSeq(reportSeq: Int, currentSeq: Int): Boolean = reportSeq == currentSeq

    /** 增大立即生效；缩小仅在布局/字体稳定（stable=true）时接受。 */
    fun decide(currentPx: Int, incomingPx: Int, stable: Boolean): Int {
        if (incomingPx <= 0) return currentPx
        return if (incomingPx > currentPx || stable) incomingPx else currentPx
    }
}

/** WebView → Compose 回填高度：seq 用于丢弃过期渲染的回报，stable 表示字体/布局已稳定。 */
private class HeightMeter(private val report: (Int, Int, Boolean) -> Unit) {
    @JavascriptInterface
    fun onHeight(seq: Int, px: Int, stable: Boolean) {
        report(seq, px, stable)
    }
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