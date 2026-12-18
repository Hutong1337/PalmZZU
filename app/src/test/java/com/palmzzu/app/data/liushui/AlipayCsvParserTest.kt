package com.palmzzu.app.data.liushui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

/**
 * 支付宝 CSV 解析的回归测试。
 *
 * 样本刻意还原真实导出的几个特征：4 行前导、全角括号列名、金额带千分位、
 * 商品名里带逗号（必须靠引号而不是 split(',') 才切得对）、GBK 编码。
 */
class AlipayCsvParserTest {

    private val sampleCsv = """
        支付宝交易流水明细
        账号:[test@example.com]
        起始时间:[2026-11-01 00:00:00]    终止时间:[2026-12-01 00:00:00]
        导出时间:[2026-12-08 12:00:00]
        交易号,商家订单号,交易创建时间,付款时间,最近修改时间,交易来源地,类型,交易对方,商品名称,金额（元）,收/支,交易状态,服务费（元）,成功退款（元）,备注,资金状态
        2026120122001,T2001,2026-12-01 09:12:33,2026-12-01 09:12:40,2026-12-01 09:12:40,其他,即时到账交易,瑞幸咖啡,"生椰拿铁,大杯",18.00,支出,交易成功,0.00,0.00,,已支出
        2026120122002,T2002,2026-12-01 12:30:01,2026-12-01 12:30:02,2026-12-01 12:30:02,其他,即时到账交易,校园食堂,午餐,12.50,支出,交易成功,0.00,0.00,,已支出
        2026113022003,T2003,2026-11-30 20:15:00,2026-11-30 20:15:05,2026-11-30 20:15:05,其他,即时到账交易,张三,转账,100.00,收入,交易成功,0.00,0.00,,已收入
        2026113022004,T2004,2026-11-30 21:00:00,2026-11-30 21:00:00,2026-11-30 21:00:00,其他,即时到账交易,某商城,退款单,5.00,支出,交易关闭,0.00,5.00,,已退款
    """.trimIndent()

    @Test
    fun `解析表头与前导行，金额转分且方向正确`() {
        val result = AlipayCsvParser.parse(sampleCsv.toByteArray(Charsets.UTF_8))

        assertEquals(4, result.rows.size)
        assertTrue(result.skipped.isEmpty())
        assertEquals(4, result.headerIndex)

        val coffee = result.rows.first { it.id == "2026120122001" }
        assertEquals(1800L, coffee.amountCents)
        assertEquals(-1, coffee.direction)
        assertEquals("瑞幸咖啡", coffee.counterpart)
        // 商品名里的逗号必须完整保留
        assertEquals("生椰拿铁,大杯", coffee.goods)
        assertTrue(coffee.counted)
        assertTrue(coffee.ts > 0)
    }

    @Test
    fun `收入方向与未成交单不计入汇总`() {
        val result = AlipayCsvParser.parse(sampleCsv.toByteArray(Charsets.UTF_8))

        val income = result.rows.first { it.id == "2026113022003" }
        assertEquals(1, income.direction)
        assertEquals(10_000L, income.amountCents)
        assertTrue(income.counted)

        val closed = result.rows.first { it.id == "2026113022004" }
        assertEquals(false, closed.counted)
        assertEquals(500L, closed.refundCents)
    }

    @Test
    fun `GBK 编码不乱码`() {
        val gbk = sampleCsv.toByteArray(Charset.forName("GBK"))
        val result = AlipayCsvParser.parse(gbk)

        assertEquals("GBK", result.encoding)
        assertEquals(4, result.rows.size)
        assertEquals("瑞幸咖啡", result.rows.first { it.id == "2026120122001" }.counterpart)
    }

    @Test
    fun `不是支付宝账单时给明确原因`() {
        val result = AlipayCsvParser.parse("姓名,金额\n张三,100".toByteArray())
        assertEquals(0, result.rows.size)
        assertNotNull(result.skipped.firstOrNull())
    }

    @Test
    fun `金额带千分位与货币符号也能解析`() {
        val csv = """
            交易号,交易创建时间,交易对方,商品名称,金额（元）,收/支,交易状态,成功退款（元）
            2026A,2026-12-01 08:00:00,房东,房租,"¥1,234.50",支出,交易成功,0.00
        """.trimIndent()
        val result = AlipayCsvParser.parse(csv.toByteArray())
        assertEquals(123_450L, result.rows.single().amountCents)
    }

    @Test
    fun `缺交易号的行被跳过并记录原因`() {
        val csv = """
            交易号,交易创建时间,交易对方,商品名称,金额（元）,收/支,交易状态,成功退款（元）
            ,2026-12-01 08:00:00,某店,东西,9.90,支出,交易成功,0.00
            2026B,2026-12-01 09:00:00,某店,东西,9.90,支出,交易成功,0.00
        """.trimIndent()
        val result = AlipayCsvParser.parse(csv.toByteArray())
        assertEquals(1, result.rows.size)
        assertEquals(1, result.skipped.size)
        assertTrue(result.skipped.first().contains("交易号"))
    }

    @Test
    fun `新版导出（交易订单号 + 交易时间）也能解析`() {
        val csv = listOf(
            "支付宝交易明细",
            "共2笔记录",
            "-------- 支付宝支付科技有限公司  电子客户回单 --------",
            "交易时间,交易分类,交易对方,对方账号,商品说明,收/支,金额,收/付款方式,交易状态,交易订单号,商家订单号,备注,",
            "2026-12-08 19:15:38,餐饮美食,某饭馆,abc@example.com,午餐,支出,12.50,余额宝,交易成功,2026120822001400001234\t,T2026,,",
            "2026-12-08 08:00:00,投资理财,余额宝-自动转入,,自动转入,不计收支,0.06,余额宝,交易成功,2026120800001\t,T2027,,",
            "-------- 电子客户回单 --------",
        ).joinToString("\r\n")
        val result = AlipayCsvParser.parse(csv.toByteArray(Charsets.UTF_8))

        assertEquals(2, result.rows.size)
        assertTrue(result.skipped.isEmpty())
        assertEquals(3, result.headerIndex)

        val lunch = result.rows.first()
        assertEquals("2026120822001400001234", lunch.id)
        assertEquals("餐饮美食", lunch.type)
        assertEquals("午餐", lunch.goods)
        assertEquals(1250L, lunch.amountCents)
        assertEquals(-1, lunch.direction)
        assertTrue(lunch.counted)
        assertTrue(lunch.ts > 0)

        val transfer = result.rows.last()
        assertEquals(0, transfer.direction)
        assertEquals(false, transfer.counted)
        assertEquals(6L, transfer.amountCents)
    }

    @Test
    fun `部分退款按净额入账且保留退款金额`() {
        val csv = listOf(
            "交易时间,交易分类,交易对方,对方账号,商品说明,收/支,金额,收/付款方式,交易状态,交易订单号,商家订单号,成功退款（元）,备注",
            "2026-12-08 10:00:00,购物,某商城,,蓝牙耳机,支出,100.00,余额宝,交易成功,P1,,20.00,",
        ).joinToString("\r\n")
        val result = AlipayCsvParser.parse(csv.toByteArray(Charsets.UTF_8))
        val row = result.rows.single()
        assertEquals(8000L, row.amountCents)
        assertEquals(2000L, row.refundCents)
        assertTrue(row.counted)
    }

    @Test
    fun `全额退款成功的扣款不计入支出`() {
        val csv = listOf(
            "交易时间,交易分类,交易对方,对方账号,商品说明,收/支,金额,收/付款方式,交易状态,交易订单号,商家订单号,备注,",
            "2026-12-08 10:00:00,购物,某商城,,蓝牙耳机,支出,89.00,余额宝,交易成功,T1,,,",
            "2026-12-08 12:00:00,购物,某商城,,蓝牙耳机退款,支出,89.00,余额宝,全额退款成功,T2,,,",
            "2026-12-08 12:00:05,退款,某商城,,蓝牙耳机退款,收入,89.00,余额宝,退款成功,T3,,,",
        ).joinToString("\r\n")
        val result = AlipayCsvParser.parse(csv.toByteArray(Charsets.UTF_8))
        assertEquals(3, result.rows.size)
        assertTrue(result.rows.first { it.id == "T1" }.counted)
        // 被标记「全额退款成功」的扣款不参与支出统计，但明细里保留
        assertEquals(false, result.rows.first { it.id == "T2" }.counted)
        assertTrue(result.rows.first { it.id == "T3" }.counted)
    }
}
