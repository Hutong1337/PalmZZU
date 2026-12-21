package com.palmzzu.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * 考试块专用多色盘：与课程块错开取色方式，保证同一学期几场考试一眼可分。
 *
 * 颜色序号由 domain/`examColorIndexes` 按日期/时间/科目稳定分配，
 * 浅色用粉彩块 + 深字、深色用深彩块 + 浅字，口径与 [AuiCoursePalette] 一致。
 * 不受「课程配色=单色」影响（否则考试之间无法用颜色区分）。
 */
object AuiExamPalette {
    /**
     * 色相错开：相邻序号跨色环取色（红 → 蓝 → 绿 → 橙 → 紫 …），
     * 保证按顺序分配到的同一天考试颜色差异明显。
     */
    private val HUES = listOf(0f, 205f, 140f, 28f, 270f, 55f, 175f, 320f, 95f, 235f)

    @Composable
    fun colors(index: Int, dark: Boolean): AuiCourseColors {
        val hue = HUES[((index % HUES.size) + HUES.size) % HUES.size]
        return if (dark) {
            AuiCourseColors(
                background = Color.hsl(hue, 0.42f, 0.29f),
                content = Color(0xFFF1EDF4),
            )
        } else {
            AuiCourseColors(
                background = Color.hsl(hue, 0.62f, 0.87f),
                content = Color(0xFF1C1B1F),
            )
        }
    }
}
