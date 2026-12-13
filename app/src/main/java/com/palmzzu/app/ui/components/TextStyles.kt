package com.palmzzu.app.ui.components

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 金额 / 日期 / 版本号等数字统一用等宽数字，避免刷新时宽度跳动。
 * 只改字体特性，不动字号、字重与颜色。
 */
fun numberStyle(style: TextStyle): TextStyle = style.copy(fontFeatureSettings = "tnum")

/**
 * AUI 的字体阶梯。
 *
 * 样稿的 8.5–10.5px 不 1:1 照搬：正文/标签下限 11sp，10sp 只给徽标与坐标轴；
 * 数字统一经 numberStyle() 打开 tnum。颜色仍由 Text 的 color 决定。
 */
object AuiType {
    val PageTitle = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
    )
    val CardTitle = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    )
    val RowTitle = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
    )
    val Body = TextStyle(
        fontSize = 12.sp,
        lineHeight = 18.sp,
    )
    val Meta = TextStyle(
        fontSize = 11.sp,
        lineHeight = 16.sp,
    )
    val Micro = TextStyle(
        fontSize = 10.sp,
        lineHeight = 14.sp,
    )
    val Amount = TextStyle(
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.56).sp,
        fontFeatureSettings = "tnum",
    )
    val SheetAmount = TextStyle(
        fontSize = 32.sp,
        lineHeight = 38.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.64).sp,
        fontFeatureSettings = "tnum",
    )
    val Timer = TextStyle(
        fontSize = 34.sp,
        lineHeight = 40.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.68).sp,
        fontFeatureSettings = "tnum",
    )
    val Hero = TextStyle(
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight(650),
        letterSpacing = (-0.36).sp,
    )
    val Overline = TextStyle(
        fontSize = 11.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 1.6.sp,
    )
    val Button = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.28.sp,
    )
}
