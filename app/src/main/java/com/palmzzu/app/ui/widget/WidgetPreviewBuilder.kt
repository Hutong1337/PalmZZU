package com.palmzzu.app.ui.widget

import android.content.Context
import android.widget.RemoteViews
import com.palmzzu.app.domain.UiPrefs
import com.palmzzu.app.ui.nav.AppRoutes
import java.time.LocalDate

/**
 * 设置页「添加到桌面」的预览构建（W1）。
 *
 * 「一周课表」没有独立的 `*_preview.xml`（它的 previewLayout 就是真实布局骨架，
 * 列和格子是运行时 addView 的，直接 inflate 只剩一个空壳），所以这里用**虚构样例课表**
 * 走 [WeekClassesWidget.build] 同一套真实 RemoteViews 渲染，得到一张信息完整、
 * 与桌面组件同配色（跟随当前主题）的预览。样例全是虚构课名/教室，不含个人信息。
 */
object WidgetPreviewBuilder {

    /** 周课表 4×5 的样例画布（与 `week_classes_widget_info.xml` 的实测声明一致） */
    const val WEEK_PREVIEW_WIDTH_DP = 342
    const val WEEK_PREVIEW_HEIGHT_DP = 443

    fun weekPreview(context: Context, prefs: UiPrefs): RemoteViews {
        val sample = mapOf(
            1 to listOf(
                course("高等数学A", "南2 206", 1, 2, 8 * 60, 9 * 60 + 40),
                course("大学英语", "北1 305", 3, 4, 10 * 60 + 10, 11 * 60 + 50),
            ),
            2 to listOf(
                course("大学物理", "南3 101", 1, 2, 8 * 60, 9 * 60 + 40),
            ),
            3 to listOf(
                course("程序设计基础", "南3 202", 3, 4, 10 * 60 + 10, 11 * 60 + 50),
                course("体育", "东操场", 5, 6, 14 * 60, 15 * 60 + 40),
            ),
            4 to listOf(
                course("编译原理", "南4 103", 3, 4, 10 * 60 + 10, 11 * 60 + 50),
            ),
            5 to listOf(
                course("线性代数", "南1 302", 3, 4, 10 * 60 + 10, 11 * 60 + 50),
            ),
        )
        val plan = WidgetSchedule.weekPlan(
            hasSchedule = true,
            week = 8,
            coursesByDay = sample,
            today = LocalDate.of(2026, 11, 4),
            showWeekendStrip = true,
        )
        return WeekClassesWidget.build(
            context = context,
            plan = plan,
            colors = WidgetStyle.colors(context, prefs),
            dark = WidgetStyle.isDark(context, prefs),
            click = Widgets.openApp(context, AppRoutes.SCHEDULE),
            widthDp = WEEK_PREVIEW_WIDTH_DP,
            heightDp = WEEK_PREVIEW_HEIGHT_DP,
        )
    }

    private fun course(
        name: String,
        place: String,
        startUnit: Int,
        endUnit: Int,
        startMin: Int,
        endMin: Int,
    ): WidgetCourse = WidgetCourse(
        code = name,
        name = name,
        place = place,
        startMin = startMin,
        endMin = endMin,
        startUnit = startUnit,
        endUnit = endUnit,
        timeAsPeriod = false,
        hidePlace = false,
        hideTime = false,
    )
}
