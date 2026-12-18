package com.palmzzu.app.data.liushui

import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * 支付宝 CSV 与微信 XLSX 共用的解析零件。
 *
 * 两种账单的「交易时间 / 金额 / 收-支」语义一致，差别只在外壳（CSV 文本 vs xlsx 压缩包），
 * 所以金额、时间、列名归一化这些容易写歪的细节集中在这里，两个 parser 只负责各自的拆包。
 */
object BillParsing {

    /** 一条解析后的交易（还没落库，不含 source / importedAt）。 */
    data class BillRow(
        val id: String,
        val ts: Long,
        val direction: Int,
        val amountCents: Long,
        val counterpart: String,
        val goods: String,
        val type: String,
        val status: String,
        val refundCents: Long,
        val counted: Boolean,
    )

    /**
     * 列名归一化：去空白、全角括号/冒号转半角。
     * 支付宝不同版本导出过「金额（元）」「金额(元)」「金额(元) 」三种写法，不能按列号硬编码。
     */
    fun normalizeName(value: String): String =
        value.replace('\u3000', ' ')
            .replace('\u00A0', ' ')
            .replace("（", "(")
            .replace("）", ")")
            .replace("：", ":")
            .replace(" ", "")
            .trim()

    /** "1,234.50" / "¥12.30" / "12" / "12.3元" → 分。空串与无法识别的返回 null。 */
    fun parseCents(raw: String): Long? {
        val cleaned = raw
            .replace(",", "")
            .replace("¥", "")
            .replace("￥", "")
            .replace("元", "")
            .replace(" ", "")
            .replace("\u00A0", "")
            .trim()
        if (cleaned.isEmpty() || cleaned == "--" || cleaned == "-") return null
        val value = cleaned.toBigDecimalOrNull() ?: return null
        // 超范围/科学计数法（如 1e99）会让 longValueExact 抛异常：按无法识别处理，跳过这一行
        return runCatching {
            value.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
        }.getOrNull()
    }

    /** 收/支文本 → +1 / -1 / 0。微信的中性交易写 "/"，支付宝写「不计收支」。 */
    fun directionOf(raw: String): Int = when {
        raw.contains("收入") -> 1
        raw.contains("支出") -> -1
        else -> 0
    }

    private val TS_FORMATS = listOf(
        "yyyy-MM-dd HH:mm:ss",
        "yyyy/MM/dd HH:mm:ss",
        "yyyy-MM-dd HH:mm",
        "yyyy/MM/dd HH:mm",
    )

    /** 文本形式的交易时间（支付宝）→ epoch 毫秒；认不出返回 0。 */
    fun parseWallClock(raw: String, zone: TimeZone = TimeZone.getDefault()): Long {
        val text = raw.trim()
        if (text.isEmpty()) return 0L
        for (pattern in TS_FORMATS) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.CHINA).apply {
                    isLenient = false
                    timeZone = zone
                }.parse(text)
            }.getOrNull()
            if (parsed != null) return parsed.time
        }
        return 0L
    }

    /**
     * 微信 xlsx 的「交易时间」是 Excel 日期序列号（如 46364.45447916666）。
     *
     * 序列号是「1899-12-30 起的天数」，小数部分是一天内的比例。Excel 1900 闰年 bug
     * 只影响 1900-01-01~1900-02-28 之间的老日期，账单一定是近年，按 >=61 的天数直接用
     * 1899-12-30 作基准即可。
     *
     * 返回的是「与账单墙钟一致」的 epoch：微信账单声明 UTC+08:00，这里按传入时区落地，
     * 默认设备时区，国内设备即 +08:00。
     */
    fun parseExcelSerial(raw: String, zoneId: java.time.ZoneId = java.time.ZoneId.systemDefault()): Long {
        val text = raw.trim().replace(",", "")
        if (text.isEmpty()) return 0L
        val number = text.toDoubleOrNull() ?: return parseWallClock(text)
        if (number <= 0.0) return 0L
        // 少数文件直接写 epoch 毫秒
        if (number > 1e11) return number.toLong()
        val days = kotlin.math.floor(number).toLong()
        val fraction = number - days
        val base = if (days >= 61) java.time.LocalDate.of(1899, 12, 30) else java.time.LocalDate.of(1899, 12, 31)
        val dateTime = base.plusDays(days)
            .atStartOfDay()
            .plusSeconds(Math.round(fraction * 86_400.0))
        return dateTime.atZone(zoneId).toInstant().toEpochMilli()
    }

    /** xlsx 里的 XML 实体还原；&amp; 之类在商户名里不罕见。 */
    fun unescapeXml(value: String): String {
        if (value.indexOf('&') < 0) return value
        val out = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '&') {
                val end = value.indexOf(';', i + 1)
                if (end in (i + 1) until minOf(value.length, i + 12)) {
                    val entity = value.substring(i + 1, end)
                    val decoded = when {
                        entity == "amp" -> "&"
                        entity == "lt" -> "<"
                        entity == "gt" -> ">"
                        entity == "quot" -> "\""
                        entity == "apos" -> "'"
                        entity.startsWith("#x") || entity.startsWith("#X") ->
                            entity.substring(2).toIntOrNull(16)?.let { String(Character.toChars(it)) }
                        entity.startsWith("#") ->
                            entity.substring(1).toIntOrNull()?.let { String(Character.toChars(it)) }
                        else -> null
                    }
                    if (decoded != null) {
                        out.append(decoded); i = end + 1; continue
                    }
                }
            }
            out.append(ch); i++
        }
        return out.toString()
    }
}
