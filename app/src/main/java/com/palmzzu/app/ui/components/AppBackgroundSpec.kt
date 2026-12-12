package com.palmzzu.app.ui.components

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap

/**
 * 当前生效的「统一背景」参数，供**覆盖层**自绘背景用。
 *
 * 为什么需要它：作业系统的「检查一下」是盖在 WebView 上的覆盖层，
 * 页面自己的 Scaffold 一透明，下面那层 WebView（蓝汪汪的课程页）就直接露出来了。
 * 覆盖层又拿不到 AppNav 里的位图，于是把参数放进 CompositionLocal 下发。
 */
data class AppBackgroundSpec(
    val image: ImageBitmap,
    val opacity: Float,
    val blurDp: Float,
    val scrim: Float,
)

val LocalAppBackground = compositionLocalOf<AppBackgroundSpec?> { null }
