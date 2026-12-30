package com.palmzzu.app.ui.pickup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.palmzzu.app.AppGraph
import com.palmzzu.app.domain.pickup.IdentityCode
import com.palmzzu.app.domain.pickup.PickupCodeBackfill
import com.palmzzu.app.domain.pickup.PickupDetail
import com.palmzzu.app.domain.pickup.PickupPackage
import com.palmzzu.app.domain.pickup.PickupSearchOutcome
import com.palmzzu.app.domain.pickup.PickupSource
import com.palmzzu.app.domain.pickup.PickupSyncReport
import com.palmzzu.app.domain.pickup.PddQrCode
import com.palmzzu.app.domain.pickup.PddQrPollOutcome
import com.palmzzu.app.domain.pickup.PddQrSession
import com.palmzzu.app.domain.pickup.PddVerifyPlan
import com.palmzzu.app.domain.pickup.PddVerifySubmitResult
import com.palmzzu.app.domain.pickup.PickupUiStatus
import com.palmzzu.app.domain.pickup.PlatformLoginState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 快递取件页 ViewModel。
 *
 * 直接经 `AppGraph.pickupRepository` 取数（ui 不 import data 内部包，架构护栏要求）；
 * 包裹列表 / 地址本 / 登录状态都是仓库的 StateFlow，这里只包一层动作并把异常转成回调。
 */
class PickupViewModel : ViewModel() {

    val packages: StateFlow<List<PickupPackage>> = AppGraph.pickupRepository.packages
    val loginStates: StateFlow<Map<PickupSource, PlatformLoginState>> = AppGraph.pickupRepository.loginStates
    val platformErrors: StateFlow<Map<PickupSource, String>> = AppGraph.pickupRepository.platformErrors
    val lastSyncAt: StateFlow<Long> = AppGraph.pickupRepository.lastSyncAt
    val unseenArrivalIds: StateFlow<Set<String>> = AppGraph.pickupRepository.unseenArrivalIds
    val authLoaded: StateFlow<Boolean> = AppGraph.pickupRepository.authLoaded

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    private val _backfilling = MutableStateFlow(false)
    val backfilling: StateFlow<Boolean> = _backfilling.asStateFlow()

    /**
     * 无码待取件按快递单号查菜鸟补取件码。
     * [manual]=true 用于「一键补全」/ 卡片「获取取件码」（结果提示、未登录也提示）；
     * [targetId] 指定单条（忽略每日重查节流）。
     */
    fun backfillPickupCodes(
        manual: Boolean = true,
        targetId: String? = null,
        onResult: (PickupCodeBackfill) -> Unit = {},
    ) {
        if (_backfilling.value) return
        _backfilling.value = true
        viewModelScope.launch {
            val result = runCatching {
                AppGraph.pickupRepository.backfillPickupCodes(manual = manual, targetId = targetId)
            }.getOrElse { PickupCodeBackfill() }
            _backfilling.value = false
            onResult(result)
        }
    }

    /** 清理过期 +（有短信权限时）扫描近 3 天已读短信；不走节流 */
    fun refreshLocal(hasSmsPermission: Boolean) {
        viewModelScope.launch {
            AppGraph.pickupRepository.load()
            AppGraph.pickupRepository.refreshLocal(hasSmsPermission)
        }
    }

    /** 平台同步（10 分钟节流；force 用于下拉/刷新按钮）；[onDone] 仅在手动同步时用于结果反馈 */
    fun refreshPlatforms(force: Boolean = false, onDone: ((Result<PickupSyncReport>) -> Unit)? = null) {
        if (_syncing.value) return
        _syncing.value = true
        viewModelScope.launch {
            val result = runCatching { AppGraph.pickupRepository.refreshPlatforms(force) }
            _syncing.value = false
            onDone?.invoke(result)
        }
    }

    fun markArrivalsSeen() {
        viewModelScope.launch { runCatching { AppGraph.pickupRepository.markArrivalsSeen() } }
    }

    fun logout(source: PickupSource, onResult: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch {
            val result = runCatching { AppGraph.pickupRepository.logout(source) }
            onResult(result)
        }
    }

    fun sendSmsCode(
        source: PickupSource,
        phone: String,
        payload: Map<String, String> = emptyMap(),
        onResult: (Result<Unit>) -> Unit = {},
    ) {
        viewModelScope.launch {
            val result = runCatching { AppGraph.pickupRepository.sendSmsCode(source, phone, payload) }
            onResult(result)
        }
    }

    fun loginWithSmsCode(
        source: PickupSource,
        phone: String,
        code: String,
        payload: Map<String, String> = emptyMap(),
        onResult: (Result<Unit>) -> Unit = {},
    ) {
        viewModelScope.launch {
            val result = runCatching { AppGraph.pickupRepository.loginWithSmsCode(source, phone, code, payload) }
            onResult(result)
        }
    }

    val pddAutoReloginEnabled: StateFlow<Boolean> = AppGraph.pickupRepository.pddAutoReloginEnabled

    fun setPddAutoRelogin(enabled: Boolean) {
        AppGraph.pickupRepository.setPddAutoReloginEnabled(enabled)
    }

    fun loadRememberedPhone(source: PickupSource, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            onResult(runCatching { AppGraph.pickupRepository.rememberedPhone(source) }.getOrNull())
        }
    }

    /** 一键/自动重登：自动发码并在 60s 内从收件箱抓拼多多登录验证码提交。 */
    fun autoReloginPdd(hasSmsPermission: Boolean, onResult: (Result<Unit>) -> Unit) {
        viewModelScope.launch {
            val result = runCatching {
                AppGraph.pickupRepository.autoReloginPddWithSms(hasSmsPermission, isAutomatic = false)
            }
            onResult(result)
        }
    }

    suspend fun createPddQrNow(): Result<PddQrCode> =
        runCatching { AppGraph.pickupRepository.createPddQrCode() }

    suspend fun pollPddQrNow(session: PddQrSession): PddQrPollOutcome =
        AppGraph.pickupRepository.pollPddQr(session)

    suspend fun preparePddQrVerifyNow(session: PddQrSession): Result<PddVerifyPlan> =
        runCatching { AppGraph.pickupRepository.preparePddSecondaryVerify(session) }

    suspend fun submitPddVerifySmsNow(session: PddQrSession, code: String): Result<PddVerifySubmitResult> =
        runCatching { AppGraph.pickupRepository.submitPddVerifySms(session, code) }

    suspend fun submitPddQuizNow(
        session: PddQrSession,
        questionId: Int,
        optionKeys: List<String>,
    ): Result<PddVerifySubmitResult> =
        runCatching { AppGraph.pickupRepository.submitPddQuizAnswer(session, questionId, optionKeys) }

    suspend fun openPddQrWebVerifyNow(session: PddQrSession): String =
        runCatching { AppGraph.pickupRepository.openPddWebVerify(session) }.getOrElse {
            "https://mobile.yangkeduo.com/psnl_verification.html?from=qr_code_login"
        }

    suspend fun finishPddQrVerifyNow(session: PddQrSession): Result<PddVerifySubmitResult> =
        runCatching { AppGraph.pickupRepository.finishPddQrVerify(session) }

    /** 安全验证 WebView 完成后回传网页 Cookie 收尾登录 */
    fun completeLoginVerification(
        source: PickupSource,
        cookies: Map<String, String>,
        onResult: (Result<Unit>) -> Unit = {},
    ) {
        viewModelScope.launch {
            val result = runCatching { AppGraph.pickupRepository.completeLoginVerification(source, cookies) }
            onResult(result)
        }
    }

    fun fetchDetail(pkg: PickupPackage, onResult: (Result<PickupDetail>) -> Unit) {
        viewModelScope.launch {
            onResult(runCatching { AppGraph.pickupRepository.fetchDetail(pkg) })
        }
    }

    fun fetchIdentityCode(onResult: (Result<IdentityCode>) -> Unit) {
        viewModelScope.launch {
            onResult(runCatching { AppGraph.pickupRepository.fetchIdentityCode() })
        }
    }

    fun searchTrackingNo(
        raw: String,
        phoneTail: String? = null,
        onResult: (PickupSearchOutcome) -> Unit,
    ) {
        viewModelScope.launch {
            val outcome = runCatching { AppGraph.pickupRepository.searchByTrackingNo(raw, phoneTail) }
                .getOrElse { PickupSearchOutcome.Failed(it.message ?: "查询失败") }
            onResult(outcome)
        }
    }

    fun saveManualPackage(
        detail: PickupDetail,
        status: PickupUiStatus = PickupUiStatus.WAIT_PICKUP,
        onResult: (Result<PickupPackage>) -> Unit = {},
    ) {
        viewModelScope.launch {
            onResult(runCatching { AppGraph.pickupRepository.saveManualPackage(detail, status) })
        }
    }

    /** 手动添加自定义包裹（快递公司 + 订单号 + 可选取件码/驿站位置） */
    fun addCustomPackage(
        courier: String,
        orderNo: String,
        pickupCode: String = "",
        station: String = "",
        onResult: (Result<PickupPackage>) -> Unit = {},
    ) {
        viewModelScope.launch {
            onResult(
                runCatching {
                    AppGraph.pickupRepository.addCustomPackage(courier, orderNo, pickupCode, station)
                },
            )
        }
    }

    /** 标记已取；[onChanged] 回传操作前的包裹快照（用于 Snackbar 撤销） */
    fun markPicked(id: String, onChanged: (PickupPackage?) -> Unit = {}) {
        val previous = packages.value.firstOrNull { it.id == id }
        viewModelScope.launch {
            AppGraph.pickupRepository.markPicked(id)
            onChanged(previous)
        }
    }

    /** 把已签收改回待取件（恢复取件码） */
    fun markWaiting(id: String) {
        val current = packages.value.firstOrNull { it.id == id } ?: return
        viewModelScope.launch {
            AppGraph.pickupRepository.restore(
                current.copy(status = PickupUiStatus.WAIT_PICKUP, pickedAt = null, manualPicked = false),
            )
        }
    }

    /** 删除；[onChanged] 回传被删包裹（用于 Snackbar 撤销） */
    fun delete(id: String, onChanged: (PickupPackage?) -> Unit = {}) {
        val previous = packages.value.firstOrNull { it.id == id }
        viewModelScope.launch {
            AppGraph.pickupRepository.delete(id)
            onChanged(previous)
        }
    }

    /** 撤销：把包裹恢复成操作前的样子 */
    fun restore(previous: PickupPackage) {
        viewModelScope.launch { AppGraph.pickupRepository.restore(previous) }
    }
}