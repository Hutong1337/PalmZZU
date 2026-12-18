package com.palmzzu.app.domain.xuexitong

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 学习通通知纯规则：去重键、未读计算、合并、筛选、提醒选择与同步状态机。 */
class XuexitongRulesTest {

    private fun notice(
        id: String = "",
        title: String = "通知标题",
        serverUnread: Boolean = true,
        sender: String = "教务处",
        timeText: String = "12-16 10:00",
    ) = XuexitongNotice(
        id = id,
        title = title,
        sender = sender,
        timeText = timeText,
        serverUnread = serverUnread,
    )

    @Test
    fun `noticeKey 优先用 id 并去掉首尾空白`() {
        assertEquals("1001", XuexitongRules.noticeKey(notice(id = " 1001 ")))
    }

    @Test
    fun `noticeKey 缺 id 时用稳定兜底且内容不同键不同`() {
        val a1 = notice(id = "", title = "作业通知")
        val a2 = notice(id = "", title = "作业通知")
        val b = notice(id = "", title = "考试通知")
        assertTrue(XuexitongRules.noticeKey(a1).startsWith("nohash:"))
        assertEquals(XuexitongRules.noticeKey(a1), XuexitongRules.noticeKey(a2))
        assertNotEquals(XuexitongRules.noticeKey(a1), XuexitongRules.noticeKey(b))
    }

    @Test
    fun `newUnreadIds 只算服务端未读且本地未读且旧列表没有的`() {
        val old = listOf(notice(id = "a1"))
        val b2 = notice(id = "b2")
        val c3 = notice(id = "c3", serverUnread = false)
        val new = listOf(notice(id = "a1"), b2, c3)
        assertEquals(setOf("b2"), XuexitongRules.newUnreadIds(old, new, localRead = emptySet()))
        // 本地已读的不算
        assertTrue(XuexitongRules.newUnreadIds(old, new, localRead = setOf("b2")).isEmpty())
    }

    @Test
    fun `mergeNotices 新项在前 旧项补尾 同 key 去重并以新数据为准`() {
        val old = listOf(notice(id = "a1"), notice(id = "a2", title = "旧标题"))
        val new = listOf(notice(id = "b1"), notice(id = "a2", title = "新标题"))
        val merged = XuexitongRules.mergeNotices(old, new)
        assertEquals(listOf("b1", "a2", "a1"), merged.map { it.id })
        assertEquals("新标题", merged.first { it.id == "a2" }.title)
    }

    @Test
    fun `mergeNotices 截断到上限 200 且不重复`() {
        val old = (1..150).map { notice(id = "o$it") }
        val new = (1..100).map { notice(id = "n$it") }
        val merged = XuexitongRules.mergeNotices(old, new)
        assertEquals(XuexitongRules.MAX_NOTICES, merged.size)
        assertEquals(200, merged.size)
        // 前 100 条是新列表顺序，后面补旧列表的剩余项
        assertEquals("n1", merged.first().id)
        assertEquals("n100", merged[99].id)
        assertEquals("o1", merged[100].id)
        assertEquals(merged.size, merged.map { it.id }.toSet().size)
    }

    @Test
    fun `mergeNotices 保留本地已读与归档不受合并影响`() {
        val old = listOf(notice(id = "a1"), notice(id = "a2"))
        val merged = XuexitongRules.mergeNotices(old, listOf(notice(id = "a1"), notice(id = "a3")))
        // 合并只负责列表；已读/归档是独立集合
        val readIds = setOf("a1")
        val archivedIds = setOf("a2")
        val unread = XuexitongRules.visibleNotices(merged, readIds, archivedIds, NoticeFilter.UNREAD)
        assertEquals(listOf("a3"), unread.map { it.id })
    }

    @Test
    fun `visibleNotices 三种筛选与 unreadCount`() {
        val n1 = notice(id = "u1", serverUnread = true)
        val n2 = notice(id = "r1", serverUnread = false)
        val n3 = notice(id = "arch", serverUnread = true)
        val notices = listOf(n1, n2, n3)
        val readIds = setOf("r1")
        val archivedIds = setOf("arch")

        assertEquals(
            listOf("u1"),
            XuexitongRules.visibleNotices(notices, readIds, archivedIds, NoticeFilter.UNREAD).map { it.id },
        )
        assertEquals(
            listOf("u1", "r1"),
            XuexitongRules.visibleNotices(notices, readIds, archivedIds, NoticeFilter.ALL).map { it.id },
        )
        assertEquals(
            listOf("arch"),
            XuexitongRules.visibleNotices(notices, readIds, archivedIds, NoticeFilter.ARCHIVED).map { it.id },
        )
        assertEquals(1, XuexitongRules.unreadCount(notices, readIds, archivedIds))
    }

    @Test
    fun `selectToNotify 首次同步不提醒 关闭开关不提醒`() {
        val n = notice(id = "u1")
        assertTrue(
            XuexitongRules.selectToNotify(
                listOf(n), notifiedIds = emptySet(), readIds = emptySet(), archivedIds = emptySet(),
                baselineDone = false, notifyEnabled = true,
            ).isEmpty(),
        )
        assertTrue(
            XuexitongRules.selectToNotify(
                listOf(n), notifiedIds = emptySet(), readIds = emptySet(), archivedIds = emptySet(),
                baselineDone = true, notifyEnabled = false,
            ).isEmpty(),
        )
    }

    @Test
    fun `selectToNotify 排除已提醒 已读 归档 与服务端已读`() {
        val fresh = notice(id = "fresh")
        val alreadyNotified = notice(id = "done")
        val read = notice(id = "read")
        val archived = notice(id = "arch")
        val serverRead = notice(id = "serverread", serverUnread = false)
        val picked = XuexitongRules.selectToNotify(
            notices = listOf(fresh, alreadyNotified, read, archived, serverRead),
            notifiedIds = setOf("done"),
            readIds = setOf("read"),
            archivedIds = setOf("arch"),
            baselineDone = true,
            notifyEnabled = true,
        )
        assertEquals(listOf("fresh"), picked.map { it.id })
    }

    @Test
    fun `decideOutcome 五个分支`() {
        val n = notice(id = "u1")
        assertEquals(
            XuexitongSyncOutcome.NoNew,
            XuexitongRules.decideOutcome(hasSession = false, sessionExpired = false, fetchFailed = false, toNotify = listOf(n)),
        )
        assertEquals(
            XuexitongSyncOutcome.SessionExpired,
            XuexitongRules.decideOutcome(hasSession = true, sessionExpired = true, fetchFailed = false, toNotify = listOf(n)),
        )
        assertEquals(
            XuexitongSyncOutcome.Retry,
            XuexitongRules.decideOutcome(hasSession = true, sessionExpired = false, fetchFailed = true, toNotify = listOf(n)),
        )
        assertEquals(
            XuexitongSyncOutcome.HasNew(listOf(n)),
            XuexitongRules.decideOutcome(hasSession = true, sessionExpired = false, fetchFailed = false, toNotify = listOf(n)),
        )
        assertEquals(
            XuexitongSyncOutcome.NoNew,
            XuexitongRules.decideOutcome(hasSession = true, sessionExpired = false, fetchFailed = false, toNotify = emptyList()),
        )
    }

    @Test
    fun `通知模型 JSON 往返 默认值与未知分类不崩`() {
        // 与 AppGraph.json 同配置：unknown enum 靠 coerceInputValues 回落到默认值（UNKNOWN）
        val json = kotlinx.serialization.json.Json {
            encodeDefaults = true
            ignoreUnknownKeys = true
            coerceInputValues = true
        }
        val raw = """{"id":"1","title":"作业","category":"NEW_THING","somethingNew":123}"""
        val decoded = json.decodeFromString(XuexitongNotice.serializer(), raw)
        assertEquals("1", decoded.id)
        assertEquals("作业", decoded.title)
        assertEquals(NoticeCategory.UNKNOWN, decoded.category)
        // 缺省 serverUnread = true（泥工序列化默认值）
        assertTrue(decoded.serverUnread)
        assertEquals("", decoded.sender)
        assertEquals(0L, decoded.timeMillis)

        val roundTrip = json.decodeFromString(XuexitongNotice.serializer(), json.encodeToString(XuexitongNotice.serializer(), decoded))
        assertEquals(decoded, roundTrip)
    }
}
