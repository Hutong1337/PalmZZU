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

        override suspend fun insertIgnore(items: List<LiuShuiTxnEntity>): List<Long> = emptyList()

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
}
