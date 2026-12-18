package com.palmzzu.app.data.liushui

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * 支付宝「交易流水明细」CSV 解析器。
 *
 * 只认 CSV：支付宝的两种接收方式里，「支付宝接收」/邮箱解压后拿到的都是 csv，
 * 而加密 zip 交给用户自己解压——App 里不内置解压，也不碰解压密码。
 *
 * 账单的真实格式有几个"坑"，这里逐个处理：
 * 1. **编码**：文件是 GBK（少数导出是 UTF-8），还带 BOM。先按 UTF-8 严格解码，
 *    失败再退 GBK，避免中文商户名变乱码。
 * 2. **前导行**：CSV 开头有 3~4 行「支付宝交易流水明细 / 账号 / 起止时间 / 导出时间」，
 *    不是表头。这里靠"同时包含 交易号 和 金额 的那一行"定位表头，不硬编码行号。
 * 3. **列名带全角括号**：「金额（元）」「服务费（元）」，不同版本括号可能半角，
 *    匹配前统一去掉空白、全角转半角。
 * 4. **金额是文本**："12.34" 带千分位 / 带 ¥，统一转成**分**（Long）避免浮点误差。
 * 5. **字段里可能有逗号/换行**（商品名称偶尔带逗号），所以按 RFC 4180 引号规则整体切分，
 *    不能简单 split("\n") + split(",")。
 *
 * 解析失败的行不抛异常：丢弃并记进 [Result.skipped]，界面上告诉用户跳过了几行、为什么。
 */
object AlipayCsvParser {

    data class Result(
        val rows: List<BillParsing.BillRow>,
        val skipped: List<String>,
        val encoding: String,
        val headerIndex: Int,
        val dateFrom: Long?,
        val dateTo: Long?,
    ) {
        val isEmpty: Boolean get() = rows.isEmpty()
    }

    fun parse(bytes: ByteArray): Result {
        val (text, encoding) = decode(bytes)
        val table = readCsvRows(text)
        // 支付宝两种导出格式：
        // - 老版「交易号 + 金额(元)」；
        // - 2025 之后的「交易订单号 + 金额」，且时间列叫「交易时间」、分类列叫「交易分类」。
        // 用「金额 + (交易号 或 交易订单号)」定位表头，两种都能认。
        val headerIndex = table.indexOfFirst { row ->
            row.any { BillParsing.normalizeName(it).contains("金额") } &&
                row.any {
                    val n = BillParsing.normalizeName(it)
                    n == "交易号" || n == "交易订单号"
                }
        }
        if (headerIndex < 0) {
            return Result(
                rows = emptyList(),
                skipped = listOf("没找到表头：文件里需要同时有「交易号」和「金额」两列"),
                encoding = encoding,
                headerIndex = -1,
                dateFrom = null,
                dateTo = null,
            )
        }

        val header = table[headerIndex].map { BillParsing.normalizeName(it) }
        fun col(vararg names: String): Int {
            for (name in names) {
                val idx = header.indexOf(BillParsing.normalizeName(name))
                if (idx >= 0) return idx
            }
            return -1
        }

        val idCol = col("交易订单号", "交易号")
        val amountCol = col("金额(元)", "金额")
        val createdCol = col("交易时间", "交易创建时间", "创建时间")
        val paidCol = col("付款时间")
        val inoutCol = col("收/支", "收支")
        val counterpartCol = col("交易对方")
        val goodsCol = col("商品说明", "商品名称")
        val typeCol = col("交易分类", "类型")
        val statusCol = col("交易状态")
        val refundCol = col("成功退款(元)", "成功退款")

        if (idCol < 0 || amountCol < 0) {
            return Result(
                rows = emptyList(),
                skipped = listOf("表头里缺少「交易号」或「金额」列，确认是支付宝导出的明细 CSV"),
                encoding = encoding,
                headerIndex = headerIndex,
                dateFrom = null,
                dateTo = null,
            )
        }

        val rows = ArrayList<BillParsing.BillRow>(table.size - headerIndex)
        val skipped = ArrayList<String>()

        for (lineNo in headerIndex + 1 until table.size) {
            val cells = table[lineNo]
            if (cells.all { it.isBlank() }) continue
            // 文件末尾的「-------- 电子客户回单 --------」之类分隔行不当作错误
            if (cells.count { it.isNotBlank() } == 1 && cells.first { it.isNotBlank() }.trim().all { it == '-' }) continue
            fun cell(c: Int): String = if (c in cells.indices) cells[c].trim() else ""

            val id = cell(idCol).trim('"', ' ', '\uFEFF')
            if (id.isEmpty()) {
                // 文件尾部常有「---- 电子客户回单 ----」「特别提示」这类说明行，静默跳过；
                // 只有看起来像数据行（字段多）却没交易号时才提示用户。
                val joined = cells.joinToString("").trim()
                val looksLikeFooter = joined.startsWith("-") || joined.contains("回单") ||
                    joined.contains("特别提示") || cells.count { it.isNotBlank() } <= 2
                if (!looksLikeFooter) skipped += "第 ${lineNo + 1} 行：没有交易号"
                continue
            }
            val amountCents = parseCents(cell(amountCol))
            if (amountCents == null) {
                skipped += "第 ${lineNo + 1} 行：金额「${cell(amountCol)}」无法识别"
                continue
            }
            val direction = BillParsing.directionOf(cell(inoutCol))
            val ts = parseTs(cell(createdCol).ifBlank { cell(paidCol) })
            val status = cell(statusCol)
            // 支付宝把整笔退回的行标记成「全额退款」/「退款成功」，这类扣款不计入支出；
            // 与之配对的收入退款行同样排除，避免支出、收入两头虚增。
            val fullyRefunded = status.contains("全额退款")
            val refundCents = parseCents(cell(refundCol)) ?: 0L
            // 部分退款：支出按净额入账（全额退款行上面已排除）；退款金额仍保留供明细展示
            val netAmountCents = if (direction < 0 && refundCents > 0) {
                (amountCents - refundCents).coerceAtLeast(0L)
            } else {
                amountCents
            }
            rows += BillParsing.BillRow(
                id = id,
                ts = ts,
                direction = direction,
                amountCents = netAmountCents,
                counterpart = cell(counterpartCol),
                goods = cell(goodsCol),
                type = cell(typeCol),
                status = status,
                refundCents = refundCents,
                counted = direction != 0 && status.contains("成功") && !fullyRefunded,
            )
        }

        val times = rows.map { it.ts }.filter { it > 0 }
        return Result(
            rows = rows,
            skipped = skipped,
            encoding = encoding,
            headerIndex = headerIndex,
            dateFrom = times.minOrNull(),
            dateTo = times.maxOrNull(),
        )
    }

    /** UTF-8 严格解一次；失败说明是 GBK。BOM 一并剥掉。 */
    internal fun decode(bytes: ByteArray): Pair<String, String> {
        val hasBom = bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        val body = if (hasBom) bytes.copyOfRange(3, bytes.size) else bytes
        val utf8 = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(body))
                .toString()
        } catch (_: CharacterCodingException) {
            null
        }
        return if (utf8 != null) {
            utf8 to if (hasBom) "UTF-8 (BOM)" else "UTF-8"
        } else {
            String(body, Charset.forName("GBK")) to "GBK"
        }
    }

    /** RFC 4180：双引号包裹、连写两个引号转义、引号内允许逗号与换行。 */
    internal fun readCsvRows(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when {
                inQuotes && ch == '"' && i + 1 < text.length && text[i + 1] == '"' -> {
                    cell.append('"'); i++
                }
                ch == '"' -> inQuotes = !inQuotes
                !inQuotes && (ch == ',' || ch == '\t') -> {
                    row.add(cell.toString()); cell.setLength(0)
                }
                !inQuotes && (ch == '\n' || ch == '\r') -> {
                    if (ch == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    row.add(cell.toString()); cell.setLength(0)
                    rows.add(row); row = ArrayList()
                }
                else -> cell.append(ch)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            row.add(cell.toString()); rows.add(row)
        }
        return rows
    }

    internal fun parseCents(raw: String): Long? = BillParsing.parseCents(raw)

    internal fun parseTs(raw: String): Long = BillParsing.parseWallClock(raw)
}
