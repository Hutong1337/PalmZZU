package com.palmzzu.app.data.repo

import android.util.Log
import com.palmzzu.app.data.xuexitong.NoticeFetchResult
import com.palmzzu.app.data.xuexitong.XuexitongLocalDataSource
import com.palmzzu.app.data.xuexitong.XuexitongNoticeClient
import com.palmzzu.app.data.xuexitong.XuexitongNotifier
import com.palmzzu.app.data.xuexitong.XuexitongSessionSource
import com.palmzzu.app.domain.xuexitong.XuexitongLocalSnapshot
import com.palmzzu.app.domain.xuexitong.XuexitongRules
import com.palmzzu.app.domain.xuexitong.XuexitongSessionState
import com.palmzzu.app.domain.xuexitong.XuexitongSyncOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 学习通通知仓库（单例，放在 `AppGraph.xuexitongRepository`）。
 *
 * - 会话：只读 [XuexitongSessionSource]（WebView 捕获的 Cookie），没有会话不发任何请求。
 * - 同步：合并新列表 → 补本地已读（服务端说已读的项）→ 按 [XuexitongRules.selectToNotify]
 *   选新未读 → 通知发送成功才把 key 记进 `notified_ids`（发不出去下次还能提醒）。
 * - 首次成功同步（`baselineDone=false`）只落盘不提醒。
 * - 换账号（会话签名变化）清空旧列表/已读/归档/提醒基线。
 * - 状态以 [snapshot] 的 StateFlow 暴露；写操作串行化（[Mutex]），落盘失败不影响内存态。
 */
class XuexitongRepository(
    private val local: XuexitongLocalDataSource,
    private val client: XuexitongNoticeClient,
    private val session: XuexitongSessionSource,
    private val notifier: XuexitongNotifier,
    private val notifyEnabled: suspend () -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
    private val scope: CoroutineScope,
) {
    private val mutex = Mutex()

    private val _snapshot = MutableStateFlow(XuexitongLocalSnapshot())
    val snapshot: StateFlow<XuexitongLocalSnapshot> = _snapshot.asStateFlow()

    private val _sessionState = MutableStateFlow(XuexitongSessionState.NOT_CONNECTED)
    val sessionState: StateFlow<XuexitongSessionState> = _sessionState.asStateFlow()

    /** 会话捕获时间（毫秒）：页面回到前台时对比它变化来判断「是不是刚登录完」 */
    private val _sessionCapturedAt = MutableStateFlow(0L)
    val sessionCapturedAt: StateFlow<Long> = _sessionCapturedAt.asStateFlow()

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    /** 最近一次同步失败的原因（给人看的短句）；成功或开始新一轮同步时清空 */
    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    init {
        scope.launch { reload() }
    }

    /** 重新读取本地快照与会话状态（页面回到前台时调用）。不联网。 */
    suspend fun reload() {
        mutex.withLock {
            val loaded = runCatching { local.snapshot() }.getOrDefault(XuexitongLocalSnapshot())
            val sig = session.signature().orEmpty()
            val next = reconcileAccount(loaded, sig)
            if (next !== loaded) {
                persist(next)
            }
            _snapshot.value = next
            publishSession()
        }
    }

    /** 手动/前台刷新：与 [sync] 同一套逻辑。 */
    suspend fun refresh(): XuexitongSyncOutcome = sync()

    /** 拉取一次通知（Worker 与页面共用）。 */
    suspend fun sync(): XuexitongSyncOutcome = mutex.withLock { doSyncLocked() }

    private suspend fun doSyncLocked(): XuexitongSyncOutcome {
        _syncing.value = true
        try {
            _lastError.value = null
            val cookies = session.current()
            if (cookies.isNullOrBlank() || !session.hasSession()) {
                publishSession()
                return XuexitongSyncOutcome.NoNew
            }
            if (session.isExpired()) {
                publishSession()
                return XuexitongSyncOutcome.SessionExpired
            }
            val loaded = runCatching { local.snapshot() }.getOrDefault(XuexitongLocalSnapshot())
            val sig = session.signature().orEmpty()
            val prev = reconcileAccount(loaded, sig)
            return when (val result = client.fetchNotices(cookies)) {
                NoticeFetchResult.SessionExpired -> {
                    session.markExpired(true)
                    publishSession()
                    XuexitongSyncOutcome.SessionExpired
                }
                is NoticeFetchResult.NetworkError -> {
                    _lastError.value = "网络请求失败（${result.message}）"
                    XuexitongSyncOutcome.Retry
                }
                is NoticeFetchResult.ParseFailed -> {
                    _lastError.value = "通知解析失败（${result.message}）"
                    XuexitongSyncOutcome.Retry
                }
                is NoticeFetchResult.Success -> applySuccess(prev, result, sig)
            }
        } finally {
            _syncing.value = false
        }
    }

    private suspend fun applySuccess(
        prev: XuexitongLocalSnapshot,
        result: NoticeFetchResult.Success,
        sig: String,
    ): XuexitongSyncOutcome {
        val merged = XuexitongRules.mergeNotices(prev.notices, result.notices)
        // 服务端已读的条目补进本地已读集合（未读判断只看本地集合，不会回退）
        val serverReadKeys = merged.filter { !it.serverUnread }.map(XuexitongRules::noticeKey)
        val read = prev.readIds + serverReadKeys
        val notifyOn = runCatching { notifyEnabled() }.getOrDefault(false)
        val toNotify = XuexitongRules.selectToNotify(
            notices = merged,
            notifiedIds = prev.notifiedIds,
            readIds = read,
            archivedIds = prev.archivedIds,
            baselineDone = prev.baselineDone,
            notifyEnabled = notifyOn,
        )
        // 发送失败（无权限 / 渠道被关）不写 notified_ids：开回权限后同一条还能提醒一次。
        // 首次成功同步（baseline）：已有条目全部记为已提醒基线，否则下一轮会把首次见到的旧未读补弹一遍。
        val sent = if (toNotify.isNotEmpty()) notifier.send(toNotify) else false
        val notified = when {
            !prev.baselineDone -> prev.notifiedIds + merged.map(XuexitongRules::noticeKey)
            sent -> prev.notifiedIds + toNotify.map(XuexitongRules::noticeKey)
            else -> prev.notifiedIds
        }
        val next = prev.copy(
            notices = merged,
            readIds = read,
            baselineDone = true,
            lastFetchAt = clock(),
            notifiedIds = notified,
            sessionSig = sig,
        )
        _snapshot.value = next
        persist(next)
        publishSession()
        return XuexitongRules.decideOutcome(
            hasSession = true,
            sessionExpired = false,
            fetchFailed = false,
            toNotify = if (sent) toNotify else emptyList(),
        )
    }

    /** 换账号（签名变化且旧签名非空）→ 旧列表/已读/归档/提醒基线全部作废，只留新签名。 */
    private fun reconcileAccount(s: XuexitongLocalSnapshot, sig: String): XuexitongLocalSnapshot {
        if (s.sessionSig.isNotEmpty() && sig.isNotEmpty() && s.sessionSig != sig) {
            return XuexitongLocalSnapshot(sessionSig = sig)
        }
        if (sig != s.sessionSig) return s.copy(sessionSig = sig)
        return s
    }

    private fun publishSession() {
        _sessionState.value = when {
            !session.hasSession() -> XuexitongSessionState.NOT_CONNECTED
            session.isExpired() -> XuexitongSessionState.EXPIRED
            else -> XuexitongSessionState.CONNECTED
        }
        _sessionCapturedAt.value = session.capturedAt()
    }

    private suspend fun persist(s: XuexitongLocalSnapshot) {
        runCatching { local.write(s) }.onFailure {
            Log.w(TAG, "写入学习通本地存储失败: ${it.javaClass.simpleName}")
        }
    }

    // ── 本地已读 / 归档（立即生效并落盘；重启仍在） ──────────────────────

    suspend fun markRead(key: String) = update { it.copy(readIds = it.readIds + key) }

    suspend fun markUnread(key: String) = update { it.copy(readIds = it.readIds - key) }

    suspend fun markAllRead() = update { s ->
        s.copy(readIds = s.readIds + s.notices.map(XuexitongRules::noticeKey))
    }

    suspend fun archive(key: String) = update { it.copy(archivedIds = it.archivedIds + key) }

    suspend fun unarchive(key: String) = update { it.copy(archivedIds = it.archivedIds - key) }

    private suspend fun update(transform: (XuexitongLocalSnapshot) -> XuexitongLocalSnapshot) {
        mutex.withLock {
            val next = transform(_snapshot.value)
            if (next == _snapshot.value) return
            _snapshot.value = next
            persist(next)
        }
    }

    private companion object {
        const val TAG = "XuexitongRepo"
    }
}
