package com.palmzzu.app.domain.xuexitong

import kotlinx.serialization.Serializable

/**
 * 学习通通知（只读同步）。
 *
 * 字段名对齐泥工 `XuexitongNotice` 的序列化描述符（id/title/content/sender/timeText/
 * timeMillis/serverUnread/category/deadline/attachmentName/attachmentUrl/attachmentKind/
 * attachmentSize）；全部带默认值，服务端缺字段或改版新增字段都不会让解析失败。
 *
 * [serverUnread] 缺省为 true：泥工序列化默认值就是 true（缺省字段视为服务端未读）。
 */
@Serializable
data class XuexitongNotice(
    val id: String = "",
    val title: String = "",
    val content: String = "",
    val sender: String = "",
    val timeText: String = "",
    val timeMillis: Long = 0L,
    val serverUnread: Boolean = true,
    val category: NoticeCategory = NoticeCategory.UNKNOWN,
    val deadline: String? = null,
    val attachmentName: String = "",
    val attachmentUrl: String = "",
    val attachmentKind: String = "",
    val attachmentSize: String = "",
)

/** 通知分类；未知/新增分类落 [UNKNOWN]，不抛异常、不丢条目。 */
@Serializable
enum class NoticeCategory { HOMEWORK, SIGNIN, ANNOUNCEMENT, OTHER, UNKNOWN }

/** 通知页分段筛选。 */
enum class NoticeFilter { UNREAD, ALL, ARCHIVED }

/** 通知页展示的会话状态：未连接 / 已连接 / 登录已失效（要回作业系统重登）。 */
enum class XuexitongSessionState { NOT_CONNECTED, CONNECTED, EXPIRED }

/** 同步结果状态机（Worker 与页面手动刷新共用）。 */
sealed interface XuexitongSyncOutcome {
    data class HasNew(val notices: List<XuexitongNotice>) : XuexitongSyncOutcome
    data object NoNew : XuexitongSyncOutcome
    data object SessionExpired : XuexitongSyncOutcome
    data object Retry : XuexitongSyncOutcome
}

/**
 * 本地存储里学习通相关数据的快照（DataStore 持久化对象）。
 *
 * [sessionSig] 是会话签名（优先 `_uid`，否则整串 Cookie 哈希）：签名变了说明换了账号，
 * 旧列表、已读、归档、提醒基线都要清掉。
 */
data class XuexitongLocalSnapshot(
    val notices: List<XuexitongNotice> = emptyList(),
    val readIds: Set<String> = emptySet(),
    val archivedIds: Set<String> = emptySet(),
    val baselineDone: Boolean = false,
    val lastFetchAt: Long = 0L,
    val notifiedIds: Set<String> = emptySet(),
    val sessionSig: String = "",
)
