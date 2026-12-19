package com.palmzzu.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.palmzzu.app.ui.components.LocalCardAlpha

/**
 * DUI-1.0「棱镜釉光」的设计 token（§5）。
 *
 * 颜色一律从 `MaterialTheme.colorScheme` 派生，深浅由 `surface.luminance()` 判断
 * （与 GlassCard 同口径，不读 isSystemInDarkTheme）；不写死任何色值，不改 MaterialTheme。
 */
@Immutable
data class AiColors(
    /** 普通卡面：浅色 surface@0.94；深色 surface × LocalCardAlpha（同 GlassCard 口径） */
    val cardFill: Color,
    /** Hero / 主弹层卡面：浅色 surface@0.96；深色取 0.96 与 LocalCardAlpha 的较大值 */
    val heroFill: Color,
    /** 凹陷 / 嵌套面 */
    val sunkenFill: Color,
    /** 抬高一档的面 */
    val raisedFill: Color,
    val hairline: Color,
    val hairlineStrong: Color,
    /** 棱镜边渐变：primary → tertiary → secondary → outlineVariant */
    val rim: List<Color>,
    val rimSoft: List<Color>,
    val glowA: Color,
    val glowB: Color,
    val hoverOverlay: Color,
    val pressOverlay: Color,
    val focusRing: Color,
    val focusHalo: Color,
    val success: Color,
    val successContainer: Color,
    val caution: Color,
    val cautionContainer: Color,
    val danger: Color,
    val dangerContainer: Color,
    val neutral: Color,
    val neutralContainer: Color,
    val disabledContainer: Color,
    val disabledContent: Color,
    val scrim: Color,
)

/**
 * 由配色方案 + 卡片透明度直接算出 [AiColors]（纯函数，供 remember 与预览复用）。
 * 所有透明度只作用于角色色，不出现硬编码色值。
 */
fun buildAiColors(scheme: ColorScheme, cardAlpha: Float, minCardAlpha: Float = 0.35f): AiColors {
    val dark = scheme.surface.luminance() < 0.5f
    val floor = minCardAlpha.coerceIn(0.35f, 1f)
    val alpha = cardAlpha.coerceIn(floor, 1f)
    val rimPrimary = if (dark) 0.90f else 0.80f
    val rimTertiary = if (dark) 0.70f else 0.55f
    val rimSecondary = if (dark) 0.45f else 0.35f
    return AiColors(
        cardFill = if (dark) {
            scheme.surface.copy(alpha = alpha)
        } else {
            scheme.surface.copy(alpha = AiAlpha.CardFill)
        },
        heroFill = if (dark) {
            scheme.surface.copy(alpha = maxOf(AiAlpha.HeroFill, alpha))
        } else {
            scheme.surface.copy(alpha = AiAlpha.HeroFill)
        },
        sunkenFill = scheme.surfaceContainerLow,
        raisedFill = scheme.surfaceContainerHigh,
        hairline = scheme.outlineVariant.copy(alpha = AiAlpha.Hairline),
        hairlineStrong = if (dark) {
            scheme.onSurfaceVariant.copy(alpha = 0.40f)
        } else {
            scheme.outlineVariant.copy(alpha = 0.75f)
        },
        rim = listOf(
            scheme.primary.copy(alpha = rimPrimary),
            scheme.tertiary.copy(alpha = rimTertiary),
            scheme.secondary.copy(alpha = rimSecondary),
            scheme.outlineVariant.copy(alpha = 0.55f),
        ),
        rimSoft = listOf(
            scheme.primary.copy(alpha = 0.30f),
            scheme.outlineVariant.copy(alpha = 0.55f),
        ),
        glowA = scheme.primary.copy(alpha = if (dark) 0.22f else 0.14f),
        glowB = scheme.tertiary.copy(alpha = if (dark) 0.18f else 0.10f),
        hoverOverlay = scheme.onSurface.copy(alpha = if (dark) 0.08f else 0.05f),
        pressOverlay = scheme.onSurface.copy(alpha = if (dark) 0.12f else 0.09f),
        focusRing = scheme.primary,
        focusHalo = scheme.primary.copy(alpha = 0.18f),
        success = scheme.primary,
        successContainer = scheme.primaryContainer,
        caution = scheme.tertiary,
        cautionContainer = scheme.tertiaryContainer,
        danger = scheme.error,
        dangerContainer = scheme.errorContainer,
        neutral = scheme.onSurfaceVariant,
        neutralContainer = scheme.surfaceVariant,
        disabledContainer = scheme.onSurface.copy(alpha = 0.12f),
        disabledContent = scheme.onSurface.copy(alpha = 0.38f),
        scrim = scheme.scrim.copy(alpha = 0.30f),
    )
}

@Composable
fun rememberAiColors(minCardAlpha: Float = 0.35f): AiColors {
    val scheme = MaterialTheme.colorScheme
    val cardAlpha = LocalCardAlpha.current
    return remember(scheme, cardAlpha, minCardAlpha) {
        buildAiColors(scheme, cardAlpha, minCardAlpha)
    }
}

/** 形状 token：DUI 用 20 / 24 / 999；旧 AUI 的 16 / 14 / 22 不在 DUI 新控件里出现。 */
object AiRadius {
    val Xs = 8.dp
    val Sm = 12.dp
    val Md = 16.dp
    val Card = 20.dp
    val Panel = 24.dp
    val Pill = 999.dp

    val XsShape = RoundedCornerShape(Xs)
    val SmShape = RoundedCornerShape(Sm)
    val MdShape = RoundedCornerShape(Md)
    val CardShape = RoundedCornerShape(Card)
    val PanelShape = RoundedCornerShape(Panel)
    val PillShape = RoundedCornerShape(Pill)
}

object AiSpacing {
    val Xs = 4.dp
    val Sm = 8.dp
    val Md = 12.dp
    val Lg = 16.dp
    val Xl = 20.dp
    val Xxl = 24.dp

    /** 页面左右边距：手机 16，≥600dp 24（沿 AUI 红线） */
    val Page = 16.dp
    val PageWide = 24.dp
    val Card = 16.dp
    val CardCompact = 14.dp
    val CardGap = 12.dp
    val SectionGap = 20.dp
}

object AiSize {
    val Touch = 48.dp

    val ButtonL = 50.dp
    val ButtonM = 44.dp
    val ButtonS = 36.dp
    val ButtonPadL = 22.dp
    val ButtonPadM = 16.dp
    val ButtonPadS = 12.dp

    val Input = 52.dp
    val PromptMin = 96.dp
    val PromptMax = 240.dp

    val SwitchTrackW = 44.dp
    val SwitchTrackH = 26.dp
    val SwitchThumb = 20.dp
    val SwitchInset = 3.dp
    val SwitchStretch = 24.dp

    val Segment = 44.dp
    val SegmentInset = 4.dp
    val SegmentPill = 36.dp

    val TabsPill = 44.dp
    val TabsUnderline = 46.dp
    val TabIndicator = 3.dp
    val Chip = 32.dp

    val CardPad = 16.dp
    val HeroPad = 18.dp
    val StateCardPadH = 20.dp
    val StateCardPadV = 24.dp

    val IconTile = 32.dp
    val IconTileSm = 28.dp
    val MarkTile = 36.dp
    val MarkPool = 56.dp
    val MarkPoolFull = 96.dp
    val MarkPoolCompact = 72.dp
    val IconAction = 40.dp
    val IconGlyph = 20.dp

    val DialogMax = 340.dp
    val SheetMax = 600.dp
    val ContentSingle = 720.dp
    val ContentWide = 960.dp
    val SettingsMax = 560.dp

    /** DUI-2.0 全站壳层（§15） */
    val TopBar = 52.dp
    val Dock = 62.dp
    val DockMax = 420.dp
    val DockClearance = 104.dp

    val DragHandleW = 32.dp
    val DragHandleH = 4.dp
}

object AiAlpha {
    const val Hairline = 0.50f
    const val CardFill = 0.94f
    const val HeroFill = 0.96f
    const val DisabledContainer = 0.12f
    const val DisabledContent = 0.38f
    const val Scrim = 0.30f
    const val Hover = 0.05f
    const val HoverDark = 0.08f
    const val Press = 0.09f
    const val PressDark = 0.12f
    const val FocusHalo = 0.18f
    const val OldVerdictDim = 0.55f
}

/** 字体阶梯（§5.2）。数字一律 tnum；中文正文不加字距。 */
object AiType {
    val SheetTitle = TextStyle(
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
    )
    val Hero = TextStyle(
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight(650),
        letterSpacing = (-0.36).sp,
    )
    val VerdictTitle = TextStyle(
        fontSize = 19.sp,
        lineHeight = 25.sp,
        fontWeight = FontWeight(650),
        letterSpacing = (-0.2).sp,
    )
    val CardTitle = TextStyle(
        fontSize = 15.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.SemiBold,
    )
    val AnswerBody = TextStyle(
        fontSize = 14.sp,
        lineHeight = 23.sp,
        fontWeight = FontWeight.Normal,
    )
    val PromptBody = TextStyle(
        fontSize = 15.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Normal,
    )
    val RowTitle = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
    )
    val Body = TextStyle(
        fontSize = 13.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
    )
    val Meta = TextStyle(
        fontSize = 12.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Normal,
    )
    val Caption = TextStyle(
        fontSize = 11.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal,
    )
    val Label = TextStyle(
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium,
    )
    val Button = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    )
    val ButtonM = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    )
    val Code = TextStyle(
        fontSize = 12.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium,
        fontFamily = FontFamily.Monospace,
    )

    // ── DUI-2.0 全站扩展（§15.3 / §15.5） ────────────────────────────
    val PageTitle = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp,
    )
    val SectionTitle = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight(650),
    )
    val Amount = TextStyle(
        fontSize = 30.sp,
        lineHeight = 36.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.6).sp,
        fontFeatureSettings = "tnum",
    )
    val AmountSm = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight(650),
        fontFeatureSettings = "tnum",
    )
}

/** 动效时长（ms，基准值；实际下发经 LocalMotionScale / 系统动画开关降级，§5.5）。 */
object AiDurations {
    const val Press = 120
    const val State = 170
    const val Hover = 160
    const val Move = 230
    const val Enter = 220
    const val Exit = 180
    const val SheetIn = 280
    const val SheetOut = 200
    const val DialogIn = 200
    const val DialogOut = 160
    const val ToastIn = 160
    const val ToastOut = 160
    const val CheckDraw = 320
    const val CheckDrawDelay = 80
    const val SuccessPop = 430
    const val SkeletonFade = 150
    const val StaggerStep = 40
    val Stagger: List<Int> = listOf(0, 40, 80, 120)
}