package com.palmzzu.app.data.repo

import com.palmzzu.app.data.xuexitong.XuexitongSignGateway
import com.palmzzu.app.domain.xuexitong.LocationSignRequest
import com.palmzzu.app.domain.xuexitong.SignActiveInfo
import com.palmzzu.app.domain.xuexitong.SignActivity
import com.palmzzu.app.domain.xuexitong.SignCourse
import com.palmzzu.app.domain.xuexitong.SignFetchResult
import com.palmzzu.app.domain.xuexitong.SignFlowResult
import com.palmzzu.app.domain.xuexitong.SignKind
import com.palmzzu.app.domain.xuexitong.SignSessionState
import com.palmzzu.app.domain.xuexitong.SignStopReason
import com.palmzzu.app.domain.xuexitong.XuexitongSignRules
import com.palmzzu.app.data.xuexitong.XuexitongSessionSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex

/**
 * 学习通定位签到仓库（单例，挂在 `AppGraph.xuexitongSignRepository`）。
 *
 * - 会话：只读 [XuexitongSessionSource]（WebView 捕获的 Cookie；要求含 `_uid`/`UID` 与 `fid`），
 *   未连接 / 已失效 / 缺字段都**零请求**，由页面引导去「作业系统 → 学习通」重登。
 * - NeedLogin：与通知仓库共用同一个 `xuexitongSession` 实例，回写 `markExpired(true)`，
 *   两个页面的会话状态保持一致。
 * - 防重复提交：`submitLocationSign` 用 `Mutex.tryLock()`，连点第二次直接返回
 *   [SignFlowResult.Busy]，不会重复发 `sign` 请求。
 * - 流程固定：`preSign`（PC 入口，失败兜底旧入口，已结束/需重登/限流即停）→
 *   `analysis` → `analysis2` → 等 500ms → `sign`（不重试）→ 重新拉活动列表做两路对照。
 * - 坐标抖动：仅 [SignKind.LOCATION_SUBMIT] 且开关打开时，交给纯函数 [jitterShift]
 *   （默认约 8 米内微调，半径可注入供单测）；不提交位置的定位签到不带坐标。
 */
class XuexitongSignRepository(
    private val client: XuexitongSignGateway,
    private val session: XuexitongSessionSource,
    jitterRadiusM: Double = XuexitongSignRules.JITTER_RADIUS_M,
    private val jitterShift: (Double, Double) -> Pair<String, String> = { lat, lon ->
        XuexitongSignRules.shiftLocation(lat, lon, jitterRadiusM)
    },
) {
    private val mutex = Mutex()

    private val _sessionState = MutableStateFlow(computeSessionState())
    val sessionState: StateFlow<SignSessionState> = _sessionState.asStateFlow()

    private val _submitting = MutableStateFlow(false)
    val submitting: StateFlow<Boolean> = _submitting.asStateFlow()

    /** 重新读取会话状态（页面回到前台时调用）。不联网。 */
    fun reload() {
        publishSession()
    }

    /** 当前会话签名（页面据此识别「换了账号」，清空输入与结果缓存）。 */
    fun sessionSignature(): String? = session.signature()

    // ───────────────────────── 只读接口 ─────────────────────────

    suspend fun fetchCourses(): SignFetchResult<List<SignCourse>> {
        val sg = session.signSession()
        if (sg == null) {
            publishSession()
            return SignFetchResult.NeedLogin(notReadyMessage(computeSessionState()))
        }
        return handleLogin(client.fetchCourses(sg.cookie))
    }

    suspend fun fetchActiveInfo(activeIdInput: String): SignFetchResult<SignActiveInfo> {
        val sg = session.signSession()
        if (sg == null) {
            publishSession()
            return SignFetchResult.NeedLogin(notReadyMessage(computeSessionState()))
        }
        return handleLogin(client.fetchActiveInfo(sg.cookie, activeIdInput))
    }

    suspend fun fetchActiveList(
        courseId: String,
        classId: String,
    ): SignFetchResult<List<SignActivity>> {
        val sg = session.signSession()
        if (sg == null) {
            publishSession()
            return SignFetchResult.NeedLogin(notReadyMessage(computeSessionState()))
        }
        return handleLogin(client.fetchActiveList(sg.cookie, courseId, classId))
    }

    // ───────────────────────── 定位签到 ─────────────────────────

    suspend fun submitLocationSign(request: LocationSignRequest): SignFlowResult {
        if (!mutex.tryLock()) {
            return SignFlowResult.Busy("正在提交上一次签到，请稍候")
        }
        _submitting.value = true
        try {
            val state = computeSessionState()
            val sg = session.signSession()
            if (sg == null || state != SignSessionState.READY) {
                publishSession()
                return SignFlowResult.Stopped(SignStopReason.NOT_READY, notReadyMessage(state))
            }

            val invalid = XuexitongSignRules.validateSignInput(
                activeIdInput = request.activeId,
                courseIdInput = request.courseId,
                classIdInput = request.classId,
                kind = request.kind,
                latitudeInput = request.latitude,
                longitudeInput = request.longitude,
            )
            if (invalid != null) return SignFlowResult.Rejected(invalid)

            val activeId = XuexitongSignRules.parseManualInput(request.activeId).activeId
            val courseId = request.courseId.trim()
            val classId = request.classId.trim()

            // 定位提交：按开关在约 8 米内微调坐标；定位不提交不报坐标（清空后交给客户端拼 URL）
            val submitLocation = request.kind == SignKind.LOCATION_SUBMIT
            var lat = if (submitLocation) request.latitude.trim() else ""
            var lon = if (submitLocation) request.longitude.trim() else ""
            if (submitLocation && request.jitter) {
                val la = lat.toDoubleOrNull()
                val lo = lon.toDoubleOrNull()
                if (la != null && lo != null) {
                    val shifted = jitterShift(la, lo)
                    lat = shifted.first
                    lon = shifted.second
                }
            }
            val address = if (submitLocation) XuexitongSignRules.normalizeAddress(request.address) else ""

            // ① 预签到：失败 / 已结束 / 需重登 / 限流即停，不跳过直接签
            when (val pre = client.preSign(sg.cookie, sg.uid, courseId, classId, activeId)) {
                is SignFetchResult.Ok -> Unit
                is SignFetchResult.NeedLogin -> {
                    markExpiredAndPublish()
                    return SignFlowResult.Stopped(SignStopReason.NEED_LOGIN, pre.message)
                }
                is SignFetchResult.Ended ->
                    return SignFlowResult.Stopped(SignStopReason.ENDED, pre.message)
                is SignFetchResult.RateLimited ->
                    return SignFlowResult.Stopped(SignStopReason.RATE_LIMITED, pre.message)
                is SignFetchResult.NetworkError ->
                    return SignFlowResult.Stopped(SignStopReason.NETWORK, "预签到没通过：${pre.message}")
                is SignFetchResult.ParseFailed ->
                    return SignFlowResult.Stopped(SignStopReason.PARSE, "预签到没通过：${pre.message}")
                is SignFetchResult.Rejected -> return SignFlowResult.Rejected(pre.message)
            }

            // ② 反作弊上报链：网络/解析失败不阻断；需重登 / 限流立即停止
            when (val ac = client.runAntiCheat(sg.cookie, sg.uid, activeId)) {
                is SignFetchResult.NeedLogin -> {
                    markExpiredAndPublish()
                    return SignFlowResult.Stopped(SignStopReason.NEED_LOGIN, ac.message)
                }
                is SignFetchResult.RateLimited ->
                    return SignFlowResult.Stopped(SignStopReason.RATE_LIMITED, ac.message)
                else -> Unit
            }

            // ③ 真正签到：非幂等写操作，不自动重试
            val signResult = client.submitSign(
                cookies = sg.cookie,
                uid = sg.uid,
                fid = sg.fid,
                courseId = courseId,
                classId = classId,
                activeId = activeId,
                kind = request.kind,
                address = address,
                latitude = lat,
                longitude = lon,
            )
            val reply = when (signResult) {
                is SignFetchResult.Ok -> signResult.data
                is SignFetchResult.NeedLogin -> {
                    markExpiredAndPublish()
                    return SignFlowResult.Stopped(SignStopReason.NEED_LOGIN, signResult.message)
                }
                is SignFetchResult.RateLimited ->
                    return SignFlowResult.Stopped(SignStopReason.RATE_LIMITED, signResult.message)
                is SignFetchResult.Ended ->
                    return SignFlowResult.Stopped(SignStopReason.ENDED, signResult.message)
                is SignFetchResult.NetworkError ->
                    return SignFlowResult.Stopped(SignStopReason.NETWORK, "签到请求没发出去：${signResult.message}")
                is SignFetchResult.ParseFailed ->
                    return SignFlowResult.Stopped(SignStopReason.PARSE, signResult.message)
                is SignFetchResult.Rejected -> return SignFlowResult.Rejected(signResult.message)
            }

            // ④ 两路对照：重新拉活动列表看这条活动是不是变成「已签」
            var statusAfter = ""
            when (val list = handleLogin(client.fetchActiveList(sg.cookie, courseId, classId))) {
                is SignFetchResult.Ok -> {
                    statusAfter = list.data.firstOrNull { it.id == activeId }?.status.orEmpty()
                }
                else -> Unit // 验证列表拉不到：保守按 UNCONFIRMED 算，不宣称成功
            }
            val verdict = XuexitongSignRules.verdict(
                replyOk = reply.ok,
                replyText = reply.serverText,
                statusBefore = request.statusBefore,
                statusAfter = statusAfter,
            )
            val note = XuexitongSignRules.verdictNote(verdict, request.kind, reply.serverText)
            return SignFlowResult.Finished(
                verdict = verdict,
                kind = request.kind,
                activeId = activeId,
                replyOk = reply.ok,
                replyText = reply.serverText,
                statusBefore = request.statusBefore,
                statusAfter = statusAfter,
                note = note,
            )
        } finally {
            _submitting.value = false
            mutex.unlock()
        }
    }

    // ───────────────────────── 内部 ─────────────────────────

    private fun <T> handleLogin(result: SignFetchResult<T>): SignFetchResult<T> {
        if (result is SignFetchResult.NeedLogin) markExpiredAndPublish()
        return result
    }

    private fun markExpiredAndPublish() {
        session.markExpired(true)
        publishSession()
    }

    private fun publishSession() {
        _sessionState.value = computeSessionState()
    }

    private fun computeSessionState(): SignSessionState = when {
        !session.hasSession() || session.current().isNullOrBlank() -> SignSessionState.NOT_CONNECTED
        session.isExpired() -> SignSessionState.EXPIRED
        session.signSession() == null -> SignSessionState.INCOMPLETE
        else -> SignSessionState.READY
    }

    private fun notReadyMessage(state: SignSessionState): String = when (state) {
        SignSessionState.NOT_CONNECTED -> "还没连接学习通，请先到「作业系统 → 学习通」登录"
        SignSessionState.EXPIRED -> "学习通登录已失效，请到「作业系统 → 学习通」重新登录"
        SignSessionState.INCOMPLETE ->
            "当前学习通会话缺少签到所需字段（_uid / fid），请到「作业系统 → 学习通」重新登录"
        SignSessionState.READY -> ""
    }
}