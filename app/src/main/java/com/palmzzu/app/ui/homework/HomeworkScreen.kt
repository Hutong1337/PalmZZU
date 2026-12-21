package com.palmzzu.app.ui.homework

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.net.Uri
import android.util.Log
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.palmzzu.app.ui.components.AuiGlassPanel
import com.palmzzu.app.ui.components.AuiTopBar
import com.palmzzu.app.ui.components.AuiTopBarAction
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.theme.AuiRadius
import com.palmzzu.app.ui.theme.AuiSize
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.viewinterop.AndroidView
import com.palmzzu.app.AppGraph
import com.palmzzu.app.ui.components.GlassCard
import com.palmzzu.app.ui.components.LocalMotionScale
import com.palmzzu.app.ui.components.motionTween
import com.palmzzu.app.R
import com.palmzzu.app.domain.homework.AiCheckMode
import com.palmzzu.app.domain.homework.AiCheckSettings
import com.palmzzu.app.domain.homework.CaptureSelection
import com.palmzzu.app.domain.homework.CaptureShot
import com.palmzzu.app.domain.homework.FileChooserRequest
import com.palmzzu.app.domain.homework.HomeworkExamPolicy
import com.palmzzu.app.domain.homework.HomeworkFab
import com.palmzzu.app.ui.components.RoundSlider
import com.palmzzu.app.domain.homework.HomeworkPlatform
import com.palmzzu.app.domain.homework.HomeworkTarget
import com.palmzzu.app.domain.homework.HomeworkTargets
import com.palmzzu.app.domain.UiPrefs
import com.palmzzu.app.domain.homework.WebLinkPolicy
import com.palmzzu.app.ui.nav.BackGuard
import com.palmzzu.app.ui.nav.DOCK_CLEARANCE
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
fun HomeworkScreen(
    onBack: () -> Unit,
    /**
     * 每次「从其它 tab 进入作业系统」自增。
     *
     * 进入就必须先选平台：不能因为上次选过就直接加载网页，
     * 但也不能从检查页返回时又弹一次（那种情况计数不变）。
     */
    entryToken: Int = 0,
    /**
     * 直接打开发来的目标地址（学习通通知条目点进来时用）。
     *
     * 非空时跳过欢迎页与平台选择，直接加载该 URL，沿用本页 WebView 的全部行为；
     * 返回到底直接回上一页（不退回欢迎页）。null = 原有行为。
     */
    startUrl: String? = null,
    /**
     * 已知是考试任务（来自学习通通知附件的 `examOrWork=exam`）。
     *
     * 作业/考试共用的网关地址单看 URL 识别不出来，靠这个标记在整个任务页内停用 AI 作业辅助。
     */
    examHint: Boolean = false,
    onOpenAiSettings: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val bridge = remember { WebFileChooserBridge() }
    val request by bridge.request.collectAsState()
    val motionScale = LocalMotionScale.current

    // 平台要记住，而默认作业页是按平台存的 —— 重启后回到学习通的话，
    // 雨课堂那条默认页永远不会触发。
    //
    // 这里**同步**读一次偏好再决定首次加载哪个平台：先按默认平台加载、再由
    // LaunchedEffect 切一次的话，WebView 会连着做两次不同缩放配置的加载，
    // 实测会把雨课堂整页缩成一小块。读一个小文件，代价可以接受。
    val initialPlatform = remember {
        runCatching {
            kotlinx.coroutines.runBlocking {
                AppGraph.uiPrefsStore.flow.first().homeworkPlatform
            }
        }.getOrDefault(HomeworkPlatform.CHAOXING.name)
    }
    var url by rememberSaveable {
        mutableStateOf(
            startUrl ?: if (initialPlatform == HomeworkPlatform.YUKETANG.name) YUKETANG_HOME else CHAOXING_HOME,
        )
    }
    var shots by remember { mutableStateOf<List<CaptureShot>>(emptyList()) }
    var selection by remember { mutableStateOf<Set<String>>(emptySet()) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var pageError by remember { mutableStateOf<String?>(null) }
    var showTargetDialog by remember { mutableStateOf(false) }
    var showTargetsSettings by remember { mutableStateOf(false) }
    // 用「跳转作业页」主动跳过去之后，返回先回平台首页，而不是直接回欢迎页
    var jumpedToTarget by remember { mutableStateOf(false) }

    // 雨课堂不走内嵌 WebView 设置页（它的移动版在 Dialog 里是白屏），
    // 改成"在主页面走到课程页 → 把当前页设为默认"。
    var showSaveTarget by remember { mutableStateOf(false) }
    // 进页面先弹「选择平台」：不立即加载默认网页，背景（或纯色）留在弹窗后面。
    // 从通知条目直达（startUrl 非空）时视为已选好平台，直接加载目标页。
    var platformChosen by rememberSaveable { mutableStateOf(startUrl != null) }
    var showPlatformDialog by remember { mutableStateOf(false) }

    // 记住"这一轮进入已经处理过"，否则从检查页返回、页面重建时 effect 会再跑一次，
    // 又弹出选择平台（用户实测的回归）。token 存 saveable，跨页面重建也在。
    var handledEntryToken by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(entryToken) {
        if (entryToken > handledEntryToken) {
            handledEntryToken = entryToken
            // 进来先落在欢迎页；弹窗由用户点「选择平台」触发，不自动弹
            platformChosen = false
            showPlatformDialog = false
        }
    }
    // 顶栏那个「更多」菜单：默认收起，点一下展开，再点/点外面收起。
    var menuOpen by remember { mutableStateOf(false) }
    val targets by AppGraph.homeworkTargetStore.flow.collectAsStateWithLifecycle(
        initialValue = HomeworkTargets(),
    )


    // 当前平台按**入口地址**判断（切换平台时立刻变），页面内跳转不影响它。
    val platform = HomeworkPlatform.ofHost(
        runCatching { Uri.parse(url).host }.getOrNull(),
    ) ?: HomeworkPlatform.CHAOXING
    val targetForPlatform = targets.of(platform)

    // 顶部「当前课程」灰字：只有页面确实落在默认落点上才出现，
    // 换到别的课 / 回首页就自动消失。
    var pageUrl by remember { mutableStateOf<String?>(null) }
    // 进检查页前记下当前地址：检查页是独立路由，返回时本页会被重建、
    // WebView 重新加载入口地址（雨课堂就会"退回课程列表"）。
    // 有这条地址，回来时直接恢复到刚才那一页。
    // 检查页做成覆盖层而不是导航路由：路由会把本页销毁，
    // 返回时 WebView 重新加载入口地址，雨课堂就"退回课程列表"。
    var showCheck by rememberSaveable { mutableStateOf(false) }
    var showAiCheckSettings by rememberSaveable { mutableStateOf(false) }
    var capturingQuestion by remember { mutableStateOf(false) }
    // 选择题模式的手动框选兜底：保存整屏截图与是否正在裁切保存。
    val choiceCropState = remember { mutableStateOf<ChoiceCropSession?>(null) }
    var choiceCropBusy by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        onDispose {
            choiceCropState.value?.bitmap?.let { if (!it.isRecycled) it.recycle() }
            choiceCropState.value = null
        }
    }
    // 作用域是作业路由的 BackStackEntry：检查覆盖层开关不丢草稿，也不重复创建 VM。
    val checkVm: HomeworkCheckViewModel = viewModel(factory = HomeworkCheckViewModel.factory())
    val assistVm: HomeworkAssistViewModel = viewModel(factory = HomeworkAssistViewModel.factory())
    val assistState by assistVm.state.collectAsStateWithLifecycle()
    var pageTitle by remember { mutableStateOf<String?>(null) }
    // 用户在课程列表里点过的那门课（雨课堂的课程页只有班级名，拿不到课程名）
    var courseHint by remember { mutableStateOf<String?>(null) }
    // 页面确实落在默认落点上时，matchCourseName 才有值
    val matchedCourseName = targets.matchCourseName(pageUrl)
    // 早期保存的名字是页面标题（"作业列表"），不能当课程名显示
    val activeCourseName = matchedCourseName?.takeUnless(HomeworkTarget::looksGeneric)
    // 匹配上了但没有可用课程名：给一条可点击的提示，而不是显示错误的名字
    val courseNameMissing = matchedCourseName != null && activeCourseName == null

    // 悬浮球的落点/大小：先用默认值，磁盘里的偏好到了再覆盖；
    // 正在调整时不覆盖，否则拖到一半会被刚读到的旧值拽回去。
    val fabPrefs by AppGraph.homeworkFabStore.flow.collectAsStateWithLifecycle(
        initialValue = HomeworkFab(),
    )
    var fabState by remember { mutableStateOf(fabPrefs) }
    var fabEditing by remember { mutableStateOf(false) }
    LaunchedEffect(fabPrefs) {
        // 设置覆盖层里正在拖滑杆时先别被旧偏好拽回去，关掉覆盖层再同步。
        if (!fabEditing && !showAiCheckSettings) fabState = fabPrefs
    }

    // 「搜题与检查」设置：先本地乐观更新（点一下立即生效），再写 DataStore 记住。
    val aiPrefs by AppGraph.homeworkFabStore.aiSettingsFlow.collectAsStateWithLifecycle(
        initialValue = AiCheckSettings.Default,
    )
    var aiSettings by remember { mutableStateOf(aiPrefs) }
    LaunchedEffect(aiPrefs) {
        aiSettings = aiPrefs
    }

    LaunchedEffect(aiSettings.mode) {
        if (aiSettings.mode != AiCheckMode.CHOICE) {
            assistVm.clearChoice()
            if (!choiceCropBusy) choiceCropState.value = null
        }
    }

    fun toast(text: String) {
        scope.launch { snackbarHostState.showSnackbar(text) }
    }

    // 选择题模式遇到非选择题/失败：悬浮球短暂显示感叹号，同时用 Snackbar 说明下一步。
    val choiceAlert = assistState.choiceAlert
    LaunchedEffect(choiceAlert?.requestId) {
        choiceAlert?.let { toast(it.message) }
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
        onPageUrl = { pageUrl = it },
        onPageTitle = { pageTitle = it },
        onCourseHint = { courseHint = it },
        defaultTargets = targets,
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

    fun dismissChoiceCrop() {
        if (choiceCropBusy) return
        // 截图由 ChoiceCropOverlay 在离开 Composition 时回收，避免绘制中回收。
        choiceCropState.value = null
    }

    fun confirmChoiceCrop(rect: NormalizedCropRect) {
        val session = choiceCropState.value ?: return
        if (choiceCropBusy) return
        choiceCropBusy = true
        val sanitized = sanitizeCropRect(rect)
        scope.launch {
            val cropped = withContext(Dispatchers.Default) {
                // 用户画的框就是最终范围，只轻微外扩一点避免切掉边框/上下标。
                val pad = (4f * context.resources.displayMetrics.density).roundToInt()
                cropBitmapForChoice(session.bitmap, sanitized, paddingPx = pad)
            }
            if (cropped == null) {
                choiceCropBusy = false
                toast("框选区域太小，请重新框选")
                return@launch
            }
            val shot = try {
                AppGraph.captureStore.saveCheckQuestion(cropped)
            } catch (cancel: CancellationException) {
                if (!cropped.isRecycled) cropped.recycle()
                choiceCropBusy = false
                throw cancel
            } catch (error: Throwable) {
                if (!cropped.isRecycled) cropped.recycle()
                choiceCropBusy = false
                toast("截图保存失败，请重试")
                return@launch
            } finally {
                if (!cropped.isRecycled) cropped.recycle()
            }
            if (choiceCropState.value === session) choiceCropState.value = null
            choiceCropBusy = false
            val nowUrl = webView.url ?: pageUrl ?: url
            val nowTitle = webView.title ?: pageTitle
            if (examHint || HomeworkExamPolicy.isExamPage(nowUrl, nowTitle)) {
                AppGraph.captureStore.deleteAutoQuestion(shot)
                toast(HomeworkExamPolicy.EXAM_BLOCKED_MESSAGE)
            } else if (session.sourceUrl != null && nowUrl != session.sourceUrl) {
                AppGraph.captureStore.deleteAutoQuestion(shot)
                toast("页面已切换，请重新点击悬浮球")
            } else if (
                (session.forSearch && aiSettings.mode != AiCheckMode.SEARCH) ||
                (!session.forSearch && aiSettings.mode != AiCheckMode.CHOICE)
            ) {
                // 框选期间用户切走了模式，这张框选图不再适用，直接作废。
                AppGraph.captureStore.deleteAutoQuestion(shot)
            } else if (session.forSearch) {
                assistVm.startSearch(shot, aiSettings.depth)
            } else {
                assistVm.startChoice(shot)
            }
        }
    }

    // 当前页面是否属于考试场景（学习通/雨课堂考试，或通知标明的考试任务）。
    // 考试页一律停用 AI 作业辅助：不显示悬浮球、不截题、不读题/判题，已在检查页也立即退出。
    val effectivePageUrl = pageUrl ?: webView.url ?: url.takeIf { platformChosen }
    val effectivePageTitle = pageTitle ?: webView.title
    val examPage = platformChosen &&
        HomeworkExamPolicy.isExamPage(effectivePageUrl, effectivePageTitle, examHint)

    LaunchedEffect(examPage) {
        if (examPage) {
            fabEditing = false
            showCheck = false
            showAiCheckSettings = false
            checkVm.onScreenLeft()
            assistVm.cancelAll()
            choiceCropBusy = false
            choiceCropState.value = null
        }
    }

    // 翻到新页面就清掉上一页留在球上的选择题答案，避免把上一题字母带过去。
    LaunchedEffect(effectivePageUrl) {
        assistVm.clearChoice()
        if (!choiceCropBusy) choiceCropState.value = null
    }

    LaunchedEffect(url, platformChosen) {
        // 还没选平台就不加载：否则弹窗后面会先闪一下默认网页
        if (!platformChosen) return@LaunchedEffect
        val targetUrl = url
        if (webView.url != targetUrl) {
            val host = runCatching { Uri.parse(targetUrl).host }.getOrNull()
            val isYuketang = WebLinkPolicy.isYuketangHost(host)

            // 雨课堂自己声明了 `width=device-width, user-scalable=no`，内部却按 683px 的
            // PC 版式排版：右侧登录卡片被永久裁掉，而且 overflow:hidden 滚不过去。
            // 这里对它**忽略 viewport**，让 WebView 按 980 宽布局，再由 overview 缩到屏幕宽，
            // 整页就能看全。学习通是真正的移动版，保持 useWideViewPort = true。
            webView.settings.useWideViewPort = !isYuketang
            // 整页缩放只给雨课堂（PC 版式）：学习通本来就是移动版，
            // 开 overview 会被叠加成"整页缩成一小块"。
            webView.settings.loadWithOverviewMode = isYuketang
            // 从雨课堂切回学习通时，WebView 会继承上一个页面的缩放，按类型重置。
            webView.setInitialScale(0)
            webView.loadUrl(targetUrl)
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

    /**
     * 点悬浮球 = 截题 + 自动读题 + 打开检查覆盖层。
     *
     * 只截 WebView 当前可见区（不含顶栏/dock/悬浮球），不调用任何 JS、不申请截屏权限；
     * 截题失败留在作业页用 Snackbar 说明，不会把登录页或空白页当题目上传。
     */
    fun handleFabTap() {
        if (capturingQuestion || fabEditing || choiceCropState.value != null) return
        // 实时再判一次：页面刚开始跳转、Compose 还没重组时，避免沿用上一帧的「非考试」状态。
        val liveUrl = webView.url ?: pageUrl ?: url
        val liveTitle = webView.title ?: pageTitle
        if (examHint || HomeworkExamPolicy.isExamPage(liveUrl, liveTitle)) {
            fabEditing = false
            showCheck = false
            showAiCheckSettings = false
            checkVm.onScreenLeft()
            assistVm.cancelAll()
            toast(HomeworkExamPolicy.EXAM_BLOCKED_MESSAGE)
            return
        }
        val modeAtTap = aiSettings.mode
        val depthAtTap = aiSettings.depth
        if (modeAtTap == AiCheckMode.CHOICE && assistState.choiceProcessing) return
        // 默认模式关掉自动截题：直接进空白检查页，由用户自己重拍/选图。
        if (modeAtTap == AiCheckMode.DEFAULT && !aiSettings.autoCapture) {
            fabEditing = false
            assistVm.clearChoice()
            checkVm.startBlankSession(depthAtTap)
            showCheck = true
            return
        }
        capturingQuestion = true
        scope.launch {
            // 选择题：自动=DOM 预框+核对，手动=不预框完全自画；搜题手动截取也复用同一框选层。
            val manualSearch = modeAtTap == AiCheckMode.SEARCH && !aiSettings.autoCapture
            if (modeAtTap == AiCheckMode.CHOICE || manualSearch) {
                val choiceResult = captureChoiceQuestion(
                    webView = webView,
                    url = pageUrl ?: webView.url,
                    title = pageTitle ?: webView.title,
                    pageError = pageError,
                    examHint = examHint,
                    autoFrame = modeAtTap == AiCheckMode.CHOICE && aiSettings.autoCapture,
                )
                capturingQuestion = false
                when (choiceResult) {
                    is ChoiceCaptureResult.CropReady -> {
                        // 截图期间页面若已跳到考试，整屏图立即作废，绝不进框选/读题。
                        val nowUrl = webView.url ?: pageUrl ?: url
                        val nowTitle = webView.title ?: pageTitle
                        if (examHint || HomeworkExamPolicy.isExamPage(nowUrl, nowTitle)) {
                            if (!choiceResult.bitmap.isRecycled) choiceResult.bitmap.recycle()
                            toast(HomeworkExamPolicy.EXAM_BLOCKED_MESSAGE)
                        } else {
                            // 无论 DOM 是否给出建议选区，都先让用户核对/调整，避免一屏多题时答错题。
                            choiceCropState.value = ChoiceCropSession(
                                bitmap = choiceResult.bitmap,
                                initialRect = choiceResult.suggestedRect ?: NormalizedCropRect.DefaultFallback,
                                sourceUrl = pageUrl ?: webView.url,
                                autoFramed = choiceResult.suggestedRect != null,
                                forSearch = manualSearch,
                            )
                        }
                    }
                    is ChoiceCaptureResult.Failure -> toast(choiceResult.message)
                }
                return@launch
            }
            val result = captureCurrentHomeworkQuestion(
                webView = webView,
                url = pageUrl ?: webView.url,
                title = pageTitle ?: webView.title,
                pageError = pageError,
                save = { bitmap -> AppGraph.captureStore.saveCheckQuestion(bitmap) },
                examHint = examHint,
            )
            capturingQuestion = false
            when (result) {
                is QuestionCaptureResult.Success -> {
                    // 截图/保存期间页面若已跳到考试，题图立即作废，绝不进读题/判题。
                    val nowUrl = webView.url ?: pageUrl ?: url
                    val nowTitle = webView.title ?: pageTitle
                    if (examHint || HomeworkExamPolicy.isExamPage(nowUrl, nowTitle)) {
                        AppGraph.captureStore.deleteAutoQuestion(result.shot)
                        toast(HomeworkExamPolicy.EXAM_BLOCKED_MESSAGE)
                    } else {
                        when (modeAtTap) {
                            AiCheckMode.DEFAULT -> {
                                checkVm.startFromAutoQuestion(result.shot, depthAtTap)
                                showCheck = true
                            }
                            AiCheckMode.SEARCH -> assistVm.startSearch(result.shot, depthAtTap)
                            AiCheckMode.CHOICE -> assistVm.startChoice(result.shot)
                        }
                    }
                }
                is QuestionCaptureResult.Failure -> toast(result.message)
            }
        }
    }

    BackHandler {
        // 同一个手势只处理一次：否则检查页 pop 之后，这次侧滑会继续把 WebView 也退回一页。
        if (BackGuard.allow()) {
            when {
                // ① 设置覆盖层开着 → 只关设置，仍停在作业系统
                showAiCheckSettings -> showAiCheckSettings = false
                assistState.searchVisible -> assistVm.dismissSearch()
                // ② 弹窗开着 → 只关弹窗，仍停在作业系统
                showPlatformDialog -> showPlatformDialog = false
                // ② 网页里还能退 → 先退一页（进课程、翻作业这类页内跳转）
                webView.canGoBack() -> webView.goBack()
                // ③ 刚用「跳转作业页」跳过来（雨课堂是单页应用，没有历史）→ 回平台首页
                jumpedToTarget -> {
                    jumpedToTarget = false
                    // 清掉历史再回首页：否则下一次返回会又跳回刚才那门课
                    webView.clearHistory()
                    webView.loadUrl(url)
                }
                // ③ 网页退到底 / 单页应用没有历史 → 回作业系统欢迎页
                //    （从通知条目直达时没有欢迎页，直接回上一页）
                platformChosen -> if (startUrl != null) onBack() else platformChosen = false
                // ④ 已经在欢迎页 → 回首页
                else -> onBack()
            }
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            AuiTopBar(
                title = "作业系统",
                onBack = onBack,
                actions = {
                    // 还没选平台时不显示这两个入口：欢迎页上它们没有意义，
                    // 也免得用户在还没加载网页时点开菜单。
                    if (!platformChosen) return@AuiTopBar
                    // 平台切换：以前是网页上方一整条 chip，占掉约 40dp 的作答高度；
                    // 收成顶栏按钮后点开弹窗选，网页能从更靠上的位置开始。
                    AuiTopBarAction(
                        icon = Icons.Filled.SwapHoriz,
                        contentDescription = "切换平台",
                        onClick = { showPlatformDialog = true },
                    )
                    // 原右上角四个图标只留一个入口（位置就是原来「刷新」那一格）：
                    // 「检查一下」改成了悬浮球，其余三个收进这里。
                    Box {
                        AuiTopBarAction(
                            icon = Icons.Filled.MoreVert,
                            contentDescription = "更多功能",
                            onClick = { menuOpen = true },
                        )
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("搜题与检查") },
                                leadingIcon = {
                                    Icon(Icons.Filled.Tune, contentDescription = null)
                                },
                                onClick = {
                                    menuOpen = false
                                    fabEditing = false
                                    showAiCheckSettings = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("刷新页面") },
                                leadingIcon = {
                                    Icon(Icons.Filled.Refresh, contentDescription = null)
                                },
                                onClick = {
                                    menuOpen = false
                                    webView.reload()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("作业页设置") },
                                leadingIcon = {
                                    Icon(Icons.Filled.Bookmark, contentDescription = null)
                                },
                                onClick = {
                                    menuOpen = false
                                    showTargetsSettings = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("跳转作业页") },
                                leadingIcon = {
                                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                                },
                                onClick = {
                                    menuOpen = false
                                    // 雨课堂的地址恒为首页，只能靠课程名判断，不能套 isPlatformHome
                                    val target = targets.jumpable(platform)
                                    if (target == null) {
                                        toast("还没有设置作业页，先在「作业页设置」里保存")
                                    } else {
                                        jumpedToTarget = true
                                        if (platform == HomeworkPlatform.YUKETANG) {
                                            // 单页应用：地址恒为列表页，靠课程名点开
                                            webView.evaluateJavascript(jsOpenCourse(target.courseName)) { raw ->
                                                toast(
                                                    if (raw?.contains("ok") == true) "正在打开：${target.courseName}"
                                                    else "没在列表里找到「${target.courseName}」，先回到课程列表再试",
                                                )
                                            }
                                        } else {
                                            webView.loadUrl(target.url)
                                        }
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("一键截图") },
                                leadingIcon = {
                                    Icon(Icons.Filled.Screenshot, contentDescription = null)
                                },
                                onClick = {
                                    menuOpen = false
                                    // 把当前页面原样存进相册，用来留存/发给同学/自己再看。
                                    scope.launch {
                                        val ok = captureWebViewToGallery(context, webView)
                                        toast(
                                            if (ok) "已截图，保存到相册「PalmZZU」"
                                            else "截图失败，稍后再试",
                                        )
                                    }
                                },
                            )
                        }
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
            // 「当前课程」：只在跳到默认作业页之后出现一行灰字，
            // 让人确认"我现在在哪个课的作业里"，不占网页内容、也不拦点击。
            // 考试页说明：与「当前课程」同一行样式，明确告诉用户 AI 作业辅助已停用。
            if (examPage) {
                Text(
                    text = HomeworkExamPolicy.EXAM_BLOCKED_MESSAGE,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 6.dp),
                )
            } else if (activeCourseName != null) {
                Text(
                    text = "当前课程：$activeCourseName",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 6.dp),
                )
            } else if (courseNameMissing) {
                Text(
                    text = "当前课程：未命名 · 点这里命名",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showSaveTarget = true }
                        .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 6.dp),
                )
            }

            // 平台切换与三个工具都收进了顶栏，网页直接从这里开始 ——
            // 原来那一行 chip 占掉的约 40dp 全部还给作答区。
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val areaWidth = maxWidth
                val areaHeight = maxHeight
                // 选平台之前不挂网页：WebView 的白色底会盖住背景，
                // 弹窗就不是"浮在背景上"了。Crossfade 只在切到网页时挂载 true 分支。
                Crossfade(
                    targetState = platformChosen,
                    animationSpec = motionTween(180, motionScale),
                    label = "homeworkEntry",
                    modifier = Modifier.fillMaxSize(),
                ) { chosen ->
                    if (!chosen) {
                        WelcomePanel(onPick = { showPlatformDialog = true })
                    } else {
                        AndroidView(
                            factory = { webView },
                            // 作业系统是底栏 tab，悬浮 dock 会压住网页最下面一截
                            // （学习通的「新用户注册 / 验证码登录」正好在那里），底部留出 dock 的高度。
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = DOCK_CLEARANCE),
                        )
                    }
                }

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

                if (platformChosen && !examPage && choiceCropState.value == null) CheckEntryFab(
                    fab = fabState,
                    editing = fabEditing,
                    capturing = capturingQuestion || assistState.choiceProcessing,
                    answerLetters = assistState.choiceAnswer,
                    alert = assistState.choiceAlert != null,
                    areaWidth = areaWidth,
                    areaHeight = areaHeight,
                    onTap = ::handleFabTap,
                    onEnterEdit = {
                        if (!capturingQuestion && !assistState.choiceProcessing) fabEditing = true
                    },
                    onMove = { dx, dy -> fabState = fabState.movedBy(dx, dy) },
                    onDragEnd = { scope.launch { AppGraph.homeworkFabStore.save(fabState) } },
                )

                if (fabEditing) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(18.dp),
                        tonalElevation = 3.dp,
                        shadowElevation = 8.dp,
                    ) {
                        Column(
                            Modifier.padding(
                                start = 14.dp,
                                end = 8.dp,
                                top = 10.dp,
                                bottom = 6.dp,
                            ),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "拖动移动 · 滑杆调大小与不透明度",
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = {
                                    fabEditing = false
                                    scope.launch { AppGraph.homeworkFabStore.save(fabState) }
                                }) { Text("完成") }
                            }
                            RoundSlider(
                                label = "大小",
                                valueText = "${fabState.sizeDp.roundToInt()}dp",
                                value = fabState.sizeDp,
                                range = HomeworkFab.MIN_SIZE_DP..HomeworkFab.MAX_SIZE_DP,
                                onValueChange = { fabState = fabState.resized(it) },
                                onValueChangeFinished = {
                                    scope.launch { AppGraph.homeworkFabStore.save(fabState) }
                                },
                            )
                            RoundSlider(
                                label = "不透明度",
                                valueText = "${(fabState.alpha * 100).roundToInt()}%",
                                value = fabState.alpha,
                                range = HomeworkFab.MIN_ALPHA..HomeworkFab.MAX_ALPHA,
                                onValueChange = { fabState = fabState.faded(it) },
                                onValueChangeFinished = {
                                    scope.launch { AppGraph.homeworkFabStore.save(fabState) }
                                },
                            )
                        }
                    }
                }

                choiceCropState.value?.let { session ->
                    ChoiceCropOverlay(
                        bitmap = session.bitmap,
                        initialRect = session.initialRect,
                        autoFramed = session.autoFramed,
                        busy = choiceCropBusy,
                        onCancel = ::dismissChoiceCrop,
                        onConfirm = ::confirmChoiceCrop,
                        // 截图取自 WebView 自身（不含底部 dock 预留区），遮罩必须和它同尺寸，
                        // 否则归一化框选坐标和 Bitmap 像素会上下错位。
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = DOCK_CLEARANCE),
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

    if (showCheck && !examPage) {
        HomeworkCheckScreen(
            vm = checkVm,
            onBack = { showCheck = false },
            onOpenAiSettings = onOpenAiSettings,
            autoCapture = aiSettings.autoCapture,
        )
    }

    if (showAiCheckSettings && !examPage) {
        HomeworkAiCheckSettingsScreen(
            settings = aiSettings,
            onSettingsChange = { next ->
                aiSettings = next
                scope.launch { AppGraph.homeworkFabStore.saveAiSettings(next) }
            },
            fab = fabState,
            onFabChange = { next -> fabState = next },
            onFabCommit = { scope.launch { AppGraph.homeworkFabStore.save(fabState) } },
            onBack = {
                showAiCheckSettings = false
                scope.launch { AppGraph.homeworkFabStore.save(fabState) }
            },
        )
    }

    if (assistState.searchVisible) {
        HomeworkSearchSheet(
            state = assistState,
            onSelectMode = assistVm::selectSearchMode,
            onRetry = assistVm::retrySearch,
            onDismiss = assistVm::dismissSearch,
            // 宿主 Activity 的导航栏/手势条实测高度，兜底 Dialog 窗口不下发 insets 的机型。
            systemBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
            starSheenEnabled = aiSettings.starSheenEnabled,
            starSheenStyle = aiSettings.starSheenStyle,
        )
    }

    if (showTargetDialog) {
        HomeworkTargetDialog(
            platform = platform,
            currentUrl = targetForPlatform?.url,
            onDismiss = { showTargetDialog = false },
            onSave = { name, url ->
                val candidate = HomeworkTarget(name, url)
                if (candidate.isPlatformHome) {
                    // 首页不是"某门课的作业页"：存下来只会表现成"没跳"
                    toast("这是平台首页，请先进入课程页再保存")
                } else {
                    scope.launch {
                        AppGraph.homeworkTargetStore.save(platform, candidate)
                        showTargetDialog = false
                        toast("已保存作业页：$name")
                    }
                }
            },
            onClear = {
                scope.launch {
                    AppGraph.homeworkTargetStore.clear(platform)
                    showTargetDialog = false
                    toast("已清除作业页")
                }
            },
        )
    }

    if (showSaveTarget) {
        SaveCurrentTargetDialog(
            // 存的是首页地址时按"没有落点"处理：否则会拿首页覆盖、名字也沿用旧的
            currentUrl = targetForPlatform?.takeUnless { it.isPlatformHome }?.url ?: pageUrl,
            // 已有落点（重命名）：只用用户真正设过的名字，别把页面标题又填回来；
            // 新建设置：用当前页面标题，但通用标题同样不要。
            defaultName = when {
                // 已有落点（重命名）：只认用户设过的名字（首页地址不算）
                targetForPlatform != null && !targetForPlatform.isPlatformHome ->
                    targetForPlatform.courseName.takeUnless(HomeworkTarget::looksGeneric).orEmpty()
                // 新建：点卡片时记下的课程名最准（雨课堂课程页只有班级名）
                !HomeworkTarget.looksGeneric(courseHint) -> courseHint.orEmpty()
                else -> pageTitle?.takeUnless(HomeworkTarget::looksGeneric).orEmpty()
            },
            onDismiss = { showSaveTarget = false },
            onSave = { name, url ->
                val candidate = HomeworkTarget(name, url)
                // 雨课堂是单页应用，地址永远是列表页；它的"默认页"靠课程名点开，
                // 所以这里只拦学习通的首页地址。
                if (platform == HomeworkPlatform.CHAOXING && candidate.isPlatformHome) {
                    toast("这是平台首页，请先进入课程页再保存")
                } else {
                    scope.launch {
                        AppGraph.homeworkTargetStore.save(platform, candidate)
                        showSaveTarget = false
                        toast("已保存作业页：$name")
                    }
                }
            },
            onClear = {
                scope.launch {
                    AppGraph.homeworkTargetStore.clear(platform)
                    showSaveTarget = false
                    toast("已清除作业页")
                }
            },
        )
    }

    if (showTargetsSettings) {
        HomeworkTargetsDialog(
            targets = targets,
            platform = platform,
            onClear = { which ->
                scope.launch {
                    AppGraph.homeworkTargetStore.clear(which)
                    toast("已清除 ${which.label} 的作业页")
                }
            },
            onSaveCurrent = {
                showTargetsSettings = false
                if (platform == HomeworkPlatform.YUKETANG) {
                    webView.evaluateJavascript(JS_READ_COURSE_CLICK) { raw ->
                        raw?.trim('"')?.trim()
                            ?.takeIf { it.isNotBlank() }
                            ?.let { courseHint = it }
                        showSaveTarget = true
                    }
                } else {
                    showTargetDialog = true
                }
            },
            onDismiss = { showTargetsSettings = false },
        )
    }

    if (showPlatformDialog) {
        PlatformPickerDialog(
            currentUrl = url,
            // 首次进入：点外部不关（必须选一个），但**返回手势要能退出**；
            // 之后从顶栏切换时，返回只是关掉弹窗。
            dismissible = true,
            onDismiss = { showPlatformDialog = false },
            onPick = { next ->
                showPlatformDialog = false
                platformChosen = true
                val nextPlatform = if (next == YUKETANG_HOME) {
                    HomeworkPlatform.YUKETANG
                } else {
                    HomeworkPlatform.CHAOXING
                }
                scope.launch { AppGraph.uiPrefsStore.setHomeworkPlatform(nextPlatform.name) }
                if (next != url) {
                    // 换平台等于换一套版式与会话：把「PC 版」提示重置，
                    // 否则换到雨课堂后那句「双指缩小」不会再出现。
                    pageError = null
                    url = next
                }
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

/**
 * 雨课堂的「默认作业页」设置。
 *
 * 和学习通不同：雨课堂的移动版页面在内嵌 Dialog 里是白屏（SPA 按视口高度渲染），
 * 所以这里不嵌网页 —— 用户在主页面上自己走到课程页，再回来把当前页存下来。
 */
@Composable
private fun SaveCurrentTargetDialog(
    currentUrl: String?,
    defaultName: String?,
    onDismiss: () -> Unit,
    onSave: (name: String, url: String) -> Unit,
    onClear: () -> Unit,
) {
    var name by remember(defaultName) {
        mutableStateOf(defaultName?.trim().orEmpty().ifBlank { "雨课堂课程" })
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("设为默认作业页") },
        text = {
            Column {
                Text(
                    "把当前打开的页面设为默认落点，下次进作业系统会直接到这里。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("课程名称（显示在页面顶部）") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                )
                if (currentUrl.isNullOrBlank()) {
                    Text(
                        "页面还没加载完，等课程页出来再试。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !currentUrl.isNullOrBlank(),
                onClick = {
                    currentUrl?.let { onSave(name.trim().ifBlank { "雨课堂课程" }, it) }
                },
            ) { Text("保存") }
        },
        dismissButton = {
            Row {
                if (!currentUrl.isNullOrBlank()) {
                    TextButton(onClick = onClear) { Text("清除") }
                }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        },
    )
}

/**
 * 「检查一下」悬浮球。
 *
 * 默认落在产品图红圈的位置（右侧、约六成高）。交互：
 *  - 点一下 → 进检查页；
 *  - 长按 → 进入调整态**并当场可拖**（不用松手再按一次）；
 *  - 调整态下拖动改位置、滑杆改大小，松手即存。
 *
 * 位置按比例算（见 [HomeworkFab]），横竖屏、窄屏都不会把它挤出屏幕。
 */
@Composable
private fun CheckEntryFab(
    fab: HomeworkFab,
    editing: Boolean,
    capturing: Boolean,
    answerLetters: String?,
    alert: Boolean,
    areaWidth: Dp,
    areaHeight: Dp,
    onTap: () -> Unit,
    onEnterEdit: () -> Unit,
    onMove: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    val density = LocalDensity.current
    val size = fab.sizeDp.dp
    val scheme = MaterialTheme.colorScheme
    // 悬浮球直接浮在作业网页上（几乎都是白底），固定用浅底版立体图标；
    // 不再套跟随 App 主题的半透明底圆，避免深色主题或半透明时出现脏色光圈。
    val light = true
    val iconDp = size.value * HomeworkFab.ICON_RATIO
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val motionScale = LocalMotionScale.current
    val active = pressed || hovered
    val animationsOn = ValueAnimator.areAnimatorsEnabled() && motionScale > 0f
    val pressScale by animateFloatAsState(
        targetValue = if (active) 0.96f else 1f,
        animationSpec = motionTween(150, motionScale),
        label = "checkFabPressScale",
    )
    val scale = if (animationsOn) pressScale else if (active) 0.96f else 1f
    val letters = answerLetters
        ?.trim()
        ?.uppercase()
        ?.take(HomeworkFab.MAX_ANSWER_LETTERS)
        ?.takeIf { it.isNotEmpty() }
    val answerText = letters?.takeIf { !capturing && !alert }
    val showAlert = !capturing && alert && answerText == null
    // 悬浮球没有底圆：调淡的是整个立体图标本身；按下/悬停临时回到 100%，
    // 截题期间再压到 55% 表示暂不可点。
    val iconAlpha = when {
        capturing -> fab.alpha * 0.55f
        active -> 1f
        else -> fab.alpha
    }
    // 可移动区间 = 容器减掉球本身，所以比例 1 时球正好贴边、不会被切掉一半。
    val travelX = (areaWidth - size).coerceAtLeast(0.dp)
    val travelY = (areaHeight - size).coerceAtLeast(0.dp)
    // 多选答案胶囊以圆球中心向两侧展开，并夹在容器里；单字母/图标保持原尺寸原位。
    val safeAvailableWidth = (areaWidth.value - 8f).coerceAtLeast(size.value)
    val pillWidthValue = if (answerText != null) {
        HomeworkFab.answerPillWidthDp(size.value, answerText.length, safeAvailableWidth)
    } else {
        size.value
    }
    val visualWidth = pillWidthValue.dp
    val rawLeft = travelX.value * fab.xFraction
    val visualLeft = if (answerText != null) {
        (HomeworkFab.answerPillLeftDp(rawLeft, size.value, pillWidthValue, safeAvailableWidth) + 4f).dp
    } else {
        travelX * fab.xFraction
    }
    val ballShape = if (answerText != null) RoundedCornerShape(50) else CircleShape

    fun moveBy(dxPx: Float, dyPx: Float) {
        val dx = with(density) { dxPx.toDp() }
        val dy = with(density) { dyPx.toDp() }
        onMove(
            if (travelX.value <= 0f) 0f else dx.value / travelX.value,
            if (travelY.value <= 0f) 0f else dy.value / travelY.value,
        )
    }

    val gesture = when {
        capturing -> Modifier
        editing -> {
            // 调整态：按上就能拖，不需要再长按一次。
            Modifier.pointerInput(travelX, travelY) {
                detectDragGestures(
                    onDragEnd = onDragEnd,
                    onDragCancel = onDragEnd,
                ) { change, drag ->
                    change.consume()
                    moveBy(drag.x, drag.y)
                }
            }
        }
        else -> {
            Modifier
                .pointerInput(travelX, travelY) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { onEnterEdit() },
                        onDrag = { change, drag ->
                            change.consume()
                            moveBy(drag.x, drag.y)
                        },
                        onDragEnd = onDragEnd,
                        onDragCancel = onDragEnd,
                    )
                }
                .clickable(
                    interactionSource = interaction,
                    // 不做 ripple：瞬时的圆形水波也会像一圈光圈，按压反馈改由缩放承担。
                    indication = null,
                    role = Role.Button,
                    onClick = onTap,
                )
        }
    }

    Box(
        modifier = Modifier
            .offset(x = visualLeft, y = travelY * fab.yFraction)
            .size(width = visualWidth, height = size)
            // 没有底圆和常驻描边：视觉就是中间那枚立体图标，整个 Box 仍是点击/拖动热区。
            // 不要 elevation 投影：Android 用多边形近似圆形阴影，半透明时会露出八边形；
            // 常驻视觉只靠图标自带的玻璃环与接触影，调整态才临时套一圈选框。
            .scale(scale)
            .then(
                if (editing) {
                    Modifier.border(2.dp, scheme.primary, ballShape)
                } else {
                    Modifier
                },
            )
            .then(
                when {
                    answerText != null -> Modifier.semantics {
                        contentDescription = "选择题答案 ${answerText.toList().joinToString(" ")}"
                    }
                    showAlert -> Modifier.semantics { contentDescription = "没有识别到选择题" }
                    else -> Modifier
                },
            )
            .then(gesture)
            .hoverable(interaction),
        contentAlignment = Alignment.Center,
    ) {
        when {
            answerText != null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(iconAlpha)
                        .clip(ballShape)
                        .background(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(
                                    androidx.compose.ui.graphics.lerp(scheme.primary, Color.White, 0.18f),
                                    scheme.primary,
                                ),
                            ),
                        )
                        .testTag(HomeworkCheckTestTags.CHOICE_ANSWER),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val fontSize = HomeworkFab.answerFontSizeSp(fab.sizeDp).sp
                        answerText.forEach { letter ->
                            Text(
                                text = letter.toString(),
                                color = scheme.onPrimary,
                                fontSize = fontSize,
                                lineHeight = (fontSize.value + 2f).sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            showAlert -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(iconAlpha)
                        .clip(CircleShape)
                        .background(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(
                                    androidx.compose.ui.graphics.lerp(scheme.error, Color.White, 0.16f),
                                    scheme.error,
                                ),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "!",
                        color = scheme.onError,
                        fontSize = (fab.sizeDp * 0.46f).coerceIn(18f, 36f).sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                    )
                }
            }
            else -> {
                CheckIcon(
                    light = light,
                    sizeDp = iconDp,
                    contentDescription = if (capturing) "正在截取题目" else "检查一下",
                    modifier = Modifier.alpha(iconAlpha),
                )
            }
        }
    }
}

/** 未选平台时的首屏：标题 + 一句说明 + 选择平台按钮 */
@Composable
private fun WelcomePanel(onPick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
    // 直接压在背景花纹上读不清，套一层玻璃卡
    GlassCard(modifier = Modifier.fillMaxWidth()) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            "欢迎进入作业系统",
            style = AuiType.Hero,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "雨课堂与学习通都在这里，不用来回切换",
            style = AuiType.Body,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = onPick,
            shape = RoundedCornerShape(AuiRadius.Button),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = AuiSize.Touch),
        ) {
            Text("选择平台", style = AuiType.Button)
        }
    }
    }
    }
}

/** 平台切换弹窗：代替原来网页上方那条 chip，两个平台二选一。 */
@Composable
private fun PlatformPickerDialog(
    currentUrl: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
    dismissible: Boolean = true,
    /** 首次进入时按返回：退出作业系统，回到进来之前那一页 */
    onExit: () -> Unit = onDismiss,
) {
    val host = runCatching { Uri.parse(currentUrl).host }.getOrNull()
    val onYuketang = WebLinkPolicy.isYuketangHost(host)
    Dialog(
        // 首次进入：返回手势退出页面；点外部不关（避免误触后停在空白页）
        onDismissRequest = { if (dismissible) onDismiss() else onExit() },
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = dismissible,
            usePlatformDefaultWidth = false,
        ),
    ) {
        AuiGlassPanel(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .widthIn(max = 340.dp)
                .fillMaxWidth(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("选择平台", modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "关闭")
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PlatformOption(
                    logoRes = R.drawable.logo_yuketang,
                    circular = true,
                    title = "长江雨课堂",
                    selected = onYuketang,
                    onClick = { onPick(YUKETANG_HOME) },
                )
                PlatformOption(
                    logoRes = R.drawable.logo_chaoxing,
                    circular = false,
                    title = "学习通",
                    selected = !onYuketang,
                    onClick = { onPick(CHAOXING_HOME) },
                )
            }
            if (dismissible) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("取消") }
                }
            }
        }
    }
}

@Composable
private fun PlatformOption(
    @DrawableRes logoRes: Int,
    /** 雨课堂是圆形图标，学习通是圆角方形：按各自形状裁，四角底色自然被切掉 */
    circular: Boolean,
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 平台原始图标，按自身形状裁切：
        // 图片四角是白/灰底，抠图会顺着白色图形漏出去，裁形状最干净。
        // 外层再放大一点，避免边缘残留 1px 底色。
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(if (circular) CircleShape else RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(logoRes),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = if (selected) 1f else 0.75f,
                modifier = Modifier
                    .fillMaxSize()
                    .scale(1.08f),
            )
        }
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f).padding(start = 12.dp),
        )
        if (selected) {
            Icon(
                Icons.Filled.Check,
                contentDescription = "当前平台",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
