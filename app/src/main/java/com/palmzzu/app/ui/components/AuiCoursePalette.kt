package com.palmzzu.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.palmzzu.app.ui.theme.PalmZZUTheme

data class AuiCourseColors(
    val background: Color,
    val content: Color,
)

/**
 * 课程块配色：按课程代码稳定取色，写死深/浅两套，不跟随主题强调色。
 *
 * 沿用 1.1.x 的 HSL 规则：浅色 hsl(hue, 0.55, 0.88) 的粉彩块 + 深字，
 * 深色 hsl(hue, 0.35, 0.26) 的深彩块 + 浅字。换主题只影响页面底色，
 * 课块颜色恒定，相邻课程更容易分辨。
 */
object AuiCoursePalette {
    @Composable
    fun colors(code: String, dark: Boolean): AuiCourseColors {
        val hue = (((code.hashCode() % 360) + 360) % 360).toFloat()
        return if (dark) {
            AuiCourseColors(
                background = Color.hsl(hue, 0.35f, 0.26f),
                content = Color(0xFFF1EDF4),
            )
        } else {
            AuiCourseColors(
                background = Color.hsl(hue, 0.55f, 0.88f),
                content = Color(0xFF1C1B1F),
            )
        }
    }
}

@Preview(name = "AuiCoursePalette · 浅色", showBackground = true)
@Composable
private fun AuiCoursePalettePreview() {
    PalmZZUTheme {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("高等数学 A(I)", "大学物理", "程序设计", "数据结构", "英语", "体育").forEach { name ->
                val colors = AuiCoursePalette.colors(name, dark = false)
                Text(
                    text = name,
                    color = colors.content,
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(colors.background)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
        }
    }
}
