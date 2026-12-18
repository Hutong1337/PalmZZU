package com.palmzzu.app.ui.xuexitong

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.palmzzu.app.AppGraph
import com.palmzzu.app.data.prefs.UiPrefsStore
import com.palmzzu.app.data.repo.XuexitongRepository
import com.palmzzu.app.domain.xuexitong.NoticeFilter
import com.palmzzu.app.domain.xuexitong.XuexitongLocalSnapshot
import com.palmzzu.app.domain.xuexitong.XuexitongNotice
import com.palmzzu.app.domain.xuexitong.XuexitongRules
import com.palmzzu.app.domain.xuexitong.XuexitongSessionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 学习通通知页的界面状态（快照 + 会话 + 分段筛选的合成视图）。 */
data class XuexitongUiState(
    val snapshot: XuexitongLocalSnapshot = XuexitongLocalSnapshot(),
    val sessionState: XuexitongSessionState = XuexitongSessionState.NOT_CONNECTED,
    val syncing: Boolean = false,
    val lastError: String? = null,
    val filter: NoticeFilter = NoticeFilter.UNREAD,
    val notifyEnabled: Boolean = true,
) {
    val unreadCount: Int
        get() = XuexitongRules.unreadCount(snapshot.notices, snapshot.readIds, snapshot.archivedIds)

    val visible: List<XuexitongNotice>
        get() = XuexitongRules.visibleNotices(snapshot.notices, snapshot.readIds, snapshot.archivedIds, filter)
}

/**
 * 学习通通知页 ViewModel。
 *
 * 默认参数直接接 `AppGraph.xuexitongRepository` / `AppGraph.uiPrefsStore`（构造注入，单测可替换）。
 * 不持有任何登录表单状态 —— 登录只在「作业系统」WebView 里发生。
 */
class XuexitongViewModel(
    private val repo: XuexitongRepository = AppGraph.xuexitongRepository,
    private val prefs: UiPrefsStore = AppGraph.uiPrefsStore,
) : ViewModel() {

    private data class Core(
        val snapshot: XuexitongLocalSnapshot,
        val sessionState: XuexitongSessionState,
        val syncing: Boolean,
        val lastError: String?,
    )

    private val filter = MutableStateFlow(NoticeFilter.UNREAD)

    private val core = combine(
        repo.snapshot, repo.sessionState, repo.syncing, repo.lastError,
    ) { snap, session, syncing, error -> Core(snap, session, syncing, error) }

    val ui: StateFlow<XuexitongUiState> = combine(core, filter, prefs.flow) { c, f, p ->
        XuexitongUiState(
            snapshot = c.snapshot,
            sessionState = c.sessionState,
            syncing = c.syncing,
            lastError = c.lastError,
            filter = f,
            notifyEnabled = p.xuexitongNotifyEnabled,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), XuexitongUiState())

    /** 上次自动刷新时的会话捕获时间：捕获时间变了说明刚登录/重登过，要拉一次 */
    private var lastCaptureAt = 0L

    fun setFilter(value: NoticeFilter) {
        filter.value = value
    }

    /**
     * 页面回到前台：重读会话状态；已连接且（刚登录过 / 还没同步过）就自动刷新。
     * 未连接/已失效时什么都不请求，只更新状态。
     */
    fun onForeground() {
        viewModelScope.launch {
            repo.reload()
            if (repo.sessionState.value != XuexitongSessionState.CONNECTED) return@launch
            val capturedAt = repo.sessionCapturedAt.value
            val neverSynced = repo.snapshot.value.lastFetchAt == 0L
            if (neverSynced || capturedAt != lastCaptureAt) {
                lastCaptureAt = capturedAt
                repo.refresh()
            }
        }
    }

    /** 手动刷新（右上角）：正在同步时不重复触发；未连接时不请求。 */
    fun refresh() {
        if (repo.syncing.value) return
        viewModelScope.launch {
            repo.reload()
            if (repo.sessionState.value == XuexitongSessionState.NOT_CONNECTED) return@launch
            lastCaptureAt = repo.sessionCapturedAt.value
            repo.refresh()
        }
    }

    fun markRead(key: String) {
        viewModelScope.launch { repo.markRead(key) }
    }

    fun markUnread(key: String) {
        viewModelScope.launch { repo.markUnread(key) }
    }

    fun toggleRead(notice: XuexitongNotice) {
        val key = XuexitongRules.noticeKey(notice)
        viewModelScope.launch {
            if (key in repo.snapshot.value.readIds) repo.markUnread(key) else repo.markRead(key)
        }
    }

    fun markAllRead() {
        viewModelScope.launch { repo.markAllRead() }
    }

    fun archive(key: String) {
        viewModelScope.launch { repo.archive(key) }
    }

    fun unarchive(key: String) {
        viewModelScope.launch { repo.unarchive(key) }
    }

    fun setNotifyEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setXuexitongNotifyEnabled(enabled) }
    }
}
