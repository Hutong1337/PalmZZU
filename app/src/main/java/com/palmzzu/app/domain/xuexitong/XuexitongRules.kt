package com.palmzzu.app.domain.xuexitong

/**
 * 学习通通知的纯规则（无 Android 依赖，可纯 JVM 单测）。
 *
 * 已读/归档一律按 [noticeKey] 记在本地集合里；服务端说"已读"（serverUnread=false）的
 * 条目在合并时会被补进本地已读集合，所以列表里「未读」= 不在已读集合里且未归档。
 */
object XuexitongRules {

    const val MAX_NOTICES = 200

    /** 通知的稳定去重键：优先 id；缺 id 时用 标题+发送人+时间 的稳定哈希兜底。 */
    fun noticeKey(n: XuexitongNotice): String {
        val id = n.id.trim()
        if (id.isNotEmpty()) return id
        val raw = "${n.title}\u0001${n.sender}\u0001${n.timeMillis}\u0001${n.timeText}"
        return "nohash:" + raw.hashCode().toString(16)
    }

    /**
     * 相对旧列表的"新未读"：在 new 里、服务端未读、本地未读、且旧列表里没有。
     * 只用于统计/展示辅助，是否发系统通知由 [selectToNotify] + notifiedIds 决定。
     */
    fun newUnreadIds(
        old: List<XuexitongNotice>,
        new: List<XuexitongNotice>,
        localRead: Set<String>,
    ): Set<String> {
        val oldKeys = old.map(::noticeKey).toSet()
        return new.asSequence()
            .filter { it.serverUnread }
            .map { it to noticeKey(it) }
            .filter { (_, key) -> key !in localRead && key !in oldKeys }
            .map { it.second }
            .toSet()
    }

    /**
     * 合并新旧通知：新列表在前（按服务端顺序，按 key 去重），旧列表里新列表没有的追加在后，
     * 截断到 [MAX_NOTICES]。已读/归档是独立集合，不在这里改动。
     */
    fun mergeNotices(
        old: List<XuexitongNotice>,
        new: List<XuexitongNotice>,
        limit: Int = MAX_NOTICES,
    ): List<XuexitongNotice> {
        val seen = LinkedHashSet<String>()
        val merged = ArrayList<XuexitongNotice>(minOf(limit, old.size + new.size))
        for (n in new) {
            val key = noticeKey(n)
            if (seen.add(key)) merged.add(n)
            if (merged.size >= limit) return merged
        }
        for (n in old) {
            val key = noticeKey(n)
            if (seen.add(key)) merged.add(n)
            if (merged.size >= limit) return merged
        }
        return merged
    }

    /** 可见列表：未读 / 全部（不含归档）/ 归档。 */
    fun visibleNotices(
        notices: List<XuexitongNotice>,
        readIds: Set<String>,
        archivedIds: Set<String>,
        filter: NoticeFilter,
    ): List<XuexitongNotice> = notices.filter { n ->
        val key = noticeKey(n)
        when (filter) {
            NoticeFilter.ARCHIVED -> key in archivedIds
            NoticeFilter.ALL -> key !in archivedIds
            NoticeFilter.UNREAD -> key !in archivedIds && key !in readIds
        }
    }

    /** 未读数：未归档且不在本地已读集合里。 */
    fun unreadCount(
        notices: List<XuexitongNotice>,
        readIds: Set<String>,
        archivedIds: Set<String>,
    ): Int = notices.count { n ->
        val key = noticeKey(n)
        key !in archivedIds && key !in readIds
    }

    /**
     * 选出本次应该弹系统通知的条目：
     * 首次同步（baseline 未完成）不提醒；关闭通知开关不提醒；已提醒/本地已读/已归档的不再提醒；
     * 只提醒服务端未读的条目。
     */
    fun selectToNotify(
        notices: List<XuexitongNotice>,
        notifiedIds: Set<String>,
        readIds: Set<String>,
        archivedIds: Set<String>,
        baselineDone: Boolean,
        notifyEnabled: Boolean,
    ): List<XuexitongNotice> {
        if (!baselineDone || !notifyEnabled) return emptyList()
        return notices.filter { n ->
            val key = noticeKey(n)
            n.serverUnread && key !in notifiedIds && key !in readIds && key !in archivedIds
        }
    }

    /**
     * 同步结果状态机：
     * 无会话 → NoNew（不请求）；会话过期 → SessionExpired；请求失败 → Retry；
     * 有要提醒的新未读 → HasNew；否则 NoNew。
     */
    fun decideOutcome(
        hasSession: Boolean,
        sessionExpired: Boolean,
        fetchFailed: Boolean,
        toNotify: List<XuexitongNotice>,
    ): XuexitongSyncOutcome = when {
        !hasSession -> XuexitongSyncOutcome.NoNew
        sessionExpired -> XuexitongSyncOutcome.SessionExpired
        fetchFailed -> XuexitongSyncOutcome.Retry
        toNotify.isNotEmpty() -> XuexitongSyncOutcome.HasNew(toNotify)
        else -> XuexitongSyncOutcome.NoNew
    }
}
