package com.palmzzu.app.ui.components.ai

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.theme.LocalDuiTheme
import com.palmzzu.app.ui.components.auiSoftShadow
import com.palmzzu.app.ui.theme.AiDurations
import com.palmzzu.app.ui.theme.AiRadius
import com.palmzzu.app.ui.theme.AiSize
import com.palmzzu.app.ui.theme.AiSpacing
import com.palmzzu.app.ui.theme.AiType
import com.palmzzu.app.ui.theme.PalmZZUTheme
import com.palmzzu.app.ui.theme.rememberAiColors

/**
 * DUI 普通卡片（20dp）：cardFill + 顶部高光→outlineVariant 的 0.5dp 竖向渐变边 + 柔影。
 * 可点卡带 160ms 上浮 2dp、hover/press 叠层与键盘焦点环；非可点卡保持静态。
 */
@Composable
fun AiCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(AiSpacing.Card),
    shape: Shape = RoundedCornerShape(AiRadius.Card),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(AiSpacing.Sm),
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors(if (LocalDuiTheme) 0.88f else 0.35f)
    val dark = scheme.surface.luminance() < 0.5f
    val motion = rememberAiMotionScale()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()

    val interactive = onClick != null && enabled
    val lift by animateDpAsState(
        targetValue = if (interactive && hovered && motion > 0f) (-2).dp else 0.dp,
        animationSpec = aiTween(AiDurations.Hover, motion),
        label = "aiCardLift",
    )
    val baseFill = if (selected) {
        lerp(colors.cardFill, scheme.primaryContainer, 0.62f)
    } else {
        colors.cardFill
    }
    val overlayStrength = when {
        !interactive -> 0f
        pressed -> if (dark) 0.12f else 0.09f
        hovered -> if (dark) 0.08f else 0.05f
        focused -> 0.06f
        else -> 0f
    }
    val fill by animateColorAsState(
        targetValue = lerp(baseFill, scheme.onSurface, overlayStrength),
        animationSpec = aiTween(AiDurations.State, motion),
        label = "aiCardFill",
    )
    val highlight = if (dark) scheme.onSurface.copy(alpha = 0.10f) else scheme.surface.copy(alpha = 0.70f)
    val borderBrush = when {
        focused -> Brush.linearGradient(listOf(colors.focusRing, colors.focusRing))
        selected -> Brush.linearGradient(listOf(scheme.primary.copy(alpha = 0.80f), scheme.tertiary.copy(alpha = 0.55f)))
        else -> Brush.verticalGradient(listOf(highlight, colors.hairline, colors.hairline))
    }
    val borderWidth = when {
        focused -> 2.dp
        selected -> 1.dp
        else -> 0.5.dp
    }
    val clickModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = Role.Button,
            onClick = onClick,
        )
    } else {
        Modifier
    }
    Column(
        modifier = modifier
            .offset(y = lift)
            .then(if (interactive) Modifier.auiSoftShadow(AiRadius.Card, dark) else Modifier)
            .clip(shape)
            .background(fill)
            .border(BorderStroke(borderWidth, borderBrush), shape)
            .then(clickModifier)
            .padding(contentPadding),
        verticalArrangement = verticalArrangement,
        content = content,
    )
}

/**
 * DUI Hero / 主弹层卡片（24dp）：heroFill + 1dp 棱镜边 + 左上 static 双光斑。
 * 光斑是静态径向渐变，不做移动/呼吸动画。
 */
@Composable
fun AiHeroCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(AiRadius.Panel),
    contentPadding: PaddingValues = PaddingValues(AiSize.HeroPad),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(AiSpacing.Md),
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors(if (LocalDuiTheme) 0.88f else 0.35f)
    val dark = scheme.surface.luminance() < 0.5f
    val rimBrush = Brush.linearGradient(colors.rim)
    Column(
        modifier = modifier
            .clip(shape)
            .background(colors.heroFill)
            .drawBehind {
                val w = size.width
                val h = size.height
                val rA = w * 0.72f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(colors.glowA, Color.Transparent),
                        center = Offset(w * 0.06f, 0f),
                        radius = rA,
                    ),
                    radius = rA,
                    center = Offset(w * 0.06f, 0f),
                )
                val rB = w * 0.56f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(colors.glowB, Color.Transparent),
                        center = Offset(w * 0.96f, h * 0.08f),
                        radius = rB,
                    ),
                    radius = rB,
                    center = Offset(w * 0.96f, h * 0.08f),
                )
            }
            .border(BorderStroke(1.dp, rimBrush), shape)
            .padding(contentPadding),
        verticalArrangement = verticalArrangement,
        content = content,
    )
}

/** 嵌套 / 凹陷面（16dp）：sunkenFill@0.70，无边框无投影，用来承载卡内列表或代码块。 */
@Composable
fun AiNestedCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(AiRadius.Md),
    contentPadding: PaddingValues = PaddingValues(AiSpacing.Md),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(AiSpacing.Xs),
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = rememberAiColors(if (LocalDuiTheme) 0.88f else 0.35f)
    Column(
        modifier = modifier
            .clip(shape)
            .background(colors.sunkenFill.copy(alpha = 0.70f))
            .padding(contentPadding),
        verticalArrangement = verticalArrangement,
        content = content,
    )
}

/**
 * 状态卡（24dp 圆角、内容居中）：错误 / 完成 / 等待统一容器。
 * 内容由调用方组合 [AiMarkPool]、标题、正文与操作按钮。
 */
@Composable
fun AiStateCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(AiRadius.Panel),
    container: Color = MaterialTheme.colorScheme.surfaceContainer,
    contentPadding: PaddingValues = PaddingValues(horizontal = AiSize.StateCardPadH, vertical = AiSize.StateCardPadV),
    horizontalAlignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(AiSpacing.Md, Alignment.CenterVertically),
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = rememberAiColors(if (LocalDuiTheme) 0.88f else 0.35f)
    val dark = scheme.surface.luminance() < 0.5f
    val highlight = if (dark) scheme.onSurface.copy(alpha = 0.10f) else scheme.surface.copy(alpha = 0.70f)
    Column(
        modifier = modifier
            .auiSoftShadow(AiRadius.Panel, dark)
            .clip(shape)
            .background(container)
            .border(
                BorderStroke(0.5.dp, Brush.verticalGradient(listOf(highlight, colors.hairline))),
                shape,
            )
            .padding(contentPadding),
        horizontalAlignment = horizontalAlignment,
        verticalArrangement = verticalArrangement,
        content = content,
    )
}

/** 预览辅助：透明底上放几张卡，检查浅/深两套 token 的实际对比度。 */
@Composable
private fun AiSurfaceSample() {
    val colors = rememberAiColors(if (LocalDuiTheme) 0.88f else 0.35f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AiCard(onClick = {}) {
            Text("普通卡片", style = AiType.CardTitle, color = MaterialTheme.colorScheme.onSurface)
            Text("cardFill + 0.5dp 渐变边", style = AiType.Meta, color = colors.neutral)
        }
        AiHeroCard {
            Text("Hero 卡片", style = AiType.Hero, color = MaterialTheme.colorScheme.onSurface)
            Text("heroFill + 1dp 棱镜边 + static 光斑", style = AiType.Body, color = colors.neutral)
        }
        AiNestedCard {
            Text("嵌套面", style = AiType.RowTitle, color = MaterialTheme.colorScheme.onSurface)
        }
        AiStateCard {
            AiSparkMark(size = 32.dp)
            Text("状态卡", style = AiType.CardTitle, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
        }
    }
}

@Preview(name = "AiSurface · 浅色", showBackground = true, widthDp = 360)
@Composable
private fun AiSurfaceLightPreview() {
    PalmZZUTheme(darkMode = com.palmzzu.app.domain.DarkMode.LIGHT) { AiSurfaceSample() }
}

@Preview(name = "AiSurface · 深色", showBackground = true, widthDp = 360)
@Composable
private fun AiSurfaceDarkPreview() {
    PalmZZUTheme(darkMode = com.palmzzu.app.domain.DarkMode.DARK) { AiSurfaceSample() }
}