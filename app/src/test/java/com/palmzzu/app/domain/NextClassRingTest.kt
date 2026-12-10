package com.palmzzu.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalTime

/**
 * 「次节课光圈」判定口径。
 *
 * 需求原文：提前 60/30/10 分钟给下一节课加圈；这节课一开始，圈就收掉，
 * 改由「正在上的课」描边接管。所以这里的关键断言是**边界**：
 * 到点那一分钟必须判给 live，而不是继续当"下一节"。
 */
class NextClassRingTest {

    private val today = "2026-12-10"

    private fun session(
        id: String,
        startUnit: Int,
        date: String? = today,
        startTime: String? = null,
    ) = Session(
        id = id,
        semesterId = 194,
        source = "eas",
        courseCode = id,
        courseName = id,
        weekIndex = 14,
        weekday = 4,
        startUnit = startUnit,
        endUnit = startUnit,
        date = date,
        startTime = startTime,
        endTime = null,
        teacherName = null,
        roomText = "材料馆 504",
        campusText = null,
        color = null,
    )

    /** 官方作息：第 3 节 10:10、第 5 节 14:00、第 7 节 16:00 */
    private val periods = DefaultPeriods.all()

    @Test
    fun `进入提前窗口的下一节课被选中`() {
        val next = session("b", startUnit = 5)   // 14:00
        val hit = NextClassRing.upcoming(
            sessions = listOf(session("a", startUnit = 3), next),
            periods = periods,
            todayIso = today,
            now = LocalTime.of(13, 30),          // 提前 30 分钟
            leadMinutes = 30,
        )
        assertEquals("b", hit?.id)
    }

    @Test
    fun `窗口之外不选中`() {
        val hit = NextClassRing.upcoming(
            sessions = listOf(session("b", startUnit = 5)),
            periods = periods,
            todayIso = today,
            now = LocalTime.of(13, 20),          // 距 14:00 还有 40 分钟
            leadMinutes = 30,
        )
        assertNull(hit)
    }

    @Test
    fun `课程开始那一分钟就让位给当前课`() {
        val hit = NextClassRing.upcoming(
            sessions = listOf(session("b", startUnit = 5)),
            periods = periods,
            todayIso = today,
            now = LocalTime.of(14, 0),
            leadMinutes = 30,
        )
        assertNull(hit)
    }

    @Test
    fun `多节都在窗口内时取最早开始的那节`() {
        val hit = NextClassRing.upcoming(
            sessions = listOf(session("c", startUnit = 7), session("b", startUnit = 5)),
            periods = periods,
            todayIso = today,
            now = LocalTime.of(13, 40),
            leadMinutes = 60,                    // 14:00 与 16:00 都在 60 分钟内？16:00 不在
        )
        assertEquals("b", hit?.id)

        val both = NextClassRing.upcoming(
            sessions = listOf(session("c", startUnit = 7), session("b", startUnit = 5)),
            periods = periods,
            todayIso = today,
            now = LocalTime.of(15, 5),
            leadMinutes = 60,                    // 16:00 与 14:00：只有 16:00 还没开始
        )
        assertEquals("c", both?.id)
    }

    @Test
    fun `不是今天的课不参与`() {
        val hit = NextClassRing.upcoming(
            sessions = listOf(session("b", startUnit = 5, date = "2026-12-11")),
            periods = periods,
            todayIso = today,
            now = LocalTime.of(13, 30),
            leadMinutes = 30,
        )
        assertNull(hit)
    }

    @Test
    fun `没有节次表时退回课程自带的开始时刻`() {
        val hit = NextClassRing.upcoming(
            sessions = listOf(session("b", startUnit = 99, startTime = "14:00")),
            periods = emptyList(),
            todayIso = today,
            now = LocalTime.of(13, 45),
            leadMinutes = 30,
        )
        assertEquals("b", hit?.id)
    }

    @Test
    fun `提前分钟为 0 视为关闭`() {
        val hit = NextClassRing.upcoming(
            sessions = listOf(session("b", startUnit = 5)),
            periods = periods,
            todayIso = today,
            now = LocalTime.of(13, 59),
            leadMinutes = 0,
        )
        assertNull(hit)
    }
}
