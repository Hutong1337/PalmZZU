/*
 * Lucian UX/UI Prompt #470 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/#470
 *
 * 收起动效参考 #470「Undo button」的行内折叠：完成后先保留可撤销状态，
 * 到点后该行淡出并让出高度，下方未完成项随之连续上移；不整块跳变。
 */
package com.palmzzu.app.ui.todo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.palmzzu.app.domain.todo.TodoTask
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 任务页完成后的撤销窗口 */
internal const val TODO_RECENT_WINDOW_MS = 6_000L
/** 首页卡片完成后的保留窗口：留 2 秒可撤销，再淡出移除 */
internal const val TODO_HOME_RECENT_WINDOW_MS = 2_000L
/** 撤销窗口结束后的收起动画时长，动画结束后再从状态里移除。 */
internal const val TODO_RECENT_EXIT_MS = 260L

internal enum class TodoRecentSection {
    HOME,
    TOP,
    REST,
    STUDY,
    LIFE,
    GOAL,
}

internal data class TodoRecentDone(
    val task: TodoTask,
    val section: TodoRecentSection,
    val position: Int,
    val leaving: Boolean = false,
)

/** 列表里实际渲染的一行：普通待办或刚完成、仍可点对勾撤销的任务。 */
internal data class TodoTaskRowModel(
    val task: TodoTask,
    val recent: Boolean,
    val leaving: Boolean,
)

/**
 * 单页内的“刚完成”状态：完成时把任务按原位置钉在列表里，对勾保持可点；
 * 6 秒内再点对勾恢复，超时则先收起再移除。每个任务独立计时，连续完成多条互不影响。
 */
@Stable
internal class TodoRecentDoneState(private val scope: CoroutineScope) {
    val items = mutableStateListOf<TodoRecentDone>()
    private val jobs = mutableMapOf<String, Job>()
    private val windows = mutableMapOf<String, Long>()

    fun record(task: TodoTask, section: TodoRecentSection, position: Int) {
        jobs.remove(task.id)?.cancel()
        windows.remove(task.id)
        items.removeAll { it.task.id == task.id }
        items.add(
            TodoRecentDone(
                task = task,
                section = section,
                position = position.coerceAtLeast(0),
            ),
        )
        windows[task.id] = if (section == TodoRecentSection.HOME) {
            TODO_HOME_RECENT_WINDOW_MS
        } else {
            TODO_RECENT_WINDOW_MS
        }
        schedule(task.id)
    }

    fun pauseTimer(id: String) {
        jobs.remove(id)?.cancel()
    }

    fun resumeTimer(id: String) {
        if (items.any { it.task.id == id && !it.leaving }) schedule(id)
    }

    fun remove(id: String) {
        jobs.remove(id)?.cancel()
        windows.remove(id)
        items.removeAll { it.task.id == id }
    }

    /** 任务重新出现在未完成列表里（恢复成功）后，撤掉临时钉住的行。 */
    fun pruneRestored(allTasks: List<TodoTask>) {
        if (items.isEmpty()) return
        val openIds = allTasks.asSequence().filter { it.doneAt == null }.map { it.id }.toHashSet()
        val restoredIds = items.filter { it.task.id in openIds }.map { it.task.id }
        restoredIds.forEach { remove(it) }
    }

    private fun schedule(id: String) {
        jobs.remove(id)?.cancel()
        val window = windows[id] ?: TODO_RECENT_WINDOW_MS
        jobs[id] = scope.launch {
            delay(window)
            val index = items.indexOfFirst { it.task.id == id }
            if (index >= 0) items[index] = items[index].copy(leaving = true)
            delay(TODO_RECENT_EXIT_MS)
            items.removeAll { it.task.id == id }
            windows.remove(id)
            jobs.remove(id)
        }
    }
}

@Composable
internal fun rememberTodoRecentDoneState(): TodoRecentDoneState {
    val scope = rememberCoroutineScope()
    return remember(scope) { TodoRecentDoneState(scope) }
}

/**
 * 把普通待办列表与“刚完成”行按原位置合并：同一 id 以已恢复的普通行为准，
 * 钉住的行仍占原槽位；[limit] 用于首页 / 「现在先做」最多 3 条的约束。
 */
internal fun mergeTodoRows(
    base: List<TodoTask>,
    recent: List<TodoRecentDone>,
    section: TodoRecentSection,
    limit: Int? = null,
): List<TodoTaskRowModel> {
    val baseIds = base.asSequence().map { it.id }.toHashSet()
    val rows = base
        .map { TodoTaskRowModel(task = it, recent = false, leaving = false) }
        .toMutableList()
    recent
        .filter { it.section == section && it.task.id !in baseIds }
        .sortedBy { it.position }
        .forEach { item ->
            val index = item.position.coerceIn(0, rows.size)
            rows.add(
                index,
                TodoTaskRowModel(task = item.task, recent = true, leaving = item.leaving),
            )
        }
    return if (limit != null) rows.take(limit.coerceAtLeast(0)) else rows
}