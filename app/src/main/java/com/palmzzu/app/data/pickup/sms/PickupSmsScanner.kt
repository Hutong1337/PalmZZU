package com.palmzzu.app.data.pickup.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.core.content.ContextCompat
import com.palmzzu.app.domain.pickup.PickupCodeRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 短信扫描口（Repository 依赖它，单测可替换成假实现）。 */
interface PickupSmsScanner {
    /**
     * 扫描收件箱最近 [PickupCodeRules.SMS_WINDOW_DAYS] 天内**已读**短信并提取取件码。
     * 没有权限 / 查询失败时返回空列表，不抛异常。
     */
    suspend fun scanSms(now: Long, hasPermission: Boolean): List<PickupCodeRules.ExtractedPickup>
}

/**
 * 读系统收件箱（`content://sms/inbox`）提取取件码。
 *
 * 只读 `body` 与 `date` 两列、只查近 3 天且 `read = 1` 的短信；提取规则在
 * [PickupCodeRules]（纯函数）。**不保存短信原文到任何远端**，摘要只落在本机。
 */
class AndroidPickupSmsScanner(private val context: Context) : PickupSmsScanner {

    override suspend fun scanSms(now: Long, hasPermission: Boolean): List<PickupCodeRules.ExtractedPickup> =
        withContext(Dispatchers.IO) {
            if (!hasPermission || !hasReadSmsPermission(context)) return@withContext emptyList()
            val since = now - PickupCodeRules.SMS_WINDOW_DAYS * DAY_MS
            val resolver = context.contentResolver
            val cursor = runCatching {
                resolver.query(
                    Uri.parse("content://sms/inbox"),
                    arrayOf("body", "date"),
                    "date > ? AND read = 1",
                    arrayOf(since.toString()),
                    "date DESC",
                )
            }.onFailure {
                Log.w(TAG, "短信查询失败: ${it.javaClass.simpleName}")
            }.getOrNull() ?: return@withContext emptyList()

            val out = ArrayList<PickupCodeRules.ExtractedPickup>()
            cursor.use { c ->
                val bodyIdx = c.getColumnIndex("body")
                val dateIdx = c.getColumnIndex("date")
                while (c.moveToNext()) {
                    val body = if (bodyIdx >= 0) c.getString(bodyIdx) else null
                    val date = if (dateIdx >= 0) c.getLong(dateIdx) else 0L
                    if (body.isNullOrBlank()) continue
                    PickupCodeRules.extract(body, date)?.let { out += it }
                }
            }
            out
        }

    companion object {
        private const val TAG = "PickupSmsScanner"
        private const val DAY_MS = 86_400_000L

        /** 是否已授予读取短信权限（可选权限：拒绝时只是不扫短信，不影响其它功能） */
        fun hasReadSmsPermission(context: Context): Boolean = runCatching {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) ==
                PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }
}
