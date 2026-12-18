package com.palmzzu.app.data.gms

import com.palmzzu.app.domain.Course
import com.palmzzu.app.domain.GradLesson
import com.palmzzu.app.domain.Period
import com.palmzzu.app.domain.Semester
import com.palmzzu.app.domain.Session
import java.time.LocalDate

/**
 * 把研究生教务的整学期条目映射成本科课表在用的 [Session] / [Course]。
 *
 * 这样研究生课表可以直接复用 `ScheduleGrid / WeekPager`，不再单独维护一套列表 UI；
 * 周次、跨节次合并、课程详情、配色都与本科保持一致。
 *
 * 注：全校统一作息的兜底数据不在这里，已下沉到 `domain/DefaultPeriods.kt` ——
 * 课表页与空教室页都要用它，且「本科课表还没拉取」与研究生系统无关。
 */
object GmsScheduleMapper {

    /** 合成学期 ID：负值，避免与数据库里的本科教务学期冲突（约定本体在 domain） */
    const val GRAD_SEMESTER_ID = com.palmzzu.app.domain.GRAD_SEMESTER_ID

    /**
     * 一格一课 → 可进网格的 [Session]。
     *
     * 研究生接口按「一天一格」下发；同一门课连上两节时会变成两条相邻记录。
     * 这里把同一天、同一门课、同一教师/教室的连续节次合并成一个块，
     * 与本科「跨节次只画一个块」的表现一致。
     */
    fun toSessions(
        entries: List<GmsClient.WeekEntry>,
        periods: List<Period> = emptyList(),
    ): List<Session> {
        if (entries.isEmpty()) return emptyList()
        val groups = entries.groupBy {
            listOf(
                it.weekIndex,
                it.weekday,
                it.courseCode?.takeIf(String::isNotBlank) ?: it.courseName.trim(),
                it.teacher.orEmpty(),
                it.room.orEmpty(),
            )
        }
        val out = ArrayList<Session>(entries.size)
        for (group in groups.values) {
            val first = group.first()
            val key = first.courseCode?.takeIf(String::isNotBlank) ?: first.courseName.trim()
            val units = group.map { it.period }.distinct().sorted()
            for (run in consecutiveRuns(units)) {
                val start = periods.firstOrNull { it.indexNo == run.first }
                val end = periods.firstOrNull { it.indexNo == run.last }
                out += Session(
                    id = "gms:${first.weekIndex}:${first.weekday}:${run.first}-${run.last}:$key",
                    semesterId = GRAD_SEMESTER_ID,
                    source = GmsScheduleSource.SOURCE,
                    courseCode = key,
                    courseName = first.courseName,
                    weekIndex = first.weekIndex,
                    weekday = first.weekday,
                    startUnit = run.first,
                    endUnit = run.last,
                    date = null,
                    startTime = start?.startText,
                    endTime = end?.endText,
                    teacherName = first.teacher,
                    roomText = first.room,
                    campusText = null,
                    color = null,
                )
            }
        }
        return out.sortedWith(compareBy({ it.weekIndex }, { it.weekday }, { it.startUnit }))
    }

    /** 把同一门课的多个时段聚成 [Course]（课程详情、配色、总览都用它）。 */
    fun toCourses(sessions: List<Session>): List<Course> =
        sessions.groupBy { it.courseCode }
            .map { (key, list) ->
                val first = list.first()
                Course(
                    key = "gms:$key",
                    semesterId = GRAD_SEMESTER_ID,
                    code = key,
                    nameZh = first.courseName,
                    credits = 0.0,
                    openDepartment = null,
                    teachers = list.mapNotNull { it.teacherName }.distinct(),
                    sessions = list,
                )
            }
            .sortedBy { it.nameZh }

    /**
     * 研究生学期：周次来自整学期课表。
     *
     * 第 1 周周一的来源按可信度排序：
     * 1. [anchoredMonday] —— 已落库/用户手动校正过的锚点（最可信，直接采用）；
     * 2. 由「本周课表」反推的当前周（[anchoredWeek] 或现场反推），再用
     *    [GmsWeekAlign.weekOneMonday] 倒推。
     *
     * 两者都没有时 [Semester.startDate] 为 null —— 网格仍能显示，只是表头不显示日期。
     */
    fun toSemester(
        term: GmsClient.TermDto,
        entries: List<GmsClient.WeekEntry>,
        current: List<GradLesson>,
        today: LocalDate,
        anchoredMonday: LocalDate? = null,
        anchoredWeek: Int? = null,
    ): Semester {
        val weeks = entries.map { it.weekIndex }.distinct().sorted()
        val first = weeks.firstOrNull() ?: 1
        val last = weeks.lastOrNull() ?: first
        // 只有唯一解才拿来倒推开学日：多周同样说得通时宁可不显示日期，也不整表错位。
        val currentWeek = anchoredWeek ?: GmsWeekAlign.guess(entries, current).anchoredWeekOrNull()
        return Semester(
            id = GRAD_SEMESTER_ID,
            nameZh = term.text.ifBlank { "研究生课表" },
            schoolYear = "",
            startDate = anchoredMonday ?: currentWeek?.let { GmsWeekAlign.weekOneMonday(today, it) },
            endDate = null,
            weekStartOnSunday = false,
            weekIndices = (first..last).toList(),
            isCurrent = true,
        )
    }

    /** 连续节次合并：`[1,2,3,5,6]` → `[1..3, 5..6]` */
    private fun consecutiveRuns(units: List<Int>): List<IntRange> {
        if (units.isEmpty()) return emptyList()
        val out = ArrayList<IntRange>()
        var start = units.first()
        var prev = start
        for (unit in units.drop(1)) {
            if (unit == prev + 1) {
                prev = unit
            } else {
                out += start..prev
                start = unit
                prev = unit
            }
        }
        out += start..prev
        return out
    }

    /**
     * 「当前第几周 + 是否唯一解」—— 课表页只需要结论，不必认识 GmsWeekAlign.Guess。
     * 转发到 [GmsWeekAlign]（算法本体仍在那边），这样 ui 只经 mapper 一个门面。
     */
    fun currentWeekGuess(
        termEntries: List<GmsClient.WeekEntry>,
        currentWeekEntries: List<GradLesson>,
    ): Pair<Int?, Boolean> = GmsWeekAlign.currentWeekGuess(termEntries, currentWeekEntries)
}
