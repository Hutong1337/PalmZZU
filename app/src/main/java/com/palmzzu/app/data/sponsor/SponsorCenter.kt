package com.palmzzu.app.data.sponsor

import com.palmzzu.app.AppGraph
import com.palmzzu.app.domain.AppTheme
import com.palmzzu.app.domain.RedeemResult
import com.palmzzu.app.domain.ThemePreset
import java.time.Duration
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 赞助状态的进程内入口：关于页显示标识、订单兑付都走这里。
 *
 * 为什么要有这一层：`SponsorStore` 是 data.prefs 的实现细节，ui 不许直接 import
 * （见 `tools/check-architecture.sh` 的 ui 规则）。ui 只通过 `AppGraph.sponsorCenter`
 * 拿到几个 `StateFlow` 与两个方法，和 `UpdateCenter` 是同一种写法。
 *
 * 与 `SponsorStore` 的分工：
 *  · Store —— 真相，落在 DataStore，决定是否显示赞助者标识与感谢性权益；
 *  · Center —— 给界面看的投影 + 兑换动作，含"进行中"与"上次结果"两个瞬时状态。
 */
object SponsorCenter {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _isSponsor = MutableStateFlow(false)

    /** 是否在赞助有效期内；关于页据此显示「赞助者」标识 */
    val isSponsor: StateFlow<Boolean> = _isSponsor

    private val _until = MutableStateFlow<String?>(null)

    /** 到期日（ISO-8601）；未赞助为 null */
    val until: StateFlow<String?> = _until

    private val _redeeming = MutableStateFlow(false)

    /** 兑换请求进行中：界面用它禁用按钮并显示进度 */
    val redeeming: StateFlow<Boolean> = _redeeming

    private val _lastResult = MutableStateFlow<RedeemResult?>(null)

    /** 最近一次兑换结果；null = 本次进入后再没试过 */
    val lastResult: StateFlow<RedeemResult?> = _lastResult

    init {
        // 赞助状态一变（兑换、清除）立刻同步；每天零点再算一次，跨天到期能立即回落
        scope.launch {
            AppGraph.sponsorStore.isSponsorFlow.collect { active -> apply(active) }
        }
        scope.launch {
            while (true) {
                delay(msUntilNextMidnight())
                read()
            }
        }
    }

    /** 读一次本地状态。开屏/关于页进入时调；失败按"非赞助者"处理，绝不误显示标识 */
    fun refresh() {
        scope.launch { read() }
    }

    /**
     * 兑换：联网提交订单号。
     *
     * 只有服务端明确回 `ok + until` 时才写本地状态——任何中间状态（超时、500、200 但缺字段）
     * 都不落库，避免用户拿到一个来历不明的 4 年。
     */
    suspend fun redeem(orderNo: String): RedeemResult {
        _redeeming.value = true
        return try {
            val result = SponsorVerifier.claim(orderNo)
            if (result is RedeemResult.Ok) {
                runCatching { AppGraph.sponsorStore.activateUntil(result.until) }
            }
            _lastResult.value = result
            read()
            result
        } finally {
            _redeeming.value = false
        }
    }

    /** 兑换弹窗关闭时清掉上一次结果，避免下次打开看到旧提示 */
    fun clearResult() {
        _lastResult.value = null
    }

    private suspend fun read() {
        apply(runCatching { AppGraph.sponsorStore.isSponsor() }.getOrDefault(false))
    }

    private suspend fun apply(active: Boolean) {
        _isSponsor.value = active
        _until.value = if (active) runCatching { AppGraph.sponsorStore.until() }.getOrNull() else null
        if (!active) revokeThemeIfNeeded()
    }

    /**
     * 赞助失效后「掌灯」主题必须立即不可用。
     *
     * Store 里记的是枚举名，光在界面上隐藏入口不够——旧偏好会继续生效。
     * 这里把选择清回默认，让 App、桌面小组件（它们直接读 prefs）一起回落。
     */
    private suspend fun revokeThemeIfNeeded() {
        val prefs = runCatching { AppGraph.uiPrefsStore.flow.first() }.getOrNull() ?: return
        if (prefs.themePreset == ThemePreset.LAMP) {
            runCatching { AppGraph.uiPrefsStore.setThemePreset(ThemePreset.DYNAMIC) }
        }
        // AUI-2.0（旧「掌灯」主题）仍是赞助者专属：到期立即写回免费默认 AUI-1.0，
        // 让 App、桌面小组件与所有直接读 prefs 的地方一起回落。
        if (prefs.appTheme == AppTheme.AUI_2_0) {
            runCatching { AppGraph.uiPrefsStore.setAppTheme(AppTheme.AUI_1_0) }
        }
    }

    private fun msUntilNextMidnight(): Long {
        val now = LocalDateTime.now()
        val next = now.toLocalDate().plusDays(1).atStartOfDay()
        return Duration.between(now, next).toMillis().coerceAtLeast(1_000L)
    }
}
