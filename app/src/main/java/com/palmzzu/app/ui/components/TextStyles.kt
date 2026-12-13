package com.palmzzu.app.ui.components

import androidx.compose.ui.text.TextStyle

/**
 * 金额 / 日期 / 版本号等数字统一用等宽数字，避免刷新时宽度跳动。
 * 只改字体特性，不动字号、字重与颜色。
 */
fun numberStyle(style: TextStyle): TextStyle = style.copy(fontFeatureSettings = "tnum")
