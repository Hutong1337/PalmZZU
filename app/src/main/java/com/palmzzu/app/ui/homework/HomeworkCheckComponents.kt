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
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.ui.tooling.preview.Preview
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
import com.palmzzu.app.domain.homework.MAX_ANSWER_PAGES
import com.palmzzu.app.domain.homework.RecognizedProblem
import com.palmzzu.app.domain.homework.Verdict
import com.palmzzu.app.domain.homework.compareCheckVerdicts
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
import com.palmzzu.app.ui.theme.PalmZZUTheme
import kotlinx.coroutines.launch

@Composable
internal fun QuestionStrip(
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

    GlassCard(modifier = Modifier.fillMaxWidth().testTag(HomeworkCheckTestTags.QUESTION_STRIP)) {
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
internal fun MissingQuestionCard(
    onRepick: () -> Unit,
    autoCapture: Boolean = true,
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(
                if (autoCapture) "题目图已失效" else "还没有题目",
                style = AuiType.CardTitle,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                if (autoCapture) {
                    "自动截取的题目只保留 24 小时；重拍一张题目图后会重新读题，已有手稿会继续自动检查。"
                } else {
                    "题目自动截取已关闭；点下方拍一张题目图，或者直接上传手稿开始检查。"
                },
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
            ) { Text(if (autoCapture) "重拍题目" else "拍照题目") }
        }
    }
}

@Composable
internal fun RecognizedProblemCard(problem: RecognizedProblem, edited: Boolean) {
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
internal fun AnswerSlot(
    answers: List<CaptureShot>,
    enabled: Boolean,
    busy: Boolean,
    canAddPage: Boolean,
    pendingAutoCheck: Boolean = false,
    onClick: () -> Unit,
    onPickAlbum: () -> Unit,
    onRemovePage: (Int) -> Unit,
) {
    Column(Modifier.fillMaxWidth().testTag(HomeworkCheckTestTags.ANSWER_SLOT)) {
        Text(
            "上传你的手稿",
            style = AuiType.CardTitle,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        Text(
            when {
                answers.isEmpty() ->
                    "拍照或从相册选一张，最多 $MAX_ANSWER_PAGES 页；上传后自动检查。"
                pendingAutoCheck ->
                    "已收到 ${answers.size} 页，稍后自动按全部页检查；现在还可以继续加页。"
                else ->
                    "已上传 ${answers.size} 页（最多 $MAX_ANSWER_PAGES 页）；加页或删页后会按当前全部页自动重查。"
            },
            style = AuiType.Meta,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        if (answers.isEmpty()) {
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
                        Text(
                            "也可以从右下角相册导入",
                            style = AuiType.Meta,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        shape = RoundedCornerShape(bottomEnd = 10.dp),
                        modifier = Modifier.align(Alignment.TopStart),
                    ) {
                        Text(
                            "你的手稿",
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
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    answers.forEachIndexed { index, shot ->
                        AnswerPageThumb(
                            index = index,
                            shot = shot,
                            enabled = enabled && !busy,
                            onRemove = { onRemovePage(index) },
                        )
                    }
                }
                if (canAddPage) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = onClick,
                            enabled = enabled && !busy,
                            shape = RoundedCornerShape(AuiRadius.Button),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = AuiSize.Touch)
                                .testTag(HomeworkCheckTestTags.ADD_ANSWER_PAGE),
                        ) { Text("拍照加一页") }
                        OutlinedButton(
                            onClick = onPickAlbum,
                            enabled = enabled && !busy,
                            shape = RoundedCornerShape(AuiRadius.Button),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = AuiSize.Touch),
                        ) { Text("相册加一页") }
                    }
                } else {
                    Text(
                        "已达到 $MAX_ANSWER_PAGES 页上限；删除一页后可重新添加。",
                        style = AuiType.Meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (busy) {
                    Text(
                        "正在保存照片…",
                        style = AuiType.Meta,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun AnswerPageThumb(
    index: Int,
    shot: CaptureShot,
    enabled: Boolean,
    onRemove: () -> Unit,
) {
    val file = remember(shot.id) { AppGraph.captureStore.file(shot) }
    val thumbnail = rememberShotThumbnail(file, 360)
    OutlinedCard(
        modifier = Modifier
            .size(width = 104.dp, height = 136.dp)
            .testTag(HomeworkCheckTestTags.ANSWER_PAGE_PREFIX + index),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
        ) {
            if (thumbnail != null) {
                Image(
                    bitmap = thumbnail,
                    contentDescription = "手稿第 ${index + 1} 页",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Text(
                    "第 ${index + 1} 页",
                    style = AuiType.Meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                shape = RoundedCornerShape(bottomEnd = 8.dp),
                modifier = Modifier.align(Alignment.TopStart),
            ) {
                Text(
                    "第 ${index + 1} 页",
                    style = AuiType.Meta,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            IconButton(
                onClick = onRemove,
                enabled = enabled,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(AuiSize.Touch)
                    .testTag(HomeworkCheckTestTags.REMOVE_ANSWER_PAGE_PREFIX + index),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(50),
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "删除第 ${index + 1} 页",
                        modifier = Modifier.padding(5.dp).size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun ModeSelector(
    activeMode: CheckMode,
    enabled: Boolean,
    checking: Boolean,
    onSelect: (CheckMode) -> Unit,
) {
    Column(Modifier.testTag(HomeworkCheckTestTags.MODE_SELECTOR)) {
        CheckModeTabs(
            activeMode = activeMode,
            enabled = enabled,
            onSelect = onSelect,
        )
        CheckModeHint(
            activeMode = activeMode,
            checking = checking,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/**
 * 检查中的忙碌卡：只留标题 + 进度条 + 取消。
 *
 * 不再显示已用时、已输出字数或阶段文案；进度条与搜题浮层同一套（Lucian #083 三态条）：
 * 读题阶段 / 首字之前是等待态两段滑动，出字后按模式估算填充，不标任何数字。
 */
@Composable
internal fun BusyCard(
    title: String,
    onCancel: () -> Unit,
    streamProgress: CheckProgress? = null,
    mode: CheckMode = CheckMode.CONCISE,
) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag(HomeworkCheckTestTags.BUSY_CARD),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        ),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    style = AuiType.CardTitle,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.defaultMinSize(minHeight = AuiSize.Touch),
                ) { Text("取消") }
            }
            LucianStreamProgress(
                fraction = if (streamProgress?.receivedFirstToken == true) {
                    estimatedStreamFraction(streamProgress.generatedChars, mode)
                } else {
                    null
                },
                modifier = Modifier.padding(top = 10.dp),
                height = 8.dp,
            )
        }
    }
}

@Composable
internal fun FailureCard(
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
        modifier = Modifier.fillMaxWidth().testTag(HomeworkCheckTestTags.FAILURE_CARD),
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
                    modifier = Modifier
                        .defaultMinSize(minHeight = AuiSize.Touch)
                        .testTag(HomeworkCheckTestTags.RETRY_BUTTON),
                ) {
                    Text(if (interrupted) "点此重试" else "重试")
                }
                if (needsSettings && onOpenAiSettings != null) {
                    OutlinedButton(
                        onClick = onOpenAiSettings,
                        shape = RoundedCornerShape(AuiRadius.Button),
                        modifier = Modifier
                            .defaultMinSize(minHeight = AuiSize.Touch)
                            .testTag(HomeworkCheckTestTags.OPEN_AI_SETTINGS),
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
internal fun VerdictCard(
    verdict: CheckVerdict,
    activeMode: CheckMode,
    stale: Boolean,
    actionsEnabled: Boolean,
    canCompare: Boolean = false,
    onCopy: (String, String) -> Unit,
    onRecheck: () -> Unit,
    onRequestDetailed: () -> Unit,
    onRetryDetailed: () -> Unit,
    onCompare: (() -> Unit)? = null,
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
            modifier = Modifier.fillMaxWidth().testTag(HomeworkCheckTestTags.VERDICT_CARD),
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
                        if (canCompare && onCompare != null) {
                            TextButton(
                                onClick = onCompare,
                                enabled = actionsEnabled,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = AuiSize.Touch)
                                    .testTag(HomeworkCheckTestTags.COMPARE_BUTTON),
                            ) { Text("对比简评 / 详解") }
                        }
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
                        if (canCompare && onCompare != null) {
                            TextButton(
                                onClick = onCompare,
                                enabled = actionsEnabled,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = AuiSize.Touch)
                                    .testTag(HomeworkCheckTestTags.COMPARE_BUTTON),
                            ) { Text("对比简评 / 详解") }
                        }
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
internal fun AnswerComparison(verdict: CheckVerdict) {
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

internal fun conciseBody(verdict: CheckVerdict): String = buildString {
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

internal fun conciseCopy(verdict: CheckVerdict): String = buildString {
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
internal fun QuestionPreviewDialog(shot: CaptureShot, onDismiss: () -> Unit) {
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
internal fun QuestionRepickSheet(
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
internal fun ProblemEditSheet(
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

/**
 * 简评 / 详解对比视图：把同一份手稿的两种缓存结果放进同一个对话框对照。
 *
 * 只读取已经缓存的 [concise] 与 [detailed]，不会为对比额外发请求；
 * 正文合并成一个 MathArticle 渲染，避免一个对话框里起两个 WebView。
 */
@Composable
internal fun VerdictCompareDialog(
    concise: CheckVerdict,
    detailed: CheckVerdict,
    conciseText: String,
    detailedText: String,
    onDismiss: () -> Unit,
) {
    val diff = remember(concise, detailed) { compareCheckVerdicts(concise, detailed) }
    val document = remember(concise, detailed, conciseText, detailedText) {
        buildString {
            appendLine("### 简评 · ${concise.verdict.label}")
            appendLine()
            appendLine(conciseText.ifBlank { "模型没有给出更多文字说明。" })
            appendLine()
            appendLine("### 详解 · ${detailed.verdict.label}")
            appendLine()
            appendLine(
                detailedText.ifBlank {
                    "详解未生成完整，可以关闭后在结果卡片上点「重试详解」。"
                },
            )
        }.trim()
    }
    val scheme = MaterialTheme.colorScheme
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = scheme.surface,
            contentColor = scheme.onSurface,
            tonalElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .testTag(HomeworkCheckTestTags.COMPARE_DIALOG),
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = 660.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "简评 / 详解对比",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.defaultMinSize(minHeight = AuiSize.Touch),
                    ) { Text("关闭") }
                }
                Surface(
                    color = if (diff.verdictSame) {
                        scheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                        scheme.tertiaryContainer.copy(alpha = 0.65f)
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            diff.headline,
                            style = AuiType.Body,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "简评一句话：${diff.conciseTakeaway}",
                            style = AuiType.Meta,
                            color = scheme.onSurfaceVariant,
                        )
                        Text(
                            "详解一句话：${diff.detailedTakeaway}",
                            style = AuiType.Meta,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
                AnswerComparison(concise)
                SelectionContainer {
                    MathArticle(
                        text = document,
                        fontSizeSp = 15f,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(
                    "两种结果分别来自同一次手稿的简评 / 详解缓存，不会为了对比额外请求。",
                    style = AuiType.Meta,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

private val previewVerdict = CheckVerdict(
    verdict = Verdict.RIGHT_WITH_PROCESS_ISSUE,
    errorLocation = "第二步换元后漏了负号",
    hint = "先检查换元后的符号，再把上下限一起换掉。",
    corrected = "dx = -dt / (2t)",
    solution = "令 t = 1 - x²，积分化成幂函数后求值。",
    studentFinal = "x",
    myFinal = "x",
    confidence = 0.88,
    detailedExplanation = "### 一句话思路\n令 t = 1 - x²，把积分化成幂函数。",
    mode = CheckMode.DETAILED,
)

@Preview(name = "检查 · 失败卡", showBackground = true, widthDp = 390)
@Composable
private fun CheckFailureCardPreview() {
    PalmZZUTheme {
        Box(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(16.dp),
        ) {
            FailureCard(
                failure = CheckFailure("网络连接中断了，请检查网络后重试", CheckFailureKind.NETWORK),
                interrupted = false,
                canRetry = true,
                onRetry = {},
                onRepick = {},
                onOpenAiSettings = {},
            )
        }
    }
}

@Preview(name = "检查 · 模式选择", showBackground = true, widthDp = 390)
@Composable
private fun CheckModeSelectorPreview() {
    PalmZZUTheme {
        Box(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(16.dp),
        ) {
            ModeSelector(
                activeMode = CheckMode.DETAILED,
                enabled = true,
                checking = false,
                onSelect = {},
            )
        }
    }
}

@Preview(name = "检查 · 生成中", showBackground = true, widthDp = 390)
@Composable
private fun CheckBusyCardPreview() {
    PalmZZUTheme {
        Box(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(16.dp),
        ) {
            BusyCard(
                title = "正在生成详解…",
                onCancel = {},
                streamProgress = CheckProgress(receivedFirstToken = true, generatedChars = 48),
                mode = CheckMode.DETAILED,
            )
        }
    }
}
