package com.palmzzu.app.ui.components.ai

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.palmzzu.app.domain.DarkMode
import com.palmzzu.app.ui.components.auiSoftShadow
import com.palmzzu.app.ui.components.rememberSheetDismiss
import com.palmzzu.app.ui.theme.AiDurations
import com.palmzzu.app.ui.theme.AiRadius
import com.palmzzu.app.ui.theme.AiSize
import com.palmzzu.app.ui.theme.AiSpacing
import com.palmzzu.app.ui.theme.AiType
import com.palmzzu.app.ui.theme.PalmZZUTheme
import com.palmzzu.app.ui.theme.rememberAiColors
import java.util.Locale
import kotlin.math.roundToInt

/**
 * DUI 静态进度环：固定 72° 开口（画 288° 弧）+ 圆头，永不旋转。
 * 加载中/重试中/等待中一律用它（配文案），禁止 CircularProgressIndicator。
 */
@Composable
fun AiStaticRing(
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    strokeWidth: Dp = 2.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val stroke = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
        val inset = strokeWidth.toPx() / 2f
        drawArc(
            color = color,
            startAngle = -90f,
            sweepAngle = 288f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(this.size.width - inset * 2f, this.size.height - inset * 2f),
            style = stroke,
        )
    }
}

/** 静态骨架块：onSurfaceVariant@15%，一次性淡入 150ms，不做 shimmer / 位移动画。 */
@Composable
fun AiSkeleton(
    modifier: Modifier = Modifier,
    height: Dp = 16.dp,
    width: Dp? = null,
    shape: Shape = RoundedCornerShape(AiRadius.Xs),
) {
    val scheme = MaterialTheme.colorScheme
    val motion = rememberAiMotionScale()
    var shown by remember { mutableStateOf(motion <= 0f) }
    LaunchedEffect(Unit) { if (!shown) shown = true }
    val alpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = aiTween(AiDurations.SkeletonFade, motion),
        label = "aiSkeletonFade",
    )
    Box(
        modifier = modifier
            .then(if (width != null) Modifier.width(width) else Modifier.fillMaxWidth())
            .height(height)
            .alpha(alpha)
            .clip(shape)
            .background(scheme.onSurfaceVariant.copy(alpha = 0.15f)),
    )
}

enum class AiAlertTone { Info, Success, Caution, Error }

/** 内联提示条：圆角 16，左侧 3dp 色条 + 28dp 图标块 + 正文，可选文字动作。 */
@Composable
fun AiInlineAlert(
    text: String,
    modifier: Modifier = Modifier,
    tone: AiAlertTone = AiAlertTone.Info,
    title: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors()
    val accent: Color
    val container: Color
    val icon: ImageVector
    when (tone) {
        AiAlertTone.Info -> {
            accent = scheme.primary
            container = scheme.primaryContainer.copy(alpha = 0.55f)
            icon = Icons.Filled.Info
        }
        AiAlertTone.Success -> {
            accent = colors.success
            container = colors.successContainer.copy(alpha = 0.60f)
            icon = Icons.Filled.CheckCircle
        }
        AiAlertTone.Caution -> {
            accent = colors.caution
            container = colors.cautionContainer.copy(alpha = 0.60f)
            icon = Icons.Filled.Warning
        }
        AiAlertTone.Error -> {
            accent = colors.danger
            container = colors.dangerContainer.copy(alpha = 0.60f)
            icon = Icons.Filled.ErrorOutline
        }
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(AiRadius.Md))
            .background(container),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .background(accent),
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(AiSize.IconTileSm + 4.dp)
                    .clip(RoundedCornerShape(AiRadius.Xs))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (title != null) {
                    Text(
                        text = title,
                        style = AiType.RowTitle,
                        color = scheme.onSurface,
                    )
                }
                Text(
                    text = text,
                    style = AiType.Body,
                    color = scheme.onSurfaceVariant,
                )
            }
            if (actionLabel != null && onAction != null) {
                AiButton(
                    text = actionLabel,
                    onClick = onAction,
                    variant = AiButtonVariant.Ghost,
                    size = AiButtonSize.S,
                )
            }
        }
    }
}

/**
 * 空态：图标池（Full 96dp / Compact 72dp）+ 标题 + 描述 + 主 CTA（可选）。
 * [mark] 默认放四芒星，上游 CheckIcon 到位后由调用方传入。
 */
@Composable
fun AiEmptyState(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    compact: Boolean = false,
    mark: (@Composable () -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (compact) 12.dp else 20.dp, vertical = if (compact) 12.dp else 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
    ) {
        AiMarkPool(
            size = if (compact) AiSize.MarkPoolCompact else AiSize.MarkPoolFull,
            shape = RoundedCornerShape(if (compact) AiRadius.Card else AiRadius.Panel),
        ) {
            if (mark != null) {
                mark()
            } else {
                AiSparkMark(size = if (compact) 28.dp else 36.dp, withCompanion = true)
            }
        }
        Text(
            text = title,
            style = if (compact) AiType.CardTitle else AiType.VerdictTitle,
            color = scheme.onSurface,
            textAlign = TextAlign.Center,
        )
        if (description != null) {
            Text(
                text = description,
                style = AiType.Body,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (action != null) {
            Spacer(Modifier.height(4.dp))
            action()
        }
    }
}

/**
 * 错误卡：56dp error 池 + 标题 + 说明 + 主/次出路。重试中保持按钮宽度不变，只把图标换成静态环。
 */
@Composable
fun AiErrorCard(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    primaryLabel: String? = null,
    onPrimary: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    retrying: Boolean = false,
    compact: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors()
    AiStateCard(
        modifier = modifier,
        container = if (compact) scheme.surfaceContainer else scheme.surfaceContainer,
    ) {
        AiMarkPool(size = AiSize.MarkPool, tone = AiMarkTone.Error) {
            Icon(
                imageVector = Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = colors.danger,
                modifier = Modifier.size(28.dp),
            )
        }
        Text(
            text = title,
            style = AiType.CardTitle,
            color = scheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = message,
            style = AiType.Body,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (primaryLabel != null && onPrimary != null || secondaryLabel != null && onSecondary != null) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (primaryLabel != null && onPrimary != null) {
                    AiButton(
                        text = primaryLabel,
                        onClick = onPrimary,
                        variant = if (compact) AiButtonVariant.Tonal else AiButtonVariant.Primary,
                        size = AiButtonSize.M,
                        loading = retrying,
                    )
                }
                if (secondaryLabel != null && onSecondary != null) {
                    AiButton(
                        text = secondaryLabel,
                        onClick = onSecondary,
                        variant = AiButtonVariant.Ghost,
                        size = AiButtonSize.S,
                    )
                }
            }
        }
    }
}

/**
 * DUI 对话框：最大宽 340dp、圆角 24、surface@0.98 + 1dp hairline，进场 200ms 缩放淡入。
 * 按钮在宽度足够时并排（取消在左），窄屏纵向；Esc / 返回键走系统 Dialog 的 onDismissRequest。
 */
@Composable
fun AiDialog(
    onDismissRequest: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String? = null,
    onDismiss: (() -> Unit)? = null,
    confirmVariant: AiButtonVariant = AiButtonVariant.Primary,
    confirmEnabled: Boolean = true,
    showConfirmLoading: Boolean = false,
    icon: (@Composable () -> Unit)? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors()
    val motion = rememberAiMotionScale()
    var appeared by remember { mutableStateOf(motion <= 0f) }
    LaunchedEffect(Unit) { if (!appeared) appeared = true }
    val scale by animateFloatAsState(
        targetValue = if (appeared) 1f else 0.96f,
        animationSpec = aiTween(AiDurations.DialogIn, motion),
        label = "aiDialogScale",
    )
    val alpha by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = aiTween(AiDurations.DialogIn, motion),
        label = "aiDialogAlpha",
    )
    val shape = RoundedCornerShape(AiRadius.Panel)
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = modifier
                    .widthIn(max = AiSize.DialogMax)
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        this.alpha = alpha
                    }
                    .clip(shape)
                    .background(colors.heroFill.copy(alpha = 0.98f))
                    .border(1.dp, colors.hairline, shape)
                    .padding(horizontal = 22.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (icon != null) {
                    icon()
                } else if (content == null) {
                    AiMarkPool(size = AiSize.MarkPool, shape = RoundedCornerShape(AiRadius.Md)) {
                        AiSparkMark(size = 26.dp, withCompanion = true)
                    }
                }
                Text(
                    text = title,
                    style = AiType.SheetTitle,
                    color = scheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                if (message != null) {
                    Text(
                        text = message,
                        style = AiType.AnswerBody,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                content?.invoke(this)
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val sideBySide = maxWidth >= 300.dp
                    if (dismissLabel != null) {
                        if (sideBySide) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                AiButton(
                                    text = dismissLabel,
                                    onClick = onDismiss ?: onDismissRequest,
                                    variant = AiButtonVariant.Ghost,
                                    size = AiButtonSize.M,
                                    modifier = Modifier.weight(1f),
                                )
                                AiButton(
                                    text = confirmLabel,
                                    onClick = onConfirm,
                                    variant = confirmVariant,
                                    size = AiButtonSize.M,
                                    enabled = confirmEnabled,
                                    loading = showConfirmLoading,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        } else {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                AiButton(
                                    text = confirmLabel,
                                    onClick = onConfirm,
                                    variant = confirmVariant,
                                    size = AiButtonSize.M,
                                    enabled = confirmEnabled,
                                    loading = showConfirmLoading,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                AiButton(
                                    text = dismissLabel,
                                    onClick = onDismiss ?: onDismissRequest,
                                    variant = AiButtonVariant.Ghost,
                                    size = AiButtonSize.M,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    } else {
                        AiButton(
                            text = confirmLabel,
                            onClick = onConfirm,
                            variant = confirmVariant,
                            size = AiButtonSize.M,
                            enabled = confirmEnabled,
                            loading = showConfirmLoading,
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * DUI 底部弹层：唯一允许直接调用 ModalBottomSheet 的地方（业务页面用 AiSheet）。
 * 顶圆角 24、surface、scrim@30%、32×4 拖柄、内容区独立滚动、宽屏限宽 600 居中、避开导航栏与键盘。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors()
    val dismiss = rememberSheetDismiss(sheetState, onDismissRequest)
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = AiRadius.Panel, topEnd = AiRadius.Panel),
        containerColor = scheme.surface,
        contentColor = scheme.onSurface,
        scrimColor = colors.scrim,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(AiSize.DragHandleW, AiSize.DragHandleH)
                    .clip(CircleShape)
                    .background(scheme.outlineVariant),
            )
        },
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = AiSize.SheetMax)
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp),
            ) {
                content(dismiss)
            }
        }
    }
}

/** 处理中的阶段卡：静态开环 + 阶段文案 + 已用时（tnum）+ 可选取消。 */
@Composable
fun AiStageCard(
    stageLabel: String,
    modifier: Modifier = Modifier,
    elapsedSeconds: Long? = null,
    detail: String? = null,
    onCancel: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors()
    AiCard(modifier = modifier, contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AiMarkPool(size = AiSize.IconAction, shape = RoundedCornerShape(AiRadius.Md)) {
                AiStaticRing(size = 20.dp, color = scheme.primary, strokeWidth = 2.dp)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stageLabel,
                    style = AiType.CardTitle,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = buildString {
                    if (detail != null) append(detail)
                    if (elapsedSeconds != null) {
                        if (isNotEmpty()) append(" · ")
                        append(formatElapsed(elapsedSeconds))
                    }
                }
                if (sub.isNotEmpty()) {
                    Text(
                        text = sub,
                        style = AiType.Meta.copy(fontFeatureSettings = "tnum"),
                        color = colors.neutral,
                    )
                }
            }
            if (onCancel != null) {
                AiButton(
                    text = "取消",
                    onClick = onCancel,
                    variant = AiButtonVariant.Ghost,
                    size = AiButtonSize.S,
                )
            }
        }
    }
}

internal fun formatElapsed(seconds: Long): String {
    val s = seconds.coerceAtLeast(0L)
    return String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}

/**
 * 轻提示：高 56、圆角 16、宽上限 420；成功态左侧 32dp 圆底勾。
 * 带底部导航的页面请传 [withDock] = true（底部预留 DOCK_CLEARANCE + 8dp）。
 * 宿主负责保证同一时间只显示一条；本组件只做视觉，不自己计时。
 */
@Composable
fun AiToast(
    message: String,
    modifier: Modifier = Modifier,
    tone: AiAlertTone = AiAlertTone.Success,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    withDock: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors()
    val icon: ImageVector = when (tone) {
        AiAlertTone.Success -> Icons.Filled.Check
        AiAlertTone.Info -> Icons.Filled.Info
        AiAlertTone.Caution -> Icons.Filled.Warning
        AiAlertTone.Error -> Icons.Filled.ErrorOutline
    }
    val accent = when (tone) {
        AiAlertTone.Success -> scheme.primary
        AiAlertTone.Info -> scheme.primary
        AiAlertTone.Caution -> colors.caution
        AiAlertTone.Error -> colors.danger
    }
    val accentContainer = when (tone) {
        AiAlertTone.Success -> scheme.primaryContainer
        AiAlertTone.Info -> scheme.primaryContainer
        AiAlertTone.Caution -> colors.cautionContainer
        AiAlertTone.Error -> colors.dangerContainer
    }
    val shape = RoundedCornerShape(AiRadius.Md)
    val dark = scheme.surface.luminance() < 0.5f
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = 16.dp,
                end = 16.dp,
                bottom = if (withDock) AiSize.DockClearance + 8.dp else 16.dp + 8.dp,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .auiSoftShadow(AiRadius.Md, dark)
                .clip(shape)
                .background(if (dark) scheme.surfaceContainerHigh else scheme.surface)
                .border(1.dp, colors.hairline, shape)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(accentContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = message,
                style = AiType.Body,
                color = scheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (actionLabel != null && onAction != null) {
                AiButton(
                    text = actionLabel,
                    onClick = onAction,
                    variant = AiButtonVariant.Ghost,
                    size = AiButtonSize.S,
                )
            }
        }
    }
}

@Composable
private fun AiFeedbackSample() {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(scheme.background)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AiSkeleton(height = 18.dp, width = 140.dp)
        AiInlineAlert(text = "答案已按最新题面重新核对。", tone = AiAlertTone.Info, title = "提示")
        AiInlineAlert(text = "订阅已到期，AUI-2.0 已切回 AUI-1.0。", tone = AiAlertTone.Caution)
        AiInlineAlert(text = "网络不可用，请检查连接后重试。", tone = AiAlertTone.Error, actionLabel = "重试", onAction = {})
        AiStageCard(stageLabel = "正在识别题目…", elapsedSeconds = 7, detail = "第 2 张")
        AiEmptyState(title = "还没有检查记录", description = "拍下题目，AI 会给出步骤级批改。")
        AiErrorCard(
            title = "检查没有完成",
            message = "图片上传超时，题目内容没有丢失。",
            primaryLabel = "重试",
            onPrimary = {},
            secondaryLabel = "换个方式",
            onSecondary = {},
            retrying = true,
        )
        AiToast(message = "已复制", withDock = false)
    }
}

@Preview(name = "AiFeedback · 浅色", showBackground = true, widthDp = 360, heightDp = 760)
@Composable
private fun AiFeedbackLightPreview() {
    PalmZZUTheme(darkMode = DarkMode.LIGHT) { AiFeedbackSample() }
}

@Preview(name = "AiFeedback · 深色", showBackground = true, widthDp = 360, heightDp = 760)
@Composable
private fun AiFeedbackDarkPreview() {
    PalmZZUTheme(darkMode = DarkMode.DARK) { AiFeedbackSample() }
}