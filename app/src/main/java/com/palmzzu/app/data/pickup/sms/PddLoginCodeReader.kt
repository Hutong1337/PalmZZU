package com.palmzzu.app.data.pickup.sms

import android.content.Context
import android.net.Uri
import com.palmzzu.app.data.pickup.sms.AndroidPickupSmsScanner.Companion.hasReadSmsPermission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 拼多多登录验证码短信提取（纯函数，供单测直接验证规则）：
 * - 必须包含「验证码」三字，且正文不含「取件码 / 取货码」，杜绝把驿站取件码当成登录验证码；
 * - 优先匹配「验证码为 / 是 / ：」后紧跟的 4–6 位数字；未匹配到且含「拼多多」时退回独立 4–6 位数字。
 */
internal fun extractPddSmsLoginCode(body: String): String? {
    if (body.isBlank()) return null
    if ("取件码" in body || "取货码" in body) return null
    if ("验证码" !in body) return null
    Regex("验证码[^0-9]{0,12}([0-9]{4,6})(?![0-9])").find(body)?.let { m ->
        return m.groupValues[1]
    }
    if ("拼多多" !in body) return null
    return Regex("(?<![0-9])([0-9]{4,6})(?![0-9])").find(body)?.groupValues?.get(1)
}

/** 按需读取拼多多登录验证码短信（复用已有 READ_SMS 权限，仅在用户重登的 60 秒窗口内轮询）。 */
class PddLoginCodeReader(private val context: Context) {

    fun hasPermission(): Boolean = hasReadSmsPermission(context)

    suspend fun readCodesSince(sinceMs: Long): List<String> = withContext(Dispatchers.IO) {
        if (!hasPermission()) return@withContext emptyList()
        val cursor = runCatching {
            context.contentResolver.query(
                Uri.parse("content://sms/inbox"),
                arrayOf("body", "date"),
                "date >= ?",
                arrayOf(sinceMs.toString()),
                "date DESC",
            )
        }.getOrNull() ?: return@withContext emptyList()

        val out = LinkedHashSet<String>()
        cursor.use { c ->
            val bodyIdx = c.getColumnIndex("body")
            if (bodyIdx < 0) return@use
            while (c.moveToNext()) {
                val body = c.getString(bodyIdx) ?: continue
                extractPddSmsLoginCode(body)?.let { out += it }
            }
        }
        out.toList()
    }
}
