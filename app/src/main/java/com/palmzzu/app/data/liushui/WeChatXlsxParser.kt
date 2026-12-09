package com.palmzzu.app.data.liushui

import java.io.ByteArrayInputStream
import java.time.ZoneId
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * 微信支付「账单流水」XLSX 解析器。
 *
 * 为什么自己拆 xlsx、不引 Apache POI：
 * - 微信导出的账单是**未加密的普通 xlsx**（用户已确认，不需要解压密码），结构固定为
 *   `xl/worksheets/sheet1.xml` + `xl/sharedStrings.xml` 两个条目，属于 xlsx 里最朴素的子集；
 * - POI 在 Android 上体积大、方法数多，还要处理它自己的 XML 实现，为一个只读账单不值得；
 * - 这里用 `ZipInputStream` 解包 + 少量正则读 `<row>/<c>`，纯 JVM 实现，单测不需要 Robolectric。
 *
 * 已知边界（够用且写在这里，避免以后误判）：
 * - 只读第一个 worksheet（微信账单只有一个）；
 * - 只处理 `t="s"`（共享字符串）、`t="inlineStr"`、`t="str"` 和纯数字单元格；
 *   公式单元格没有缓存值时读不到，微信导出不会出现；
 * - 不认样式：日期只靠「交易时间」这一列的语义判断，不依赖单元格格式。
 *
 * 真实样本（2026-12-08 导出）特征，解析时逐条对齐：
 * 1. 前 15 行是标题/说明（微信昵称、起止时间、共 N 笔记录…），表头在第 16 行；
 * 2. 表头：交易时间 / 交易类型 / 交易对方 / 商品 / 收/支 / 金额(元) / 支付方式 /
 *    当前状态 / 交易单号 / 商户单号 / 备注；
 * 3. **交易时间是 Excel 日期序列号**（如 46364.45447916666），不是字符串，必须换算；
 * 4. 收/支是「收入 / 支出 / /」，"/" 是中性交易（充值、提现、零钱通存取），不计入收支；
 * 5. 退款是**成对**出现的：支出行「已全额退款」+ 另一条「收入」退款行，
 *    两条都要计入，净额才为 0；所以这里不按状态过滤，只按收/支方向过滤。
 */
object WeChatXlsxParser {

    data class Result(
        val rows: List<BillParsing.BillRow>,
        val skipped: List<String>,
        val format: String = "XLSX",
        val dateFrom: Long?,
        val dateTo: Long?,
    ) {
        val isEmpty: Boolean get() = rows.isEmpty()
    }

    private val ROW_REGEX = Regex("<row\\b([^>]*)>(.*?)</row>", RegexOption.DOT_MATCHES_ALL)
    private val CELL_REGEX = Regex("<c\\b([^>]*?)(?:/>|>(.*?)</c>)", RegexOption.DOT_MATCHES_ALL)
    private val VALUE_REGEX = Regex("<v[^>]*>(.*?)</v>", RegexOption.DOT_MATCHES_ALL)
    private val TEXT_REGEX = Regex("<t[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL)
    private val SHARED_ITEM_REGEX = Regex("<si\\b[^>]*>(.*?)</si>|<si\\b[^>]*/>", RegexOption.DOT_MATCHES_ALL)
    private val ATTR_R_REGEX = Regex("""\br\s*=\s*"([^"]*)"""")
    private val ATTR_T_REGEX = Regex("""\bt\s*=\s*"([^"]*)"""")

    fun parse(bytes: ByteArray, zoneId: ZoneId = ZoneId.systemDefault()): Result {
        if (bytes.size < 4 || bytes[0] != 'P'.code.toByte() || bytes[1] != 'K'.code.toByte()) {
            return empty("这不是 .xlsx 文件（缺少 zip 文件头）。微信账单要在「下载账单」里下载 xlsx，不是截图或压缩包。")
        }
        val entries = runCatching { unzip(bytes) }.getOrElse {
            return empty("xlsx 解包失败：文件可能不完整，请重新导出")
        }
        val shared = entries["xl/sharedstrings.xml"]?.let { parseSharedStrings(it.toString(Charsets.UTF_8)) }
        val sheetEntry = pickSheet(entries)
            ?: return empty("文件里没有工作表（xl/worksheets/sheet1.xml），确认是微信导出的账单 xlsx")
        val rows = readRows(sheetEntry.toString(Charsets.UTF_8), shared ?: emptyList())

        val headerIndex = rows.indexOfFirst { row ->
            val names = row.cells.values.map { BillParsing.normalizeName(it) }.toSet()
            names.contains("交易时间") && names.contains("收/支")
        }
        if (headerIndex < 0) {
            return empty("没找到微信账单表头：需要同时有「交易时间」和「收/支」两列。确认选的是「微信支付账单流水文件」xlsx。")
        }

        val header = rows[headerIndex]
        fun col(vararg names: String): Int {
            for (name in names) {
                val want = BillParsing.normalizeName(name)
                val hit = header.cells.entries.firstOrNull { BillParsing.normalizeName(it.value) == want }
                if (hit != null) return hit.key
            }
            return -1
        }

        val tsCol = col("交易时间")
        val idCol = col("交易单号", "交易订单号")
        val amountCol = col("金额(元)", "金额")
        val inoutCol = col("收/支", "收支")
        val counterpartCol = col("交易对方")
        val goodsCol = col("商品", "商品说明")
        val typeCol = col("交易类型", "交易分类")
        val statusCol = col("当前状态", "交易状态")

        if (tsCol < 0 || idCol < 0 || amountCol < 0) {
            return empty("表头缺少必需列（交易时间 / 交易单号 / 金额），确认是微信导出的账单 xlsx")
        }

        val parsed = ArrayList<BillParsing.BillRow>(rows.size)
        val skipped = ArrayList<String>()

        for (i in headerIndex + 1 until rows.size) {
            val row = rows[i]
            val rowNo = row.number
            if (row.cells.values.all { it.isBlank() }) continue

            fun cell(col: Int): String = if (col >= 0) row.cells[col].orEmpty().trim() else ""

            val id = cell(idCol)
            if (id.isEmpty()) {
                // 账单末尾偶尔有分隔行/空行，不当作错误行刷屏
                if (row.cells.values.count { it.isNotBlank() } <= 1) continue
                skipped += "第 $rowNo 行：没有交易单号"
                continue
            }
            val amountCents = BillParsing.parseCents(cell(amountCol))
            if (amountCents == null) {
                skipped += "第 $rowNo 行：金额「${cell(amountCol)}」无法识别"
                continue
            }
            val ts = BillParsing.parseExcelSerial(cell(tsCol), zoneId)
            val status = cell(statusCol)
            val direction = BillParsing.directionOf(cell(inoutCol))
            val failed = status.contains("失败") || status.contains("关闭") || status.contains("撤销")
            // 已全额退款的扣款不计入支出；它配对的那条「收入」退款行状态同为已全额退款，
            // 也一并排除，这样支出、收入都不虚增，净额与账单一致。
            val fullyRefunded = status.contains("已全额退款")
            parsed += BillParsing.BillRow(
                id = id,
                ts = ts,
                direction = direction,
                amountCents = amountCents,
                counterpart = cell(counterpartCol),
                goods = cell(goodsCol),
                type = cell(typeCol),
                status = status,
                refundCents = 0L,
                counted = direction != 0 && !failed && !fullyRefunded,
            )
        }

        val times = parsed.map { it.ts }.filter { it > 0 }
        return Result(
            rows = parsed,
            skipped = skipped,
            dateFrom = times.minOrNull(),
            dateTo = times.maxOrNull(),
        )
    }

    private fun empty(message: String) = Result(rows = emptyList(), skipped = listOf(message), dateFrom = null, dateTo = null)

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val files = HashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    files[entry.name.lowercase(Locale.ROOT)] = zip.readBytes()
                }
                entry = zip.nextEntry
            }
        }
        return files
    }

    private fun pickSheet(files: Map<String, ByteArray>): ByteArray? {
        val sheets = files.entries.filter { it.key.matches(Regex("xl/worksheets/sheet\\d+\\.xml")) }
        if (sheets.isEmpty()) return null
        return sheets.minByOrNull { entry ->
            Regex("sheet(\\d+)\\.xml").find(entry.key)?.groupValues?.get(1)?.toIntOrNull() ?: Int.MAX_VALUE
        }?.value
    }

    private fun parseSharedStrings(xml: String): List<String> =
        SHARED_ITEM_REGEX.findAll(xml).map { match ->
            val inner = match.groupValues[1]
            TEXT_REGEX.findAll(inner).joinToString("") { BillParsing.unescapeXml(it.groupValues[1]) }
        }.toList()

    private data class SheetRow(val number: Int, val cells: Map<Int, String>)

    private fun readRows(sheetXml: String, shared: List<String>): List<SheetRow> {
        val rows = ArrayList<SheetRow>()
        for (rowMatch in ROW_REGEX.findAll(sheetXml)) {
            val attrs = rowMatch.groupValues[1]
            val rowNumber = ATTR_R_REGEX.find(attrs)?.groupValues?.get(1)?.toIntOrNull() ?: (rows.size + 1)
            val cells = HashMap<Int, String>()
            for (cellMatch in CELL_REGEX.findAll(rowMatch.groupValues[2])) {
                val cellAttrs = cellMatch.groupValues[1]
                val inner = cellMatch.groupValues[2]
                val ref = ATTR_R_REGEX.find(cellAttrs)?.groupValues?.get(1).orEmpty()
                val colIndex = columnIndex(ref)
                val type = ATTR_T_REGEX.find(cellAttrs)?.groupValues?.get(1).orEmpty()
                val text = when (type) {
                    "s" -> VALUE_REGEX.find(inner)?.groupValues?.get(1)?.trim()
                        ?.toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty()
                    "inlineStr" -> TEXT_REGEX.findAll(inner).joinToString("") {
                        BillParsing.unescapeXml(it.groupValues[1])
                    }
                    else -> VALUE_REGEX.find(inner)?.groupValues?.get(1).let { BillParsing.unescapeXml(it.orEmpty()) }
                }
                if (text.isNotEmpty()) cells[colIndex] = text
            }
            rows += SheetRow(rowNumber, cells)
        }
        return rows
    }

    /** "A"→0, "AA"→26, "AB"→27。单元格按列字母定位，不依赖出现顺序。 */
    private fun columnIndex(ref: String): Int {
        var value = 0
        for (ch in ref) {
            if (ch !in 'A'..'Z') break
            value = value * 26 + (ch - 'A' + 1)
        }
        return value - 1
    }
}
