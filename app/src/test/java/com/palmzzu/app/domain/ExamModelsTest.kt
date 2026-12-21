package com.palmzzu.app.domain

import com.palmzzu.app.core.WeekStartDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ExamModelsTest {

    private fun exam(
        id: String,
        date: String = "2027-01-04",
        start: Int = 1430,
        end: Int = 1630,
        name: String = "科目$id",
    ) = ExamItem(
        id = id,
        semesterId = 194,
        courseCode = "C$id",
        courseName = name,
        date = date,
        startTime = start,
        endTime = end,
        weekday = examWeekdayOf(date) ?: 1,
        place = "主校区 北1 北1_109",
        examType = "期末",
    )

    @Test
    fun `HHmm 校验与格式化`() {
        assertTrue(isValidExamHhmm(0))
        assertTrue(isValidExamHhmm(2359))
        assertTrue(isValidExamHhmm(1430))
        assertTrue(!isValidExamHhmm(2400))
        assertTrue(!isValidExamHhmm(1460))
        assertEquals("09:00", examHhmmText(900))
        assertEquals("14:30", examHhmmText(1430))
        assertEquals("21:00", examHhmmText(2100))
    }

    @Test
    fun `考试时间按与节次重叠映射 与真机样例一致`() {
        assertEquals(2..3, examPeriodRange(900, 1100, DefaultPeriods.all()))
        assertEquals(5..7, examPeriodRange(1430, 1630, DefaultPeriods.all()))
        assertEquals(9..10, examPeriodRange(1930, 2100, DefaultPeriods.all()))
        // 节次表为空时走全校兜底作息
        assertEquals(5..7, examPeriodRange(1430, 1630, emptyList()))
    }

    @Test
    fun `时间不合法或完全落在节次外也不丢考试`() {
        assertEquals(1..1, examPeriodRange(2500, 2600, DefaultPeriods.all()))
        assertEquals(1..1, examPeriodRange(1700, 1700, DefaultPeriods.all()))
        val range = examPeriodRange(2230, 2300, DefaultPeriods.all())
        assertTrue("无重叠时应夹到最近单节", range.first == range.last && range.first in 1..10)
        val early = examPeriodRange(700, 730, DefaultPeriods.all())
        assertTrue(early.first == early.last && early.first in 1..10)
    }

    @Test
    fun `跨教学周边界 第19周考试仍能算出周次`() {
        val start = LocalDate.parse("2026-09-07") // 周一
        assertEquals(18, examWeekIndex("2027-01-04", null, WeekStartDay.MONDAY, start))
        assertEquals(19, examWeekIndex("2027-01-11", null, WeekStartDay.MONDAY, start))
        assertNull(examWeekIndex("2026-09-06", null, WeekStartDay.MONDAY, start))
        assertNull(examWeekIndex("not-a-date", null, WeekStartDay.MONDAY, start))
        assertNull(examWeekIndex("2027-01-04", null, WeekStartDay.MONDAY, null))
    }

    @Test
    fun `考试周次列表去重升序`() {
        val exams = listOf(
            exam("1", date = "2027-01-04"),
            exam("2", date = "2027-01-11"),
            exam("3", date = "2027-01-12"),
        )
        assertEquals(
            listOf(18, 19),
            examWeeksOf(exams, null, WeekStartDay.MONDAY, LocalDate.parse("2026-09-07")),
        )
        assertEquals(emptyList<Int>(), examWeeksOf(emptyList(), null, WeekStartDay.MONDAY, LocalDate.parse("2026-09-07")))
    }

    @Test
    fun `同一天多场考试颜色互不相同 排序稳定`() {
        val exams = listOf(
            exam("b", date = "2027-01-04", start = 1430, end = 1630, name = "乙"),
            exam("a", date = "2027-01-04", start = 900, end = 1100, name = "甲"),
            exam("c", date = "2027-01-04", start = 1930, end = 2100, name = "丙"),
            exam("d", date = "2027-01-05", start = 900, end = 1100, name = "丁"),
        )
        val colors = examColorIndexes(exams)
        assertEquals(3, setOf(colors["a"], colors["b"], colors["c"]).size)
        assertNotNull(colors["d"])
        assertEquals(colors, examColorIndexes(exams.reversed()))
    }

    @Test
    fun `考试转成只读网格条目 复用节次与颜色`() {
        val item = exam("1001")
        val sessions = listOf(item).toScheduleSessions(
            weekOneStart = null,
            startDay = WeekStartDay.MONDAY,
            semesterStart = LocalDate.parse("2026-09-07"),
            periods = DefaultPeriods.all(),
        )
        val s = sessions.single()
        assertEquals(SOURCE_EXAM, s.source)
        assertEquals("exam:1001", s.id)
        assertEquals("exam:1001", s.courseCode)
        assertEquals(18, s.weekIndex)
        assertEquals(1, s.weekday) // 2027-01-04 周一
        assertEquals(5, s.startUnit)
        assertEquals(7, s.endUnit)
        assertEquals("14:30", s.startTime)
        assertEquals("16:30", s.endTime)
        assertEquals("主校区 北1 北1_109", s.roomText)
    }

    @Test
    fun `考试与课程重叠时考试优先显示 不丢课程数据`() {
        val course = Session(
            id = "eas-1", semesterId = 194, source = SOURCE_EAS,
            courseCode = "C1", courseName = "课程", weekIndex = 17, weekday = 1,
            startUnit = 5, endUnit = 6, date = null, startTime = null, endTime = null,
            teacherName = null, roomText = "北1_101", campusText = null, color = null,
        )
        val examSession = exam("1001").toScheduleSession(17, DefaultPeriods.all(), 2)
        val blocks = scheduleBlocks(listOf(course, examSession))
        // 5–6 节：课程 + 考试重叠；7 节：只有考试（按占用集合切段）
        val conflict = blocks.first { it.startUnit == 5 && it.endUnit == 6 }
        assertTrue(conflict.isConflict)
        assertNotNull(conflict.examSession)
        assertEquals(SOURCE_EXAM, conflict.displaySession.source)
        assertTrue("考试优先时不应只显示冲突占位", !conflict.showPlaceholder)
        assertEquals(2, conflict.sessions.size)
        val examOnly = blocks.first { it.startUnit == 7 && it.endUnit == 7 }
        assertTrue(!examOnly.isConflict)
        assertEquals(SOURCE_EXAM, examOnly.displaySession.source)
    }
}
