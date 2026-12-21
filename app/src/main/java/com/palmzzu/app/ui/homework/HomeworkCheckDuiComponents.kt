package com.palmzzu.app.ui.homework

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import com.palmzzu.app.ui.components.ai.AiAlertTone
import com.palmzzu.app.ui.components.ai.AiButton
import com.palmzzu.app.ui.components.ai.AiButtonSize
import com.palmzzu.app.ui.components.ai.AiButtonVariant
import com.palmzzu.app.ui.components.ai.AiCard
import com.palmzzu.app.ui.components.ai.AiDialog
import com.palmzzu.app.ui.components.ai.AiErrorCard
import com.palmzzu.app.ui.components.ai.AiHeroCard
import com.palmzzu.app.ui.components.ai.AiIconButton
import com.palmzzu.app.ui.components.ai.AiInlineAlert
import com.palmzzu.app.ui.components.ai.AiMarkPool
import com.palmzzu.app.ui.components.ai.AiNestedCard
import com.palmzzu.app.ui.components.ai.AiPillTabs
import com.palmzzu.app.ui.components.ai.AiSheet
import com.palmzzu.app.ui.components.ai.AiSparkMark
import com.palmzzu.app.ui.components.ai.AiTextField
import com.palmzzu.app.ui.components.ai.aiTween
import com.palmzzu.app.ui.components.ai.rememberAiMotionScale
import com.palmzzu.app.ui.components.dui.DuiStatTone
import com.palmzzu.app.ui.components.dui.DuiStatusChip
import com.palmzzu.app.ui.theme.AiAlpha
import com.palmzzu.app.ui.theme.AiDurations
import com.palmzzu.app.ui.theme.AiRadius
import com.palmzzu.app.ui.theme.AiSize
import com.palmzzu.app.ui.theme.AiSpacing
import com.palmzzu.app.ui.theme.AiType
import com.palmzzu.app.ui.theme.rememberAiColors
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DuiProblemStrip(
    shot: CaptureShot,
    origin: CaptureOrigin,
    problem: RecognizedProblem?,
    manuallyEdited: Boolean,
    recognizing: Boolean,
    questionEnabled: Boolean,
    onPreview: () -> Unit,
    onRepick: () -> Unit,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors(minCardAlpha = 0.88f)
    val file = remember(shot.id) { AppGraph.captureStore.file(shot) }
    val thumbnail = rememberShotThumbnail(file, 360)
    val status = when {
        recognizing -> "识别中…"
        problem != null && manuallyEdited -> "已校正"
        problem != null -> "识别稿"
        origin == CaptureOrigin.AUTO_QUESTION -> "已自动截取"
        else -> "已重拍题目"
    }
    val statusTone = when {
        recognizing -> DuiStatTone.Neutral
        problem != null && manuallyEdited -> DuiStatTone.Good
        problem != null -> DuiStatTone.Neutral
        else -> DuiStatTone.Neutral
    }
    AiCard(
        modifier = Modifier.fillMaxWidth().testTag(HomeworkCheckTestTags.QUESTION_STRIP),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(width = 72.dp, height = 96.dp)
                    .clip(RoundedCornerShape(AiRadius.Sm))
                    .background(colors.sunkenFill.copy(alpha = 0.65f))
                    .border(1.dp, colors.hairline, RoundedCornerShape(AiRadius.Sm))
                    .clickable(role = Role.Button, onClick = onPreview)
                    .semantics { contentDescription = "查看题目原图" },
                contentAlignment = Alignment.Center,
            ) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.AddAPhoto,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "题目",
                        style = AiType.CardTitle,
                        color = scheme.onSurface,
                    )
                    if (recognizing) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                    DuiStatusChip(text = status, tone = statusTone)
                }
                Text(
                    text = if (origin == CaptureOrigin.AUTO_QUESTION) "已自动截取当前作业页" else "已重拍题目",
                    style = AiType.Meta,
                    color = scheme.onSurfaceVariant,
                )
                if (problem != null) {
                    Text(
                        text = problem.title,
                        style = AiType.Meta,
                        color = scheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (origin == CaptureOrigin.AUTO_QUESTION) {
            Text(
                text = "只截当前屏幕；题目不完整可返回调整后重截，或点重拍。",
                style = AiType.Caption,
                color = scheme.onSurfaceVariant,
            )
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            AiButton(
                text = "查看",
                onClick = onPreview,
                variant = AiButtonVariant.Ghost,
                size = AiButtonSize.S,
            )
            AiButton(
                text = "重拍题目",
                onClick = onRepick,
                variant = AiButtonVariant.Ghost,
                size = AiButtonSize.S,
                enabled = questionEnabled,
            )
            if (problem != null) {
                AiButton(
                    text = "修改题面",
                    onClick = onEdit,
                    variant = AiButtonVariant.Ghost,
                    size = AiButtonSize.S,
                    enabled = questionEnabled && !recognizing,
                    leadingIcon = Icons.Filled.Edit,
                )
                AiButton(
                    text = "复制题面",
                    onClick = onCopy,
                    variant = AiButtonVariant.Ghost,
                    size = AiButtonSize.S,
                )
            }
        }
    }
}

@Composable
internal fun DuiMissingProblemCard(
    onRepick: () -> Unit,
    autoCapture: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    AiCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(
                imageVector = if (autoCapture) Icons.Filled.WarningAmber else Icons.Filled.AddAPhoto,
                contentDescription = null,
                tint = scheme.tertiary,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = if (autoCapture) "题目图已失效" else "还没有题目",
                style = AiType.CardTitle,
                color = scheme.onSurface,
            )
        }
        Text(
            text = if (autoCapture) {
                "自动截取的题目只保留 24 小时；重拍一张题目图后会重新读题，已有手稿会继续自动检查。"
            } else {
                "题目自动截取已关闭；点下方拍一张题目图，或者直接上传手稿开始检查。"
            },
            style = AiType.Body,
            color = scheme.onSurfaceVariant,
        )
        AiButton(
            text = if (autoCapture) "重拍题目" else "拍照题目",
            onClick = onRepick,
            variant = AiButtonVariant.Tonal,
            size = AiButtonSize.M,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun DuiRecognizedProblemCard(problem: RecognizedProblem, edited: Boolean) {
    val scheme = MaterialTheme.colorScheme
    AiCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = if (edited) "已校正的题面" else "读到的题目",
                style = AiType.CardTitle,
                color = scheme.onSurface,
            )
            DuiStatusChip(
                text = problem.title,
                tone = if (edited) DuiStatTone.Good else DuiStatTone.Neutral,
            )
        }
        SelectionContainer {
            MathArticle(
                text = problem.stem,
                fontSizeSp = 15f,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (problem.needsReview && !edited) {
            AiInlineAlert(
                text = "题面可能读得不完整（置信度 ${(problem.confidence * 100).toInt()}%），可以点「修改题面」校正。",
                tone = AiAlertTone.Caution,
            )
        }
    }
}

@Composable
internal fun DuiAnswerSlot(
    answers: List<CaptureShot>,
    enabled: Boolean,
    busy: Boolean,
    checking: Boolean,
    canAddPage: Boolean,
    pendingAutoCheck: Boolean = false,
    onClick: () -> Unit,
    onPickAlbum: () -> Unit,
    onRemovePage: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors(minCardAlpha = 0.88f)
    val fontScale = LocalDensity.current.fontScale

    Column(
        modifier = Modifier.fillMaxWidth().testTag(HomeworkCheckTestTags.ANSWER_SLOT),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (answers.isEmpty()) {
            AiCard(
                modifier = Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.60f),
                onClick = if (enabled) onClick else null,
                enabled = enabled,
                contentPadding = PaddingValues(0.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .background(colors.sunkenFill.copy(alpha = 0.65f))
                        .semantics { contentDescription = "上传你的手稿，拍照或从相册选择" },
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(scheme.primaryContainer.copy(alpha = 0.70f))
                                .border(1.dp, scheme.primary.copy(alpha = 0.20f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AddAPhoto,
                                contentDescription = null,
                                tint = scheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Text(
                            text = "上传你的手稿",
                            style = AiType.CardTitle,
                            color = scheme.onSurface,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        if (fontScale < 1.5f) {
                            Text(
                                text = "拍照或从相册选一张，最多 $MAX_ANSWER_PAGES 页；上传后自动检查",
                                style = AiType.Caption,
                                color = scheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                    AiIconButton(
                        onClick = onPickAlbum,
                        contentDescription = "从相册选手稿",
                        icon = Icons.Filled.PhotoLibrary,
                        variant = AiButtonVariant.Secondary,
                        enabled = enabled,
                        size = AiSize.Touch,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(2.dp),
                    )
                    if (busy) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(scheme.surface.copy(alpha = 0.55f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    tint = scheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "正在保存照片…",
                                    style = AiType.Body,
                                    color = scheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            AiCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "你的手稿 · 已传 ${answers.size} 页",
                            style = AiType.CardTitle,
                            color = scheme.onSurface,
                        )
                        Text(
                            text = if (pendingAutoCheck) {
                                "已收到 ${answers.size} 页，稍后自动按全部页检查；现在还可以继续加页"
                            } else {
                                "最多 $MAX_ANSWER_PAGES 页；加页或删页后按全部页自动重查"
                            },
                            style = AiType.Caption,
                            color = if (pendingAutoCheck) scheme.primary else scheme.onSurfaceVariant,
                        )
                    }
                    if (checking && !busy) {
                        DuiStatusChip(text = "检查中", tone = DuiStatTone.Neutral)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    answers.forEachIndexed { index, shot ->
                        DuiAnswerPageThumb(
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
                        AiButton(
                            text = "拍照加一页",
                            onClick = onClick,
                            leadingIcon = Icons.Filled.AddAPhoto,
                            variant = AiButtonVariant.Secondary,
                            size = AiButtonSize.M,
                            enabled = enabled && !busy,
                            modifier = Modifier
                                .weight(1f)
                                .testTag(HomeworkCheckTestTags.ADD_ANSWER_PAGE),
                        )
                        AiButton(
                            text = "相册加一页",
                            onClick = onPickAlbum,
                            leadingIcon = Icons.Filled.PhotoLibrary,
                            variant = AiButtonVariant.Secondary,
                            size = AiButtonSize.M,
                            enabled = enabled && !busy,
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    Text(
                        text = "已达到 $MAX_ANSWER_PAGES 页上限；删除一页后可重新添加。",
                        style = AiType.Caption,
                        color = scheme.onSurfaceVariant,
                    )
                }
                if (busy) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "正在导入…",
                            style = AiType.Body,
                            color = scheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DuiAnswerPageThumb(
    index: Int,
    shot: CaptureShot,
    enabled: Boolean,
    onRemove: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors(minCardAlpha = 0.88f)
    val file = remember(shot.id) { AppGraph.captureStore.file(shot) }
    val thumbnail = rememberShotThumbnail(file, 360)
    val shape = RoundedCornerShape(AiRadius.Sm)
    Box(
        modifier = Modifier
            .size(width = 104.dp, height = 136.dp)
            .clip(shape)
            .background(colors.sunkenFill.copy(alpha = 0.65f))
            .border(1.dp, colors.hairline, shape)
            .testTag(HomeworkCheckTestTags.ANSWER_PAGE_PREFIX + index),
    ) {
        if (thumbnail != null) {
            Image(
                bitmap = thumbnail,
                contentDescription = "手稿第 ${index + 1} 页",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(6.dp)
                .clip(RoundedCornerShape(AiRadius.Pill))
                .background(scheme.surface.copy(alpha = 0.88f))
                .padding(horizontal = 8.dp, vertical = 3.dp),
        ) {
            Text(
                text = "第 ${index + 1} 页",
                style = AiType.Label.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurface,
            )
        }
        AiIconButton(
            onClick = onRemove,
            contentDescription = "删除第 ${index + 1} 页",
            icon = Icons.Filled.Close,
            variant = AiButtonVariant.Secondary,
            enabled = enabled,
            size = AiSize.Touch,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .testTag(HomeworkCheckTestTags.REMOVE_ANSWER_PAGE_PREFIX + index),
        )
    }
}

@Composable
internal fun DuiModeTabs(
    activeMode: CheckMode,
    enabled: Boolean,
    checking: Boolean,
    onSelect: (CheckMode) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.testTag(HomeworkCheckTestTags.MODE_SELECTOR),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CheckModeTabs(
            activeMode = activeMode,
            enabled = enabled,
            onSelect = onSelect,
        )
        CheckModeHint(
            activeMode = activeMode,
            checking = checking,
            modifier = Modifier.heightIn(min = 18.dp),
        )
    }
}

@Composable
internal fun DuiCheckStageCard(
    title: String,
    recognizing: Boolean,
    onCancel: () -> Unit,
    streamProgress: CheckProgress? = null,
    mode: CheckMode = CheckMode.CONCISE,
) {
    val scheme = MaterialTheme.colorScheme
    AiCard(
        modifier = Modifier.fillMaxWidth().testTag(HomeworkCheckTestTags.BUSY_CARD),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = AiType.CardTitle,
                color = scheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            AiButton(
                text = "取消",
                onClick = onCancel,
                variant = AiButtonVariant.Ghost,
                size = AiButtonSize.S,
            )
        }
        // 与搜题浮层同一套进度条：不再显示已用时 / 已输出字数
        LucianStreamProgress(
            fraction = if (streamProgress?.receivedFirstToken == true) {
                estimatedStreamFraction(streamProgress.generatedChars, mode)
            } else {
                null
            },
            height = 8.dp,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (recognizing) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = "读取题面",
                style = AiType.RowTitle,
                color = if (recognizing) scheme.onSurface else scheme.onSurfaceVariant,
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(2.dp)
                    .clip(RoundedCornerShape(AiRadius.Pill))
                    .background(if (recognizing) scheme.outlineVariant else scheme.primary),
            )
            if (recognizing) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, scheme.outlineVariant, CircleShape),
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = "检查手稿",
                style = AiType.RowTitle,
                color = if (recognizing) scheme.onSurfaceVariant else scheme.onSurface,
            )
        }
    }
}

@Composable
internal fun DuiCheckFailureCard(
    failure: CheckFailure,
    interrupted: Boolean,
    stage: CheckStage,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onRepick: () -> Unit,
    onOpenAiSettings: (() -> Unit)? = null,
) {
    if (interrupted) {
        Box(Modifier.fillMaxWidth().testTag(HomeworkCheckTestTags.FAILURE_CARD)) {
            AiInlineAlert(
                text = failure.message.ifBlank {
                    if (stage == CheckStage.RECOGNIZE) "没有自动重新读题；点重试继续。" else "没有自动重新检查；点重试继续。"
                },
                title = "上次请求被中断",
                tone = AiAlertTone.Caution,
                actionLabel = if (canRetry) "重试" else null,
                onAction = if (canRetry) onRetry else null,
            )
        }
        return
    }
    val fixedInSettings = failure.kind.fixedInSettings
    val title = when (failure.kind) {
        CheckFailureKind.NOT_CONFIGURED -> "还没有配置 AI 服务"
        CheckFailureKind.INVALID_URL -> "服务地址无效"
        CheckFailureKind.AUTH -> "API Key 无效或已失效"
        CheckFailureKind.QUOTA -> "服务额度已用尽"
        CheckFailureKind.RATE_LIMIT -> "请求太频繁，被限流了"
        CheckFailureKind.TIMEOUT -> "请求超时"
        CheckFailureKind.NETWORK -> "网络波动"
        CheckFailureKind.SERVER -> "服务暂时不可用"
        CheckFailureKind.TRUNCATED -> "回答被截断，已自动重试 1 次"
        CheckFailureKind.INVALID_OUTPUT -> if (stage == CheckStage.RECOGNIZE) "题面没读出来" else "AI 这次没答完整 / 返回格式异常"
        CheckFailureKind.INPUT_INVALID -> "照片读不到 / 照片不在了"
        else -> when (stage) {
            CheckStage.RECOGNIZE -> "读取题面失败"
            CheckStage.CHECK -> "检查失败"
        }
    }
    val guidance = when {
        fixedInSettings -> "去「更多 → AI 服务设置」核对服务配置并重新测试。"
        failure.kind == CheckFailureKind.RATE_LIMIT -> "稍等片刻再试。"
        failure.kind == CheckFailureKind.TIMEOUT ||
            failure.kind == CheckFailureKind.NETWORK ||
            failure.kind == CheckFailureKind.SERVER -> "检查网络或稍后重试；已自动重试 1 次仍失败。"
        failure.kind == CheckFailureKind.INPUT_INVALID -> "重新拍摄或从相册选一张清晰的。"
        else -> "题目、手稿与识别稿都已保留；可重试或重拍题目。"
    }
    val message = buildString {
        if (failure.message.isNotBlank()) {
            appendLine(failure.message)
        }
        append(guidance)
    }
    val settingsAction = onOpenAiSettings != null && fixedInSettings
    val primaryLabel: String?
    val primaryAction: (() -> Unit)?
    val secondaryLabel: String?
    val secondaryAction: (() -> Unit)?
    if (failure.kind == CheckFailureKind.INPUT_INVALID) {
        primaryLabel = "重拍题目"
        primaryAction = onRepick
        secondaryLabel = if (canRetry) "重试" else null
        secondaryAction = if (canRetry) onRetry else null
    } else if (settingsAction) {
        primaryLabel = "去 AI 设置"
        primaryAction = onOpenAiSettings
        if (canRetry) {
            secondaryLabel = "重试"
            secondaryAction = onRetry
        } else {
            secondaryLabel = null
            secondaryAction = null
        }
    } else if (canRetry) {
        primaryLabel = "重试"
        primaryAction = onRetry
        secondaryLabel = "重拍题目"
        secondaryAction = onRepick
    } else {
        primaryLabel = "重拍题目"
        primaryAction = onRepick
        secondaryLabel = null
        secondaryAction = null
    }
    AiErrorCard(
        title = title,
        message = message,
        modifier = Modifier.fillMaxWidth().testTag(HomeworkCheckTestTags.FAILURE_CARD),
        primaryLabel = primaryLabel,
        onPrimary = primaryAction,
        secondaryLabel = secondaryLabel,
        onSecondary = secondaryAction,
    )
}

@Composable
private fun DuiAnswerComparison(verdict: CheckVerdict) {
    val scheme = MaterialTheme.colorScheme
    if (verdict.studentFinal.isBlank() && verdict.myFinal.isBlank()) return
    AiNestedCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (verdict.studentFinal.isNotBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "你的答案",
                            style = AiType.Label.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurfaceVariant,
                        )
                        Text(
                            text = verdict.studentFinal,
                            style = AiType.AnswerBody.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurface,
                        )
                    }
                }
                if (verdict.myFinal.isNotBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "参考答案",
                            style = AiType.Label.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurfaceVariant,
                        )
                        Text(
                            text = verdict.myFinal,
                            style = AiType.AnswerBody.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DuiCheckVerdictCard(
    verdict: CheckVerdict,
    activeMode: CheckMode,
    stale: Boolean,
    actionsEnabled: Boolean,
    canCompare: Boolean = false,
    answerPages: Int = 0,
    onChangeAnswer: () -> Unit,
    onCopy: (String, String) -> Unit,
    onRecheck: () -> Unit,
    onRequestDetailed: () -> Unit,
    onRetryDetailed: () -> Unit,
    onCompare: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val accent: Color
    val container: Color
    val icon = when (verdict.verdict) {
        Verdict.RIGHT -> {
            accent = scheme.primary
            container = scheme.primaryContainer
            Icons.Filled.CheckCircle
        }
        Verdict.RIGHT_WITH_PROCESS_ISSUE -> {
            accent = scheme.tertiary
            container = scheme.tertiaryContainer
            Icons.Filled.WarningAmber
        }
        Verdict.WRONG -> {
            accent = scheme.error
            container = scheme.errorContainer
            Icons.Filled.ErrorOutline
        }
        Verdict.UNCERTAIN -> {
            accent = scheme.onSurfaceVariant
            container = scheme.surfaceVariant
            Icons.AutoMirrored.Filled.HelpOutline
        }
    }
    val motion = rememberAiMotionScale()
    val alpha by animateFloatAsState(
        targetValue = if (stale) AiAlpha.OldVerdictDim else 1f,
        animationSpec = aiTween(AiDurations.State, motion),
        label = "duiVerdictStaleAlpha",
    )
    val showingDetailed = verdict.mode == CheckMode.DETAILED && verdict.hasDetailedExplanation
    Column(
        modifier = Modifier.fillMaxWidth().alpha(alpha).testTag(HomeworkCheckTestTags.VERDICT_CARD),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (stale) {
            val label = when {
                activeMode == CheckMode.DETAILED && verdict.mode == CheckMode.CONCISE ->
                    "正在生成详解，以下为上次简评结论。"
                activeMode == CheckMode.DETAILED -> "正在重新生成详解，以下为上次结论。"
                else -> "正在重新检查，以下为上次结论。"
            }
            AiInlineAlert(text = label, tone = AiAlertTone.Info)
        }
        AiHeroCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(AiSize.HeroPad),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(container),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = verdict.verdict.label,
                        style = AiType.VerdictTitle,
                        color = accent,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DuiStatusChip(text = verdict.mode.label, tone = DuiStatTone.Neutral)
                        DuiStatusChip(
                            text = "置信度 ${(verdict.confidence * 100).toInt()}%",
                            tone = if (verdict.needsReview) DuiStatTone.Caution else DuiStatTone.Neutral,
                        )
                    }
                }
            }
            if (verdict.verdict == Verdict.UNCERTAIN) {
                Text(
                    text = "重拍时让题目与步骤完整入镜、光线充足。",
                    style = AiType.Meta,
                    color = scheme.onSurfaceVariant,
                )
            }
            if (verdict.needsReview) {
                AiInlineAlert(
                    text = "置信度偏低，建议核对题面或重拍后重查。",
                    tone = AiAlertTone.Caution,
                )
            }
            DuiAnswerComparison(verdict)
            val body = if (showingDetailed) verdict.detailedExplanation else duiConciseBody(verdict)
            if (showingDetailed) {
                SelectionContainer {
                    MathArticle(
                        text = body,
                        fontSizeSp = 15.5f,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                if (body.isNotBlank()) {
                    SelectionContainer {
                        MathArticle(
                            text = body,
                            fontSizeSp = 15.5f,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    Text(
                        text = "模型没有给出更多文字说明。",
                        style = AiType.Body,
                        color = scheme.onSurfaceVariant,
                    )
                }
                if (activeMode == CheckMode.DETAILED && !verdict.hasDetailedExplanation && !stale) {
                    AiInlineAlert(
                        text = "详解未生成完整，点下方按钮只重试详解，不会重读题。",
                        tone = AiAlertTone.Caution,
                        actionLabel = if (actionsEnabled) "重试详解" else null,
                        onAction = if (actionsEnabled) onRetryDetailed else null,
                    )
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (showingDetailed) {
                    if (canCompare && onCompare != null) {
                        AiButton(
                            text = "对比简评 / 详解",
                            onClick = onCompare,
                            variant = AiButtonVariant.Secondary,
                            size = AiButtonSize.M,
                            enabled = actionsEnabled,
                            modifier = Modifier.testTag(HomeworkCheckTestTags.COMPARE_BUTTON),
                        )
                    }
                    AiButton(
                        text = "重新检查",
                        onClick = onRecheck,
                        variant = AiButtonVariant.Secondary,
                        size = AiButtonSize.M,
                        enabled = actionsEnabled,
                    )
                    AiButton(
                        text = if (answerPages < MAX_ANSWER_PAGES) "加一页手稿" else "手稿已满",
                        onClick = onChangeAnswer,
                        variant = AiButtonVariant.Ghost,
                        size = AiButtonSize.M,
                        enabled = actionsEnabled && answerPages < MAX_ANSWER_PAGES,
                    )
                    AiButton(
                        text = "复制详解",
                        onClick = { onCopy(verdict.detailedExplanation, "详解已复制") },
                        variant = AiButtonVariant.Ghost,
                        size = AiButtonSize.M,
                        enabled = actionsEnabled,
                    )
                } else {
                    if (!stale && activeMode == CheckMode.CONCISE) {
                        AiButton(
                            text = "看不懂？看详解",
                            onClick = onRequestDetailed,
                            variant = AiButtonVariant.Tonal,
                            size = AiButtonSize.M,
                            enabled = actionsEnabled,
                            leadingIcon = Icons.Filled.AutoAwesome,
                        )
                    }
                    if (!stale && activeMode == CheckMode.DETAILED && !verdict.hasDetailedExplanation) {
                        AiButton(
                            text = "重试详解",
                            onClick = onRetryDetailed,
                            variant = AiButtonVariant.Tonal,
                            size = AiButtonSize.M,
                            enabled = actionsEnabled,
                        )
                    }
                    if (canCompare && onCompare != null) {
                        AiButton(
                            text = "对比简评 / 详解",
                            onClick = onCompare,
                            variant = AiButtonVariant.Secondary,
                            size = AiButtonSize.M,
                            enabled = actionsEnabled,
                            modifier = Modifier.testTag(HomeworkCheckTestTags.COMPARE_BUTTON),
                        )
                    }
                    AiButton(
                        text = "重新检查",
                        onClick = onRecheck,
                        variant = AiButtonVariant.Secondary,
                        size = AiButtonSize.M,
                        enabled = actionsEnabled,
                    )
                    AiButton(
                        text = if (answerPages < MAX_ANSWER_PAGES) "加一页手稿" else "手稿已满",
                        onClick = onChangeAnswer,
                        variant = AiButtonVariant.Ghost,
                        size = AiButtonSize.M,
                        enabled = actionsEnabled && answerPages < MAX_ANSWER_PAGES,
                    )
                    AiButton(
                        text = "复制结果",
                        onClick = { onCopy(duiConciseCopy(verdict), "结果已复制") },
                        variant = AiButtonVariant.Ghost,
                        size = AiButtonSize.M,
                        enabled = actionsEnabled,
                    )
                }
            }
            Text(
                text = "AI 置信度 ${(verdict.confidence * 100).toInt()}% · 仅供参考，提交前请自己确认。",
                style = AiType.Caption,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

internal fun duiConciseBody(verdict: CheckVerdict): String = buildString {
    if (verdict.errorLocation.isNotBlank()) {
        appendLine("**错在哪**：${verdict.errorLocation}")
        appendLine()
    }
    if (verdict.hint.isNotBlank()) {
        appendLine("**建议**：${verdict.hint}")
        appendLine()
    }
    if (verdict.corrected.isNotBlank()) {
        appendLine("**正确做法**：${verdict.corrected}")
        appendLine()
    }
    if (verdict.solution.isNotBlank()) {
        appendLine("**关键步骤**")
        appendLine(verdict.solution)
    }
}.trim()

private fun duiConciseCopy(verdict: CheckVerdict): String = buildString {
    appendLine("结论：${verdict.verdict.label}")
    if (verdict.studentFinal.isNotBlank()) appendLine("你的答案：${verdict.studentFinal}")
    if (verdict.myFinal.isNotBlank()) appendLine("参考答案：${verdict.myFinal}")
    if (verdict.errorLocation.isNotBlank()) appendLine("错在哪：${verdict.errorLocation}")
    if (verdict.hint.isNotBlank()) appendLine("建议：${verdict.hint}")
    if (verdict.corrected.isNotBlank()) appendLine("关键做法：${verdict.corrected}")
    if (verdict.solution.isNotBlank()) {
        appendLine("关键步骤：")
        appendLine(verdict.solution)
    }
}.trim()

@Composable
internal fun DuiQuestionPreviewDialog(shot: CaptureShot, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors(minCardAlpha = 0.88f)
    val file = remember(shot.id) { AppGraph.captureStore.file(shot) }
    val image = rememberShotThumbnail(file, 1440)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            AiHeroCard(
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "题目原图",
                        style = AiType.CardTitle,
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f).padding(start = 6.dp),
                    )
                    AiIconButton(
                        onClick = onDismiss,
                        contentDescription = "关闭",
                        icon = Icons.Filled.Close,
                        variant = AiButtonVariant.Ghost,
                        size = AiSize.Touch,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 480.dp)
                        .clip(RoundedCornerShape(AiRadius.Md))
                        .background(colors.sunkenFill.copy(alpha = 0.65f)),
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
                        Text(
                            text = "图片读取失败",
                            style = AiType.Body,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DuiQuestionRepickSheet(
    onDismiss: () -> Unit,
    onCamera: () -> Unit,
    onAlbum: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    AiSheet(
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AiMarkPool(size = 36.dp, shape = RoundedCornerShape(AiRadius.Sm)) {
                    AiSparkMark(size = 18.dp)
                }
                Text(
                    text = "重拍题目",
                    style = AiType.SheetTitle,
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                AiIconButton(
                    onClick = { pendingAction = null; dismiss() },
                    contentDescription = "关闭",
                    icon = Icons.Filled.Close,
                    variant = AiButtonVariant.Ghost,
                    size = AiSize.Touch,
                )
            }
            Text(
                text = "截错了或题目不完整时，用相机/相册换一张题目图；手稿会保留并自动重查。",
                style = AiType.Body,
                color = scheme.onSurfaceVariant,
            )
            AiButton(
                text = "拍照重拍题目",
                onClick = { pendingAction = onCamera; dismiss() },
                variant = AiButtonVariant.Primary,
                size = AiButtonSize.L,
                leadingIcon = Icons.Filled.AddAPhoto,
                modifier = Modifier.fillMaxWidth(),
            )
            AiButton(
                text = "从相册选题目图",
                onClick = { pendingAction = onAlbum; dismiss() },
                variant = AiButtonVariant.Secondary,
                size = AiButtonSize.L,
                leadingIcon = Icons.Filled.PhotoLibrary,
                modifier = Modifier.fillMaxWidth(),
            )
            AiButton(
                text = "取消",
                onClick = { pendingAction = null; dismiss() },
                variant = AiButtonVariant.Ghost,
                size = AiButtonSize.M,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DuiProblemEditSheet(
    problem: RecognizedProblem,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var draft by remember(problem.stem) { mutableStateOf(problem.stem) }
    var pendingSave by remember(problem.stem) { mutableStateOf<String?>(null) }
    AiSheet(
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AiMarkPool(size = 36.dp, shape = RoundedCornerShape(AiRadius.Sm)) {
                    AiSparkMark(size = 18.dp)
                }
                Text(
                    text = "修改题面",
                    style = AiType.SheetTitle,
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                DuiStatusChip(text = "识别稿", tone = DuiStatTone.Neutral)
                AiIconButton(
                    onClick = { pendingSave = null; dismiss() },
                    contentDescription = "关闭",
                    icon = Icons.Filled.Close,
                    variant = AiButtonVariant.Ghost,
                    size = AiSize.Touch,
                )
            }
            Text(
                text = "公式用 \$...\$，可只改错字 / 漏项；保存后会以校正文字为准自动重查。",
                style = AiType.Body,
                color = scheme.onSurfaceVariant,
            )
            AiTextField(
                value = draft,
                onValueChange = { draft = it },
                label = "题干（可用 \$...\$ 写公式）",
                placeholder = "输入题面…",
                supportingText = if (draft.isBlank()) "题面不能为空" else null,
                isError = draft.isBlank(),
                singleLine = false,
                minLines = 3,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth(),
            )
            if (draft != problem.stem) {
                AiButton(
                    text = "恢复识别稿",
                    onClick = { draft = problem.stem },
                    variant = AiButtonVariant.Ghost,
                    size = AiButtonSize.S,
                )
            }
            Text(
                text = "预览",
                style = AiType.Meta.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurface,
            )
            AiNestedCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(10.dp),
            ) {
                if (draft.isBlank()) {
                    Text(
                        text = "题面预览会显示在这里",
                        style = AiType.Body,
                        color = scheme.onSurfaceVariant,
                    )
                } else {
                    MathArticle(
                        text = draft,
                        fontSizeSp = 14f,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val stack = maxWidth < 360.dp
                if (stack) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AiButton(
                            text = if (draft.isBlank()) "保存题面" else "保存并重新检查",
                            onClick = {
                                if (draft.isNotBlank()) {
                                    val trimmed = draft.trim()
                                    if (trimmed == problem.stem.trim()) {
                                        pendingSave = null
                                    } else {
                                        pendingSave = draft
                                    }
                                    dismiss()
                                }
                            },
                            variant = AiButtonVariant.Primary,
                            size = AiButtonSize.L,
                            enabled = draft.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        AiButton(
                            text = "取消",
                            onClick = { pendingSave = null; dismiss() },
                            variant = AiButtonVariant.Secondary,
                            size = AiButtonSize.M,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AiButton(
                            text = "取消",
                            onClick = { pendingSave = null; dismiss() },
                            variant = AiButtonVariant.Secondary,
                            size = AiButtonSize.M,
                            modifier = Modifier.weight(1f),
                        )
                        AiButton(
                            text = "保存并重新检查",
                            onClick = {
                                if (draft.isNotBlank()) {
                                    val trimmed = draft.trim()
                                    if (trimmed == problem.stem.trim()) {
                                        pendingSave = null
                                    } else {
                                        pendingSave = draft
                                    }
                                    dismiss()
                                }
                            },
                            variant = AiButtonVariant.Primary,
                            size = AiButtonSize.M,
                            enabled = draft.isNotBlank(),
                            modifier = Modifier.weight(1.4f),
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}