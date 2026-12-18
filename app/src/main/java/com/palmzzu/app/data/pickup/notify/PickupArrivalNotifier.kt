package com.palmzzu.app.data.pickup.notify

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
import com.palmzzu.app.domain.pickup.PickupPackage

/** 新到包裹通知发送口（Repository 依赖它，单测可替换成假实现）。 */
fun interface ArrivalNotifier {
    /** @return 是否真的发出去了（无权限 / 渠道关闭 / 异常时 false） */
    fun send(arrivals: List<PickupPackage>): Boolean
}

/**
 * 平台同步发现「新待取件」时的系统通知。
 *
 * 独立渠道 `pickup_arrival`，固定通知 id 3201，PendingIntent requestCode 7501；
 * 点击走现有 `AppRoutes.EXTRA_ROUTE="pickup"` + `EXTRA_PICKUP_HIGHLIGHT=<firstId>` 深链。
 * 本地提取（短信/通知原样已有系统通知）不重复发。
 * 日志只打数量与 id，不打驿站/取件码正文。
 */
class PickupArrivalNotifier(private val context: Context) : ArrivalNotifier {

    fun ensureChannel() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "新到包裹",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "平台同步发现新到待取包裹时提醒"
                setShowBadge(true)
            },
        )
    }

    override fun send(arrivals: List<PickupPackage>): Boolean {
        if (arrivals.isEmpty()) return false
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
            Log.w(TAG, "通知未发出：全局通知关闭")
            return false
        }
        val channel = context.getSystemService(NotificationManager::class.java)
            ?.getNotificationChannel(CHANNEL_ID)
        if (channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE) {
            Log.w(TAG, "通知未发出：新到包裹渠道被关闭")
            return false
        }

        val lines = arrivals.take(MAX_LINES).joinToString("\n") { lineOf(it) }
        val bigText = if (arrivals.size > MAX_LINES) "$lines\n等" else lines
        val title = "有 ${arrivals.size} 个新包裹待取"
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notice)
            .setContentTitle(title)
            .setContentText(lines.lineSequence().firstOrNull() ?: title)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setContentIntent(openIntent(arrivals.first().id))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setNumber(arrivals.size)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .build()

        return runCatching {
            manager.notify(NOTIF_ID, notification)
            Log.d(TAG, "已提醒 ${arrivals.size} 个新包裹：${arrivals.take(2).joinToString(",") { it.id }}")
            true
        }.getOrElse {
            Log.w(TAG, "通知未发出：notify 抛异常", it)
            false
        }
    }

    private fun lineOf(pkg: PickupPackage): String {
        val station = pkg.station.trim().ifEmpty { pkg.courier?.trim().orEmpty() }
        val code = pkg.code.trim().ifEmpty {
            pkg.trackingNo?.trim().orEmpty().ifEmpty { pkg.summary?.trim().orEmpty() }
        }
        val text = listOf(station, code).filter { it.isNotEmpty() }.joinToString(" · ")
            .ifEmpty { "新包裹" }
        return if (text.length > MAX_LINE_CHARS) text.take(MAX_LINE_CHARS) + "…" else text
    }

    private fun openIntent(firstId: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_ROUTE, ROUTE_PICKUP)
            putExtra(EXTRA_PICKUP_HIGHLIGHT, firstId)
        }
        return PendingIntent.getActivity(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        private const val TAG = "PickupNotif"
        const val CHANNEL_ID = "pickup_arrival"
        const val NOTIF_ID = 3201
        const val REQUEST_CODE = 7501
        private const val MAX_LINES = 2
        private const val MAX_LINE_CHARS = 36

        /** 与 ui/nav/AppRoutes 常量保持一致（data 层不 import ui 层） */
        const val EXTRA_ROUTE = "com.palmzzu.app.extra.ROUTE"
        const val ROUTE_PICKUP = "pickup"
        const val EXTRA_PICKUP_HIGHLIGHT = "com.palmzzu.app.extra.PICKUP_HIGHLIGHT"

        /** 单测/无 Android 环境默认实现 */
        val NoOp: ArrivalNotifier = ArrivalNotifier { false }
    }
}