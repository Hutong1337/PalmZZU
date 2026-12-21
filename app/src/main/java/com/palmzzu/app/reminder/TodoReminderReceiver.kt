package com.palmzzu.app.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.palmzzu.app.AppGraph
import com.palmzzu.app.domain.todo.TodoReminderPlan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 任务提醒广播接收器：
 * - [TodoReminderScheduler.ACTION_FIRE]：闹钟到点 → 发通知 → 重排下一枚；
 * - [TodoReminderScheduler.ACTION_DONE]：通知上点「完成」→ 标完成 → 收通知 → 重排；
 * - [TodoReminderScheduler.ACTION_SNOOZE]：通知上点「延后 10 分钟」→ 改提醒时间 → 重排；
 * - 其它（开机 / 时间 / 时区 / 重装更新等系统事件）→ 只重排。
 */
class TodoReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val appContext = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default + SupervisorJob()).launch {
            try {
                when (action) {
                    TodoReminderScheduler.ACTION_FIRE -> fire(appContext, intent)
                    TodoReminderScheduler.ACTION_DONE -> complete(appContext, intent)
                    TodoReminderScheduler.ACTION_SNOOZE -> snooze(appContext, intent)
                    else -> TodoReminderScheduler.reschedule(appContext)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "处理任务提醒广播失败: $action", t)
                runCatching { TodoReminderScheduler.reschedule(appContext) }
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun fire(context: Context, intent: Intent) {
        val taskId = intent.getStringExtra(TodoReminderScheduler.EXTRA_TASK_ID).orEmpty()
        val scheduledAt = intent.getLongExtra(TodoReminderScheduler.EXTRA_REMIND_AT, 0L)
        if (taskId.isBlank() || scheduledAt <= 0L) {
            TodoReminderScheduler.reschedule(context)
            return
        }
        val now = System.currentTimeMillis()
        // 极少数 ROM 可能提前一两秒触发：还没到点就等下一次重排，不抢跑也不写任何状态。
        if (now + 1_000L < scheduledAt) {
            TodoReminderScheduler.reschedule(context)
            return
        }
        val task = AppGraph.todoRepository.byId(taskId)
        if (task == null ||
            task.isGoal ||
            task.doneAt != null ||
            task.remindAt != scheduledAt
        ) {
            // 任务已删除 / 已完成 / 提醒时间被改过：这张旧闹钟作废，重排当前最近的一条。
            TodoReminderScheduler.reschedule(context)
            return
        }
        val plan = TodoReminderPlan(
            taskId = task.id,
            title = task.title,
            remindAt = scheduledAt,
            dueAt = task.dueAt,
            hasTime = task.hasTime,
        )
        AppGraph.todoReminderNotifications.notify(plan)
        // 无论通知是否成功发出（可能没给权限），这条提醒时刻都已过去；继续排下一条，避免卡住队列。
        TodoReminderScheduler.reschedule(context)
    }

    private suspend fun complete(context: Context, intent: Intent) {
        val taskId = intent.getStringExtra(TodoReminderScheduler.EXTRA_TASK_ID).orEmpty()
        if (taskId.isNotBlank()) {
            runCatching { AppGraph.todoRepository.completeTask(taskId) }
            AppGraph.todoReminderNotifications.cancel(taskId)
        }
        TodoReminderScheduler.reschedule(context)
    }

    private suspend fun snooze(context: Context, intent: Intent) {
        val taskId = intent.getStringExtra(TodoReminderScheduler.EXTRA_TASK_ID).orEmpty()
        if (taskId.isNotBlank()) {
            val changed = runCatching {
                AppGraph.todoRepository.snoozeReminder(taskId, minutes = 10, now = System.currentTimeMillis())
            }.getOrDefault(false)
            if (changed) AppGraph.todoReminderNotifications.cancel(taskId)
        }
        TodoReminderScheduler.reschedule(context)
    }

    private companion object {
        const val TAG = "TodoReminderReceiver"
    }
}