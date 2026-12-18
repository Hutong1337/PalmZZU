package com.palmzzu.app.data.pickup

import android.util.Log
import com.palmzzu.app.data.pickup.notify.ArrivalNotifier
import com.palmzzu.app.data.pickup.notify.PickupArrivalNotifier
import com.palmzzu.app.data.pickup.platform.PlatformAdapter
import com.palmzzu.app.data.pickup.sms.PickupSmsScanner
import com.palmzzu.app.domain.pickup.Address
import com.palmzzu.app.domain.pickup.AddressDraft
import com.palmzzu.app.domain.pickup.IdentityCode
import com.palmzzu.app.domain.pickup.PickupAddressRules
import com.palmzzu.app.domain.pickup.PickupCodeRules
import com.palmzzu.app.domain.pickup.PickupCredential
import com.palmzzu.app.domain.pickup.PickupDetail
import com.palmzzu.app.domain.pickup.PickupError
import com.palmzzu.app.domain.pickup.PickupGrouping
import com.palmzzu.app.domain.pickup.PickupPackage
import com.palmzzu.app.domain.pickup.PickupSearchOutcome
import com.palmzzu.app.domain.pickup.PickupSource
import com.palmzzu.app.domain.pickup.PickupStationRules
import com.palmzzu.app.domain.pickup.PickupTrackingRules
import com.palmzzu.app.domain.pickup.PickupUiStatus
import com.palmzzu.app.domain.pickup.PlatformLoginState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 快递取件仓库（单例，`AppGraph.pickupRepository`）。
 *
 * 负责：
 * - 包裹列表 [packages] / 地址本 [addresses] 的 StateFlow 与落盘；
 * - 本地提取刷新 [refreshLocal]（短信扫描，不走节流）与通知监听实时入库 [mergeLocal]；
 * - 平台同步 [refreshPlatforms]（10 分钟前台节流、失败按平台降级、首次基线不提醒）；
 * - 平台短信验证码登录/退出/身份码/单号查询/手动保存（不支持扫码、Cookie/令牌粘贴与京东登录）；
 * - 已取 / 撤销 / 删除与保留期清理；地址本增删改与默认地址唯一置顶。
 *
 * 合并语义、保留期规则全是 `domain/pickup/PickupGrouping` 的纯函数；写操作串行化（[mutex]），
 * 网络请求用独立 [syncMutex]，不阻塞本地提取与界面操作。
 */
class PickupRepository(
    private val prefs: PickupLocalDataSource,
    private val addressStore: PickupAddressDataSource,
    private val smsScanner: PickupSmsScanner,
    private val credentialStore: PickupCredentialDataSource,
    private val adapters: Map<PickupSource, PlatformAdapter> = emptyMap(),
    private val arrivalNotifier: ArrivalNotifier = PickupArrivalNotifier.NoOp,
    private val clock: () -> Long = System::currentTimeMillis,
    private val scope: CoroutineScope,
) {
    private val mutex = Mutex()
    private val syncMutex = Mutex()

    private val credentials = LinkedHashMap<PickupSource, PickupCredential>()
    private var baselineSources: Set<String> = emptySet()

    private val _packages = MutableStateFlow<List<PickupPackage>>(emptyList())

    /** 全部包裹（UI 按 [PickupUiStatus] 分段、按驿站分组） */
    val packages: StateFlow<List<PickupPackage>> = _packages.asStateFlow()

    private val _addresses = MutableStateFlow<List<Address>>(emptyList())
    val addresses: StateFlow<List<Address>> = _addresses.asStateFlow()

    private val _lastSyncAt = MutableStateFlow(0L)
    val lastSyncAt: StateFlow<Long> = _lastSyncAt.asStateFlow()

    /** 上次前台节流刷新时间（平台同步用；0 = 未同步过） */
    private val _lastForegroundSyncAt = MutableStateFlow(0L)
    val lastForegroundSyncAt: StateFlow<Long> = _lastForegroundSyncAt.asStateFlow()

    private val _notifiedIds = MutableStateFlow<Set<String>>(emptySet())

    /** 新到未看包裹 id（首页红点；打开快递页后清除） */
    private val _unseenArrivalIds = MutableStateFlow<Set<String>>(emptySet())
    val unseenArrivalIds: StateFlow<Set<String>> = _unseenArrivalIds.asStateFlow()

    /** 只含已保存凭证的平台；UI 缺失视为未登录 */
    private val _loginStates = MutableStateFlow<Map<PickupSource, PlatformLoginState>>(emptyMap())
    val loginStates: StateFlow<Map<PickupSource, PlatformLoginState>> = _loginStates.asStateFlow()

    /** 最近一次各平台错误文案（账号页/调试用） */
    private val _platformErrors = MutableStateFlow<Map<PickupSource, String>>(emptyMap())
    val platformErrors: StateFlow<Map<PickupSource, String>> = _platformErrors.asStateFlow()

    init {
        scope.launch { load() }
    }

    /** 读盘 + 清理过期 + 读凭证（进程启动 / 页面进入时调用；不联网、不扫短信）。 */
    suspend fun load() {
        mutex.withLock {
            val snap = runCatching { prefs.load() }.getOrDefault(PickupLocalSnapshot())
            val now = clock()
            val cleaned = PickupGrouping.cleanup(snap.packages, now).map { PickupStationRules.normalize(it) }
            val notified = PickupGrouping.pruneIds(snap.notifiedIds, cleaned)
            val unseen = PickupGrouping.pruneIds(snap.unseenArrivalIds, cleaned)
            _packages.value = cleaned
            _notifiedIds.value = notified
            _unseenArrivalIds.value = unseen
            _lastSyncAt.value = snap.lastSyncAt
            _lastForegroundSyncAt.value = snap.lastForegroundSyncAt
            baselineSources = snap.baselineSources
            credentials.clear()
            val loadedCreds = runCatching { credentialStore.loadAll() }.getOrDefault(emptyMap())
            credentials.putAll(loadedCreds)
            _loginStates.value = loadedCreds.mapValues { (source, _) ->
                PlatformLoginState(source, loggedIn = true, needRelogin = false)
            }
            if (cleaned != snap.packages) persistPackages(cleaned)
            if (notified != snap.notifiedIds) runCatching { prefs.saveNotifiedIds(notified) }
            if (unseen != snap.unseenArrivalIds) runCatching { prefs.saveUnseenArrivalIds(unseen) }
            val loadedAddresses = runCatching { addressStore.load() }.getOrDefault(emptyList())
            _addresses.value = PickupAddressRules.sort(loadedAddresses)
        }
    }

    /**
     * 本地提取刷新：清理过期 →（有权限时）扫近 3 天已读短信 → 合并入库。
     * **不走平台同步的 10 分钟节流**。无权限时不查短信、不报错。
     */
    suspend fun refreshLocal(hasSmsPermission: Boolean) {
        mutex.withLock {
            val now = clock()
            var current = PickupGrouping.cleanup(_packages.value, now)
            if (hasSmsPermission) {
                val scanned = runCatching { smsScanner.scanSms(now, hasPermission = true) }
                    .onFailure { Log.w(TAG, "短信扫描失败: ${it.javaClass.simpleName}") }
                    .getOrDefault(emptyList())
                current = PickupGrouping.mergeList(current, scanned.map { it.toPackage(PickupSource.SMS) })
            }
            _packages.value = current
            persistPackages(current)
        }
    }

    /** 通知监听实时入库（不走节流）；[source] 必须是本地提取来源（短信/通知）。 */
    suspend fun mergeLocal(extracted: PickupCodeRules.ExtractedPickup, source: PickupSource) {
        if (!source.isLocalExtract) return
        mutex.withLock {
            val now = clock()
            val incoming = extracted.toPackage(source)
            val current = PickupGrouping.mergeList(PickupGrouping.cleanup(_packages.value, now), listOf(incoming))
            _packages.value = current
            persistPackages(current)
        }
    }

    /** 合并一个包裹（平台同步 / 单号查询保存共用）；同 id 走 [PickupGrouping.mergePackage]。 */
    suspend fun merge(item: PickupPackage) = mergeAll(listOf(item))

    suspend fun mergeAll(items: List<PickupPackage>) {
        if (items.isEmpty()) return
        mutex.withLock {
            val current = PickupGrouping.mergeList(_packages.value, items)
            _packages.value = current
            persistPackages(current)
        }
    }

    /** 标记已取：本地置 `PICKED + pickedAt`；之后平台同步仍返回待取件也不回退。 */
    suspend fun markPicked(id: String) {
        mutex.withLock {
            val now = clock()
            val current = _packages.value.map { p ->
                if (p.id != id) p else p.copy(status = PickupUiStatus.PICKED, pickedAt = now, updatedAt = now)
            }
            if (current == _packages.value) return
            _packages.value = current
            persistPackages(current)
        }
    }

    /** 撤销用：把包裹恢复成之前的样子（同 id 覆盖；已被清理则追加回去）。 */
    suspend fun restore(previous: PickupPackage) {
        mutex.withLock {
            val exists = _packages.value.any { it.id == previous.id }
            val current = if (exists) {
                _packages.value.map { if (it.id == previous.id) previous else it }
            } else {
                _packages.value + previous
            }
            _packages.value = current
            persistPackages(current)
        }
    }

    suspend fun delete(id: String) {
        mutex.withLock {
            val current = _packages.value.filter { it.id != id }
            if (current.size == _packages.value.size) return
            _packages.value = current
            persistPackages(current)
        }
    }

    // ── 平台同步 / 登录 / 查询 ─────────────────────────────

    /** 退出登录：清凭证 + 删该平台全部包裹 + 移出基线/已通知/未看集合。 */
    suspend fun logout(source: PickupSource) {
        mutex.withLock {
            credentials.remove(source)
            runCatching { credentialStore.clear(source) }
            val remaining = _packages.value.filter { it.source != source }
            val notified = PickupGrouping.pruneIds(_notifiedIds.value, remaining)
            val unseen = PickupGrouping.pruneIds(_unseenArrivalIds.value, remaining)
            baselineSources = baselineSources - source.name
            _packages.value = remaining
            _notifiedIds.value = notified
            _unseenArrivalIds.value = unseen
            _loginStates.value = _loginStates.value - source
            _platformErrors.value = _platformErrors.value - source
            persistPackages(remaining)
            runCatching { prefs.saveNotifiedIds(notified) }
            runCatching { prefs.saveUnseenArrivalIds(unseen) }
            runCatching { prefs.saveBaselineSources(baselineSources) }
        }
    }

    /**
     * 平台同步（前台 10 分钟节流；force 绕过）。开头用独立 `syncMutex`，不占用本地写锁。
     * 任何平台级异常都降级为状态/错误文案，不向 UI/Worker 抛。
     */
    suspend fun refreshPlatforms(force: Boolean = false) {
        syncMutex.withLock {
            val now = clock()
            if (!force && now - _lastForegroundSyncAt.value < FOREGROUND_THROTTLE_MS) return

            val creds = mutex.withLock {
                if (credentials.isEmpty()) {
                    runCatching { credentialStore.loadAll() }.getOrDefault(emptyMap()).let { credentials.putAll(it) }
                }
                credentials.toMap()
            }

            for (source in PLATFORM_ORDER) {
                val adapter = adapters[source] ?: continue
                val credential = creds[source] ?: continue
                try {
                    val rows = ArrayList<PickupPackage>()
                    var page = 1
                    while (page <= MAX_PAGES) {
                        val pageRows = adapter.fetchExpressList(credential, page)
                        rows += pageRows.map { it.copy(source = source, updatedAt = now) }
                        if (pageRows.size < adapter.pageSize) break
                        page++
                    }
                    mutex.withLock {
                        val before = _packages.value
                        val merged = PickupGrouping.mergeByTrackingNo(PickupGrouping.mergeList(before, rows))
                        var notified = _notifiedIds.value
                        var unseen = _unseenArrivalIds.value
                        if (source.name !in baselineSources) {
                            // 首次成功同步：只建立基线，不发通知
                            notified = notified + merged
                                .filter { it.source == source && it.status == PickupUiStatus.WAIT_PICKUP }
                                .map { it.id }
                            baselineSources = baselineSources + source.name
                            runCatching { prefs.saveBaselineSources(baselineSources) }
                        } else {
                            val arrivals = PickupGrouping.newPlatformArrivals(before, merged, notified)
                                .filter { it.source == source }
                            if (arrivals.isNotEmpty() && arrivalNotifier.send(arrivals)) {
                                notified = notified + arrivals.map { it.id }
                                unseen = unseen + arrivals.map { it.id }
                            }
                        }
                        _packages.value = merged
                        _notifiedIds.value = notified
                        _unseenArrivalIds.value = unseen
                        _loginStates.value = _loginStates.value + (source to PlatformLoginState(source, true, false, now))
                        _platformErrors.value = _platformErrors.value - source
                        persistPackages(merged)
                        runCatching { prefs.saveNotifiedIds(notified) }
                        runCatching { prefs.saveUnseenArrivalIds(unseen) }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: PickupError.NeedsRelogin) {
                    _loginStates.value = _loginStates.value + (source to PlatformLoginState(source, false, true, now))
                    _platformErrors.value = _platformErrors.value - source
                } catch (e: Exception) {
                    _platformErrors.value = _platformErrors.value + (source to (e.message ?: e.javaClass.simpleName))
                }
            }

            // 手动保存的包裹：用已登录平台重查轨迹，最多 10 条，失败保留原样
            val manuals = mutex.withLock {
                _packages.value.filter { it.source == PickupSource.MANUAL && !it.trackingNo.isNullOrBlank() }
                    .take(MAX_MANUAL_REFRESH)
            }
            for (pkg in manuals) {
                val no = PickupTrackingRules.normalizeTrackingNo(pkg.trackingNo.orEmpty())
                if (no.isEmpty()) continue
                val outcome = queryPlatforms(no, phoneTail = null, creds = creds)
                if (outcome is PickupSearchOutcome.Found) {
                    mutex.withLock {
                        val existing = _packages.value.firstOrNull { it.id == pkg.id } ?: return@withLock
                        val updated = existing.copy(
                            detail = outcome.detail,
                            status = if (existing.status == PickupUiStatus.PICKED) PickupUiStatus.PICKED else outcome.suggestedStatus,
                            courier = outcome.detail.courier?.takeIf { it.isNotBlank() } ?: existing.courier,
                            summary = outcome.detail.goodsName?.takeIf { it.isNotBlank() } ?: existing.summary,
                            updatedAt = now,
                        )
                        val merged = PickupGrouping.mergeByTrackingNo(PickupGrouping.mergeList(_packages.value, listOf(updated)))
                        _packages.value = merged
                        persistPackages(merged)
                    }
                }
            }

            mutex.withLock {
                val cleaned = PickupGrouping.cleanup(_packages.value, now)
                val notified = PickupGrouping.pruneIds(_notifiedIds.value, cleaned)
                val unseen = PickupGrouping.pruneIds(_unseenArrivalIds.value, cleaned)
                if (cleaned != _packages.value) {
                    _packages.value = cleaned
                    persistPackages(cleaned)
                }
                _notifiedIds.value = notified
                _unseenArrivalIds.value = unseen
                _lastSyncAt.value = now
                _lastForegroundSyncAt.value = now
                runCatching { prefs.saveNotifiedIds(notified) }
                runCatching { prefs.saveUnseenArrivalIds(unseen) }
                runCatching { prefs.setLastSyncAt(now) }
                runCatching { prefs.setLastForegroundSyncAt(now) }
            }
        }
    }

    suspend fun sendSmsCode(source: PickupSource, phone: String, payload: Map<String, String> = emptyMap()) {
        val adapter = adapters[source] ?: throw PickupError.Unsupported(source)
        adapter.sendSmsCode(phone, payload)
    }

    suspend fun loginWithSmsCode(
        source: PickupSource,
        phone: String,
        code: String,
        payload: Map<String, String> = emptyMap(),
    ) {
        val adapter = adapters[source] ?: throw PickupError.Unsupported(source)
        val credential = adapter.loginWithSmsCode(phone, code, payload)
        onLoggedIn(source, credential)
    }

    private suspend fun onLoggedIn(source: PickupSource, credential: PickupCredential) {
        mutex.withLock {
            credentials[source] = credential
            runCatching { credentialStore.save(credential) }
            _loginStates.value = _loginStates.value + (source to PlatformLoginState(source, true, false, clock()))
            _platformErrors.value = _platformErrors.value - source
        }
        scope.launch { runCatching { refreshPlatforms(force = true) } }
    }

    /** 菜鸟驿站身份码（仅淘宝）；未登录抛 NeedsRelogin，未激活原样抛 NeedActivate。 */
    suspend fun fetchIdentityCode(): IdentityCode {
        val credential = mutex.withLock { credentials[PickupSource.TAOBAO] }
            ?: throw PickupError.NeedsRelogin(PickupSource.TAOBAO)
        val adapter = adapters[PickupSource.TAOBAO] ?: throw PickupError.Unsupported(PickupSource.TAOBAO)
        return adapter.fetchIdentityCode(credential)
    }

    /**
     * 查看某个包裹的物流详情：优先用来源平台已登录账号；本地/手动件回退到单号查询已登录平台。
     * 无可用平台或未登录时抛 [PickupError.Unsupported]/[PickupError.NeedsRelogin]，由界面给出引导。
     */
    suspend fun fetchDetail(pkg: PickupPackage): PickupDetail {
        val adapter = adapters[pkg.source]
        val credential = mutex.withLock { credentials[pkg.source] }
        if (adapter != null && credential != null && adapter.supportsDetail) {
            val detail = adapter.fetchDetail(credential, pkg)
            val now = clock()
            mutex.withLock {
                val existing = _packages.value.firstOrNull { it.id == pkg.id }
                if (existing != null) {
                    val updated = existing.copy(
                        detail = detail,
                        trackingNo = existing.trackingNo?.takeIf { it.isNotBlank() }
                            ?: detail.trackingNo?.takeIf { it.isNotBlank() },
                        courier = existing.courier?.takeIf { it.isNotBlank() }
                            ?: detail.courier?.takeIf { it.isNotBlank() },
                        updatedAt = now,
                    )
                    val merged = PickupGrouping.mergeByTrackingNo(
                        PickupGrouping.mergeList(_packages.value, listOf(updated)),
                    )
                    _packages.value = merged
                    persistPackages(merged)
                }
            }
            return detail
        }
        val no = PickupTrackingRules.normalizeTrackingNo(pkg.trackingNo.orEmpty())
        if (no.isNotBlank()) {
            val creds = mutex.withLock { credentials.toMap() }
            when (val outcome = queryPlatforms(no, null, creds)) {
                is PickupSearchOutcome.Found -> return outcome.detail
                is PickupSearchOutcome.Failed -> throw PickupError.Parse(pkg.source, outcome.message)
                else -> Unit
            }
        }
        throw PickupError.Unsupported(pkg.source)
    }

    /** 单号查询：本地同单号优先（有 detail 直接返回），否则按已登录且支持查询的平台顺序尝试。 */
    suspend fun searchByTrackingNo(raw: String, phoneTail: String? = null): PickupSearchOutcome {
        val no = PickupTrackingRules.normalizeTrackingNo(raw)
        if (no.isEmpty()) return PickupSearchOutcome.Failed("未识别到有效运单号，请检查后重试")
        val local = mutex.withLock {
            _packages.value.firstOrNull {
                !it.source.isLocalExtract &&
                    PickupTrackingRules.normalizeTrackingNo(it.trackingNo.orEmpty()) == no
            }
        }
        if (local != null && local.detail != null) {
            return PickupSearchOutcome.Found(
                detail = local.detail,
                suggestedStatus = if (local.status == PickupUiStatus.PICKED) PickupUiStatus.PICKED else PickupUiStatus.WAIT_PICKUP,
                source = local.source,
            )
        }
        val creds = mutex.withLock { credentials.toMap() }
        return queryPlatforms(no, phoneTail, creds)
    }

    private suspend fun queryPlatforms(
        no: String,
        phoneTail: String?,
        creds: Map<PickupSource, PickupCredential>,
    ): PickupSearchOutcome {
        val available = SEARCH_ORDER.filter { source ->
            creds[source] != null && adapters[source]?.supportsTrackingSearch == true
        }
        if (available.isEmpty()) return PickupSearchOutcome.NoPlatform
        val ordered = (listOfNotNull(PickupTrackingRules.hintSource(no)) + SEARCH_ORDER)
            .distinct()
            .filter { it in available }
        var lastError: String? = null
        for (source in ordered) {
            val adapter = adapters[source] ?: continue
            val credential = creds[source] ?: continue
            try {
                val detail = adapter.searchByTrackingNo(credential, no, phoneTail)
                val status = if (detail.statusDesc.orEmpty().let { it.contains("签收") || it.contains("已取") }) {
                    PickupUiStatus.PICKED
                } else {
                    PickupUiStatus.WAIT_PICKUP
                }
                return PickupSearchOutcome.Found(detail, status, source)
            } catch (e: CancellationException) {
                throw e
            } catch (e: PickupError.PhoneTailRequired) {
                if (!PickupTrackingRules.isPhoneTail(phoneTail.orEmpty())) {
                    return PickupSearchOutcome.NeedPhoneTail(source)
                }
                lastError = e.message
            } catch (e: Exception) {
                lastError = e.message ?: e.javaClass.simpleName
            }
        }
        return PickupSearchOutcome.Failed(lastError?.take(80) ?: "查询失败")
    }

    /** 单号查询结果保存为手动包裹；返回合并后的条目。 */
    suspend fun saveManualPackage(
        detail: PickupDetail,
        status: PickupUiStatus = PickupUiStatus.WAIT_PICKUP,
    ): PickupPackage {
        val no = PickupTrackingRules.normalizeTrackingNo(detail.trackingNo.orEmpty())
        if (no.isEmpty()) throw PickupError.Parse(PickupSource.MANUAL, "无效运单号")
        val now = clock()
        val pkg = PickupPackage(
            id = "manual:$no",
            source = PickupSource.MANUAL,
            code = "",
            station = detail.statusDesc?.trim()?.take(60).orEmpty(),
            summary = detail.goodsName?.takeIf { it.isNotBlank() } ?: detail.statusDesc,
            trackingNo = no,
            courier = detail.courier,
            arrivedAt = now,
            status = status,
            updatedAt = now,
            detail = detail,
        )
        mergeAll(listOf(pkg))
        return mutex.withLock { _packages.value.firstOrNull { it.id == pkg.id } ?: pkg }
    }

    /** 打开快递页时清空新到未看标记（首页红点消失）。 */
    suspend fun markArrivalsSeen() {
        mutex.withLock {
            if (_unseenArrivalIds.value.isEmpty()) return
            _unseenArrivalIds.value = emptySet()
            runCatching { prefs.saveUnseenArrivalIds(emptySet()) }
        }
    }

    // ── 地址本 ─────────────────────────────────────────────

    suspend fun upsertAddress(draft: AddressDraft) {
        mutex.withLock {
            val next = PickupAddressRules.upsert(_addresses.value, draft, clock())
            _addresses.value = next
            persistAddresses(next)
        }
    }

    suspend fun deleteAddress(id: String) {
        mutex.withLock {
            val next = PickupAddressRules.delete(_addresses.value, id)
            if (next == _addresses.value) return
            _addresses.value = next
            persistAddresses(next)
        }
    }

    suspend fun setDefaultAddress(id: String) {
        mutex.withLock {
            val next = PickupAddressRules.setDefault(_addresses.value, id)
            if (next == _addresses.value) return
            _addresses.value = next
            persistAddresses(next)
        }
    }

    private suspend fun persistPackages(list: List<PickupPackage>) {
        runCatching { prefs.savePackages(list) }.onFailure {
            Log.w(TAG, "写入取件包裹失败: ${it.javaClass.simpleName}")
        }
    }

    private suspend fun persistAddresses(list: List<Address>) {
        runCatching { addressStore.save(list) }.onFailure {
            Log.w(TAG, "写入地址本失败: ${it.javaClass.simpleName}")
        }
    }

    private companion object {
        const val TAG = "PickupRepository"
        const val FOREGROUND_THROTTLE_MS = 10 * 60 * 1000L
        const val MAX_PAGES = 3
        const val MAX_MANUAL_REFRESH = 10
        /** 当前支持短信登录的平台（仅保留受支持且可用的三种登录方式，不包含 JD）。 */
        val PLATFORM_ORDER = listOf(PickupSource.PDD, PickupSource.TAOBAO, PickupSource.SF)
        val SEARCH_ORDER = listOf(PickupSource.TAOBAO, PickupSource.PDD, PickupSource.SF)
    }
}