package com.palmzzu.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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

private enum class AuiCourseTone {
    PRIMARY,
    SECONDARY,
    TERTIARY,
    PRIMARY_CONTAINER,
    SECONDARY_CONTAINER,
    TERTIARY_CONTAINER,
}

/**
 * 课程块配色：6 组主题派生色，按课程代码稳定取色。
 *
 * 不写死 HSL；浅色用低透明主色/容器，深色提高 alpha 并改用 onX 内容色，
 * 保证课程块在任意预设与深浅模式下都有对比。
 */
object AuiCoursePalette {
    @Composable
    fun colors(code: String, dark: Boolean): AuiCourseColors {
        val scheme = MaterialTheme.colorScheme
        val tone = AuiCourseTone.entries[
            ((code.hashCode() % AuiCourseTone.entries.size) + AuiCourseTone.entries.size) %
                AuiCourseTone.entries.size
        ]
        val tint = if (dark) 0.26f else 0.14f
        val containerAlpha = if (dark) 0.55f else 0.72f
        return when (tone) {
            AuiCourseTone.PRIMARY -> AuiCourseColors(
                background = scheme.primary.copy(alpha = tint),
                content = scheme.primary,
            )
            AuiCourseTone.SECONDARY -> AuiCourseColors(
                background = scheme.secondary.copy(alpha = tint),
                content = scheme.secondary,
            )
            AuiCourseTone.TERTIARY -> AuiCourseColors(
                background = scheme.tertiary.copy(alpha = tint),
                content = scheme.tertiary,
            )
            AuiCourseTone.PRIMARY_CONTAINER -> AuiCourseColors(
                background = scheme.primaryContainer.copy(alpha = containerAlpha),
                content = scheme.onPrimaryContainer,
            )
            AuiCourseTone.SECONDARY_CONTAINER -> AuiCourseColors(
                background = scheme.secondaryContainer.copy(alpha = containerAlpha),
                content = scheme.onSecondaryContainer,
            )
            AuiCourseTone.TERTIARY_CONTAINER -> AuiCourseColors(
                background = scheme.tertiaryContainer.copy(alpha = containerAlpha),
                content = scheme.onTertiaryContainer,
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
