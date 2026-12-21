package com.palmzzu.app.ui.todo

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.components.AuiDialog
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.components.EaseOut
import com.palmzzu.app.ui.components.LocalMotionScale
import com.palmzzu.app.ui.components.ai.AiButton
import com.palmzzu.app.ui.components.ai.AiButtonSize
import com.palmzzu.app.ui.components.ai.AiButtonVariant
import com.palmzzu.app.ui.components.ai.AiIconButton
import com.palmzzu.app.ui.components.ai.AiTextField
import com.palmzzu.app.ui.components.motionMillis
import com.palmzzu.app.ui.components.motionTween
import com.palmzzu.app.ui.components.rememberTapHaptic
import com.palmzzu.app.ui.theme.AiSize
import com.palmzzu.app.ui.theme.AiType
import com.palmzzu.app.ui.theme.AuiSize
import com.palmzzu.app.ui.theme.LocalDuiTheme

enum class TodoButtonStyle { Primary, Secondary, Ghost, Danger }

/**
 * 任务页的跨主题基础控件：DUI 走 Ai 与 Dui 自适应组件（暖纸近实底、胶囊按钮、20/24 圆角），
 * AUI-1.0 / AUI-2.0 走旧的 Button / OutlinedTextField / GlassCard（16/14/22 圆角）。
 */
@Composable
internal fun TodoTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    supportingText: String? = null,
    isError: Boolean = false,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 4,
) {
    if (LocalDuiTheme) {
        AiTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            label = label,
            placeholder = placeholder,
            supportingText = supportingText,
            isError = isError,
            enabled = enabled,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
        )
    } else {
        TodoAuiTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            label = label,
            placeholder = placeholder,
            supportingText = supportingText,
            isError = isError,
            enabled = enabled,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
        )
    }
}

@Composable
internal fun TodoButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: TodoButtonStyle = TodoButtonStyle.Primary,
    enabled: Boolean = true,
    loading: Boolean = false,
    compact: Boolean = false,
) {
    if (LocalDuiTheme) {
        AiButton(
            text = text,
            onClick = onClick,
            modifier = modifier,
            variant = when (style) {
                TodoButtonStyle.Primary -> AiButtonVariant.Primary
                TodoButtonStyle.Secondary -> AiButtonVariant.Secondary
                TodoButtonStyle.Ghost -> AiButtonVariant.Ghost
                TodoButtonStyle.Danger -> AiButtonVariant.Danger
            },
            size = if (compact) AiButtonSize.S else AiButtonSize.M,
            enabled = enabled,
            loading = loading,
        )
    } else {
        TodoAuiButton(
            text = text,
            onClick = onClick,
            modifier = modifier,
            style = style,
            enabled = enabled,
            loading = loading,
        )
    }
}

@Composable
internal fun TodoIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (LocalDuiTheme) {
        AiIconButton(
            onClick = onClick,
            contentDescription = contentDescription,
            modifier = modifier,
            icon = icon,
            variant = AiButtonVariant.Ghost,
            enabled = enabled,
            size = AiSize.Touch,
        )
    } else {
        TodoAuiIconButton(
            icon = icon,
            contentDescription = contentDescription,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
        )
    }
}

@Composable
internal fun TodoCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(10.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    if (LocalDuiTheme) {
        // DUI-2.0：暖纸近实底卡 + 20dp 圆角，走 DUI 组件自己的卡面。
        com.palmzzu.app.ui.components.ai.AiCard(
            modifier = modifier.fillMaxWidth(),
            contentPadding = contentPadding,
            verticalArrangement = verticalArrangement,
            content = content,
        )
    } else {
        // AUI-1.0 / AUI-2.0：保留旧的 16dp 圆角玻璃卡外观。
        // 不要给卡片或其外层挂 animateContentSize：它会创建矩形裁剪图层，把
        // auiSoftShadow 向外扩散的柔影裁成四角平色暗块，边框阴影全部失效。
        // 行内收起/展开由 TodoTaskRow 自己的 AnimatedVisibility 逐帧改高度，
        // 卡片随内容自然收缩，无需再套尺寸动画。
        com.palmzzu.app.ui.components.AuiSectionCard(
            modifier = modifier.fillMaxWidth(),
            contentPadding = contentPadding,
            verticalArrangement = verticalArrangement,
            content = content,
        )
    }
}

@Composable
internal fun TodoInlineBanner(
    text: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(if (LocalDuiTheme) 16.dp else 12.dp)
    val fill = if (isError) scheme.errorContainer else scheme.primaryContainer
    val content = if (isError) scheme.onErrorContainer else scheme.onPrimaryContainer
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(fill)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = text,
            style = if (LocalDuiTheme) AiType.Body else AuiType.Body,
            color = content,
            modifier = Modifier.weight(1f),
        )
        if (actionLabel != null && onAction != null) {
            TodoButton(
                text = actionLabel,
                onClick = onAction,
                style = TodoButtonStyle.Ghost,
                compact = true,
            )
        }
    }
}

/**
 * 任务行的圆形勾选位：未选空心圆、已选实心圆 + 手绘勾；热区固定 48dp。
 *
 * 勾选时圆底带一点回弹放大、勾用描边画出并扩散一圈很轻的光环；取消勾选按原路快速收回。
 * 点按有 0.86 的按压回弹和一次轻触觉；系统关闭动画时全部直接切到终态。
 */
@Composable
internal fun TodoCheckButton(
    checked: Boolean,
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val motion = LocalMotionScale.current
    val animatorsEnabled = remember { ValueAnimator.areAnimatorsEnabled() }
    val motionOn = motion > 0f && animatorsEnabled
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val tapHaptic = rememberTapHaptic()

    val pressScale by animateFloatAsState(
        targetValue = if (pressed && enabled && motionOn) 0.86f else 1f,
        animationSpec = if (motionOn) motionTween(90, motion) else snap(),
        label = "todoCheckPress",
    )
    val fillProgress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = if (motionOn) {
            spring(dampingRatio = 0.62f, stiffness = 560f, visibilityThreshold = 0.001f)
        } else {
            snap()
        },
        label = "todoCheckFill",
    )
    val checkDraw by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = when {
            !motionOn -> snap()
            checked -> tween(
                durationMillis = motionMillis(200, motion),
                delayMillis = motionMillis(50, motion),
                easing = EaseOut,
            )
            else -> motionTween(90, motion)
        },
        label = "todoCheckDraw",
    )

    val halo = remember { Animatable(1f) }
    var wasChecked by remember { mutableStateOf(checked) }
    LaunchedEffect(checked, motionOn) {
        if (checked && !wasChecked && motionOn) {
            halo.snapTo(0f)
            halo.animateTo(1f, tween(durationMillis = motionMillis(420, motion), easing = EaseOut))
        } else if (!checked || !motionOn) {
            halo.snapTo(1f)
        }
        wasChecked = checked
    }

    val dotSize = 22.dp
    Box(
        modifier = modifier
            .size(48.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Checkbox,
                onClick = {
                    tapHaptic()
                    onClick()
                },
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .size(44.dp)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                },
        ) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = dotSize.toPx() / 2f
            val fillAlpha = fillProgress.coerceIn(0f, 1f)

            val haloProgress = halo.value
            if (haloProgress in 0f..0.999f) {
                val haloRadius = baseRadius + 10.dp.toPx() * haloProgress
                val haloAlpha = (1f - haloProgress) * (1f - haloProgress) * 0.40f
                drawCircle(
                    color = scheme.primary.copy(alpha = haloAlpha),
                    radius = haloRadius,
                    center = center,
                    style = Stroke(width = 2.2.dp.toPx() * (1f - haloProgress * 0.65f)),
                )
            }

            if (fillAlpha > 0f) {
                drawCircle(
                    color = scheme.primary.copy(alpha = fillAlpha),
                    radius = baseRadius * (0.58f + 0.42f * fillProgress),
                    center = center,
                )
            }

            val ringAlpha = 1f - fillAlpha
            if (ringAlpha > 0f) {
                drawCircle(
                    color = scheme.onSurfaceVariant.copy(alpha = 0.78f * ringAlpha),
                    radius = baseRadius * (0.90f + 0.10f * ringAlpha),
                    center = center,
                    style = Stroke(width = 1.6.dp.toPx()),
                )
            }

            val tick = checkDraw.coerceIn(0f, 1f)
            if (tick > 0f && fillAlpha > 0.25f) {
                val p0 = Offset(center.x - baseRadius * 0.44f, center.y + baseRadius * 0.02f)
                val p1 = Offset(center.x - baseRadius * 0.12f, center.y + baseRadius * 0.33f)
                val p2 = Offset(center.x + baseRadius * 0.48f, center.y - baseRadius * 0.30f)
                val len1 = (p1 - p0).getDistance()
                val len2 = (p2 - p1).getDistance()
                val drawn = tick * (len1 + len2)
                val strokeWidth = 2.0.dp.toPx()
                val tickColor = scheme.onPrimary.copy(alpha = (fillAlpha * 1.2f).coerceIn(0f, 1f))
                if (drawn <= len1) {
                    val t = (drawn / len1).coerceIn(0f, 1f)
                    drawLine(
                        color = tickColor,
                        start = p0,
                        end = Offset(p0.x + (p1.x - p0.x) * t, p0.y + (p1.y - p0.y) * t),
                        strokeWidth = strokeWidth,
                        cap = StrokeCap.Round,
                    )
                } else {
                    drawLine(
                        color = tickColor,
                        start = p0,
                        end = p1,
                        strokeWidth = strokeWidth,
                        cap = StrokeCap.Round,
                    )
                    val t = ((drawn - len1) / len2).coerceIn(0f, 1f)
                    drawLine(
                        color = tickColor,
                        start = p1,
                        end = Offset(p1.x + (p2.x - p1.x) * t, p1.y + (p2.y - p1.y) * t),
                        strokeWidth = strokeWidth,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
    }
}

/**
 * 任务页 / 首页卡片共用的可动画任务行：完成时整行只铺一层很淡的主色水洗，
 * 标题与勾选位同步柔和下来，副标题换成“点一下对勾可恢复”；超时后整行淡出并收起。
 */
@Composable
internal fun TodoTaskRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onToggle: () -> Unit,
    toggleContentDescription: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    leaving: Boolean = false,
    titleMaxLines: Int = 1,
    checkedSubtitle: String? = null,
    savedDate: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val motion = LocalMotionScale.current
    val animatorsEnabled = remember { ValueAnimator.areAnimatorsEnabled() }
    val motionOn = motion > 0f && animatorsEnabled
    val shape = RoundedCornerShape(if (LocalDuiTheme) 16.dp else 12.dp)
    val wash by animateColorAsState(
        targetValue = if (checked) {
            scheme.primary.copy(alpha = if (LocalDuiTheme) 0.10f else 0.07f)
        } else {
            Color.Transparent
        },
        animationSpec = if (motionOn) motionTween(220, motion) else snap(),
        label = "todoRowWash",
    )
    val titleColor by animateColorAsState(
        targetValue = if (checked) scheme.onSurface.copy(alpha = 0.52f) else scheme.onSurface,
        animationSpec = if (motionOn) motionTween(200, motion) else snap(),
        label = "todoRowTitleColor",
    )
    val subtitleColor by animateColorAsState(
        targetValue = if (checked) scheme.onSurfaceVariant.copy(alpha = 0.80f) else scheme.onSurfaceVariant,
        animationSpec = if (motionOn) motionTween(200, motion) else snap(),
        label = "todoRowSubtitleColor",
    )
    val dateColor by animateColorAsState(
        targetValue = if (checked) {
            scheme.onSurfaceVariant.copy(alpha = 0.56f)
        } else {
            scheme.onSurfaceVariant.copy(alpha = 0.68f)
        },
        animationSpec = if (motionOn) motionTween(200, motion) else snap(),
        label = "todoRowDateColor",
    )
    val shownSubtitle = if (checked) checkedSubtitle ?: "已完成 · 点一下对勾可恢复" else subtitle
    val savedDateStyle = if (LocalDuiTheme) {
        AiType.Caption.copy(fontFeatureSettings = "tnum")
    } else {
        AuiType.Micro.copy(fontFeatureSettings = "tnum")
    }
    val horizontalPadding = if (LocalDuiTheme) 12.dp else 4.dp
    // 三行信息（标题 / 说明 / 保存日期）：顶部略收紧、底部留一点余量，文字整体比旧两行版稍靠上。
    val paddingTop = if (LocalDuiTheme) 8.dp else 6.dp
    val paddingBottom = if (LocalDuiTheme) 10.dp else 8.dp

    AnimatedVisibility(
        visible = !leaving,
        modifier = modifier.fillMaxWidth(),
        exit = fadeOut(if (motionOn) motionTween(200, motion) else snap()) +
            shrinkVertically(
                animationSpec = if (motionOn) motionTween(TODO_RECENT_EXIT_MS.toInt(), motion) else snap(),
                shrinkTowards = Alignment.Top,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = if (LocalDuiTheme) 62.dp else 48.dp)
                .clip(shape)
                .background(wash)
                .then(
                    if (onClick != null) {
                        Modifier.clickable(role = Role.Button, onClick = onClick)
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = horizontalPadding)
                .padding(top = paddingTop, bottom = paddingBottom),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TodoCheckButton(
                checked = checked,
                onClick = onToggle,
                contentDescription = toggleContentDescription,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = title,
                    style = if (LocalDuiTheme) AiType.RowTitle else AuiType.RowTitle,
                    color = titleColor,
                    maxLines = titleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!shownSubtitle.isNullOrBlank()) {
                    Crossfade(
                        targetState = shownSubtitle,
                        animationSpec = if (motionOn) motionTween(140, motion) else snap(),
                        label = "todoRowSubtitle",
                    ) { text ->
                        Text(
                            text = text,
                            style = if (LocalDuiTheme) AiType.Meta else AuiType.Meta,
                            color = subtitleColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (!savedDate.isNullOrBlank()) {
                    Text(
                        text = savedDate,
                        style = savedDateStyle,
                        color = dateColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            when {
                trailing != null -> trailing()
                onClick != null -> Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = if (LocalDuiTheme) scheme.onSurfaceVariant else scheme.outline,
                    modifier = Modifier.size(if (LocalDuiTheme) 18.dp else AuiSize.IconChevron),
                )
            }
        }
    }
}

/** 静态进度条（无循环动画）：已完成步骤 / 总步骤。 */
@Composable
internal fun TodoProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(shape)
            .background(scheme.surfaceContainerHigh),
    ) {
        val fraction = progress.coerceIn(0f, 1f)
        if (fraction > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(6.dp)
                    .clip(shape)
                    .background(scheme.primary),
            )
        }
    }
}

/** 跨主题对话框外壳：圆角 24（DUI）/ 22（AUI），按钮用任务页统一的按钮。 */
@Composable
internal fun TodoDialog(
    onDismissRequest: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String? = null,
    onDismiss: (() -> Unit)? = null,
    confirmStyle: TodoButtonStyle = TodoButtonStyle.Primary,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    AuiDialog(onDismissRequest = onDismissRequest, modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = if (LocalDuiTheme) AiType.SheetTitle else AuiType.CardTitle,
                color = scheme.onSurface,
                textAlign = TextAlign.Center,
            )
            if (!message.isNullOrBlank()) {
                Text(
                    text = message,
                    style = if (LocalDuiTheme) AiType.AnswerBody else AuiType.Body,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            content?.invoke(this)
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (dismissLabel != null) {
                    TodoButton(
                        text = dismissLabel,
                        onClick = onDismiss ?: onDismissRequest,
                        modifier = Modifier.weight(1f),
                        style = TodoButtonStyle.Ghost,
                    )
                }
                TodoButton(
                    text = confirmLabel,
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f),
                    style = confirmStyle,
                )
            }
        }
    }
}

/** 居中/左对齐标准内容卡片的标题行（带可选右侧动作）。 */
@Composable
internal fun TodoHeaderRow(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = if (LocalDuiTheme) AiType.CardTitle else AuiType.CardTitle,
                color = scheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = if (LocalDuiTheme) AiType.Meta else AuiType.Meta,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        trailing?.invoke()
    }
}