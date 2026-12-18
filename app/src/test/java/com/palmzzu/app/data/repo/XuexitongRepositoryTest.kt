package com.palmzzu.app.data.repo

import com.palmzzu.app.data.xuexitong.NoticeFetchResult
import com.palmzzu.app.data.xuexitong.XuexitongLocalDataSource
import com.palmzzu.app.data.xuexitong.XuexitongNoticeClient
import com.palmzzu.app.data.xuexitong.XuexitongNotifier
import com.palmzzu.app.data.xuexitong.XuexitongSessionSource
import com.palmzzu.app.domain.xuexitong.XuexitongLocalSnapshot
import com.palmzzu.app.domain.xuexitong.XuexitongNotice
import com.palmzzu.app.domain.xuexitong.XuexitongRules
import com.palmzzu.app.domain.xuexitong.XuexitongSessionState
import com.palmzzu.app.domain.xuexitong.XuexitongSyncOutcome
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 学习通通知仓库：用假 store / client / session / notifier / clock 钉住同步语义。 */
class XuexitongRepositoryTest {

    private class FakeLocal(initial: XuexitongLocalSnapshot = XuexitongLocalSnapshot()) : XuexitongLocalDataSource {
        var stored = initial
        var writes = 0
        override suspend fun snapshot(): XuexitongLocalSnapshot = stored
        override suspend fun write(snapshot: XuexitongLocalSnapshot) {
            stored = snapshot
            writes++
        }

        override suspend fun clear() {
            stored = XuexitongLocalSnapshot()
        }
    }

    private class FakeClient : XuexitongNoticeClient {
        var result: NoticeFetchResult = NoticeFetchResult.Success(emptyList())
        var calls = 0
        val cookiesSeen = mutableListOf<String>()
        override suspend fun fetchNotices(cookies: String): NoticeFetchResult {
            calls++
            cookiesSeen += cookies
            return result
        }
    }

    private class FakeSession(
        var cookie: String? = "UID=1; _uid=1",
    ) : XuexitongSessionSource {
        var expired = false
        override fun current(): String? = cookie
        override fun hasSession(): Boolean = cookie != null
        override fun capturedAt(): Long = 123L
        override fun isExpired(): Boolean = expired
        override fun markExpired(value: Boolean) {
            expired = value
        }

        override fun signature(): String? {
            val c = cookie ?: return null
            val uid = Regex("_uid=([^;]+)").find(c)?.groupValues?.get(1)
                ?: Regex("UID=([^;]+)").find(c)?.groupValues?.get(1)
            return uid?.let { "uid:$it" } ?: "hash:${c.hashCode()}"
        }

        override fun clear() {
            cookie = null
        }
    }

    private class FakeNotifier : XuexitongNotifier {
        var result = true
        val sent = mutableListOf<List<XuexitongNotice>>()
        override fun send(notices: List<XuexitongNotice>): Boolean {
            sent += notices
            return result
        }
    }

    private class Harness(scope: TestScope, initial: XuexitongLocalSnapshot = XuexitongLocalSnapshot()) {
        val local = FakeLocal(initial)
        val client = FakeClient()
        val session = FakeSession()
        val notifier = FakeNotifier()
        var notifyOn = true
        var now = 1_000L
        val repo = XuexitongRepository(
            local = local,
            client = client,
            session = session,
            notifier = notifier,
            notifyEnabled = { notifyOn },
            clock = { now },
            scope = scope.backgroundScope,
        )
    }

    private fun notice(id: String, title: String = "通知$id", unread: Boolean = true) =
        XuexitongNotice(id = id, title = title, serverUnread = unread)

    @Test
    fun `无会话不发请求 返回 NoNew`() = runTest {
        val h = Harness(this)
        h.session.cookie = null
        runCurrent()
        assertEquals(XuexitongSyncOutcome.NoNew, h.repo.refresh())
        assertEquals(0, h.client.calls)
        assertEquals(XuexitongSessionState.NOT_CONNECTED, h.repo.sessionState.value)
    }

    @Test
    fun `首次同步只落盘不提醒 且基线内的旧未读下一轮也不补弹`() = runTest {
        val h = Harness(this)
        h.client.result = NoticeFetchResult.Success(listOf(notice("u1"), notice("r1", unread = false)))
        runCurrent()

        val first = h.repo.refresh()
        assertEquals(XuexitongSyncOutcome.NoNew, first)
        assertTrue(h.notifier.sent.isEmpty())
        val snap = h.repo.snapshot.value
        assertTrue(snap.baselineDone)
        assertEquals(2, snap.notices.size)
        assertEquals(1_000L, snap.lastFetchAt)
        // 服务端已读的补进本地已读
        assertTrue("r1" in snap.readIds)
        assertFalse("u1" in snap.readIds)
        // 本地落盘
        assertTrue(h.local.stored.baselineDone)
        assertEquals("UID=1; _uid=1", h.client.cookiesSeen.first())

        // 同一份列表再同步：旧未读算基线，不提醒
        val second = h.repo.refresh()
        assertEquals(XuexitongSyncOutcome.NoNew, second)
        assertTrue(h.notifier.sent.isEmpty())
    }

    @Test
    fun `新未读出现且开关开 提醒一次并写已提醒集合 重复同步不再提醒`() = runTest {
        val h = Harness(this)
        h.client.result = NoticeFetchResult.Success(listOf(notice("u1")))
        runCurrent()
        h.repo.refresh()

        // 新未读 u2 出现
        h.client.result = NoticeFetchResult.Success(listOf(notice("u2"), notice("u1")))
        val outcome = h.repo.refresh()
        assertEquals(XuexitongSyncOutcome.HasNew(listOf(notice("u2"))), outcome)
        assertEquals(1, h.notifier.sent.size)
        assertEquals(listOf("u2"), h.notifier.sent.first().map { it.id })
        assertTrue("u2" in h.repo.snapshot.value.notifiedIds)
        assertEquals(1, h.repo.snapshot.value.notices.count { it.id == "u2" })

        // 重复同步：不重复提醒、列表幂等
        assertEquals(XuexitongSyncOutcome.NoNew, h.repo.refresh())
        assertEquals(1, h.notifier.sent.size)
        assertEquals(2, h.repo.snapshot.value.notices.size)
    }

    @Test
    fun `发送失败不推进已提醒集合 重新打开后可再提醒`() = runTest {
        val h = Harness(this)
        h.client.result = NoticeFetchResult.Success(listOf(notice("u1")))
        runCurrent()
        h.repo.refresh()

        h.client.result = NoticeFetchResult.Success(listOf(notice("u2"), notice("u1")))
        h.notifier.result = false
        val failed = h.repo.refresh()
        assertEquals(XuexitongSyncOutcome.NoNew, failed)
        assertFalse("u2" in h.repo.snapshot.value.notifiedIds)

        h.notifier.result = true
        val retried = h.repo.refresh()
        assertEquals(XuexitongSyncOutcome.HasNew(listOf(notice("u2"))), retried)
        assertTrue("u2" in h.repo.snapshot.value.notifiedIds)
    }

    @Test
    fun `关闭提醒开关时只落库不通知 重新打开后新未读可提醒`() = runTest {
        val h = Harness(this)
        runCurrent()
        h.notifyOn = false
        h.client.result = NoticeFetchResult.Success(listOf(notice("u1")))
        h.repo.refresh() // baseline
        h.client.result = NoticeFetchResult.Success(listOf(notice("u2"), notice("u1")))
        assertEquals(XuexitongSyncOutcome.NoNew, h.repo.refresh())
        assertTrue(h.notifier.sent.isEmpty())
        assertEquals(2, h.repo.snapshot.value.notices.size)
        assertFalse("u2" in h.repo.snapshot.value.notifiedIds)

        h.notifyOn = true
        assertEquals(XuexitongSyncOutcome.HasNew(listOf(notice("u2"))), h.repo.refresh())
        assertEquals(1, h.notifier.sent.size)
    }

    @Test
    fun `会话失效置 SessionExpired 且不再发请求`() = runTest {
        val h = Harness(this)
        runCurrent()
        h.client.result = NoticeFetchResult.SessionExpired
        assertEquals(XuexitongSyncOutcome.SessionExpired, h.repo.refresh())
        assertTrue(h.session.expired)
        assertEquals(XuexitongSessionState.EXPIRED, h.repo.sessionState.value)
        assertEquals(1, h.client.calls)

        // 已失效时再同步：直接 SessionExpired，不发请求
        assertEquals(XuexitongSyncOutcome.SessionExpired, h.repo.refresh())
        assertEquals(1, h.client.calls)
    }

    @Test
    fun `网络或解析失败返回 Retry 并记录错误`() = runTest {
        val h = Harness(this)
        runCurrent()
        h.client.result = NoticeFetchResult.NetworkError("IOException")
        assertEquals(XuexitongSyncOutcome.Retry, h.repo.refresh())
        assertTrue(h.repo.lastError.value != null)

        h.client.result = NoticeFetchResult.ParseFailed("不是合法 JSON")
        assertEquals(XuexitongSyncOutcome.Retry, h.repo.refresh())
        assertTrue(h.repo.lastError.value!!.contains("解析失败"))
    }

    @Test
    fun `已读 未读 全部已读 归档 取消归档 立即生效并落盘`() = runTest {
        val h = Harness(this)
        h.client.result = NoticeFetchResult.Success(listOf(notice("a1"), notice("a2")))
        runCurrent()
        h.repo.refresh()

        h.repo.markRead("a1")
        assertTrue("a1" in h.repo.snapshot.value.readIds)
        assertTrue("a1" in h.local.stored.readIds)

        h.repo.markUnread("a1")
        assertFalse("a1" in h.repo.snapshot.value.readIds)

        h.repo.markAllRead()
        assertTrue(h.repo.snapshot.value.readIds.containsAll(listOf("a1", "a2")))
        assertEquals(0, XuexitongRules.unreadCount(h.repo.snapshot.value.notices, h.repo.snapshot.value.readIds, h.repo.snapshot.value.archivedIds))

        h.repo.archive("a2")
        assertTrue("a2" in h.local.stored.archivedIds)
        assertEquals(listOf("a2"), XuexitongRules.visibleNotices(h.repo.snapshot.value.notices, h.repo.snapshot.value.readIds, h.repo.snapshot.value.archivedIds, com.palmzzu.app.domain.xuexitong.NoticeFilter.ARCHIVED).map { it.id })

        h.repo.unarchive("a2")
        assertFalse("a2" in h.repo.snapshot.value.archivedIds)
        assertFalse("a2" in h.local.stored.archivedIds)
    }

    @Test
    fun `归档与已读在重新同步后不回退`() = runTest {
        val h = Harness(this)
        h.client.result = NoticeFetchResult.Success(listOf(notice("u1"), notice("r1", unread = false)))
        runCurrent()
        h.repo.refresh()
        h.repo.markRead("u1")
        h.repo.archive("u1")

        // 重新同步同一列表
        h.repo.refresh()
        val snap = h.repo.snapshot.value
        assertTrue("u1" in snap.readIds)
        assertTrue("u1" in snap.archivedIds)
        assertEquals(0, XuexitongRules.unreadCount(snap.notices, snap.readIds, snap.archivedIds))
    }

    @Test
    fun `换账号后清空旧列表与已读归档`() = runTest {
        val h = Harness(this)
        h.client.result = NoticeFetchResult.Success(listOf(notice("old1")))
        runCurrent()
        h.repo.refresh()
        h.repo.markRead("old1")
        h.repo.archive("old1")
        assertEquals("uid:1", h.repo.snapshot.value.sessionSig)

        // 换成另一个账号（_uid 变化）
        h.session.cookie = "UID=2; _uid=2"
        h.repo.reload()
        val cleared = h.repo.snapshot.value
        assertTrue(cleared.notices.isEmpty())
        assertTrue(cleared.readIds.isEmpty())
        assertTrue(cleared.archivedIds.isEmpty())
        assertFalse(cleared.baselineDone)
        assertEquals("uid:2", cleared.sessionSig)

        // 新账号列表：只有新数据，旧列表不残留
        h.client.result = NoticeFetchResult.Success(listOf(notice("new1")))
        assertEquals(XuexitongSyncOutcome.NoNew, h.repo.refresh())
        assertEquals(listOf("new1"), h.repo.snapshot.value.notices.map { it.id })
        assertTrue(h.local.stored.readIds.isEmpty())
    }

    @Test
    fun `退出登录清空会话后状态回到未连接`() = runTest {
        val h = Harness(this)
        runCurrent()
        assertEquals(XuexitongSessionState.CONNECTED, h.repo.sessionState.value)
        h.session.clear()
        h.repo.reload()
        assertEquals(XuexitongSessionState.NOT_CONNECTED, h.repo.sessionState.value)
        assertEquals(XuexitongSyncOutcome.NoNew, h.repo.refresh())
        assertEquals(0, h.client.calls)
    }
}
