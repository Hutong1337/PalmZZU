package com.palmzzu.app.data.repo

import com.palmzzu.app.data.db.LiuShuiTxnDao
import com.palmzzu.app.data.db.LiuShuiTxnEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 删除相关逻辑的单测：只验证「空集合不产生 SQL、非空集合原样传给 DAO」这两点。
 *
 * 真正的 SQL 行为由 Room 负责，这里用假的 DAO 记录调用参数，避免为了两行逻辑
 * 去起一个 in-memory 数据库（那是 androidTest 的活）。
 */
class LiuShuiRepositoryDeleteTest {

    private class FakeDao : LiuShuiTxnDao {
        var lastIds: List<String>? = null
        var clearCalls = 0
        var insertResult: List<Long> = emptyList()
        var updated: LiuShuiTxnEntity? = null

        override suspend fun insertIgnore(items: List<LiuShuiTxnEntity>): List<Long> = insertResult

        override fun observeAll(): Flow<List<LiuShuiTxnEntity>> = flowOf(emptyList())

        override suspend fun clear() {
            clearCalls++
        }

        override suspend fun deleteById(id: String): Int = 0

        override suspend fun deleteByIds(ids: List<String>): Int {
            lastIds = ids
            return ids.size
        }

        override suspend fun updateDetails(id: String, source: String, note: String, category: String) = Unit

        override suspend fun updateBillFields(
            id: String,
            ts: Long,
            direction: Int,
            amountCents: Long,
            counterpart: String,
            goods: String,
            type: String,
            status: String,
            refundCents: Long,
            counted: Boolean,
        ) {
            updated = LiuShuiTxnEntity(
                id = id,
                source = "alipay",
                ts = ts,
                direction = direction,
                amountCents = amountCents,
                counterpart = counterpart,
                goods = goods,
                type = type,
                status = status,
                refundCents = refundCents,
                counted = counted,
                importedAt = 0L,
            )
        }
    }

    @Test
    fun `批量删除空集合不调用数据库`() = runBlocking {
        val dao = FakeDao()
        val repo = LiuShuiRepository(dao)

        val deleted = repo.deleteMany(emptyList())

        assertEquals(0, deleted)
        assertEquals(null, dao.lastIds)
    }

    @Test
    fun `批量删除把 id 原样传给 DAO`() = runBlocking {
        val dao = FakeDao()
        val repo = LiuShuiRepository(dao)

        val deleted = repo.deleteMany(listOf("a", "b", "c"))

        assertEquals(3, deleted)
        assertEquals(listOf("a", "b", "c"), dao.lastIds)
    }

    @Test
    fun `清空全部走 DAO 的 clear`() = runBlocking {
        val dao = FakeDao()
        val repo = LiuShuiRepository(dao)

        repo.deleteAll()

        assertEquals(1, dao.clearCalls)
        assertTrue(dao.lastIds == null)
    }

    @Test
    fun `重复导入同一单号会刷新退款与金额字段`() = runBlocking {
        val dao = FakeDao().apply { insertResult = listOf(-1L) }
        val repo = LiuShuiRepository(dao)
        val csv = listOf(
            "交易时间,交易分类,交易对方,对方账号,商品说明,收/支,金额,收/付款方式,交易状态,交易订单号,商家订单号,成功退款（元）,备注",
            "2026-12-08 10:00:00,购物,某商城,,蓝牙耳机,支出,100.00,余额宝,交易成功,P1,,20.00,",
        ).joinToString("\r\n")

        val outcome = repo.importAlipayCsv(csv.toByteArray(Charsets.UTF_8))

        assertEquals(0, outcome.inserted)
        assertEquals(1, outcome.duplicates)
        assertEquals("P1", dao.updated?.id)
        assertEquals(8000L, dao.updated?.amountCents)
        assertEquals(2000L, dao.updated?.refundCents)
    }
}
