package com.palmzzu.app.data.pickup.sms

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.palmzzu.app.AppGraph
import com.palmzzu.app.domain.pickup.PickupCodeRules
import com.palmzzu.app.domain.pickup.PickupSource
import kotlinx.coroutines.launch

/**
 * 快递取件：通知栏取件码识别（只读，用户须在系统「通知使用权」里手动开启）。
 *
 * - 白名单 6 个包裹（[PickupCodeRules.NOTIFICATION_PACKAGES]）以外的通知一律不看；
 * - 提取规则全在纯函数 [PickupCodeRules.extractFromNotification]（标题 + 大文本/正文 + 包名兜底）；
 * - 命中后实时入库（不走平台同步的 10 分钟节流），来源记为 [PickupSource.NOTIFICATION]；
 * - 不打印通知内容日志、不上传任何数据。
 */
class PickupNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val n = sbn ?: return
        runCatching { handle(n) }
    }

    private fun handle(n: StatusBarNotification) {
        val pkg = n.packageName ?: return
        if (pkg !in PickupCodeRules.NOTIFICATION_PACKAGES) return
        val extras = n.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val body = big.ifBlank { text }
        val postedAt = n.postTime.takeIf { it > 0L } ?: System.currentTimeMillis()
        val extracted = PickupCodeRules.extractFromNotification(pkg, title, body, postedAt) ?: return
        AppGraph.applicationScope.launch {
            runCatching { AppGraph.pickupRepository.mergeLocal(extracted, PickupSource.NOTIFICATION) }
        }
    }
}
