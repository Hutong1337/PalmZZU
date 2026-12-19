package com.palmzzu.app.ui.homework

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.palmzzu.app.AppGraph
import com.palmzzu.app.domain.homework.CaptureOrigin
import com.palmzzu.app.domain.homework.CaptureShot
import com.palmzzu.app.domain.homework.CheckMode
import com.palmzzu.app.domain.homework.CheckVerdict
import com.palmzzu.app.ui.components.ai.AiAlertTone
import com.palmzzu.app.ui.components.ai.AiButton
import com.palmzzu.app.ui.components.ai.AiButtonSize
import com.palmzzu.app.ui.components.ai.AiButtonVariant
import com.palmzzu.app.ui.components.ai.AiCard
import com.palmzzu.app.ui.components.ai.AiEmptyState
import com.palmzzu.app.ui.components.ai.AiMarkPool
import com.palmzzu.app.ui.components.ai.AiSparkMark
import com.palmzzu.app.ui.components.ai.AiToast
import com.palmzzu.app.ui.components.dui.DuiPage
import com.palmzzu.app.ui.components.dui.DuiTopBar
import com.palmzzu.app.ui.nav.BackGuard
import com.palmzzu.app.ui.theme.AiRadius
import com.palmzzu.app.ui.theme.AiSize
import com.palmzzu.app.ui.theme.AiType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 「检查一下」工作台的 DUI-1.0 皮肤：只读同一个 [HomeworkCheckViewModel]，
 * 不改状态机、请求链路或数据层；旧 AUI 版本仍在 [HomeworkCheckScreen] 中保留。
 */
@Composable
internal fun HomeworkCheckDuiScreen(
    onBack: () -> Unit,
    vm: HomeworkCheckViewModel,
    onOpenAiSettings: (() -> Unit)? = null,
    aiConfigured: Boolean = true,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val questionShot = state.question
    val currentProblem = state.problem
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var previewQuestion by remember { mutableStateOf(false) }
    var showRepickSheet by remember { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var toastKey by remember { mutableIntStateOf(0) }

    fun toast(text: String) {
        toastMessage = text
        toastKey++
    }

    LaunchedEffect(toastKey) {
        if (toastMessage != null) {
            delay(2_200)
            toastMessage = null
        }
    }

    fun leave() {
        vm.onScreenLeft()
        onBack()
    }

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
                    if (fromCamera) {
                        scope.launch {
                            val file = AppGraph.captureStore.file(shot)
                            if (saveShotToGallery(context, file, "PalmZZU_answer")) {
                                toast("手稿照片已存到相册「PalmZZU」")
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
    val verdictStale = phase is CheckPhase.Checking

    val scheme = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()

    val intro: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AiSparkMark(size = 14.dp, modifier = Modifier.padding(top = 2.dp))
            Text(
                text = "题目已自动截取；上传手稿后自动检查，不用再点按钮。",
                style = AiType.Meta,
                color = scheme.onSurfaceVariant,
            )
        }
    }

    val inputSection: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (questionShot != null) {
                DuiProblemStrip(
                    shot = questionShot,
                    origin = state.questionOrigin,
                    problem = state.problem,
                    manuallyEdited = state.manuallyEdited,
                    recognizing = phase is CheckPhase.Recognizing,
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
                DuiMissingProblemCard(onRepick = { showRepickSheet = true })
            }
            state.problem?.let { problem ->
                if (phase !is CheckPhase.Recognizing) {
                    DuiRecognizedProblemCard(problem = problem, edited = state.manuallyEdited)
                }
            }
            DuiAnswerSlot(
                shot = state.answer,
                enabled = answerEnabled,
                busy = state.capturesBusy,
                checking = checking,
                onClick = ::takeAnswer,
                onPickAlbum = ::pickAnswer,
            )
            DuiModeTabs(
                activeMode = state.activeMode,
                enabled = !checking && !state.capturesBusy,
                checking = checking,
                onSelect = vm::selectMode,
            )
        }
    }

    val resultSection: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (phase) {
                is CheckPhase.Recognizing -> DuiCheckStageCard(
                    title = "正在读取题目…",
                    subtitle = if (state.answer == null) {
                        "题目图已自动上传；现在就可以先上传手稿，读完会自动接着检查。"
                    } else {
                        "手稿已收到，读完题目后会自动开始检查。"
                    },
                    requestKey = phase.requestId,
                    recognizing = true,
                    onCancel = vm::cancel,
                )
                is CheckPhase.Checking -> DuiCheckStageCard(
                    title = if (phase.mode == CheckMode.DETAILED) "正在生成详解…" else "正在检查手稿…",
                    subtitle = when {
                        phase.previous != null ->
                            "以下先保留上次结论；正在按「${phase.mode.label}」重新生成，不会重复读题。"
                        phase.mode == CheckMode.DETAILED ->
                            "会把每一步为什么这样做讲清楚，通常比简评慢一点。"
                        else -> "已发送题目原图和你的手稿，正在等待结论。"
                    },
                    requestKey = phase.requestId,
                    recognizing = false,
                    onCancel = vm::cancel,
                    streamProgress = phase.progress,
                )
                is CheckPhase.Failed -> DuiCheckFailureCard(
                    failure = phase.failure,
                    interrupted = phase.interrupted,
                    stage = phase.stage,
                    canRetry = state.question != null &&
                        (phase.failure.retryable || phase.failure.kind.fixedInSettings),
                    onRetry = vm::retry,
                    onRepick = { if (questionEnabled) showRepickSheet = true },
                    onOpenAiSettings = onOpenAiSettings,
                )
                else -> Unit
            }

            val waiting = verdictToShow == null &&
                !state.isBusy &&
                phase !is CheckPhase.Failed &&
                (questionShot != null || state.answer != null || state.problem != null)
            if (waiting) {
                AiCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                ) {
                    val title: String
                    val description: String
                    when {
                        state.problem != null && state.answer == null -> {
                            title = "题目已识别，等你上传手稿"
                            description = "点上面的手稿槽位，拍一张或从相册选一张，上传后自动开始检查。"
                        }
                        state.problem != null && state.answer != null && phase is CheckPhase.Idle -> {
                            title = "已取消，草稿还在"
                            description = "上传或更换手稿，或点「重新检查」继续。"
                        }
                        state.problem != null && state.answer != null -> {
                            title = "题目和手稿都准备好了"
                            description = "点「开始检查」开始判题。"
                        }
                        state.problem == null && state.answer != null -> {
                            title = "手稿已收到，正在等待题目"
                            description = "题目读取完成后会自动开始检查。"
                        }
                        else -> {
                            title = "题目图已就绪"
                            description = "识别完成后会在这里继续。"
                        }
                    }
                    AiEmptyState(
                        title = title,
                        description = description,
                        compact = true,
                        mark = {
                            AiMarkPool(
                                size = 56.dp,
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(AiRadius.Card),
                            ) {
                                AiSparkMark(size = 24.dp, withCompanion = true)
                            }
                        },
                    )
                }
            }

            if (!state.isBusy && phase !is CheckPhase.Failed &&
                state.question != null && state.problem != null && state.answer != null &&
                verdictToShow == null
            ) {
                AiButton(
                    text = "开始检查",
                    onClick = vm::recheck,
                    variant = AiButtonVariant.Primary,
                    size = AiButtonSize.L,
                    enabled = !state.capturesBusy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            verdictToShow?.let { verdict ->
                DuiCheckVerdictCard(
                    verdict = verdict,
                    activeMode = state.activeMode,
                    stale = verdictStale,
                    actionsEnabled = !state.isBusy && !state.capturesBusy,
                    onChangeAnswer = ::takeAnswer,
                    onCopy = ::copyToClipboard,
                    onRecheck = vm::recheck,
                    onRequestDetailed = { vm.selectMode(CheckMode.DETAILED) },
                    onRetryDetailed = vm::regenerateDetailed,
                )
            }
        }
    }

    val footnote: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "AI 只检查照片里看得清的步骤，结论仅供参考；提交前请自己确认。",
                style = AiType.Caption,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = if (aiConfigured) {
                    "照片只在本机与 AI 服务间传输。"
                } else {
                    "需要先在「更多 → AI 服务设置」配置 API Key；照片只在本机与 AI 服务间传输。"
                },
                style = AiType.Caption,
                color = scheme.onSurfaceVariant.copy(alpha = 0.82f),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    Box(Modifier.fillMaxSize().background(scheme.surface)) {
        DuiPage(
            topBar = {
                DuiTopBar(
                    title = "检查一下",
                    onBack = ::leave,
                    scrollState = scrollState,
                )
            },
        ) { inner ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(inner)
                    .padding(bottom = AiSize.DockClearance),
                contentAlignment = Alignment.TopCenter,
            ) {
                val fontScale = LocalDensity.current.fontScale
                val twoPane = maxWidth >= 600.dp && maxHeight >= 480.dp && fontScale < 1.5f
                val horizontalPad = if (maxWidth >= 600.dp) 24.dp else 16.dp
                Column(
                    modifier = Modifier
                        .widthIn(max = 920.dp)
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(horizontal = horizontalPad)
                        .padding(top = 4.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (twoPane) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(
                                modifier = Modifier.weight(0.42f).widthIn(max = 380.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                intro()
                                inputSection()
                                footnote()
                            }
                            Column(
                                modifier = Modifier.weight(0.58f),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                resultSection()
                            }
                        }
                    } else {
                        intro()
                        inputSection()
                        resultSection()
                        footnote()
                    }
                }
            }
        }

        toastMessage?.let { message ->
            AiToast(
                message = message,
                tone = AiAlertTone.Success,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    if (previewQuestion && questionShot != null) {
        DuiQuestionPreviewDialog(
            shot = questionShot,
            onDismiss = { previewQuestion = false },
        )
    }

    if (showRepickSheet) {
        DuiQuestionRepickSheet(
            onDismiss = { showRepickSheet = false },
            onCamera = { startRepick(true) },
            onAlbum = { startRepick(false) },
        )
    }

    if (state.editingProblem && currentProblem != null) {
        DuiProblemEditSheet(
            problem = currentProblem,
            onDismiss = vm::dismissProblemEditor,
            onSave = vm::editProblem,
        )
    }
}