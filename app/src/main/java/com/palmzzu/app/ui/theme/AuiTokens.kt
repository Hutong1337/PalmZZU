package com.palmzzu.app.ui.theme

import androidx.compose.ui.unit.dp

/**
 * AUI 的尺寸与透明度基线。
 *
 * 只放与主题无关的数值：颜色一律走 MaterialTheme.colorScheme，
 * 字体在 TextStyles.kt 的 AuiType 里。
 */
object AuiSpacing {
    val Page = 16.dp
    val Card = 16.dp
    val Section = 12.dp
    val SectionLoose = 14.dp
    val Row = 8.dp
    val RowLoose = 11.dp
}

object AuiRadius {
    val Card = 16.dp
    val Hero = 24.dp
    val Button = 14.dp
    val Tile = 10.dp
    val Sheet = 22.dp
    val Dialog = 22.dp
    val Pill = 999.dp
}

object AuiSize {
    val TopBar = 48.dp
    val Touch = 48.dp
    val Dock = 58.dp
    val DockRadius = 29.dp
    val DockMargin = 12.dp
    val IconTile = 32.dp
    val IconTileGlyph = 17.dp
    val IconAction = 20.dp
    val IconBack = 22.dp
    val IconChevron = 15.dp
    val CardBorder = 0.5.dp
}

object AuiAlpha {
    const val Tint = 0.10f
    const val TintStrong = 0.13f
    const val Hairline = 0.5f
    const val Card = 0.92f
    const val CardHighlight = 0.65f
    const val CardHighlightDark = 0.10f
    const val Disabled = 0.20f
    const val Scrim = 0.30f
    const val Dock = 0.72f
}
