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
import androidx.compose.ui.platform.testTag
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
    autoCapture: Boolean = true,
) {
    val aiConfigured by AppGraph.aiProviderStore.config
        .collectAsStateWithLifecycle()
    if (LocalDuiTheme) {
        HomeworkCheckDuiScreen(
            onBack = onBack,
            vm = vm,
            onOpenAiSettings = onOpenAiSettings,
            aiConfigured = aiConfigured.configured,
            autoCapture = autoCapture,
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
    var showCompare by remember { mutableStateOf(false) }

    LaunchedEffect(state.question, state.answers) {
        showCompare = false
    }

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
                    .padding(horizontal = 16.dp)
                    .testTag(HomeworkCheckTestTags.SCREEN),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    if (autoCapture || questionShot != null) {
                        "题目已自动截取；上传手稿后自动检查，不用再点按钮。"
                    } else {
                        "上传手稿后自动检查；需要题面时，可先拍一张题目图。"
                    },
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
                    MissingQuestionCard(
                        autoCapture = autoCapture,
                        onRepick = { showRepickSheet = true },
                    )
                }

                state.problem?.let { problem ->
                    if (phase !is CheckPhase.Recognizing) {
                        RecognizedProblemCard(problem = problem, edited = state.manuallyEdited)
                    }
                }

                AnswerSlot(
                    answers = state.answers,
                    enabled = answerEnabled,
                    busy = state.capturesBusy,
                    canAddPage = state.canAddAnswerPage,
                    pendingAutoCheck = state.pendingAutoCheck,
                    onClick = ::takeAnswer,
                    onPickAlbum = ::pickAnswer,
                    onRemovePage = vm::removeAnswer,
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
                        onCancel = vm::cancel,
                    )
                    is CheckPhase.Checking -> BusyCard(
                        title = if (phase.mode == CheckMode.DETAILED) "正在生成详解…" else "正在检查手稿…",
                        onCancel = vm::cancel,
                        streamProgress = phase.progress,
                        mode = phase.mode,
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
                    val compareConcise = state.verdicts[CheckMode.CONCISE]
                val compareDetailed = state.verdicts[CheckMode.DETAILED]
                VerdictCard(
                        verdict = verdict,
                        activeMode = state.activeMode,
                        stale = verdictStale,
                        actionsEnabled = !state.isBusy && !state.capturesBusy,
                        canCompare = compareConcise != null && compareDetailed != null && !verdictStale,
                        onCopy = ::copyToClipboard,
                        onRecheck = vm::recheck,
                        onRequestDetailed = { vm.selectMode(CheckMode.DETAILED) },
                        onRetryDetailed = vm::regenerateDetailed,
                        onCompare = { showCompare = true },
                    )
                }

                if (!state.isBusy && !state.pendingAutoCheck && phase !is CheckPhase.Failed &&
                    state.question != null && state.problem != null && state.answer != null
                ) {
                    Button(
                        onClick = vm::recheck,
                        shape = RoundedCornerShape(AuiRadius.Button),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = AuiSize.Touch)
                            .testTag(HomeworkCheckTestTags.RECHECK_BUTTON),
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

    val compareConciseVerdict = state.verdicts[CheckMode.CONCISE]
    val compareDetailedVerdict = state.verdicts[CheckMode.DETAILED]
    if (showCompare && compareConciseVerdict != null && compareDetailedVerdict != null) {
        VerdictCompareDialog(
            concise = compareConciseVerdict,
            detailed = compareDetailedVerdict,
            conciseText = conciseBody(compareConciseVerdict),
            detailedText = compareDetailedVerdict.detailedExplanation,
            onDismiss = { showCompare = false },
        )
    }
}
