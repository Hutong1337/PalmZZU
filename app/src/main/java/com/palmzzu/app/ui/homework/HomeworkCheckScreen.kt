package com.palmzzu.app.ui.homework

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.palmzzu.app.AppGraph
import com.palmzzu.app.domain.homework.CaptureOrigin
import com.palmzzu.app.domain.homework.CaptureShot
import com.palmzzu.app.domain.homework.CheckFailure
import com.palmzzu.app.domain.homework.CheckFailureKind
import com.palmzzu.app.domain.homework.CheckMode
import com.palmzzu.app.domain.homework.CheckProgress
import com.palmzzu.app.domain.homework.CheckStage
import com.palmzzu.app.domain.homework.CheckVerdict
import com.palmzzu.app.domain.homework.RecognizedProblem
import com.palmzzu.app.domain.homework.Verdict
import com.palmzzu.app.ui.components.AuiBottomSheet
import com.palmzzu.app.ui.components.AuiChip
import com.palmzzu.app.ui.components.AuiTopBar
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.components.GlassCard
import com.palmzzu.app.ui.components.LocalAppBackground
import com.palmzzu.app.ui.components.LocalMotionScale
import com.palmzzu.app.ui.components.PhotoBackgroundLayers
import com.palmzzu.app.ui.components.motionTween
import com.palmzzu.app.ui.components.numberStyle
import com.palmzzu.app.ui.nav.BackGuard
import com.palmzzu.app.ui.nav.DOCK_CLEARANCE
import com.palmzzu.app.ui.theme.AuiRadius
import com.palmzzu.app.ui.theme.AuiSize
import com.palmzzu.app.ui.theme.LocalDuiTheme
import kotlinx.coroutines.launch

/**
 * 单题工作台：触发时自动截取当前作业页题目 → 自动读题 → 用户只传手稿 → 自动判题。
 *
 * 支持「简评 / 详解」双模式，同一次输入的两种结果分开缓存；换题/换手稿/改题面会清空旧结果。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeworkCheckScreen(
    onBack: () -> Unit,
    vm: HomeworkCheckViewModel = viewModel(factory = HomeworkCheckViewModel.factory()),
    onOpenAiSettings: (() -> Unit)? = null,
) {
    val aiConfigured by AppGraph.aiProviderStore.config
        .collectAsStateWithLifecycle()
    if (LocalDuiTheme) {
        HomeworkCheckDuiScreen(
            onBack = onBack,
            vm = vm,
            onOpenAiSettings = onOpenAiSettings,
            aiConfigured = aiConfigured.configured,
        )
        return
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val questionShot = state.question
    val currentProblem = state.problem
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val clipboard = LocalClipboardManager.current

    var previewQuestion by remember { mutableStateOf(false) }
    var showRepickSheet by remember { mutableStateOf(false) }

    fun toast(text: String) {
        scope.launch { snackbar.showSnackbar(text) }
    }

    fun leave() {
        vm.onScreenLeft()
        onBack()
    }

    // 一次返回手势只退一层：pop 之后同一个手势不再触发下层作业页的 WebView goBack。
    BackHandler {
        if (BackGuard.allow()) leave()
    }

    val capture = rememberPhotoCaptureActions(
        onSaved = { shot ->
            val slot = vm.state.value.pendingCaptureSlot
            val fromCamera = vm.state.value.pendingCaptureFromCamera
            vm.clearPendingCapture()
            when (slot) {
                CaptureSlot.ANSWER -> {
                    vm.onAnswerSaved(shot)
                    // 拍照的手稿另存一份到相册（提交作业要从相册传）；相册导入的不重复存。
                    if (fromCamera) {
                        scope.launch {
                            val file = AppGraph.captureStore.file(shot)
                            if (saveShotToGallery(context, file, "PalmZZU_answer")) {
                                snackbar.showSnackbar("手稿照片已存到相册「PalmZZU」")
                            }
                        }
                    }
                }
                CaptureSlot.QUESTION -> vm.replaceQuestion(shot)
                null -> Unit
            }
        },
        onMessage = ::toast,
        onBusyChanged = vm::setCapturesBusy,
        onCaptureAborted = vm::clearPendingCapture,
    )

    val phase = state.phase
    val checking = phase is CheckPhase.Checking
    val capturingDisabled = state.capturesBusy
    val answerEnabled = !capturingDisabled && !checking
    val questionEnabled = !capturingDisabled && !state.isBusy

    fun takeAnswer() {
        if (!answerEnabled) return
        vm.beginCapture(CaptureSlot.ANSWER, fromCamera = true)
        capture.takePhoto()
    }

    fun pickAnswer() {
        if (!answerEnabled) return
        vm.beginCapture(CaptureSlot.ANSWER, fromCamera = false)
        capture.pickFromGallery()
    }

    fun startRepick(questionFromCamera: Boolean) {
        showRepickSheet = false
        if (!questionEnabled) return
        vm.beginCapture(CaptureSlot.QUESTION, fromCamera = questionFromCamera)
        if (questionFromCamera) capture.takePhoto() else capture.pickFromGallery()
    }

    fun copyToClipboard(text: String, notice: String) {
        clipboard.setText(AnnotatedString(text))
        toast(notice)
    }

    val verdictToShow: CheckVerdict? = when (phase) {
        is CheckPhase.Checking -> phase.previous
        is CheckPhase.Failed -> phase.previous
        is CheckPhase.Done -> state.verdicts[phase.mode] ?: state.verdicts[state.activeMode]
        CheckPhase.AwaitingAnswer -> state.verdicts[state.activeMode]
        CheckPhase.Idle -> state.verdicts[state.activeMode] ?: state.verdicts.values.lastOrNull()
        is CheckPhase.Recognizing -> null
    }
    val verdictStale = phase is CheckPhase.Checking ||
        (phase is CheckPhase.Failed && phase.previous != null)

    val background = LocalAppBackground.current
    Box(Modifier.fillMaxSize()) {
        // 这是盖在 WebView 上的覆盖层：先铺不透明底，避免下面的网页透出来。
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface))
        background?.let {
            PhotoBackgroundLayers(
                image = it.image,
                opacity = it.opacity,
                blurDp = it.blurDp,
                scrim = it.scrim,
            )
        }
        Scaffold(
            containerColor = if (background == null) {
                MaterialTheme.colorScheme.background
            } else {
                Color.Transparent
            },
            topBar = {
                AuiTopBar(
                    title = "检查一下",
                    onBack = ::leave,
                )
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "题目已自动截取；上传手稿后自动检查，不用再点按钮。",
                    style = AuiType.Body,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )

                if (questionShot != null) {
                    QuestionStrip(
                        shot = questionShot,
                        origin = state.questionOrigin,
                        state = state,
                        questionEnabled = questionEnabled,
                        onPreview = { previewQuestion = true },
                        onRepick = { showRepickSheet = true },
                        onEdit = vm::openProblemEditor,
                        onCopy = {
                            val problem = state.problem
                            if (problem != null) {
                                copyToClipboard(problem.stem, "题面已复制")
                            } else {
                                toast("题面还没识别出来")
                            }
                        },
                    )
                } else {
                    MissingQuestionCard(onRepick = { showRepickSheet = true })
                }

                state.problem?.let { problem ->
                    if (phase !is CheckPhase.Recognizing) {
                        RecognizedProblemCard(problem = problem, edited = state.manuallyEdited)
                    }
                }

                AnswerSlot(
                    shot = state.answer,
                    enabled = answerEnabled,
                    busy = state.capturesBusy,
                    onClick = ::takeAnswer,
                    onPickAlbum = ::pickAnswer,
                )

                ModeSelector(
                    activeMode = state.activeMode,
                    enabled = !checking && !state.capturesBusy,
                    checking = checking,
                    onSelect = vm::selectMode,
                )

                when (phase) {
                    is CheckPhase.Recognizing -> BusyCard(
                        title = "正在读取题目…",
                        subtitle = if (state.answer == null) {
                            "题目图已自动上传；现在就可以先上传手稿，读完会自动接着检查。"
                        } else {
                            "手稿已收到，读完题目后会自动开始检查。"
                        },
                        requestKey = phase.requestId,
                        onCancel = vm::cancel,
                    )
                    is CheckPhase.Checking -> BusyCard(
                        title = if (phase.mode == CheckMode.DETAILED) "正在生成详解…" else "正在检查手稿…",
                        subtitle = when {
                            phase.previous != null ->
                                "以下先保留上次结论；正在按「${phase.mode.label}」重新生成，不会重复读题。"
                            phase.mode == CheckMode.DETAILED ->
                                "会把每一步为什么这样做讲清楚，通常比简评慢一点。"
                            else -> "已发送题目原图和你的手稿，正在等待结论。"
                        },
                        requestKey = phase.requestId,
                        onCancel = vm::cancel,
                        streamProgress = phase.progress,
                    )
                    is CheckPhase.Failed -> FailureCard(
                        failure = phase.failure,
                        interrupted = phase.interrupted,
                        canRetry = state.question != null &&
                            (phase.failure.retryable || phase.failure.kind.fixedInSettings),
                        onRetry = vm::retry,
                        onRepick = { if (questionEnabled) showRepickSheet = true },
                        onOpenAiSettings = onOpenAiSettings,
                    )
                    else -> Unit
                }

                verdictToShow?.let { verdict ->
                    VerdictCard(
                        verdict = verdict,
                        activeMode = state.activeMode,
                        stale = verdictStale,
                        actionsEnabled = !state.isBusy && !state.capturesBusy,
                        onCopy = ::copyToClipboard,
                        onRecheck = vm::recheck,
                        onRequestDetailed = { vm.selectMode(CheckMode.DETAILED) },
                        onRetryDetailed = vm::regenerateDetailed,
                    )
                }

                if (!state.isBusy && phase !is CheckPhase.Failed &&
                    state.question != null && state.problem != null && state.answer != null
                ) {
                    Button(
                        onClick = vm::recheck,
                        shape = RoundedCornerShape(AuiRadius.Button),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = AuiSize.Touch),
                        enabled = !state.capturesBusy,
                    ) {
                        Text(
                            if (verdictToShow == null) "开始检查" else "重新检查（${state.activeMode.label}）",
                        )
                    }
                }

                Text(
                    "AI 只检查照片里看得清的步骤，结论仅供参考；提交前请自己确认。",
                    style = AuiType.Meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    if (aiConfigured.configured) {
                        "照片只在本机，直连你填的服务商。"
                    } else {
                        "需要先在「更多 → AI 服务设置」配置 API Key；照片只在本机，直连你填的服务商。"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = DOCK_CLEARANCE + 16.dp),
                )
            }
        }
    }

    if (previewQuestion && questionShot != null) {
        QuestionPreviewDialog(
            shot = questionShot,
            onDismiss = { previewQuestion = false },
        )
    }

    if (showRepickSheet) {
        QuestionRepickSheet(
            onDismiss = { showRepickSheet = false },
            onCamera = { startRepick(true) },
            onAlbum = { startRepick(false) },
        )
    }

    if (state.editingProblem && currentProblem != null) {
        ProblemEditSheet(
            problem = currentProblem,
            onDismiss = vm::dismissProblemEditor,
            onSave = vm::editProblem,
        )
    }
}

@Composable
private fun QuestionStrip(
    shot: CaptureShot,
    origin: CaptureOrigin,
    state: HomeworkCheckUiState,
    questionEnabled: Boolean,
    onPreview: () -> Unit,
    onRepick: () -> Unit,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
) {
    val file = remember(shot.id) { AppGraph.captureStore.file(shot) }
    val thumbnail = rememberShotThumbnail(file, 360)
    val problem = state.problem
    val recognizing = state.phase is CheckPhase.Recognizing
    val status = when {
        recognizing -> "识别中…"
        problem != null && state.manuallyEdited -> "已校正"
        problem != null -> "识别稿"
        origin == CaptureOrigin.AUTO_QUESTION -> "已自动截取当前作业页"
        else -> "已重拍题目"
    }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedCard(
                    onClick = onPreview,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.size(width = 72.dp, height = 96.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (thumbnail != null) {
                            Image(
                                bitmap = thumbnail,
                                contentDescription = "查看题目原图",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit,
                            )
                        } else {
                            Icon(
                                Icons.Filled.AddAPhoto,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "题目",
                        style = AuiType.CardTitle,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        status,
                        style = AuiType.Meta,
                        color = if (recognizing) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    if (problem != null) {
                        Text(
                            problem.title,
                            style = AuiType.Meta,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
            if (origin == CaptureOrigin.AUTO_QUESTION) {
                Text(
                    "只截当前屏幕；题目不完整可返回调整后重截，或点重拍。",
                    style = AuiType.Meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onPreview,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text("查看") }
                TextButton(
                    onClick = onRepick,
                    enabled = questionEnabled,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text("重拍") }
                TextButton(
                    onClick = onEdit,
                    enabled = problem != null && questionEnabled && !recognizing,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text("改题面") }
                TextButton(
                    onClick = onCopy,
                    enabled = problem != null,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text("复制") }
            }
        }
    }
}

@Composable
private fun MissingQuestionCard(onRepick: () -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text("题目图已失效", style = AuiType.CardTitle, fontWeight = FontWeight.SemiBold)
            Text(
                "自动截取的题目只保留 24 小时；重拍一张题目图后会重新读题，已有手稿会继续自动检查。",
                style = AuiType.Body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
            OutlinedButton(
                onClick = onRepick,
                shape = RoundedCornerShape(AuiRadius.Button),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .defaultMinSize(minHeight = AuiSize.Touch),
            ) { Text("重拍题目") }
        }
    }
}

@Composable
private fun RecognizedProblemCard(problem: RecognizedProblem, edited: Boolean) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        ),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (edited) "已校正的题面" else "读到的题目",
                    style = AuiType.CardTitle,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    problem.title,
                    style = AuiType.Meta,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            SelectionContainer {
                MathArticle(
                    text = problem.stem,
                    fontSizeSp = 15f,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            if (problem.needsReview && !edited) {
                Text(
                    "题面可能读得不完整（置信度 ${(problem.confidence * 100).toInt()}%），可以点「改题面」校正。",
                    style = AuiType.Meta,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun AnswerSlot(
    shot: CaptureShot?,
    enabled: Boolean,
    busy: Boolean,
    onClick: () -> Unit,
    onPickAlbum: () -> Unit,
) {
    val file = remember(shot?.id) { shot?.let { AppGraph.captureStore.file(it) } }
    val thumbnail = rememberShotThumbnail(file, 720)

    Column {
        Text(
            "上传你的手稿",
            style = AuiType.CardTitle,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        Text(
            "拍照或从相册选一张，上传后自动检查。",
            style = AuiType.Meta,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        OutlinedCard(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.65f),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
            ) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail,
                        contentDescription = "你的手稿",
                        modifier = Modifier.fillMaxSize(),
                        // Fit 而不是 Crop：竖拍的手稿放进横框里，不能只留中间一条。
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            Icons.Filled.AddAPhoto,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(26.dp),
                        )
                        Text(
                            "点这里拍照",
                            style = AuiType.Body,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(bottomEnd = 10.dp),
                    modifier = Modifier.align(Alignment.TopStart),
                ) {
                    Text(
                        if (shot == null) "你的手稿" else "已上传 · 点图可更换",
                        style = AuiType.Meta,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                // 相册入口给足 48dp 触控区，避免小屏误触或点不到。
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(topStart = 10.dp),
                    modifier = Modifier.align(Alignment.BottomEnd),
                ) {
                    IconButton(
                        onClick = onPickAlbum,
                        enabled = enabled,
                        modifier = Modifier.size(AuiSize.Touch),
                    ) {
                        Icon(
                            Icons.Filled.PhotoLibrary,
                            contentDescription = "从相册选",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                if (busy) {
                    // 静态遮罩，不用无限转圈：保存照片通常不到一秒。
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "正在保存照片…",
                            style = AuiType.Body,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeSelector(
    activeMode: CheckMode,
    enabled: Boolean,
    checking: Boolean,
    onSelect: (CheckMode) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CheckMode.entries.forEach { mode ->
                AuiChip(
                    text = mode.label,
                    selected = activeMode == mode,
                    selectable = true,
                    onClick = if (enabled) ({ onSelect(mode) }) else null,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Text(
            when {
                checking -> "正在生成中，完成后可切换简评 / 详解。"
                activeMode == CheckMode.DETAILED -> "详解：一步一步讲清为什么，不堆公式。"
                else -> "简评更快；选「详解」会多花一点时间，把思路讲透。"
            },
            style = AuiType.Meta,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun rememberElapsedSeconds(key: Long): Int {
    var seconds by remember(key) { mutableIntStateOf(0) }
    LaunchedEffect(key) {
        seconds = 0
        while (true) {
            kotlinx.coroutines.delay(1_000)
            seconds++
        }
    }
    return seconds
}

@Composable
private fun BusyCard(
    title: String,
    subtitle: String,
    requestKey: Long,
    onCancel: () -> Unit,
    streamProgress: CheckProgress? = null,
) {
    val seconds = rememberElapsedSeconds(requestKey)
    val streamLabel = when {
        streamProgress == null -> null
        streamProgress.generatedChars > 0 -> "模型正在生成，已输出 ${streamProgress.generatedChars} 字"
        streamProgress.receivedFirstToken -> "模型已开始思考，正在组织答案…"
        else -> "请求已发送，等待模型响应…"
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        ),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = AuiType.CardTitle, fontWeight = FontWeight.SemiBold)
                    Text(
                        "已用时 ${seconds}s",
                        style = numberStyle(AuiType.Meta),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    if (streamLabel != null) {
                        Text(
                            streamLabel,
                            style = AuiType.Meta,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.defaultMinSize(minHeight = AuiSize.Touch),
                ) { Text("取消") }
            }
            Text(
                subtitle,
                style = AuiType.Body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun FailureCard(
    failure: CheckFailure,
    interrupted: Boolean,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onRepick: () -> Unit,
    onOpenAiSettings: (() -> Unit)? = null,
) {
    val container = if (failure.kind == CheckFailureKind.INTERRUPTED) {
        MaterialTheme.colorScheme.surfaceVariant
    } else {
        MaterialTheme.colorScheme.errorContainer
    }
    val content = if (failure.kind == CheckFailureKind.INTERRUPTED) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(
                if (interrupted) "上次请求被中断" else "这次没有检查完",
                style = AuiType.CardTitle,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                failure.message,
                style = AuiType.Body,
                modifier = Modifier.padding(top = 6.dp),
            )
            if (failure.kind == CheckFailureKind.NOT_CONFIGURED) {
                Text(
                    "配置好 API Key 后再回来点重试。",
                    style = AuiType.Meta,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            val needsSettings = failure.kind.fixedInSettings
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = onRetry,
                    enabled = canRetry,
                    shape = RoundedCornerShape(AuiRadius.Button),
                    modifier = Modifier.defaultMinSize(minHeight = AuiSize.Touch),
                ) {
                    Text(if (interrupted) "点此重试" else "重试")
                }
                if (needsSettings && onOpenAiSettings != null) {
                    OutlinedButton(
                        onClick = onOpenAiSettings,
                        shape = RoundedCornerShape(AuiRadius.Button),
                        modifier = Modifier.defaultMinSize(minHeight = AuiSize.Touch),
                    ) { Text("去 AI 设置") }
                }
                OutlinedButton(
                    onClick = onRepick,
                    shape = RoundedCornerShape(AuiRadius.Button),
                    modifier = Modifier.defaultMinSize(minHeight = AuiSize.Touch),
                ) { Text("重拍题目") }
            }
        }
    }
}

@Composable
private fun VerdictCard(
    verdict: CheckVerdict,
    activeMode: CheckMode,
    stale: Boolean,
    actionsEnabled: Boolean,
    onCopy: (String, String) -> Unit,
    onRecheck: () -> Unit,
    onRequestDetailed: () -> Unit,
    onRetryDetailed: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val accent = when (verdict.verdict) {
        Verdict.RIGHT -> scheme.primary
        Verdict.RIGHT_WITH_PROCESS_ISSUE -> scheme.tertiary
        Verdict.WRONG -> scheme.error
        Verdict.UNCERTAIN -> scheme.onSurfaceVariant
    }
    val container = when (verdict.verdict) {
        Verdict.RIGHT -> scheme.primaryContainer
        Verdict.RIGHT_WITH_PROCESS_ISSUE -> scheme.tertiaryContainer
        Verdict.WRONG -> scheme.errorContainer
        Verdict.UNCERTAIN -> scheme.surfaceVariant
    }
    val icon = when (verdict.verdict) {
        Verdict.RIGHT -> Icons.Filled.CheckCircle
        Verdict.RIGHT_WITH_PROCESS_ISSUE -> Icons.Filled.WarningAmber
        Verdict.WRONG -> Icons.Filled.ErrorOutline
        Verdict.UNCERTAIN -> Icons.AutoMirrored.Filled.HelpOutline
    }
    val motionScale = LocalMotionScale.current
    val alpha by animateFloatAsState(
        targetValue = if (stale) 0.62f else 1f,
        animationSpec = motionTween(180, motionScale),
        label = "verdictStaleAlpha",
    )
    val showingDetailed = verdict.mode == CheckMode.DETAILED && verdict.hasDetailedExplanation

    Column(Modifier.fillMaxWidth().alpha(alpha)) {
        if (stale) {
            val label = when {
                activeMode == CheckMode.DETAILED && verdict.mode == CheckMode.CONCISE ->
                    "以下为上次简评结论，正在生成详解…"
                activeMode == CheckMode.DETAILED -> "以下为上次结论，正在重新生成详解…"
                else -> "以下为上次结论，正在重新检查…"
            }
            Text(
                label,
                style = AuiType.Meta,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = container),
        ) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                    Text(
                        verdict.verdict.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = accent,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .weight(1f),
                    )
                }
                AnswerComparison(verdict)

                // 简评/详解共用同一个 MathArticle 调用点：切模式时复用同一个 WebView 原位更新，
                // 不重建 WebView，也不会闪一帧空白。
                val body = if (showingDetailed) verdict.detailedExplanation else conciseBody(verdict)
                if (body.isNotBlank()) {
                    SelectionContainer {
                        MathArticle(
                            text = body,
                            fontSizeSp = if (showingDetailed) 15.5f else 15f,
                            modifier = Modifier.padding(top = if (showingDetailed) 10.dp else 8.dp),
                        )
                    }
                }
                if (showingDetailed) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = { onCopy(verdict.detailedExplanation, "详解已复制") },
                            enabled = actionsEnabled,
                            modifier = Modifier.defaultMinSize(minHeight = AuiSize.Touch),
                        ) { Text("复制详解") }
                        TextButton(
                            onClick = onRecheck,
                            enabled = actionsEnabled,
                            modifier = Modifier.defaultMinSize(minHeight = AuiSize.Touch),
                        ) { Text("重新检查") }
                    }
                } else {
                    if (body.isBlank()) {
                        Text(
                            "模型没有给出更多文字说明。",
                            style = AuiType.Body,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    if (activeMode == CheckMode.DETAILED && !verdict.hasDetailedExplanation && !stale) {
                        Text(
                            "详解未生成完整，点下方按钮只重试详解，不会重读题。",
                            style = AuiType.Meta,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        TextButton(
                            onClick = { onCopy(conciseCopy(verdict), "结果已复制") },
                            enabled = actionsEnabled,
                            modifier = Modifier.defaultMinSize(minHeight = AuiSize.Touch),
                        ) { Text("复制结果") }
                        TextButton(
                            onClick = onRecheck,
                            enabled = actionsEnabled,
                            modifier = Modifier.defaultMinSize(minHeight = AuiSize.Touch),
                        ) { Text("重新检查") }
                        when {
                            !stale && activeMode == CheckMode.CONCISE -> {
                                AuiChip(
                                    text = "看不懂？看详解",
                                    onClick = if (actionsEnabled) onRequestDetailed else null,
                                    modifier = Modifier.padding(start = 4.dp),
                                )
                            }
                            !stale && activeMode == CheckMode.DETAILED -> {
                                TextButton(
                                    onClick = onRetryDetailed,
                                    enabled = actionsEnabled,
                                    modifier = Modifier.defaultMinSize(minHeight = AuiSize.Touch),
                                ) { Text("重试详解") }
                            }
                        }
                    }
                }
                Text(
                    "AI 置信度 ${(verdict.confidence * 100).toInt()}% · 仅供参考，提交前请自己确认。",
                    style = AuiType.Meta,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun AnswerComparison(verdict: CheckVerdict) {
    if (verdict.studentFinal.isBlank() && verdict.myFinal.isBlank()) return
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.58f),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
    ) {
        SelectionContainer {
            Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                Text(
                    "你的答案：${verdict.studentFinal.ifBlank { "（未识别到）" }}",
                    style = AuiType.Body,
                )
                Text(
                    "参考答案：${verdict.myFinal.ifBlank { "（未给出）" }}",
                    style = AuiType.Body,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

private fun conciseBody(verdict: CheckVerdict): String = buildString {
    if (verdict.errorLocation.isNotBlank()) {
        appendLine("**错在哪**：${verdict.errorLocation}")
        appendLine()
    }
    if (verdict.hint.isNotBlank()) {
        appendLine("**建议**：${verdict.hint}")
        appendLine()
    }
    if (verdict.corrected.isNotBlank()) {
        appendLine("**关键结果**：${verdict.corrected}")
        appendLine()
    }
    if (verdict.solution.isNotBlank()) {
        appendLine("**正确思路**")
        appendLine(verdict.solution)
    }
}.trim()

private fun conciseCopy(verdict: CheckVerdict): String = buildString {
    appendLine("结论：${verdict.verdict.label}")
    if (verdict.studentFinal.isNotBlank()) appendLine("你的答案：${verdict.studentFinal}")
    if (verdict.myFinal.isNotBlank()) appendLine("参考答案：${verdict.myFinal}")
    if (verdict.errorLocation.isNotBlank()) appendLine("错在哪：${verdict.errorLocation}")
    if (verdict.hint.isNotBlank()) appendLine("建议：${verdict.hint}")
    if (verdict.corrected.isNotBlank()) appendLine("关键结果：${verdict.corrected}")
    if (verdict.solution.isNotBlank()) {
        appendLine("正确思路：")
        appendLine(verdict.solution)
    }
}.trim()

@Composable
private fun QuestionPreviewDialog(shot: CaptureShot, onDismiss: () -> Unit) {
    val file = remember(shot.id) { AppGraph.captureStore.file(shot) }
    val image = rememberShotThumbnail(file, 1440)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(AuiRadius.Card),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            Column(Modifier.padding(12.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 480.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (image != null) {
                        Image(
                            bitmap = image,
                            contentDescription = "题目原图",
                            modifier = Modifier.fillMaxWidth(),
                            contentScale = ContentScale.Fit,
                        )
                    } else {
                        Text("图片读取失败", style = AuiType.Body, modifier = Modifier.padding(24.dp))
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.defaultMinSize(minHeight = AuiSize.Touch),
                    ) { Text("关闭") }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuestionRepickSheet(
    onDismiss: () -> Unit,
    onCamera: () -> Unit,
    onAlbum: () -> Unit,
) {
    // 先播完收场动画再启动相机/相册，避免弹层被父级状态瞬间移除。
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    AuiBottomSheet(
        onDismissRequest = {
            val action = pendingAction
            pendingAction = null
            onDismiss()
            action?.invoke()
        },
    ) { dismiss ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "重拍题目",
                style = AuiType.CardTitle,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Text(
                "截错了或题目不完整时，用相机/相册换一张题目图；手稿会保留并自动重查。",
                style = AuiType.Body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            )
            Button(
                onClick = { pendingAction = onCamera; dismiss() },
                shape = RoundedCornerShape(AuiRadius.Button),
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = AuiSize.Touch),
            ) { Text("拍照重拍题目") }
            OutlinedButton(
                onClick = { pendingAction = onAlbum; dismiss() },
                shape = RoundedCornerShape(AuiRadius.Button),
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = AuiSize.Touch),
            ) { Text("从相册选题目图") }
            TextButton(
                onClick = { pendingAction = null; dismiss() },
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = AuiSize.Touch),
            ) { Text("取消") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProblemEditSheet(
    problem: RecognizedProblem,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var draft by remember(problem.stem) { mutableStateOf(problem.stem) }
    var pendingSave by remember(problem.stem) { mutableStateOf<String?>(null) }
    AuiBottomSheet(
        onDismissRequest = {
            val toSave = pendingSave
            pendingSave = null
            if (toSave != null) onSave(toSave) else onDismiss()
        },
    ) { dismiss ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "修改题面",
                style = AuiType.CardTitle,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Text(
                "识别稿漏项或公式有误时在这里校正；保存后会以校正文字为准自动重查。",
                style = AuiType.Body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                label = { Text("题干（可用 $...$ 写公式）") },
                minLines = 3,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "公式预览",
                style = AuiType.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.padding(10.dp)) {
                    if (draft.isBlank()) {
                        Text(
                            "题面为空",
                            style = AuiType.Body,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        MathArticle(
                            text = draft,
                            fontSizeSp = 15f,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(
                    onClick = { pendingSave = null; dismiss() },
                    modifier = Modifier.defaultMinSize(minHeight = AuiSize.Touch),
                ) { Text("取消") }
                Button(
                    onClick = {
                        if (draft.isNotBlank()) {
                            pendingSave = draft
                            dismiss()
                        }
                    },
                    enabled = draft.isNotBlank(),
                    shape = RoundedCornerShape(AuiRadius.Button),
                    modifier = Modifier.defaultMinSize(minHeight = AuiSize.Touch),
                ) { Text("保存并重新检查") }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}