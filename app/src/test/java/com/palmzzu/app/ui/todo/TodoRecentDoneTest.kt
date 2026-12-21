package com.palmzzu.app.ui.todo

import com.palmzzu.app.domain.todo.TodoTask
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TodoRecentDoneTest {

    private fun task(id: String, title: String = id, doneAt: Long? = null) = TodoTask(
        id = id,
        title = title,
        doneAt = doneAt,
    )

    @Test
    fun merge_keepsCompletedRowAtOriginalPosition() {
        val base = listOf(task("a"), task("c"))
        val recent = listOf(
            TodoRecentDone(
                task = task("b", doneAt = 100L),
                section = TodoRecentSection.TOP,
                position = 1,
            ),
        )

        val rows = mergeTodoRows(base, recent, TodoRecentSection.TOP, limit = 3)

        assertEquals(listOf("a", "b", "c"), rows.map { it.task.id })
        assertEquals(listOf(false, true, false), rows.map { it.recent })
    }

    @Test
    fun merge_limitKeepsCompletedRowAndDropsPromotedExtra() {
        val base = listOf(task("a"), task("c"), task("d"))
        val recent = listOf(
            TodoRecentDone(
                task = task("b", doneAt = 100L),
                section = TodoRecentSection.HOME,
                position = 1,
            ),
        )

        val rows = mergeTodoRows(base, recent, TodoRecentSection.HOME, limit = 3)

        assertEquals(listOf("a", "b", "c"), rows.map { it.task.id })
        assertTrue(rows[1].recent)
    }

    @Test
    fun merge_dedupesRestoredTaskInBase() {
        val base = listOf(task("a"), task("b"))
        val recent = listOf(
            TodoRecentDone(
                task = task("b", doneAt = 100L),
                section = TodoRecentSection.LIFE,
                position = 0,
            ),
        )

        val rows = mergeTodoRows(base, recent, TodoRecentSection.LIFE)

        assertEquals(listOf("a", "b"), rows.map { it.task.id })
        assertFalse(rows.any { it.recent })
    }

    @Test
    fun merge_ignoresRecentFromOtherSections() {
        val base = listOf(task("a"))
        val recent = listOf(
            TodoRecentDone(
                task = task("b", doneAt = 100L),
                section = TodoRecentSection.STUDY,
                position = 0,
            ),
        )

        val rows = mergeTodoRows(base, recent, TodoRecentSection.TOP)

        assertEquals(listOf("a"), rows.map { it.task.id })
    }

    @Test
    fun homeRecent_holdsTwoSecondsThenLeavesAndRemoves() = runTest {
        val state = TodoRecentDoneState(backgroundScope)
        state.record(task("a", doneAt = 100L), TodoRecentSection.HOME, position = 0)
        runCurrent()
        advanceTimeBy(TODO_HOME_RECENT_WINDOW_MS - 1)
        runCurrent()
        assertEquals(1, state.items.size)
        assertFalse("2 秒内仍可撤销", state.items.single().leaving)

        advanceTimeBy(1)
        runCurrent()
        assertTrue("到 2 秒开始收起", state.items.singleOrNull()?.leaving == true)

        advanceTimeBy(TODO_RECENT_EXIT_MS)
        runCurrent()
        assertTrue("收起动画结束后移除", state.items.isEmpty())
    }

    @Test
    fun taskPageRecent_keepsLongerUndoWindow() = runTest {
        val state = TodoRecentDoneState(backgroundScope)
        state.record(task("a", doneAt = 100L), TodoRecentSection.TOP, position = 0)
        runCurrent()
        advanceTimeBy(TODO_HOME_RECENT_WINDOW_MS + 100)
        runCurrent()
        assertTrue("任务页不跟首页一样 2 秒就收", state.items.singleOrNull()?.leaving == false)
    }
}