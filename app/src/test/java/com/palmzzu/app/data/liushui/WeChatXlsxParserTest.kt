package com.palmzzu.app.data.liushui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 微信 XLSX 解析的回归测试。
 *
 * 这里不读真实账单（含个人隐私，也不该进仓库），而是构造一个**结构等价**的最小 xlsx：
 * 共享字符串表 + sheet1，表头在第 3 行、交易时间是 Excel 序列号、收/支含 "/"，
 * 覆盖真实样本里最容易写错的几处。
 */
class WeChatXlsxParserTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun xlsx(shared: List<String>, rows: String): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun put(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            put(
                "xl/sharedStrings.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?><sst xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" count=\"${shared.size}\">" +
                    shared.joinToString("") { "<si><t>$it</t></si>" } + "</sst>",
            )
            put(
                "xl/worksheets/sheet1.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>$rows</sheetData></worksheet>",
            )
        }
        return out.toByteArray()
    }

    /** 表头（共享字符串 0..10）：交易时间/交易类型/交易对方/商品/收-支/金额/支付方式/当前状态/交易单号/商户单号/备注 */
    private val shared = listOf(
        "交易时间", "交易类型", "交易对方", "商品", "收/支", "金额(元)", "支付方式",
        "当前状态", "交易单号", "商户单号", "备注",
        "扫二维码付款", "某便利店", "零食", "支出", "支付成功", "微信支付", "4200001234",
        "转账", "张三", "转账备注", "收入", "已到账", "零钱提现", "/", "已转入零钱通", "1000000001",
        "已全额退款",
    )

    private fun headerRow() = """<row r="3">${
        (0..10).joinToString("") { i -> "<c r=\"${'A' + i}3\" t=\"s\"><v>$i</v></c>" }
    }</row>"""

    @Test
    fun `Excel 序列号换算成账单墙钟时间`() {
        val rows = headerRow() +
            // 2026-12-08 10:54:27 = 46364.45447916666（真实样本里的值）
            """<row r="4"><c r="A4"><v>46364.45447916666</v></c><c r="B4" t="s"><v>11</v></c><c r="C4" t="s"><v>12</v></c><c r="D4" t="s"><v>13</v></c><c r="E4" t="s"><v>14</v></c><c r="F4"><v>25.03</v></c><c r="G4" t="s"><v>15</v></c><c r="H4" t="s"><v>16</v></c><c r="I4" t="s"><v>17</v></c></row>"""
        val result = WeChatXlsxParser.parse(xlsx(shared, rows), zone)
        assertEquals(1, result.rows.size)
        val expected = LocalDateTime.of(2026, 12, 8, 10, 54, 27)
            .atZone(zone).toInstant().toEpochMilli()
        assertEquals(expected, result.rows.single().ts)
        assertEquals(2503L, result.rows.single().amountCents)
        assertEquals(-1, result.rows.single().direction)
        assertTrue(result.rows.single().counted)
        assertEquals("4200001234", result.rows.single().id)
        assertEquals("某便利店", result.rows.single().counterpart)
    }

    @Test
    fun `收入与中性交易`() {
        val rows = headerRow() +
            // 收入：E=21「收入」，F=3551.19，H=22「已到账」，I=26 交易单号
            """<row r="4"><c r="A4"><v>46364.5</v></c><c r="B4" t="s"><v>18</v></c><c r="C4" t="s"><v>19</v></c><c r="E4" t="s"><v>21</v></c><c r="F4"><v>3551.19</v></c><c r="H4" t="s"><v>22</v></c><c r="I4" t="s"><v>26</v></c></row>""" +
            // 中性：E=24「/」，inlineStr 写一个不同单号
            """<row r="5"><c r="A5"><v>46364.6</v></c><c r="E5" t="s"><v>24</v></c><c r="F5"><v>500</v></c><c r="H5" t="s"><v>25</v></c><c r="I5" t="inlineStr"><is><t>1000000002</t></is></c></row>"""
        val result = WeChatXlsxParser.parse(xlsx(shared, rows), zone)
        assertEquals(2, result.rows.size)
        val income = result.rows.first { it.id == "1000000001" }
        assertEquals(1, income.direction)
        assertEquals(355_119L, income.amountCents)
        assertTrue(income.counted)
        val neutral = result.rows.first { it.id == "1000000002" }
        assertEquals(0, neutral.direction)
        assertFalse(neutral.counted)
    }

    @Test
    fun `已全额退款的扣款与退款都不计入收支`() {
        val rows = headerRow() +
            // 支出行：状态 27「已全额退款」
            """<row r="4"><c r="A4"><v>46364.5</v></c><c r="C4" t="s"><v>12</v></c><c r="E4" t="s"><v>14</v></c><c r="F4"><v>25.03</v></c><c r="H4" t="s"><v>27</v></c><c r="I4" t="s"><v>17</v></c></row>""" +
            // 配对退款收入行：同状态，另一单号
            """<row r="5"><c r="A5"><v>46364.6</v></c><c r="E5" t="s"><v>21</v></c><c r="F5"><v>25.03</v></c><c r="H5" t="s"><v>27</v></c><c r="I5" t="inlineStr"><is><t>4200009999</t></is></c></row>"""
        val result = WeChatXlsxParser.parse(xlsx(shared, rows), zone)
        assertEquals(2, result.rows.size)
        // 两行都保留下来（明细里能查到），但都不参与汇总
        assertTrue(result.rows.all { !it.counted })
        assertEquals(-1, result.rows.first { it.id == "4200001234" }.direction)
        assertEquals(1, result.rows.first { it.id == "4200009999" }.direction)
    }

    @Test
    fun `缺交易单号的行被跳过`() {
        val rows = headerRow() +
            """<row r="4"><c r="A4"><v>46364.5</v></c><c r="F4"><v>9.9</v></c></row>"""
        val result = WeChatXlsxParser.parse(xlsx(shared, rows), zone)
        assertTrue(result.rows.isEmpty())
        assertTrue(result.skipped.any { it.contains("交易单号") })
    }

    @Test
    fun `不是 xlsx 时给明确原因`() {
        val result = WeChatXlsxParser.parse("交易时间,金额".toByteArray(), zone)
        assertTrue(result.rows.isEmpty())
        assertTrue(result.skipped.first().contains("xlsx"))
    }

    @Test
    fun `找不到表头时给明确原因`() {
        val rows = """<row r="1"><c r="A1" t="s"><v>0</v></c></row>"""
        val result = WeChatXlsxParser.parse(xlsx(shared, rows), zone)
        assertTrue(result.rows.isEmpty())
        assertTrue(result.skipped.first().contains("表头"))
    }
}
