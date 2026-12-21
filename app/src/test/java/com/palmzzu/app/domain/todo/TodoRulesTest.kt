package com.palmzzu.app.domain.todo

import com.palmzzu.app.domain.TodoDateFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class TodoRulesTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun at(date: LocalDate, hour: Int = 0, minute: Int = 0): Long =
        date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun task(
        id: String,
        title: String = id,
        kind: TodoKind = TodoKind.LIFE,
        isGoal: Boolean = false,
        parentGoalId: String? = null,
        stepOrder: Int = 0,
        sortOrder: Int = 0,
        showOnHome: Boolean = true,
        pinnedNext: Boolean = false,
        dueAt: Long? = null,
        hasTime: Boolean = false,
        remindAt: Long? = null,
        repeat: TodoRepeat = TodoRepeat.NONE,
        doneAt: Long? = null,
        createdAt: Long = 0L,
    ) = TodoTask(
        id = id,
        kind = if (isGoal) TodoKind.STUDY.dbValue else kind.dbValue,
        title = title,
        isGoal = isGoal,
        parentGoalId = parentGoalId,
        stepOrder = stepOrder,
        sortOrder = sortOrder,
        showOnHome = showOnHome,
        pinnedNext = pinnedNext,
        dueAt = dueAt,
        hasTime = hasTime,
        remindAt = remindAt,
        repeatRule = repeat.dbValue,
        seriesId = id,
        doneAt = doneAt,
        createdAt = createdAt,
        updatedAt = createdAt,
    )

    @Test
    fun defaultReminder_withTime_isTenMinutesEarlier() {
        val due = at(LocalDate.of(2026, 12, 20), 14, 30)
        val remind = TodoRules.defaultReminderAt(due, hasTime = true, zone = zone)
        assertEquals(at(LocalDate.of(2026, 12, 20), 14, 20), remind)
    }

    @Test
    fun defaultReminder_dateOnly_isEightInTheMorning() {
        val due = at(LocalDate.of(2026, 12, 20))
        val remind = TodoRules.defaultReminderAt(due, hasTime = false, zone = zone)
        assertEquals(at(LocalDate.of(2026, 12, 20), 8, 0), remind)
    }

    @Test
    fun defaultReminder_withoutDue_isNull() {
        assertNull(TodoRules.defaultReminderAt(null, hasTime = true, zone = zone))
    }

    @Test
    fun availableTasks_onlyUnlocksFirstUnfinishedStep() {
        val goal = task("g", isGoal = true)
        val s1 = task("s1", kind = TodoKind.STUDY, parentGoalId = "g", stepOrder = 1, doneAt = 100)
        val s2 = task("s2", kind = TodoKind.STUDY, parentGoalId = "g", stepOrder = 2)
        val s3 = task("s3", kind = TodoKind.STUDY, parentGoalId = "g", stepOrder = 3)
        val life = task("life")
        val done = task("done", doneAt = 200)
        val tasks = listOf(s3, s2, s1, goal, life, done)

        val available = TodoRules.availableTasks(tasks).map { it.id }.toSet()

        assertTrue("s2" in available)
        assertTrue("life" in available)
        assertFalse("s3" in available)
        assertFalse("g" in available)
        assertFalse("s1" in available)
        assertFalse("done" in available)
    }

    @Test
    fun availableTasks_usesStepOrderNotInputOrder() {
        val goal = task("g", isGoal = true)
        val later = task("later", kind = TodoKind.STUDY, parentGoalId = "g", stepOrder = 5)
        val first = task("first", kind = TodoKind.STUDY, parentGoalId = "g", stepOrder = 2)
        val available = TodoRules.availableTasks(listOf(later, first, goal)).map { it.id }
        assertEquals(listOf("first"), available)
    }

    @Test
    fun nextActions_sortsByDueThenCreatedAndLimitsToThree() {
        val dueLater = task("dueLater", dueAt = 2_000, createdAt = 1)
        val dueEarlier = task("dueEarlier", dueAt = 1_000, createdAt = 9)
        val noDue = task("noDue", createdAt = 0)
        val noDueOld = task("noDueOld", createdAt = -5)
        val dueTie = task("dueTie", dueAt = 1_000, createdAt = 0)
        val locked = task(
            "locked",
            kind = TodoKind.STUDY,
            parentGoalId = "g",
            stepOrder = 2,
            dueAt = 10,
        )
        val goal = task("g", isGoal = true)
        val firstStep = task(
            "s1",
            kind = TodoKind.STUDY,
            parentGoalId = "g",
            stepOrder = 1,
            dueAt = 5_000,
        )

        val top = TodoRules.nextActions(
            listOf(noDue, dueLater, dueEarlier, noDueOld, dueTie, locked, goal, firstStep),
            limit = 3,
        ).map { it.id }

        assertEquals(listOf("dueTie", "dueEarlier", "dueLater"), top)
    }

    @Test
    fun nextDueAt_dailyDateOnly_movesToTomorrow() {
        val today = LocalDate.of(2026, 12, 19)
        val due = at(today)
        val next = TodoRules.nextDueAt(due, hasTime = false, repeat = TodoRepeat.DAILY, now = at(today, 10), zone = zone)
        assertEquals(at(today.plusDays(1)), next)
    }

    @Test
    fun nextDueAt_weeklyWithTime_keepsSameWeekdayAndTime() {
        val wednesday = LocalDate.of(2026, 12, 16)
        val due = at(wednesday, 9, 0)
        val next = TodoRules.nextDueAt(due, hasTime = true, repeat = TodoRepeat.WEEKLY, now = at(wednesday, 10), zone = zone)
        assertEquals(at(wednesday.plusWeeks(1), 9, 0), next)
    }

    @Test
    fun nextDueAt_monthlyFromMonthEnd_keepsOriginalAnchorDay() {
        val jan31 = LocalDate.of(2027, 1, 31)
        val due = at(jan31)
        val feb = TodoRules.nextDueAt(due, hasTime = false, repeat = TodoRepeat.MONTHLY, now = at(jan31, 12), zone = zone)
        assertEquals(at(LocalDate.of(2027, 2, 28)), feb)

        val march = TodoRules.nextDueAt(
            due,
            hasTime = false,
            repeat = TodoRepeat.MONTHLY,
            now = at(LocalDate.of(2027, 2, 28), 12),
            zone = zone,
        )
        assertEquals(at(LocalDate.of(2027, 3, 31)), march)
    }

    @Test
    fun nextDueAt_overdueDaily_skipsMissedDaysInsteadOfGeneratingCatchUps() {
        val due = at(LocalDate.of(2026, 11, 1), 9, 0)
        val next = TodoRules.nextDueAt(
            due,
            hasTime = true,
            repeat = TodoRepeat.DAILY,
            now = at(LocalDate.of(2026, 12, 19), 10, 0),
            zone = zone,
        )
        assertEquals(at(LocalDate.of(2026, 12, 20), 9, 0), next)
    }

    @Test
    fun nextDueAt_none_returnsOriginal() {
        val due = 123_456L
        assertEquals(due, TodoRules.nextDueAt(due, hasTime = true, repeat = TodoRepeat.NONE, now = 9_999_999L, zone = zone))
    }

    @Test
    fun nextRemindAt_followsWhetherReminderWasEnabled() {
        val nextDue = at(LocalDate.of(2026, 12, 21), 9, 0)
        val remindOn = task("a", remindAt = 1L)
        val remindOff = task("b", remindAt = null)

        assertEquals(
            at(LocalDate.of(2026, 12, 21), 8, 50),
            TodoRules.nextRemindAt(remindOn, nextDue, nextHasTime = true, zone = zone),
        )
        assertNull(TodoRules.nextRemindAt(remindOff, nextDue, nextHasTime = true, zone = zone))
    }

    @Test
    fun combineDateTime_roundTripsLocalDateAndTime() {
        val date = LocalDate.of(2026, 12, 20)
        val ms = TodoRules.combineDateTime(date, 9, 5, zone)
        assertEquals(date, TodoRules.localDateOf(ms, zone))
        assertEquals(9 to 5, TodoRules.localTimeOf(ms, zone))
    }

    @Test
    fun isStepUnlocked_requiresAllEarlierStepsDone() {
        val s1 = task("s1", kind = TodoKind.STUDY, parentGoalId = "g", stepOrder = 1, doneAt = 1)
        val s2 = task("s2", kind = TodoKind.STUDY, parentGoalId = "g", stepOrder = 2)
        val s3 = task("s3", kind = TodoKind.STUDY, parentGoalId = "g", stepOrder = 3)
        assertTrue(TodoRules.isStepUnlocked(s2, listOf(s3, s2, s1)))
        assertFalse(TodoRules.isStepUnlocked(s3, listOf(s3, s2, s1)))
    }

    @Test
    fun dueLabel_marksOverdueAndDateOnlyUsesDayBoundary() {
        val now = at(LocalDate.of(2026, 12, 19), 7, 0)
        val yesterdayDateOnly = task("a", dueAt = at(LocalDate.of(2026, 12, 18)))
        val todayDateOnly = task("b", dueAt = at(LocalDate.of(2026, 12, 19)))
        val todayTimed = task("c", dueAt = at(LocalDate.of(2026, 12, 19), 8, 0), hasTime = true)

        assertEquals("已逾期 · 昨天", TodoRules.dueLabel(yesterdayDateOnly, now, zone))
        assertEquals("今天", TodoRules.dueLabel(todayDateOnly, now, zone))
        assertEquals("今天 08:00", TodoRules.dueLabel(todayTimed, now, zone))
        assertEquals(LocalTime.of(8, 0), TodoRules.localTimeOf(todayTimed.dueAt!!, zone).let { LocalTime.of(it.first, it.second) })
    }

    @Test
    fun savedDateLabel_formatsCreatedAtAsTwoDigitYearMonthDay() {
        val savedAt = at(LocalDate.of(2026, 12, 20), 23, 59)
        assertEquals("26/12/20", TodoRules.savedDateLabel(savedAt, zone))
        assertEquals("26/01/05", TodoRules.savedDateLabel(at(LocalDate.of(2026, 1, 5), 0, 1), zone))
    }

    @Test
    fun savedDateLabel_missingCreatedAt_isNull() {
        assertNull(TodoRules.savedDateLabel(0L, zone))
        assertNull(TodoRules.savedDateLabel(-1L, zone))
    }

    @Test
    fun savedDateLabel_monthDay_keepsTwoDigitPadding() {
        val dec20 = at(LocalDate.of(2026, 12, 20), 23, 59)
        val jan5 = at(LocalDate.of(2026, 1, 5), 0, 1)
        assertEquals("12/20", TodoRules.savedDateLabel(dec20, zone, TodoDateFormat.MONTH_DAY))
        assertEquals("01/05", TodoRules.savedDateLabel(jan5, zone, TodoDateFormat.MONTH_DAY))
        assertEquals("26/12/20", TodoRules.savedDateLabel(dec20, zone, TodoDateFormat.YEAR_MONTH_DAY))
        assertNull(TodoRules.savedDateLabel(0L, zone, TodoDateFormat.MONTH_DAY))
    }

    @Test
    fun customSortOrderOverridesDefaultDueSorting() {
        val late = task("late", sortOrder = 1, dueAt = 9_000)
        val early = task("early", sortOrder = 2, dueAt = 1_000)
        val unsorted = task("new", sortOrder = 0, dueAt = 0)
        val ordered = TodoRules.orderedAvailable(listOf(unsorted, early, late)).map { it.id }
        assertEquals(listOf("late", "early", "new"), ordered)
    }

    @Test
    fun moveTaskToSection_reordersWithinAndAcrossSections() {
        val tasks = listOf(
            task("a", dueAt = 1),
            task("b", dueAt = 2),
            task("c", dueAt = 3),
            task("d", dueAt = 4),
            task("e", dueAt = 5),
        )
        // 现在先做区内：c 拖到最前
        val nowMoved = TodoRules.moveTaskToSection(tasks, "c", toNow = true, targetIndex = 0, limit = 3)!!
        assertEquals(listOf("c", "a", "b"), TodoRules.nowActions(nowMoved, 3).map { it.id })
        assertEquals(listOf("d", "e"), TodoRules.restActions(nowMoved, 3).map { it.id })

        // 跨区：把现在先做里的 a 拖进接下来首位；现在先做由 d 自动补足
        val toRest = TodoRules.moveTaskToSection(nowMoved, "a", toNow = false, targetIndex = 0, limit = 3)!!
        assertEquals(listOf("c", "b", "d"), TodoRules.nowActions(toRest, 3).map { it.id })
        assertEquals(listOf("a", "e"), TodoRules.restActions(toRest, 3).map { it.id })
        assertTrue(toRest.first { it.id == "a" }.pinnedNext)

        // 跨区：把接下来里的 e 拖进现在先做最前；c 顺延到接下来最前
        val toNow = TodoRules.moveTaskToSection(tasks, "e", toNow = true, targetIndex = 0, limit = 3)!!
        assertEquals(listOf("e", "a", "b"), TodoRules.nowActions(toNow, 3).map { it.id })
        assertEquals(listOf("c", "d"), TodoRules.restActions(toNow, 3).map { it.id })
        assertFalse(toNow.first { it.id == "e" }.pinnedNext)

        // 接下来区内：e 拖到 d 后面
        val restMoved = TodoRules.moveTaskToSection(tasks, "e", toNow = false, targetIndex = 1, limit = 3)!!
        assertEquals(listOf("a", "b", "c"), TodoRules.nowActions(restMoved, 3).map { it.id })
        assertEquals(listOf("d", "e"), TodoRules.restActions(restMoved, 3).map { it.id })

        assertNull(TodoRules.moveTaskToSection(tasks, "missing", toNow = true, targetIndex = 0, limit = 3))
    }

    @Test
    fun markTaskNow_movesRestTaskToFrontAndRejectsAlreadyNow() {
        val tasks = listOf(
            task("a", dueAt = 1),
            task("b", dueAt = 2),
            task("c", dueAt = 3),
            task("d", dueAt = 4),
        )
        val updated = TodoRules.markTaskNow(tasks, "d", limit = 2)!!
        assertEquals(listOf("d", "a"), TodoRules.nowActions(updated, 2).map { it.id })
        assertEquals(listOf("b", "c"), TodoRules.restActions(updated, 2).map { it.id })
        assertNull("已在现在先做返回 null", TodoRules.markTaskNow(tasks, "a", limit = 2))
        assertNull(TodoRules.markTaskNow(tasks, "missing", limit = 2))
    }

    @Test
    fun homeNowActions_filtersHiddenAndExplicitNextTasksKeepsOrder() {
        val tasks = listOf(
            task("a", sortOrder = 1, showOnHome = false),
            task("b", sortOrder = 2),
            task("c", sortOrder = 3, showOnHome = false),
            task("d", sortOrder = 4, pinnedNext = true),
            task("e", sortOrder = 5),
        )
        assertEquals(listOf("b", "e"), TodoRules.homeNowActions(tasks, limit = 3).map { it.id })
    }

    @Test
    fun markTaskNext_movesNowTaskToFrontOfRest() {
        val tasks = listOf(
            task("a", dueAt = 1),
            task("b", dueAt = 2),
            task("c", dueAt = 3),
            task("d", dueAt = 4),
            task("e", dueAt = 5),
        )
        val updated = TodoRules.markTaskNext(tasks, "b", limit = 3)!!
        assertEquals(listOf("a", "c", "d"), TodoRules.nowActions(updated, 3).map { it.id })
        assertEquals(listOf("b", "e"), TodoRules.restActions(updated, 3).map { it.id })

        assertNull("本来就在接下来", TodoRules.markTaskNext(tasks, "e", limit = 3))
    }

    @Test
    fun markTaskNext_whenTotalNotOverLimit_allowsNowBelowLimit() {
        val tasks = listOf(
            task("a", dueAt = 1),
            task("b", dueAt = 2),
            task("c", dueAt = 3),
        )
        val updated = TodoRules.markTaskNext(tasks, "b", limit = 3)!!
        assertEquals(listOf("a", "c"), TodoRules.nowActions(updated, 3).map { it.id })
        assertEquals(listOf("b"), TodoRules.restActions(updated, 3).map { it.id })
        assertTrue(updated.first { it.id == "b" }.pinnedNext)

        // 显式下一项就绪后可再标回现在先做
        val back = TodoRules.markTaskNow(updated, "b", limit = 3)!!
        assertEquals(listOf("b", "a", "c"), TodoRules.nowActions(back, 3).map { it.id })
        assertTrue(TodoRules.restActions(back, 3).isEmpty())
    }
}