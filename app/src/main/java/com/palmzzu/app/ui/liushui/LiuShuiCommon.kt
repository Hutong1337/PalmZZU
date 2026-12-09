package com.palmzzu.app.ui.liushui

import java.util.Locale

/** 分 → "1,234.56"（不带符号）。流水页所有金额显示都走这里，避免两种格式混用。 */
internal fun formatMoney(cents: Long): String =
    String.format(Locale.CHINA, "%,.2f", cents / 100.0)

/** 渠道英文 key → 界面中文。 */
internal fun channelLabel(source: String): String = when (source) {
    "alipay" -> "支付宝"
    "wechat" -> "微信"
    "card" -> "校园卡"
    "manual" -> "手动记账"
    else -> source.ifBlank { "未知渠道" }
}
