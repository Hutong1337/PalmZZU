package com.palmzzu.app.ui.homework

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * 设置「作业系统 → 学习通」的默认落点。
 *
 * 做法是**在对话框里放一个真实的学习通 WebView**，让用户自己从
 * 「课程 → 我学的课」点进课程、再点左侧「作业」，然后按保存。
 *
 * 为什么不自动抓课程列表再拼 URL：作业页链接带 `enc` 这类会话参数，
 * 自己拼很容易拼错；而课程卡片的 DOM 结构随时会变，抓取的代码迟早失效。
 * 让用户在真实页面里走到目标页，保存的就是当时那个可用链接，最稳。
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HomeworkTargetDialog(
    currentUrl: String?,
    onDismiss: () -> Unit,
    onSave: (name: String, url: String) -> Unit,
    onClear: () -> Unit,
) {
    var pageUrl by remember { mutableStateOf<String?>(null) }
    var pageTitle by remember { mutableStateOf<String?>(null) }
    var iframeWorkUrl by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var loading by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }

    // 学习通左侧栏切换不会触发外层 onPageFinished，状态要自己隔一会儿探一次，
    // 否则明明已经点进「作业」，底部还写着「还没到作业页」。
    LaunchedEffect(webViewRef) {
        val view = webViewRef ?: return@LaunchedEffect
        while (true) {
            kotlinx.coroutines.delay(2_500)
            view.evaluateJavascript(JS_FIND_WORK_IFRAME) { raw ->
                val found = raw?.trim('"').orEmpty().takeIf { it.startsWith("http") }
                if (found != null) iframeWorkUrl = found
            }
        }
    }

    // 已有配置就从目标页打开（方便改），否则从课程列表开始。
    val startUrl = remember { currentUrl ?: COURSE_LIST_URL }

    fun looksLikeWorkPage(url: String?, title: String?): Boolean {
        val u = url.orEmpty().lowercase()
        val t = title.orEmpty()
        return u.contains("/work") || u.contains("worklist") || t.contains("作业")
    }

    // 必须是真正的 Dialog：普通全屏 Surface 会被底栏的悬浮 dock 盖住底部说明区。
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopAppBar(
                title = { Text("默认作业页") },
                navigationIcon = {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "关闭")
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            // 点左侧「作业」时外层 URL 不变（内容在 iframe 里），
                            // 所以保存这一刻必须**实时**再探一次，不能用页面加载时那次结果。
                            val fallback = iframeWorkUrl ?: pageUrl
                            val title = pageTitle?.trim().orEmpty().ifBlank { "学习通作业" }
                            val view = webViewRef
                            if (view == null) {
                                fallback?.let { onSave(title, it) }
                            } else {
                                view.evaluateJavascript(JS_FIND_WORK_IFRAME) { raw ->
                                    val found = raw?.trim('"').orEmpty()
                                        .takeIf { it.startsWith("http") }
                                    val url = found ?: fallback
                                    if (url != null) onSave(title, url)
                                }
                            }
                        },
                        enabled = true,
                    ) {
                        Text("保存")
                    }
                },
            )
            if (loading) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Box(Modifier.weight(1f)) {
                AndroidView(
                    factory = { context ->
                        WebView(context).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(
                                    view: WebView?,
                                    url: String?,
                                    favicon: Bitmap?,
                                ) {
                                    loading = true
                                    progress = 5
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    loading = false
                                    progress = 100
                                    pageUrl = view?.url ?: url
                                    pageTitle = view?.title
                                    // 作业页往往在 iframe 里，外层 URL 认不出来，这里主动找一次。
                                    view?.evaluateJavascript(JS_FIND_WORK_IFRAME) { raw ->
                                        val found = raw?.trim('"').orEmpty()
                                        if (found.startsWith("http")) iframeWorkUrl = found
                                    }
                                }
                            }
                            webViewRef = this
                            loadUrl(startUrl)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // 底部说明 + 当前落点，避免用户不知道「保存」会存下什么。
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, tonalElevation = 3.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        // decorFitsSystemWindows=false 时内容会画到系统手势条下面，
                        // 底部这几个字会被裁掉一半。
                        .navigationBarsPadding()
                        // 再补一截：Dialog 的 insets 和 Activity 不完全一致，
                        // 单靠 navigationBarsPadding 时最后一行标题还是会被手势条压住。
                        .padding(horizontal = 16.dp)
                        .padding(top = 12.dp, bottom = 56.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "进入课程后点左侧「作业」，再按右上角保存。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (iframeWorkUrl != null || looksLikeWorkPage(pageUrl, pageTitle)) {
                                "当前：${pageTitle.orEmpty().ifBlank { "页面" }} · 可保存"
                            } else {
                                "当前：${pageTitle.orEmpty().ifBlank { "页面" }}（还没到作业页）"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                        if (currentUrl != null) {
                            TextButton(onClick = onClear) { Text("清除") }
                        }
                    }
                }
            }
        }
    }
    }
}

private const val COURSE_LIST_URL = "https://mooc1.chaoxing.com/visit/interaction"

/** 找出页面里指向「作业」的 iframe 地址；没有就返回空串。 */
private const val JS_FIND_WORK_IFRAME =
    "(function(){try{var f=document.querySelectorAll('iframe');" +
        "for(var i=0;i<f.length;i++){var s=f[i].src||'';" +
        "if(s&&/work|zuoye/i.test(s))return s;}return '';}catch(e){return '';}})()"
