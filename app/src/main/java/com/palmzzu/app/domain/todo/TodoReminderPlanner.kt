package com.palmzzu.app.domain.todo

/** 纯计算的「下一次任务提醒」计划，供闹钟排程与单测共用。 */
data class TodoReminderPlan(
    val taskId: String,
    val title: String,
    val remindAt: Long,
    val dueAt: Long?,
    val hasTime: Boolean,
)

/**
 * 任务提醒只排「可做任务」里下一次提醒：
 * - 被前面步骤挡住的步骤即使设了提醒也不会抢跑；
 * - 已完成 / 没有提醒 / 提醒时刻已过的任务全部跳过；
 * - 每次只留一枚闹钟，到点后重新计算下一枚，和课程提醒同一套「按需唤醒」思路。
 */
object TodoReminderPlanner {

    fun next(tasks: List<TodoTask>, now: Long): TodoReminderPlan? = TodoRules.availableTasks(tasks)
        .asSequence()
        .filter { it.remindAt != null && it.remindAt > now }
        .minWithOrNull(compareBy<TodoTask>({ it.remindAt }, { it.id }))
        ?.let { task ->
            TodoReminderPlan(
                taskId = task.id,
                title = task.title,
                remindAt = task.remindAt ?: return@let null,
                dueAt = task.dueAt,
                hasTime = task.hasTime,
            )
        }

    fun planFor(tasks: List<TodoTask>, taskId: String, now: Long): TodoReminderPlan? =
        next(tasks, now)?.takeIf { it.taskId == taskId }
}