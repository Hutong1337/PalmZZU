package com.palmzzu.app.data.db

import com.palmzzu.app.domain.LiuShuiTxn
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 实体 ↔ 领域模型的映射测试。
 *
 * 为什么要单独测这一层：`domain` 与 `ui` 都不再直接拿 Room 实体，所有字段都得经过
 * `toDomain()` / `toEntity()` 两次赋值。这类"手抄字段"的映射最容易在**新增字段时漏一行**
 * （漏了不会编译报错，只会让数据在新旧路径之间悄悄丢值），所以用逐字段断言 + 往返相等把它钉住。
 */
class LiuShuiMappingTest {

    /** 刻意给每个字段都填非默认值：默认值相同会让"漏抄"看起来也是对的。 */
    private val entity = LiuShuiTxnEntity(
        id = "2026120812345678",
        source = "alipay",
        ts = 1_766_000_000_000,
        direction = -1,
        amountCents = 1_234,
        counterpart = "郑州大学后勤",
        goods = "食堂消费",
        type = "即时到账交易",
        status = "交易成功",
        refundCents = 100,
        counted = true,
        importedAt = 1_766_000_100_000,
        userSource = "生活费",
        note = "午饭",
        manualCategory = "FOOD",
    )

    @Test
    fun `实体转领域模型逐字段一致`() {
        val d = entity.toDomain()

        assertEquals(entity.id, d.id)
        assertEquals(entity.source, d.source)
        assertEquals(entity.ts, d.ts)
        assertEquals(entity.direction, d.direction)
        assertEquals(entity.amountCents, d.amountCents)
        assertEquals(entity.counterpart, d.counterpart)
        assertEquals(entity.goods, d.goods)
        assertEquals(entity.type, d.type)
        assertEquals(entity.status, d.status)
        assertEquals(entity.refundCents, d.refundCents)
        assertEquals(entity.counted, d.counted)
        assertEquals(entity.importedAt, d.importedAt)
        assertEquals(entity.userSource, d.userSource)
        assertEquals(entity.note, d.note)
        assertEquals(entity.manualCategory, d.manualCategory)
    }

    @Test
    fun `实体到领域模型再转回实体不丢字段`() {
        assertEquals(entity, entity.toDomain().toEntity())
    }

    @Test
    fun `领域模型默认字段转实体后仍是空串而不是 null 语义`() {
        val txn = LiuShuiTxn(
            id = "manual-1",
            source = "manual",
            ts = 1_766_000_000_000,
            direction = 1,
            amountCents = 5_000,
            counterpart = "兼职工资",
            goods = "",
            type = "手动记账",
            status = "交易成功",
            refundCents = 0,
            counted = true,
            importedAt = 1_766_000_000_000,
        )
        val back = txn.toEntity()

        assertEquals("", back.userSource)
        assertEquals("", back.note)
        assertEquals("", back.manualCategory)
        assertEquals(txn, back.toDomain())
    }
}
