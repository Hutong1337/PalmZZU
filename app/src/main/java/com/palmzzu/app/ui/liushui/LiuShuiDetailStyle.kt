package com.palmzzu.app.ui.liushui

import androidx.compose.runtime.compositionLocalOf

/**
 * 流水明细行的可读性设置（外观设置里调）。
 *
 * 加背景图之后，明细行原本的 onSurfaceVariant 灰字会糊在花纹上，
 * 所以字号与字色都给一层可控项：
 *  · [fontScale] 1 = 默认，上限只到 1.35（再大一行放不下金额）；
 *  · [lightTone] / [darkTone] 分别管浅色与深色模式的字色，
 *    取 AUTO（跟随主题）/ STRONG（用正文色，最清晰）/ SOFT（次要色，最柔和）。
 *
 * 用 CompositionLocal：明细行散在 LazyColumn 里，逐层传参会改一堆签名。
 */
data class LiuShuiDetailStyle(
    val fontScale: Float = 1f,
    val lightTone: String = "AUTO",
    val darkTone: String = "AUTO",
)

val LocalLiuShuiDetail = compositionLocalOf { LiuShuiDetailStyle() }
