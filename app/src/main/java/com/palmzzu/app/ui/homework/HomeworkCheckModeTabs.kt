package com.palmzzu.app.ui.homework

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.palmzzu.app.domain.homework.CheckMode
import com.palmzzu.app.ui.components.LocalMotionScale
import com.palmzzu.app.ui.components.motionTween

/** G1 定稿副标：让“简评/详解”的区别一眼能懂。 */
internal val CheckMode.depthCaption: String
    get() = when (this) {
        CheckMode.CONCISE -> "快速看结论"
        CheckMode.DETAILED -> "一步步讲透"
    }

/**
 * G1 定稿的「简评 / 详解」双行大胶囊（AUI / DUI 共用，颜色全部取自当前主题）。
 *
 * 参数按预览图 1:1 落地：整条 72dp 高、四角全圆、外层 1dp 细边 + 4dp 内边距，
 * 左右等宽各占一半；主标约 18.7sp、副标约 11.3sp，可点区域约 176×64dp。
 * 选中态用一条会滑动的主题主色药丸（竖向渐变提一点亮面），不是两个分离的小药丸。
 */
@Composable
internal fun CheckModeTabs(
    activeMode: CheckMode,
    enabled: Boolean,
    onSelect: (CheckMode) -> Unit,
    modifier: Modifier = Modifier,
    modeTagPrefix: String = HomeworkCheckTestTags.MODE_PREFIX,
    onModeTestTag: ((CheckMode) -> String)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    val motion = LocalMotionScale.current
    val shape = RoundedCornerShape(50)
    val trackTop = if (dark) scheme.surfaceContainerHigh else scheme.surfaceContainerHigh
    val trackBottom = if (dark) scheme.surfaceContainerLow else scheme.surfaceContainerLow
    val selectedTop = lerp(scheme.primary, Color.White, 0.18f)
    val selectedBottom = scheme.primary
    val borderColor = if (dark) {
        Color.White.copy(alpha = 0.12f)
    } else {
        scheme.outlineVariant.copy(alpha = 0.55f)
    }
    val rowAlpha = if (enabled) 1f else 0.55f

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(trackTop, trackBottom)))
            .border(1.dp, borderColor, shape)
            .padding(4.dp),
    ) {
        val halfWidth = maxWidth / 2
        val indicatorOffset by animateDpAsState(
            targetValue = if (activeMode == CheckMode.DETAILED) halfWidth else 0.dp,
            animationSpec = motionTween(200, motion),
            label = "checkModeIndicator",
        )
        Box(
            modifier = Modifier
                .offset { IntOffset(indicatorOffset.roundToPx(), 0) }
                .width(halfWidth)
                .fillMaxHeight()
                .clip(shape)
                .background(Brush.verticalGradient(listOf(selectedTop, selectedBottom))),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .selectableGroup(),
        ) {
            CheckMode.entries.forEach { mode ->
                val selected = activeMode == mode
                val interaction = remember(mode) { MutableInteractionSource() }
                val tag = onModeTestTag?.invoke(mode) ?: (modeTagPrefix + mode.name.lowercase())
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(shape)
                        .alpha(rowAlpha)
                        .selectable(
                            selected = selected,
                            enabled = enabled,
                            role = Role.Tab,
                            interactionSource = interaction,
                            // 不画 ripple：和悬浮球一致，按压反馈交给选中药丸滑动。
                            indication = null,
                            onClick = { onSelect(mode) },
                        )
                        .testTag(tag),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                ) {
                    Text(
                        text = mode.label,
                        color = if (selected) scheme.onPrimary else scheme.onSurface.copy(alpha = 0.92f),
                        fontSize = 18.7.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = mode.depthCaption,
                        color = if (selected) {
                            scheme.onPrimary.copy(alpha = 0.78f)
                        } else {
                            scheme.onSurfaceVariant.copy(alpha = 0.78f)
                        },
                        fontSize = 11.3.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/** 双行胶囊下方的说明文字；检查页与设置页保持同一套措辞。 */
@Composable
internal fun CheckModeHint(
    activeMode: CheckMode,
    checking: Boolean,
    modifier: Modifier = Modifier,
    conciseText: String = "简评更快；选「详解」会多花一点时间，把思路讲透。",
    detailedText: String = "详解：一步一步讲清为什么，不堆公式。",
    checkingText: String = "正在生成中，完成后可切换简评 / 详解。",
) {
    Text(
        text = when {
            checking -> checkingText
            activeMode == CheckMode.DETAILED -> detailedText
            else -> conciseText
        },
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}