package com.palmzzu.app.ui.components

import androidx.compose.runtime.compositionLocalOf

/**
 * 是否启用「掌灯」AUI 视觉层。
 *
 * 默认视觉 = 原版；只有赞助者在外观设置里选择「掌灯」才为 true。
 * 用 CompositionLocal 下发，组件按它切换材质/顶栏/dock，不改业务逻辑。
 */
val LocalLampTheme = compositionLocalOf { true }
