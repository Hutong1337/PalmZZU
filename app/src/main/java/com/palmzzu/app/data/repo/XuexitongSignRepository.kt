package com.palmzzu.app.data.repo

import com.palmzzu.app.data.xuexitong.XuexitongSignGateway
import com.palmzzu.app.domain.xuexitong.AttendState
import com.palmzzu.app.domain.xuexitong.AttendStatus
import com.palmzzu.app.domain.xuexitong.LocationSignRequest
import com.palmzzu.app.domain.xuexitong.SignActiveInfo
import com.palmzzu.app.domain.xuexitong.SignActivity
import com.palmzzu.app.domain.xuexitong.SignCourse
import com.palmzzu.app.domain.xuexitong.SignFetchResult
import com.palmzzu.app.domain.xuexitong.SignFlowResult
import com.palmzzu.app.domain.xuexitong.SignKind
import com.palmzzu.app.domain.xuexitong.SignSessionState
import com.palmzzu.app.domain.xuexitong.SignStopReason
import com.palmzzu.app.domain.xuexitong.SignVerdict
import com.palmzzu.app.domain.xuexitong.XuexitongSignRules
import com.palmzzu.app.data.xuexitong.XuexitongSessionSource
import kotlinx.coroutines.delay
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
 * - 流程固定：反地理编码解析街道地址（仅提交位置时，失败即中止不发写请求）→
 *   签前 `getAttendInfo`（已签则直接返回 ALREADY 不重复提交）→ `preSign` →
 *   `analysis` → `analysis2` → `sign`（不重试）→ `getAttendInfo` 有限重查核对个人考勤。
 * - 坐标抖动：仅 [SignKind.LOCATION_SUBMIT] 且开关打开时，交给纯函数 [jitterShift]
 *   （默认约 8 米内微调，半径可注入供单测）；不提交位置的定位签到不带坐标。
 * - 地址口径：`address` 参数与学习通 App 一样传最终坐标的逆地理编码街道地址；
 *   本机常用地点备注 / 教师备注文字只作本地标签，绝不上传。
 */
class XuexitongSignRepository(
    private val client: XuexitongSignGateway,
    private val session: XuexitongSessionSource,
    jitterRadiusM: Double = XuexitongSignRules.JITTER_RADIUS_M,
    private val jitterShift: (Double, Double) -> Pair<String, String> = { lat, lon ->
        XuexitongSignRules.shiftLocation(lat, lon, jitterRadiusM)
    },
    private val sleepMs: suspend (Long) -> Unit = { delay(it) },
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
            // 地址取最终提交坐标反解析出的街道地址；反解析失败绝不退回本机备注，直接中止不发签到
            val address = if (submitLocation) {
                when (val geo = client.reverseGeocodeAddress(lat, lon)) {
                    is SignFetchResult.Ok -> geo.data
                    else -> return SignFlowResult.Rejected(
                        "坐标反解析街道地址失败（${failureMessageOf(geo) ?: "未知原因"}），本次未提交签到；" +
                            "请检查网络后重试，或改用学习通 App 签到",
                    )
                }
            } else ""

            // 签前个人考勤预检查：已签则不重复写；预检查网络/解析失败不阻断正式预签
            var statusBefore = ""
            when (val before = handleLogin(client.fetchAttendStatus(sg.cookie, activeId))) {
                is SignFetchResult.Ok -> {
                    statusBefore = before.data.label
                    if (before.data.signed) {
                        return SignFlowResult.Finished(
                            verdict = SignVerdict.ALREADY,
                            kind = request.kind,
                            activeId = activeId,
                            replyOk = false,
                            replyText = "",
                            statusBefore = before.data.label,
                            statusAfter = before.data.label,
                            note = XuexitongSignRules.verdictNote(SignVerdict.ALREADY, request.kind) + "，本次未重复提交",
                        )
                    }
                }
                is SignFetchResult.NeedLogin ->
                    return SignFlowResult.Stopped(SignStopReason.NEED_LOGIN, before.message)
                is SignFetchResult.RateLimited ->
                    return SignFlowResult.Stopped(SignStopReason.RATE_LIMITED, before.message)
                else -> Unit
            }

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

            // ④ 个人考勤核验（getAttendInfo）：活动列表 status 是活动生命周期不能用来判已签；
            // 服务端写入可能有延迟，对「未签到」按 0.8s / 1.5s 有限重查，限流与需重登立即停止重查。
            var attendAfter: AttendStatus? = null
            var verifyError: String? = null
            if (reply.ok || reply.serverText.contains("已签")) {
                val delays = longArrayOf(0L, ATTEND_RETRY_DELAY_1_MS, ATTEND_RETRY_DELAY_2_MS)
                for (attempt in delays.indices) {
                    if (delays[attempt] > 0L) sleepMs(delays[attempt])
                    when (val res = handleLogin(client.fetchAttendStatus(sg.cookie, activeId))) {
                        is SignFetchResult.Ok -> {
                            verifyError = null
                            attendAfter = res.data
                            if (res.data.state != AttendState.NOT_SIGNED) break
                        }
                        else -> {
                            verifyError = failureMessageOf(res) ?: "考勤核验请求未成功"
                            if (res is SignFetchResult.NetworkError && attempt < delays.lastIndex) continue
                            break
                        }
                    }
                }
            }
            val verdict = XuexitongSignRules.verdict(
                replyOk = reply.ok,
                replyText = reply.serverText,
                attendAfter = attendAfter,
            )
            val baseNote = XuexitongSignRules.verdictNote(verdict, request.kind, reply.serverText, attendAfter)
            val note = if (!verifyError.isNullOrBlank() &&
                verdict != SignVerdict.CONFIRMED && verdict != SignVerdict.ALREADY
            ) {
                "$baseNote（考勤核验异常：$verifyError）"
            } else {
                baseNote
            }
            return SignFlowResult.Finished(
                verdict = verdict,
                kind = request.kind,
                activeId = activeId,
                replyOk = reply.ok,
                replyText = reply.serverText,
                statusBefore = statusBefore,
                statusAfter = attendAfter?.label.orEmpty(),
                note = note,
            )
        } finally {
            _submitting.value = false
            mutex.unlock()
        }
    }

    // ───────────────────────── 内部 ─────────────────────────

    private fun failureMessageOf(res: SignFetchResult<*>): String? = when (res) {
        is SignFetchResult.Ok -> null
        is SignFetchResult.NeedLogin -> res.message
        is SignFetchResult.Ended -> res.message
        is SignFetchResult.NetworkError -> res.message
        is SignFetchResult.ParseFailed -> res.message
        is SignFetchResult.Rejected -> res.message
        is SignFetchResult.RateLimited -> res.message
    }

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

    private companion object {
        const val ATTEND_RETRY_DELAY_1_MS = 800L
        const val ATTEND_RETRY_DELAY_2_MS = 1_500L
    }
}