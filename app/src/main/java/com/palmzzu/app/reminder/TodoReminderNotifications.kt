package com.palmzzu.app.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.palmzzu.app.MainActivity
import com.palmzzu.app.R
import com.palmzzu.app.domain.todo.TodoReminderPlan

/**
 * 任务提醒通知：独立渠道 `todo_reminder`，不占用课程提醒的渠道和通知位。
 *
 * 通知上直接提供「完成」「延后 10 分钟」「点开看看」三个动作；
 * 每条任务一个通知 id（由任务 id 稳定散列得到），不同任务不会互相覆盖。
 */
class TodoReminderNotifications(private val context: Context) {

    fun ensureChannel() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "任务提醒",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "任务到点提醒（每条任务可单独关闭）"
                setShowBadge(false)
            },
        )
    }

    fun notify(plan: TodoReminderPlan): Boolean {
        ensureChannel()
        val manager = NotificationManagerCompat.from(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "任务提醒未发出：无 POST_NOTIFICATIONS 权限 · ${plan.taskId}")
            return false
        }
        if (!manager.areNotificationsEnabled()) {
            Log.w(TAG, "任务提醒未发出：全局通知权限关闭 · ${plan.taskId}")
            return false
        }
        val channel = context.getSystemService(NotificationManager::class.java)
            ?.getNotificationChannel(CHANNEL_ID)
        if (channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE) {
            Log.w(TAG, "任务提醒未发出：任务提醒渠道被关闭 · ${plan.taskId}")
            return false
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_class)
            .setContentTitle(plan.title)
            .setContentText("到点啦，点开看看，或直接完成 / 延后 10 分钟")
            .setContentIntent(openIntent(plan.taskId))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setWhen(plan.remindAt)
            .setShowWhen(true)
            .addAction(R.drawable.ic_stat_class, "完成", actionIntent(plan.taskId, TodoReminderScheduler.ACTION_DONE))
            .addAction(
                R.drawable.ic_stat_class,
                "延后 10 分钟",
                actionIntent(plan.taskId, TodoReminderScheduler.ACTION_SNOOZE),
            )
            .build()

        return runCatching {
            manager.notify(notifId(plan.taskId), notification)
            true
        }.getOrElse {
            Log.w(TAG, "任务提醒 notify 抛异常 · ${plan.taskId}", it)
            false
        }
    }

    fun cancel(taskId: String) {
        runCatching {
            val manager = NotificationManagerCompat.from(context)
            manager.cancel(notifId(taskId))
        }
    }

    private fun openIntent(taskId: String): PendingIntent {
        // 与 ui/nav/AppRoutes 的 EXTRA_ROUTE / TODO 保持一致（reminder 层不能 import data/ui 实现细节，
        // 用字符串字面量并由单元测试锁定两边一致）。
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_ROUTE, "todo_tasks?openId=${Uri.encode(taskId)}")
        }
        return PendingIntent.getActivity(
            context,
            REQUEST_OPEN,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun actionIntent(taskId: String, action: String): PendingIntent {
        val intent = Intent(context, TodoReminderReceiver::class.java).apply {
            this.action = action
            data = Uri.parse("palmzzu://todo/$action/$taskId")
            putExtra(TodoReminderScheduler.EXTRA_TASK_ID, taskId)
        }
        val requestCode = if (action == TodoReminderScheduler.ACTION_DONE) REQUEST_DONE else REQUEST_SNOOZE
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        private const val TAG = "TodoReminderNotif"
        const val CHANNEL_ID = "todo_reminder"
        const val EXTRA_ROUTE = "com.palmzzu.app.extra.ROUTE"
        private const val REQUEST_OPEN = 7503
        private const val REQUEST_DONE = 7501
        private const val REQUEST_SNOOZE = 7502

        /** 稳定且够分散的通知 id；和课程提醒 2101、学习通 3101 等错开。 */
        fun notifId(taskId: String): Int = 23000 + (taskId.hashCode() and 0x3FFF)
    }
}