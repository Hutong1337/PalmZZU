package com.palmzzu.app.ui.homework

import android.annotation.SuppressLint
import android.net.Uri
import android.util.Log
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.viewinterop.AndroidView
import com.palmzzu.app.AppGraph
import com.palmzzu.app.domain.homework.CaptureSelection
import com.palmzzu.app.domain.homework.CaptureShot
import com.palmzzu.app.domain.homework.FileChooserRequest
import com.palmzzu.app.domain.homework.HomeworkTarget
import com.palmzzu.app.domain.homework.WebLinkPolicy
import com.palmzzu.app.ui.nav.BackGuard
import com.palmzzu.app.ui.nav.DOCK_CLEARANCE
import java.net.URI
import kotlinx.coroutines.launch

/** 两个常用入口；具体课程/作业页通常还要再点进去，所以地址允许手动替换。 */
private const val YUKETANG_HOME = "https://changjiang.yuketang.cn/web"
private const val CHAOXING_HOME = "https://i.chaoxing.com"
private const val TAG = "HomeworkWeb"

/**
 * 作业上传：内嵌雨课堂 / 学习通网页，接管 `input[type=file]`。
 *
 * 这个页面只做一件事，但它是整个作业辅助的胜负手：
 * 平台自己的「相机」按钮拍完不落公共存储，导致同一道题要在三个应用里拍三次。
 * 这里用 `onShowFileChooser` 把上传入口换成应用内素材库 —— 拍一次，
 * 由本页以 content:// 交给网页，全程不出现系统相机。
 *
 * 图片边界：只落应用私有目录、压缩到长边 1200、7 天清理、不进相册与云备份。
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HomeworkScreen(onBack: () -> Unit, onOpenCheck: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val bridge = remember { WebFileChooserBridge() }
    val request by bridge.request.collectAsState()

    var url by rememberSaveable { mutableStateOf(CHAOXING_HOME) }
    var shots by remember { mutableStateOf<List<CaptureShot>>(emptyList()) }
    var selection by remember { mutableStateOf<Set<String>>(emptySet()) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var pageError by remember { mutableStateOf<String?>(null) }
    var showUrlDialog by remember { mutableStateOf(false) }
    var showTargetDialog by remember { mutableStateOf(false) }
    val homeworkTarget by AppGraph.homeworkTargetStore.flow.collectAsStateWithLifecycle(
        initialValue = null,
    )
    var pcHintShown by rememberSaveable { mutableStateOf(false) }

    fun toast(text: String) {
        scope.launch { snackbarHostState.showSnackbar(text) }
    }

    // 拍完/导入后刷新列表，并默认选中刚来的那张。
    val capture = rememberPhotoCaptureActions(
        onSaved = { shot ->
            scope.launch {
                shots = AppGraph.captureStore.list()
                selection = CaptureSelection.toggle(selection, shot.id, request?.maxSelection ?: 1)
            }
        },
        onMessage = ::toast,
    )

    val webView = rememberHomeworkWebView(
        onProgress = { loadProgress = it },
        onPageError = { pageError = it },
        onFileChooser = { chooser, callback -> bridge.open(chooser, callback) },
        onMessage = ::toast,
        defaultTarget = homeworkTarget,
    )

    DisposableEffect(webView) {
        onDispose {
            // 页面还举着一个没回填的 ValueCallback 时直接销毁 WebView，
            // 网页的 input 会一直停在「选择中」；走之前先按取消处理。
            bridge.cancel()
            webView.stopLoading()
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.webChromeClient = null
            webView.destroy()
        }
    }

    LaunchedEffect(url) {
        if (webView.url != url) {
            val host = runCatching { Uri.parse(url).host }.getOrNull()
            val isYuketang = WebLinkPolicy.isYuketangHost(host)

            // 雨课堂自己声明了 `width=device-width, user-scalable=no`，内部却按 683px 的
            // PC 版式排版：右侧登录卡片被永久裁掉，而且 overflow:hidden 滚不过去。
            // 这里对它**忽略 viewport**，让 WebView 按 980 宽布局，再由 overview 缩到屏幕宽，
            // 整页就能看全。学习通是真正的移动版，保持 useWideViewPort = true。
            webView.settings.useWideViewPort = !isYuketang
            webView.settings.loadWithOverviewMode = true
            // 从雨课堂切回学习通时，WebView 会继承上一个页面的缩放，按类型重置。
            webView.setInitialScale(if (WebLinkPolicy.isChaoxingHost(host)) 100 else 0)
            webView.loadUrl(url)
        }
        // 雨课堂只有电脑版网页，手机上必须靠双指缩小才看得全；扫码又没法自己扫自己。
        // 这两句提示只在本次进入后说一次，不打扰后续操作。
        if (!pcHintShown && url.contains("yuketang")) {
            pcHintShown = true
            snackbarHostState.showSnackbar("长江雨课堂是电脑版：双指缩小可看全页；需要留证时点右上角截图按钮")
        }
    }

    // 网页发起上传：先判「这个入口收不收图片」，再准备素材与默认选中。
    LaunchedEffect(request) {
        val current = request ?: run {
            selection = emptySet()
            return@LaunchedEffect
        }
        Log.i(TAG, "picker request visible: $current")
        if (!current.acceptsImages()) {
            bridge.cancel()
            snackbarHostState.showSnackbar("这个入口要的是文件（如附件），本页只处理图片")
            return@LaunchedEffect
        }
        shots = AppGraph.captureStore.list()
        selection = CaptureSelection.initial(shots, current.maxSelection)
    }

    BackHandler {
        // 同一个手势只处理一次：否则检查页 pop 之后，这次侧滑会继续把 WebView 也退回一页。
        if (BackGuard.allow()) {
            if (webView.canGoBack()) webView.goBack() else onBack()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("作业系统") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = onOpenCheck) {
                        Icon(Icons.Filled.FactCheck, contentDescription = "检查一下")
                    }
                    IconButton(onClick = { showTargetDialog = true }) {
                        Icon(Icons.Filled.Bookmark, contentDescription = "默认作业页")
                    }
                    IconButton(onClick = {
                        // 一键截图：把当前页面原样存进相册，用来留存/发给同学/自己再看。
                        scope.launch {
                            val ok = captureWebViewToGallery(context, webView)
                            toast(if (ok) "已截图，保存到相册「PalmZZU」" else "截图失败，稍后再试")
                        }
                    }) {
                        Icon(Icons.Filled.Screenshot, contentDescription = "一键截图")
                    }
                    IconButton(onClick = { webView.reload() }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "刷新")
                    }
                },
            )
        },
        snackbarHost = {
            SnackbarHost(
                snackbarHostState,
                // 作业系统是底栏 tab，悬浮 dock 会盖住贴底的提示条（一键截图的提示就是这么被挡的）。
                modifier = Modifier.padding(bottom = DOCK_CLEARANCE),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = url == YUKETANG_HOME,
                    onClick = { url = YUKETANG_HOME },
                    label = { Text("长江雨课堂") },
                )
                FilterChip(
                    selected = url == CHAOXING_HOME,
                    onClick = { url = CHAOXING_HOME },
                    label = { Text("学习通") },
                )
                TextButton(onClick = { showUrlDialog = true }) { Text("打开作业链接…") }
            }

            Box(Modifier.fillMaxSize()) {
                AndroidView(
                    factory = { webView },
                    // 作业系统是底栏 tab，悬浮 dock 会压住网页最下面一截
                    // （学习通的「新用户注册 / 验证码登录」正好在那里），底部留出 dock 的高度。
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = DOCK_CLEARANCE),
                )

                if (loadProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { loadProgress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter),
                    )
                }

                pageError?.let { message ->
                    ErrorCard(
                        message = message,
                        onRetry = {
                            pageError = null
                            webView.reload()
                        },
                    )
                }
            }
        }
    }

    request?.let { current ->
        ShotPickerSheet(
            request = current,
            shots = shots,
            selection = selection,
            busy = capture.busy,
            onToggle = { shot ->
                selection = CaptureSelection.toggle(selection, shot.id, current.maxSelection)
            },
            onCapture = capture.takePhoto,
            onImport = capture.pickFromGallery,
            onCancel = { bridge.cancel() },
            onConfirm = {
                val uris = runCatching {
                    shots.asSequence()
                        .filter { it.id in selection }
                        .take(current.maxSelection)
                        .map { AppGraph.captureStore.uri(it) }
                        .toList()
                }.getOrElse {
                    toast("这几张图暂时读不到，重新拍一张试试")
                    emptyList()
                }
                if (uris.isNotEmpty()) bridge.deliver(uris)
            },
        )
    }

    if (showTargetDialog) {
        HomeworkTargetDialog(
            currentUrl = homeworkTarget?.url,
            onDismiss = { showTargetDialog = false },
            onSave = { name, url ->
                scope.launch {
                    AppGraph.homeworkTargetStore.save(HomeworkTarget(name, url))
                    showTargetDialog = false
                    toast("已设为默认：$name")
                }
            },
            onClear = {
                scope.launch {
                    AppGraph.homeworkTargetStore.clear()
                    showTargetDialog = false
                    toast("已清除默认作业页")
                }
            },
        )
    }

    if (showUrlDialog) {
        UrlDialog(
            initial = url,
            onDismiss = { showUrlDialog = false },
            onOpen = { newUrl ->
                url = newUrl
                showUrlDialog = false
            },
        )
    }
}

@Composable
private fun ErrorCard(message: String, onRetry: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.White),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFFB3261E),
                textAlign = TextAlign.Center,
            )
            Text(
                "作业页面需要登录学校/平台账号；校园网或平台波动时先重试，仍不行就换用浏览器提交。",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF49454F),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
            Button(onClick = onRetry, modifier = Modifier.padding(top = 14.dp)) { Text("重试") }
        }
    }
}

@Composable
private fun UrlDialog(initial: String, onDismiss: () -> Unit, onOpen: (String) -> Unit) {
    var draft by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("打开作业页面") },
        text = {
            Column {
                Text(
                    "粘贴老师发的作业链接，或直接用上面两个常用入口。链接只在本机打开。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = draft,
                    onValueChange = {
                        draft = it
                        error = null
                    },
                    singleLine = true,
                    placeholder = { Text("https://…") },
                    isError = error != null,
                    trailingIcon = {
                        // 从雨课堂切到学习通、或换一门课的地址时，逐个删字符非常难用。
                        if (draft.isNotEmpty()) {
                            IconButton(onClick = { draft = ""; error = null }) {
                                Icon(Icons.Filled.Clear, contentDescription = "清空")
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                )
                error?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val normalized = normalizeUrl(draft)
                if (normalized == null) error = "只支持 http/https 的网页地址" else onOpen(normalized)
            }) { Text("打开") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** 允许用户省掉 https://，但拒绝非网页协议（intent:// 之类）。 */
private fun normalizeUrl(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val candidate = if (
        trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)
    ) {
        trimmed
    } else {
        "https://$trimmed"
    }
    val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") return null
    if (uri.host.isNullOrBlank()) return null
    return candidate
}
