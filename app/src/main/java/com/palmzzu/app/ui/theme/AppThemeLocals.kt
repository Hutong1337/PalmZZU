package com.palmzzu.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import com.palmzzu.app.domain.AppTheme

/**
 * 当前生效的 App 主题（已按赞助态过滤过 AUI-2.0）。
 *
 * 由 MainActivity 根部提供：DUI-1.0 → DUI_1_0；AUI-1.0 → AUI_1_0；AUI-2.0 → AUI_2_0。
 * 页面/组件按 [LocalDuiTheme] 选择 DUI 皮肤或旧 AUI 皮肤；AUI 旧组件继续读
 * `LocalLampTheme`（AUI-2.0 → true，其余 → false），二者互不干扰。
 */
val LocalUiTheme = compositionLocalOf { AppTheme.AUI_1_0 }

/** 当前是否 DUI-1.0 主题（可选新视觉，非默认）。 */
val LocalDuiTheme: Boolean
    @Composable
    get() = LocalUiTheme.current == AppTheme.DUI_1_0