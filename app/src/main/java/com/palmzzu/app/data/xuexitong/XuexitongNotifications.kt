package com.palmzzu.app.data.xuexitong

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.palmzzu.app.MainActivity
import com.palmzzu.app.R
import com.palmzzu.app.domain.xuexitong.XuexitongNotice

/** 学习通新通知提醒的发送口（Repository 依赖它，单测可替换成假实现）。 */
fun interface XuexitongNotifier {
    /** @return 是否真的发出去了（无权限 / 渠道被关 / 异常时 false） */
    fun send(notices: List<XuexitongNotice>): Boolean
}

/**
 * 学习通新通知提醒。
 *
 * 独立渠道 `xuexitong_notice`（不复用课程提醒 2101 / 番茄钟 1001–1003 渠道），固定通知 id 3101，
 * PendingIntent requestCode 7401；点击走现有 `AppRoutes.EXTRA_ROUTE` 深链通道落到学习通通知页。
 *
 * 深链 extra 的键/值写成字符串字面量（与 `ui/nav/AppRoutes` 的 `EXTRA_ROUTE` / `XUEXITONG`
 * 一致）：data 层不能 import ui 层。
 *
 * 日志只记失败原因，**不打印通知标题/正文/发送人**。
 */
class XuexitongNotifications(private val context: Context) : XuexitongNotifier {

    fun ensureChannel() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "学习通通知",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "作业、考试与课程通知"
                setShowBadge(true)
            },
        )
    }

    override fun send(notices: List<XuexitongNotice>): Boolean {
        if (notices.isEmpty()) return false
        ensureChannel()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "通知未发出：无 POST_NOTIFICATIONS 权限")
            return false
        }
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) {
            Log.w(TAG, "通知未发出：全局通知权限关闭")
            return false
        }
        val channel = context.getSystemService(NotificationManager::class.java)
            ?.getNotificationChannel(CHANNEL_ID)
        if (channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE) {
            Log.w(TAG, "通知未发出：学习通通知渠道被关闭")
            return false
        }

        val multi = notices.size > 1
        val title = if (multi) "${notices.size} 条学习通新消息" else "学习通新通知"
        val bigText = if (multi) {
            notices.take(MAX_BIG_LINES).joinToString("\n") { lineOf(it) }
        } else {
            lineOf(notices.first())
        }
        val smallText = if (multi) "点击查看学习通通知" else bigText

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notice)
            .setContentTitle(title)
            .setContentText(smallText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setContentIntent(openIntent())
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setNumber(notices.size)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .build()

        return runCatching {
            manager.notify(NOTIF_ID, notification)
            true
        }.getOrElse {
            Log.w(TAG, "通知未发出：notify 抛异常", it)
            false
        }
    }

    /** 单条展示文案：`<发送人/课程> · <标题>`，缺发送人只显示标题；超长截断。 */
    internal fun lineOf(notice: XuexitongNotice): String {
        val sender = notice.sender.trim()
        val title = notice.title.trim().ifEmpty { notice.content.trim() }
        val joined = listOf(sender, title).filter { it.isNotEmpty() }.joinToString(" · ")
        val text = joined.ifEmpty { "（无标题）" }
        return if (text.length > MAX_LINE_CHARS) text.take(MAX_LINE_CHARS) + "…" else text
    }

    private fun openIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_ROUTE, ROUTE_XUEXITONG)
        }
        return PendingIntent.getActivity(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        private const val TAG = "XuexitongNotif"
        const val CHANNEL_ID = "xuexitong_notice"
        /** 固定 ID：多条新通知聚合成一条，不刷屏 */
        const val NOTIF_ID = 3101
        /** PendingIntent requestCode（与其它通知的 0 / 7301 等错开） */
        const val REQUEST_CODE = 7401

        /** 与 `ui/nav/AppRoutes.EXTRA_ROUTE` / `AppRoutes.XUEXITONG` 一致（data 层不能 import ui） */
        const val EXTRA_ROUTE = "com.palmzzu.app.extra.ROUTE"
        const val ROUTE_XUEXITONG = "xuexitong_notices"

        private const val MAX_BIG_LINES = 3
        private const val MAX_LINE_CHARS = 40
    }
}
