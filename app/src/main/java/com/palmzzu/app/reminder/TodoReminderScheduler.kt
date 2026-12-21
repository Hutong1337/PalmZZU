package com.palmzzu.app.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import com.palmzzu.app.AppGraph
import com.palmzzu.app.domain.todo.TodoReminderPlan
import com.palmzzu.app.domain.todo.TodoReminderPlanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 任务提醒排程器：和课程提醒同款「按需唤醒、无常驻服务」。
 *
 * 同一时刻只留一枚任务闹钟（固定 requestCode 7500），到点后由 [TodoReminderReceiver]
 * 发通知并重排下一枚。任务没完成 / 被步骤挡住 / 已改时间时，重排会自动跳过或改期。
 */
object TodoReminderScheduler {

    const val ACTION_FIRE = "com.palmzzu.app.reminder.todo.FIRE"
    const val ACTION_DONE = "com.palmzzu.app.reminder.todo.DONE"
    const val ACTION_SNOOZE = "com.palmzzu.app.reminder.todo.SNOOZE"

    const val EXTRA_TASK_ID = "task_id"
    const val EXTRA_REMIND_AT = "remind_at"

    private const val REQUEST_FIRE = 7500
    private const val TAG = "TodoReminderScheduler"
    private const val DEDUP_MS = 1_000L

    private val mutex = Mutex()
    private var lastRescheduleUptime = 0L

    /** 确定触发版本：任务增删改 / 完成 / 恢复 / 导入 / 通知动作后调用。 */
    suspend fun reschedule(context: Context) {
        mutex.withLock {
            lastRescheduleUptime = SystemClock.elapsedRealtime()
            doReschedule(context.applicationContext)
        }
    }

    /** 非 suspend 补偿触发：回前台、系统广播、界面操作后调用，短时间多次调用合并成一次。 */
    fun rescheduleAsync(context: Context) {
        val app = context.applicationContext
        CoroutineScope(Dispatchers.Default + SupervisorJob()).launch {
            runCatching {
                val waitMs = mutex.withLock {
                    val uptime = SystemClock.elapsedRealtime()
                    val delta = uptime - lastRescheduleUptime
                    if (delta in 0 until DEDUP_MS) {
                        DEDUP_MS - delta
                    } else {
                        lastRescheduleUptime = uptime
                        0L
                    }
                }
                if (waitMs > 0) {
                    // 合并窗口内的后续调用不能直接丢掉：等一小会儿再读一次库，
                    // 这样刚保存/修改的提醒不会被前一次较早的读库结果盖过去。
                    delay(waitMs)
                    mutex.withLock {
                        lastRescheduleUptime = SystemClock.elapsedRealtime()
                        doReschedule(app)
                    }
                } else {
                    mutex.withLock { doReschedule(app) }
                }
            }.onFailure { Log.w(TAG, "重排任务提醒失败", it) }
        }
    }

    private suspend fun doReschedule(context: Context) {
        val tasks = runCatching { AppGraph.todoRepository.all() }.getOrNull() ?: return
        val plan = TodoReminderPlanner.next(tasks, System.currentTimeMillis())
        if (plan == null) {
            cancel(context)
            return
        }
        arm(context, plan)
    }

    private fun arm(context: Context, plan: TodoReminderPlan) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = fireIntent(context, plan)
        runCatching { am.cancel(pi) }
        val triggerAt = maxOf(plan.remindAt, System.currentTimeMillis() + 1_000L)
        runCatching {
            if (ClassReminderScheduler.canScheduleExact(context)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                // 没有精确闹钟权限也能提醒，只是省电模式下可能晚几分钟。
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        }.onFailure { Log.w(TAG, "设置任务提醒闹钟失败", it) }
    }

    fun cancel(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        runCatching { am.cancel(fireIntent(context, null)) }
    }

    private fun fireIntent(context: Context, plan: TodoReminderPlan?): PendingIntent {
        val intent = Intent(context, TodoReminderReceiver::class.java).setAction(ACTION_FIRE)
        plan?.let {
            intent.putExtra(EXTRA_TASK_ID, it.taskId)
                .putExtra(EXTRA_REMIND_AT, it.remindAt)
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_FIRE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}