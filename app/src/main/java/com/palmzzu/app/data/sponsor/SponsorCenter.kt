package com.palmzzu.app.data.sponsor

import com.palmzzu.app.AppGraph
import com.palmzzu.app.domain.RedeemResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * 赞助状态的进程内门面：关于页显示标识、兑付流程都在这里收口。
 *
 * 为什么要有这一层：`SponsorStore` 是 data.prefs 的实现细节，ui 不许直接 import
 * （见 `tools/check-architecture.sh` 的 ui 规则）。ui 只通过 `AppGraph.sponsorCenter`
 * 拿到几个 `StateFlow` 与两个方法，和 `UpdateCenter` 是同一种写法。
 *
 * 与 `SponsorStore` 的分工：
 *  · Store —— 真相，落在 DataStore，决定更新走哪条源；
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

    /** 读一次本地状态。关于页进入时调；失败按"非赞助者"处理，绝不误显示标识 */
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
        val active = runCatching { AppGraph.sponsorStore.isSponsor() }.getOrDefault(false)
        _isSponsor.value = active
        _until.value = if (active) runCatching { AppGraph.sponsorStore.until() }.getOrNull() else null
    }
}
