package com.palmzzu.app.domain.todo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TodoReminderPlannerTest {

    private fun task(
        id: String,
        isGoal: Boolean = false,
        parentGoalId: String? = null,
        stepOrder: Int = 0,
        dueAt: Long? = null,
        hasTime: Boolean = false,
        remindAt: Long? = null,
        doneAt: Long? = null,
    ) = TodoTask(
        id = id,
        kind = if (isGoal || parentGoalId != null) TodoKind.STUDY.dbValue else TodoKind.LIFE.dbValue,
        title = id,
        isGoal = isGoal,
        parentGoalId = parentGoalId,
        stepOrder = stepOrder,
        dueAt = dueAt,
        hasTime = hasTime,
        remindAt = remindAt,
        doneAt = doneAt,
        createdAt = 1L,
        updatedAt = 1L,
    )

    @Test
    fun next_picksEarliestFutureReminderAmongAvailableTasks() {
        val tasks = listOf(
            task("early", dueAt = 2_000, remindAt = 1_500),
            task("late", dueAt = 5_000, remindAt = 4_500),
        )
        val plan = TodoReminderPlanner.next(tasks, now = 1_000)
        assertEquals("early", plan?.taskId)
        assertEquals(1_500L, plan?.remindAt)
        assertEquals(2_000L, plan?.dueAt)
    }

    @Test
    fun next_ignoresLockedStepReminderEvenIfEarlier() {
        val goal = task("g", isGoal = true)
        val first = task(
            "s1",
            parentGoalId = "g",
            stepOrder = 1,
            dueAt = 8_000,
            remindAt = 7_000,
        )
        val second = task(
            "s2",
            parentGoalId = "g",
            stepOrder = 2,
            dueAt = 4_000,
            remindAt = 3_000,
        )
        val life = task("life", dueAt = 10_000, remindAt = 9_500)
        val tasks = listOf(goal, first, second, life)

        val plan = TodoReminderPlanner.next(tasks, now = 1_000)
        assertEquals("s1", plan?.taskId)

        assertNull("被前面的步骤挡住时不应排 s2", TodoReminderPlanner.planFor(tasks, "s2", now = 1_000))
        assertEquals("s1", TodoReminderPlanner.planFor(tasks, "s1", now = 1_000)?.taskId)
    }

    @Test
    fun next_skipsPastCompletedAndNoReminderTasks() {
        val tasks = listOf(
            task("past", dueAt = 500, remindAt = 100),
            task("done", dueAt = 5_000, remindAt = 2_000, doneAt = 1_500),
            task("noReminder", dueAt = 1_000),
            task("goal", isGoal = true, remindAt = 1_000),
            task("future", dueAt = 9_000, remindAt = 8_500),
        )
        assertEquals("future", TodoReminderPlanner.next(tasks, now = 1_000)?.taskId)
    }

    @Test
    fun next_returnsNullWhenNothingLeft() {
        val tasks = listOf(
            task("past", dueAt = 500, remindAt = 100),
            task("done", dueAt = 5_000, remindAt = 2_000, doneAt = 1_500),
        )
        assertNull(TodoReminderPlanner.next(tasks, now = 1_000))
        assertNull(TodoReminderPlanner.next(emptyList(), now = 1_000))
    }
}