package com.palmzzu.app.data.pickup

import android.content.SharedPreferences
import com.palmzzu.app.data.pickup.platform.pdd.PddQrLoginClient
import com.palmzzu.app.data.pickup.sms.PddLoginCodeReader
import com.palmzzu.app.domain.pickup.PddQrCode
import com.palmzzu.app.domain.pickup.PddQrPollOutcome
import com.palmzzu.app.domain.pickup.PddQrSession
import com.palmzzu.app.domain.pickup.PddVerifyPlan
import com.palmzzu.app.domain.pickup.PddVerifySubmitResult
import com.palmzzu.app.domain.pickup.PddSmsCodeSentException
import kotlinx.coroutines.delay

import android.util.Log
import com.palmzzu.app.core.log.AppLog
import com.palmzzu.app.data.pickup.notify.ArrivalNotifier
import com.palmzzu.app.data.pickup.notify.PickupArrivalNotifier
import com.palmzzu.app.data.pickup.platform.PlatformAdapter
import com.palmzzu.app.data.pickup.sms.PickupSmsScanner
import com.palmzzu.app.domain.pickup.Address
import com.palmzzu.app.domain.pickup.AddressDraft
import com.palmzzu.app.domain.pickup.IdentityCode
import com.palmzzu.app.domain.pickup.PickupAddressRules
import com.palmzzu.app.domain.pickup.PickupCodeRules
import com.palmzzu.app.domain.pickup.PickupCodeBackfill
import com.palmzzu.app.domain.pickup.PickupCredential
import com.palmzzu.app.domain.pickup.PickupDetail
import com.palmzzu.app.domain.pickup.PickupError
import com.palmzzu.app.domain.pickup.PickupGrouping
import com.palmzzu.app.domain.pickup.PickupManualAddRules
import com.palmzzu.app.domain.pickup.PickupPackage
import com.palmzzu.app.domain.pickup.PickupSearchOutcome
import com.palmzzu.app.domain.pickup.PickupSource
import com.palmzzu.app.domain.pickup.PickupStationRules
import com.palmzzu.app.domain.pickup.PickupSyncReport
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
 * - 平台短信验证码登录/拼多多扫码授权登录/退出/身份码/单号查询/手动保存；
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
    private val sessionPrefs: SharedPreferences? = null,
    private val pddQrClient: PddQrLoginClient? = null,
    private val loginCodeReader: PddLoginCodeReader? = null,
) {
    private val mutex = Mutex()
    private val syncMutex = Mutex()
    private val autoReloginMutex = Mutex()
    private val _pddAutoReloginEnabled = MutableStateFlow(
        sessionPrefs?.getBoolean(KEY_PDD_AUTO_RELOGIN, false) ?: false,
    )
    val pddAutoReloginEnabled: StateFlow<Boolean> = _pddAutoReloginEnabled.asStateFlow()

    private val credentials = LinkedHashMap<PickupSource, PickupCredential>()
    private var baselineSources: Set<String> = emptySet()
    private var authInitialized = false

    private val _authLoaded = MutableStateFlow(false)

    /** 凭证是否已完成首次读取（登录状态卡在 false 时显示「读取中」，避免首帧闪现「未登录」） */
    val authLoaded: StateFlow<Boolean> = _authLoaded.asStateFlow()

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
            // 凭证只首次加载：页面每次 onResume 都会调 load()，不能重置运行期的 needRelogin/刷新后的 Cookie
            if (!authInitialized) {
                val loadedCreds = runCatching { credentialStore.loadAll() }.getOrNull()
                if (loadedCreds != null) {
                    credentials.putAll(loadedCreds)
                    val existing = _loginStates.value
                    val mergedStates = LinkedHashMap<PickupSource, PlatformLoginState>()
                    loadedCreds.keys.forEach { source ->
                        mergedStates[source] = existing[source]
                            ?: PlatformLoginState(source, loggedIn = true, needRelogin = false)
                    }
                    _loginStates.value = mergedStates
                    authInitialized = true
                    _authLoaded.value = true
                    if (loadedCreds.isEmpty()) {
                        logPickupBehavior("加载完成", "暂无已登录平台凭证")
                    } else {
                        loadedCreds.keys.forEach { source ->
                            val state = mergedStates[source]
                            logLoginBehavior(
                                source,
                                "恢复本地登录态",
                                if (state?.needRelogin == true) "需重新登录" else "已登录",
                            )
                        }
                    }
                }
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
            logPickupBehavior(
                "本地刷新",
                "短信权限=${if (hasSmsPermission) "有" else "无"}，当前包裹 ${current.size} 件",
            )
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
            logPickupBehavior("本地监听入库", "${source.displayName} · 当前包裹 ${current.size} 件")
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
                if (p.id != id) p else p.copy(status = PickupUiStatus.PICKED, pickedAt = now, manualPicked = true, updatedAt = now)
            }
            if (current == _packages.value) return
            _packages.value = current
            persistPackages(current)
            logPickupOperation("标记包裹已取")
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
            logPickupOperation("恢复包裹状态")
        }
    }

    suspend fun delete(id: String) {
        mutex.withLock {
            val current = _packages.value.filter { it.id != id }
            if (current.size == _packages.value.size) return
            _packages.value = current
            persistPackages(current)
            logPickupOperation("删除包裹")
        }
    }

    // ── 平台同步 / 登录 / 查询 ─────────────────────────────

    /** 退出登录：清凭证 + 删该平台全部包裹 + 移出基线/已通知/未看集合。 */
    suspend fun logout(source: PickupSource) {
        logLoginOperation(source, "退出登录")
        mutex.withLock {
            authInitialized = true
            _authLoaded.value = true
            credentials.remove(source)
            runCatching { credentialStore.clear(source) }
                .onFailure { logLoginBehavior(source, "清理本地凭证失败", safeError(it)) }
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
            logLoginBehavior(source, "退出登录完成", "已清除凭证与本地包裹")
        }
    }

    /**
     * 平台同步（前台 10 分钟节流；force 绕过）。开头用独立 `syncMutex`，不占用本地写锁。
     * 只同步「已登录且未被判定失效」的平台；未登录平台不发起请求，也不参与成功判定。
     * 任何平台级异常都降级为状态/错误文案，不向 UI/Worker 抛；返回本次 [PickupSyncReport]。
     */
    suspend fun refreshPlatforms(
        force: Boolean = false,
        onlySources: Set<PickupSource>? = null,
    ): PickupSyncReport {
        syncMutex.withLock {
            val now = clock()
            if (!force && now - _lastForegroundSyncAt.value < FOREGROUND_THROTTLE_MS) {
                return PickupSyncReport()
            }

            val creds = mutex.withLock {
                if (!authInitialized && credentials.isEmpty()) {
                    val loaded = runCatching { credentialStore.loadAll() }.getOrNull()
                    if (loaded != null) {
                        credentials.putAll(loaded)
                        val mergedStates = _loginStates.value.toMutableMap()
                        loaded.keys.forEach { source ->
                            if (mergedStates[source] == null) {
                                mergedStates[source] = PlatformLoginState(source, true, false)
                            }
                        }
                        _loginStates.value = mergedStates
                        authInitialized = true
                        _authLoaded.value = true
                    }
                }
                credentials.toMap()
            }

            val states = _loginStates.value
            val eligible = PLATFORM_ORDER.filter { source ->
                (onlySources == null || source in onlySources) &&
                    adapters[source] != null &&
                    creds[source] != null &&
                    states[source]?.needRelogin != true &&
                    states[source]?.loggedIn != false
            }
            if (eligible.isEmpty()) {
                // 没有已登录平台：不发请求、不写同步时间、不参与成功判定
                if (force) logSyncSummary("手动同步", "无已登录平台，跳过")
                return PickupSyncReport()
            }
            logSyncSummary("开始同步", "已登录平台：${eligible.joinToString("、") { it.displayName }}")

            val succeeded = ArrayList<PickupSource>()
            val relogin = ArrayList<PickupSource>()
            val failed = LinkedHashMap<PickupSource, String>()

            for (source in eligible) {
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
                    succeeded += source
                    logSync(source, "同步成功", "${rows.size} 件")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: PickupError.NeedsRelogin) {
                    // 单次接口报登录失效先用轻量探测复核，避免把瞬时风控/异常误判为自动掉线
                    val stillAlive = runCatching { adapter.checkAlive(credential) }.getOrDefault(true)
                    if (stillAlive) {
                        val msg = "本次同步登录校验异常，已保留登录状态，请稍后重试"
                        failed[source] = msg
                        _loginStates.value = _loginStates.value +
                            (source to PlatformLoginState(source, true, false, now))
                        _platformErrors.value = _platformErrors.value + (source to msg)
                        logSync(source, "接口提示登录失效，会话探测仍存活，保留登录态")
                    } else {
                        relogin += source
                        _loginStates.value = _loginStates.value +
                            (source to PlatformLoginState(source, false, true, now))
                        _platformErrors.value = _platformErrors.value - source
                        logLoginBehavior(source, "登录态失效", "同步触发重登复核，会话探测失败")
                        if (source == PickupSource.PDD) triggerAutoReloginInBackground()
                    }
                } catch (e: Exception) {
                    val msg = e.message ?: e.javaClass.simpleName
                    failed[source] = msg
                    _loginStates.value = _loginStates.value +
                        (source to PlatformLoginState(source, true, false, now))
                    _platformErrors.value = _platformErrors.value + (source to msg)
                    logSync(source, "同步失败", safeError(e))
                } finally {
                    // 淘宝等平台响应可能轮换 Cookie：请求结束即回写存储，避免重启后旧会话失效
                    persistRefreshedCredential(source, adapter, credential)
                }
            }

            // 手动保存的包裹：只用已登录平台重查轨迹，最多 10 条，失败保留原样
            val loggedInCreds = creds.filterKeys { it in eligible && it !in relogin }
            val manuals = mutex.withLock {
                _packages.value.filter { it.source == PickupSource.MANUAL && !it.trackingNo.isNullOrBlank() }
                    .take(MAX_MANUAL_REFRESH)
            }
            if (loggedInCreds.isNotEmpty()) {
                for (pkg in manuals) {
                    val no = PickupTrackingRules.normalizeTrackingNo(pkg.trackingNo.orEmpty())
                    if (no.isEmpty()) continue
                    val outcome = queryPlatforms(no, phoneTail = null, creds = loggedInCreds)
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
            }

            // 无码待取件：按快递单号查菜鸟补取件码（静默；未登录 / 风控 / 失败都不影响本次同步结果）
            runCatching { backfillPickupCodes(manual = false) }

            // 有码待取件：菜鸟端取件后不再返回该件，按单号主动复核是否已取（静默、带节流）。
            // 手动同步（force）忽略节流，保证用户取件后立即刷新就能更新状态。
            runCatching { recheckPickedStatus(manual = force) }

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

            val summary = buildList {
                if (succeeded.isNotEmpty()) add("成功 ${succeeded.joinToString("、") { it.displayName }}")
                if (failed.isNotEmpty()) add("失败 ${failed.keys.joinToString("、") { it.displayName }}")
                if (relogin.isNotEmpty()) add("需重登 ${relogin.joinToString("、") { it.displayName }}")
            }.joinToString("；")
            logSyncSummary("同步结束", summary.ifBlank { "无变化" })

            return PickupSyncReport(
                loggedIn = eligible,
                succeeded = succeeded,
                failed = failed,
                relogin = relogin,
            )
        }
    }

    /** 平台请求后刷新过 Cookie 时回写内存与加密存储（不覆盖并发重新登录的新凭证）。 */
    private suspend fun persistRefreshedCredential(
        source: PickupSource,
        adapter: PlatformAdapter,
        base: PickupCredential,
    ) {
        val refreshed = runCatching { adapter.updatedCredential(base) }.getOrNull() ?: return
        if (refreshed == base) return
        mutex.withLock {
            val current = credentials[source] ?: return@withLock
            if (current.token == base.token && current.extra["unb"] == base.extra["unb"]) {
                credentials[source] = refreshed
                runCatching { credentialStore.save(refreshed) }
                    .onSuccess { logLoginBehavior(source, "会话凭证已刷新并回写") }
                    .onFailure {
                        Log.w(TAG, "回写平台会话 Cookie 失败: ${it.javaClass.simpleName}")
                        logLoginBehavior(source, "会话凭证回写失败", safeError(it))
                    }
            }
        }
    }

    /** 已登录（含凭证且未被判定失效）平台凭证快照。 */
    private suspend fun usableCredsSnapshot(): Map<PickupSource, PickupCredential> = mutex.withLock {
        val states = _loginStates.value
        credentials.toMap().filterKeys { source ->
            states[source]?.needRelogin != true && states[source]?.loggedIn != false
        }
    }

    suspend fun sendSmsCode(source: PickupSource, phone: String, payload: Map<String, String> = emptyMap()) {
        val adapter = adapters[source] ?: throw PickupError.Unsupported(source)
        logLoginOperation(source, "发送登录验证码")
        try {
            adapter.sendSmsCode(phone, payload)
            rememberPhone(source, phone)
            logLoginBehavior(source, "登录验证码发送成功")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logLoginBehavior(source, "登录验证码发送失败", safeError(e))
            throw e
        }
    }

    suspend fun loginWithSmsCode(
        source: PickupSource,
        phone: String,
        code: String,
        payload: Map<String, String> = emptyMap(),
    ) {
        val adapter = adapters[source] ?: throw PickupError.Unsupported(source)
        logLoginOperation(source, "提交短信验证码登录")
        val credential = try {
            adapter.loginWithSmsCode(phone, code, payload)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logLoginBehavior(source, "短信验证码登录失败", safeError(e))
            throw e
        }
        onLoggedIn(source, credential)
    }

    /** 平台要求网页安全验证时，用 WebView 取得的 Cookie 完成登录收尾。 */
    suspend fun completeLoginVerification(
        source: PickupSource,
        cookies: Map<String, String>,
    ) {
        val adapter = adapters[source] ?: throw PickupError.Unsupported(source)
        logLoginOperation(source, "完成登录安全验证")
        val credential = try {
            adapter.completeVerification(cookies)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logLoginBehavior(source, "登录安全验证未完成", safeError(e))
            throw e
        }
        onLoggedIn(source, credential)
    }

    private suspend fun rememberPhone(source: PickupSource, phone: String) {
        if (phone.length == 11 && phone.all { it.isDigit() }) {
            sessionPrefs?.edit()?.putString("phone_${source.name}", phone)?.apply()
        }
    }

    suspend fun rememberedPhone(source: PickupSource): String? {
        val saved = sessionPrefs?.getString("phone_${source.name}", null)?.takeIf { it.isNotBlank() }
        if (saved != null) return saved
        return mutex.withLock { credentials[source]?.extra?.get("phone") }
    }

    fun setPddAutoReloginEnabled(enabled: Boolean) {
        _pddAutoReloginEnabled.value = enabled
        sessionPrefs?.edit()?.putBoolean(KEY_PDD_AUTO_RELOGIN, enabled)?.apply()
        if (enabled && _loginStates.value[PickupSource.PDD]?.needRelogin == true) {
            triggerAutoReloginInBackground()
        }
    }

    private suspend fun onLoggedIn(source: PickupSource, credential: PickupCredential) {
        credential.extra["phone"]?.let { rememberPhone(source, it) }
        var saveError: Throwable? = null
        mutex.withLock {
            authInitialized = true
            _authLoaded.value = true
            credentials[source] = credential
            runCatching { credentialStore.save(credential) }.onFailure { saveError = it }
            _loginStates.value = _loginStates.value + (source to PlatformLoginState(source, true, false, clock()))
            _platformErrors.value = _platformErrors.value - source
        }
        if (saveError != null) {
            logLoginBehavior(source, "登录成功但凭证落盘失败", safeError(saveError!!))
        } else {
            logLoginBehavior(source, "登录成功，凭证已保存，触发首次同步")
        }
        scope.launch { runCatching { refreshPlatforms(force = true) } }
    }

    // ---------- 拼多多扫码登录与免输重登 ----------

    suspend fun createPddQrCode(): PddQrCode {
        val client = pddQrClient ?: throw PickupError.Unsupported(PickupSource.PDD)
        logLoginOperation(PickupSource.PDD, "生成扫码登录二维码")
        return client.createQr()
    }

    suspend fun pollPddQr(session: PddQrSession): PddQrPollOutcome {
        val client = pddQrClient ?: return PddQrPollOutcome.Failed("扫码登录暂不可用")
        val outcome = try {
            client.poll(session)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            PddQrPollOutcome.Pending
        }
        if (outcome is PddQrPollOutcome.Success) {
            onLoggedIn(PickupSource.PDD, outcome.credential)
        }
        return outcome
    }

    /** 扫码命中 54002 后自动分派二次验证方式（短信码原生输码 / 选择题 / 官方验证页）。 */
    suspend fun preparePddSecondaryVerify(session: PddQrSession): PddVerifyPlan {
        val client = pddQrClient ?: return PddVerifyPlan.WebPage(
            "https://mobile.yangkeduo.com/psnl_verification.html?from=qr_code_login",
        )
        return client.prepareVerify(session)
    }

    suspend fun submitPddVerifySms(session: PddQrSession, code: String): PddVerifySubmitResult {
        val client = pddQrClient ?: return PddVerifySubmitResult.Failed("扫码登录暂不可用")
        val result = client.submitVerifySms(session, code)
        if (result is PddVerifySubmitResult.Success) {
            onLoggedIn(PickupSource.PDD, result.credential)
        }
        return result
    }

    suspend fun submitPddQuizAnswer(
        session: PddQrSession,
        questionId: Int,
        optionKeys: List<String>,
    ): PddVerifySubmitResult {
        val client = pddQrClient ?: return PddVerifySubmitResult.Failed("扫码登录暂不可用")
        val result = client.submitQuizAnswer(session, questionId, optionKeys)
        if (result is PddVerifySubmitResult.Success) {
            onLoggedIn(PickupSource.PDD, result.credential)
        }
        return result
    }

    suspend fun openPddWebVerify(session: PddQrSession): String {
        val client = pddQrClient ?: return "https://mobile.yangkeduo.com/psnl_verification.html?from=qr_code_login"
        return client.openWebVerifyPlan(session).url
    }

    /** 网页内验证通过后若 Cookie 尚未自动下发，手动按票据补发收尾。 */
    suspend fun finishPddQrVerify(session: PddQrSession): PddVerifySubmitResult {
        val client = pddQrClient ?: return PddVerifySubmitResult.Failed("扫码登录暂不可用")
        return when (val out = client.finishVerification(session)) {
            is PddQrPollOutcome.Success -> {
                onLoggedIn(PickupSource.PDD, out.credential)
                PddVerifySubmitResult.Success(out.credential)
            }
            is PddQrPollOutcome.NeedVerify ->
                PddVerifySubmitResult.Failed("服务端仍要求验证（票据可能已过期），请重新扫码")
            is PddQrPollOutcome.Failed -> PddVerifySubmitResult.Failed(out.message)
            else -> PddVerifySubmitResult.Failed("验证尚未完成，请稍后再点一次")
        }
    }

    private fun triggerAutoReloginInBackground() {
        if (!_pddAutoReloginEnabled.value) return
        scope.launch {
            if (!autoReloginMutex.tryLock()) return@launch
            try {
                runCatching {
                    autoReloginPddWithSmsLocked(hasSmsPermission = loginCodeReader?.hasPermission() == true, isAutomatic = true)
                }.onFailure { logLoginBehavior(PickupSource.PDD, "自动重登未成功：${it.message}") }
            } finally {
                autoReloginMutex.unlock()
            }
        }
    }

    suspend fun autoReloginPddWithSms(hasSmsPermission: Boolean, isAutomatic: Boolean = false) {
        if (!autoReloginMutex.tryLock()) throw PickupError.LoginFailed("正在自动重登中，请稍候")
        try {
            autoReloginPddWithSmsLocked(hasSmsPermission, isAutomatic)
        } finally {
            autoReloginMutex.unlock()
        }
    }

    private suspend fun autoReloginPddWithSmsLocked(hasSmsPermission: Boolean, isAutomatic: Boolean) {
        val phone = rememberedPhone(PickupSource.PDD)
            ?: throw PickupError.LoginFailed("尚未记录手机号，请先手动登录一次")
        if (isAutomatic) {
            val now = clock()
            val window = sessionPrefs?.getString(KEY_PDD_AUTO_SMS_TIMES, "").orEmpty()
                .split(',').mapNotNull { it.toLongOrNull() }
                .filter { now - it < AUTO_SMS_WINDOW_MS }
            if (window.size >= AUTO_SMS_MAX_COUNT) {
                throw PickupError.LoginFailed("自动重登已达频控保护上限（30 分钟最多 2 次），请手动重登")
            }
            sessionPrefs?.edit()?.putString(KEY_PDD_AUTO_SMS_TIMES, (window + now).joinToString(","))?.apply()
        }
        logLoginOperation(PickupSource.PDD, if (isAutomatic) "自动重登：发送短信" else "一键重登：发送短信")
        sendSmsCode(PickupSource.PDD, phone)
        val masked = phone.take(3) + "****" + phone.takeLast(4)
        if (!hasSmsPermission) {
            throw PddSmsCodeSentException(phone, "验证码已发送至 $masked，请手动输入完成登录")
        }
        val reader = loginCodeReader
        if (reader == null) {
            throw PddSmsCodeSentException(phone, "验证码已发送至 $masked，请手动输入完成登录")
        }
        val sinceMs = clock() - 12_000L
        val triedCodes = mutableSetOf<String>()
        repeat(AUTO_SMS_POLLS) {
            val codes = runCatching { reader.readCodesSince(sinceMs) }.getOrDefault(emptyList())
            for (candidate in codes) {
                if (!triedCodes.add(candidate)) continue
                try {
                    logLoginOperation(PickupSource.PDD, "自动重登：尝试短信验证码")
                    loginWithSmsCode(PickupSource.PDD, phone, candidate)
                    return
                } catch (e: PickupError.NeedsVerification) {
                    throw e
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }
            delay(AUTO_SMS_POLL_INTERVAL_MS)
        }
        throw PddSmsCodeSentException(phone, "自动读取验证码超时，请手动输入短信中的验证码")
    }

    /** 菜鸟驿站身份码（仅淘宝）；未登录抛 NeedsRelogin，未激活原样抛 NeedActivate。 */
    suspend fun fetchIdentityCode(): IdentityCode {
        val credential = mutex.withLock { credentials[PickupSource.TAOBAO] }
            ?: throw PickupError.NeedsRelogin(PickupSource.TAOBAO)
        val adapter = adapters[PickupSource.TAOBAO] ?: throw PickupError.Unsupported(PickupSource.TAOBAO)
        return try {
            adapter.fetchIdentityCode(credential)
        } finally {
            persistRefreshedCredential(PickupSource.TAOBAO, adapter, credential)
        }
    }

    /**
     * 查看某个包裹的物流详情：优先用来源平台已登录账号；本地/手动件回退到单号查询已登录平台。
     * 无可用平台或未登录时抛 [PickupError.Unsupported]/[PickupError.NeedsRelogin]，由界面给出引导。
     */
    suspend fun fetchDetail(pkg: PickupPackage): PickupDetail {
        val adapter = adapters[pkg.source]
        val credential = mutex.withLock { credentials[pkg.source] }
        if (adapter != null && credential != null && adapter.supportsDetail) {
            val detail = try {
                adapter.fetchDetail(credential, pkg)
            } finally {
                persistRefreshedCredential(pkg.source, adapter, credential)
            }
            val now = clock()
            mutex.withLock {
                val existing = _packages.value.firstOrNull { it.id == pkg.id }
                if (existing != null) {
                    // 详情带回取件码时回填（本地已有有效码优先），让待取件自动展示取件码
                    val resolvedCode = when {
                        PickupGrouping.isValidPickupCode(existing.code) -> existing.code
                        PickupGrouping.isValidPickupCode(detail.pickupCode) -> detail.pickupCode.orEmpty()
                        else -> existing.code
                    }
                    val updated = existing.copy(
                        detail = detail,
                        code = resolvedCode,
                        station = PickupStationRules.stationForPickupCode(resolvedCode) ?: existing.station,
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
            val creds = usableCredsSnapshot()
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
        val creds = usableCredsSnapshot()
        logPickupOperation("单号查询")
        val outcome = queryPlatforms(no, phoneTail, creds)
        val detail = when (outcome) {
            is PickupSearchOutcome.Found -> "命中 ${outcome.source.displayName}"
            is PickupSearchOutcome.Failed -> "失败：${outcome.message.take(80)}"
            else -> "无可用平台或需补充信息"
        }
        logPickupBehavior("单号查询结果", detail)
        return outcome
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
                val status = if (PickupTrackingRules.isPickedStatusText(detail.statusDesc)) {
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
            } finally {
                persistRefreshedCredential(source, adapter, credential)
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
        // 查询自带的取件码回填到包裹，待取件卡片自动展示取件码（单号仍在底部展示）
        val code = PickupManualAddRules.normalizePickupCode(detail.pickupCode.orEmpty())
            .takeIf { PickupGrouping.isValidPickupCode(it) }
            .orEmpty()
        val station = PickupStationRules.stationForPickupCode(code)
            ?: detail.station?.trim()?.takeIf { it.isNotBlank() }
            ?: detail.statusDesc?.trim()?.take(60).orEmpty()
        val pkg = PickupPackage(
            id = "manual:$no",
            source = PickupSource.MANUAL,
            code = code,
            station = station,
            summary = detail.goodsName?.takeIf { it.isNotBlank() } ?: detail.statusDesc,
            trackingNo = no,
            courier = detail.courier,
            arrivedAt = now,
            status = status,
            updatedAt = now,
            detail = detail,
        )
        mergeAll(listOf(pkg))
        logPickupOperation("保存单号查询结果")
        val saved = mutex.withLock { _packages.value.firstOrNull { it.id == pkg.id } ?: pkg }
        scheduleCainiaoAutoSync(saved.id, saved.trackingNo)
        return saved
    }

    /**
     * 手动添加「自定义包裹」：按快递公司 + 订单号/运单号生成待取件卡；
     * 取件码与驿站位置选填，驿站未填时按取件码推导（松园/柳园），否则归「其他驿站」。
     */
    suspend fun addCustomPackage(
        courier: String,
        orderNo: String,
        pickupCode: String = "",
        station: String = "",
    ): PickupPackage {
        val normalized = PickupManualAddRules.normalizeOrderNo(orderNo)
            ?: throw PickupError.Parse(PickupSource.MANUAL, "请输入有效的订单号或运单号（6–32 位字母数字）")
        val courierName = courier.trim()
        if (courierName.isEmpty()) throw PickupError.Parse(PickupSource.MANUAL, "请选择快递公司")
        val code = PickupManualAddRules.normalizePickupCode(pickupCode)
        val resolvedStation = PickupManualAddRules.resolveStation(station, code)
        val now = clock()
        val pkg = PickupPackage(
            id = "manual:$normalized",
            source = PickupSource.MANUAL,
            code = code,
            station = resolvedStation,
            summary = "${courierName}包裹",
            trackingNo = normalized,
            courier = courierName,
            arrivedAt = now,
            status = PickupUiStatus.WAIT_PICKUP,
            updatedAt = now,
        )
        mergeAll(listOf(pkg))
        logPickupOperation(
            "手动添加自定义包裹",
            "$courierName · 驿站：$resolvedStation · 取件码${if (code.isBlank()) "未填" else "已填"}",
        )
        val saved = mutex.withLock { _packages.value.firstOrNull { it.id == pkg.id } ?: pkg }
        scheduleCainiaoAutoSync(saved.id, saved.trackingNo)
        return saved
    }

    /**
     * 添加自定义包裹 / 单号查询保存后，自动在后台同步淘宝菜鸟信息并回填取件码：
     * - 只请求淘宝菜鸟（不触发其它平台）；失败/未登录静默保留本地包裹，绝不回滚添加结果；
     * - refreshPlatforms 末尾已带一次补码；若本次因条数上限或平台未登录没轮到目标，
     *   再按目标单号单独补一次（已查过则不重复请求）。
     */
    private fun scheduleCainiaoAutoSync(targetId: String?, trackingNo: String?) {
        val no = PickupTrackingRules.normalizeTrackingNo(trackingNo.orEmpty())
        if (no.isEmpty()) return
        scope.launch {
            runCatching { refreshPlatforms(force = true, onlySources = setOf(PickupSource.TAOBAO)) }
            val target = mutex.withLock {
                _packages.value.firstOrNull { it.id == targetId }
                    ?: _packages.value.firstOrNull {
                        PickupTrackingRules.normalizeTrackingNo(it.trackingNo.orEmpty()) == no
                    }
            } ?: return@launch
            if (target.status == PickupUiStatus.WAIT_PICKUP &&
                !PickupGrouping.isValidPickupCode(target.code) &&
                target.codeCheckedAt == null
            ) {
                runCatching { backfillPickupCodes(manual = false, targetId = target.id) }
            }
        }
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
            logPickupBehavior("写入取件包裹失败", safeError(it))
        }
    }

    private suspend fun persistAddresses(list: List<Address>) {
        runCatching { addressStore.save(list) }.onFailure {
            Log.w(TAG, "写入地址本失败: ${it.javaClass.simpleName}")
        }
    }

    // ── 诊断日志（脱敏：不记录手机号、验证码、Cookie/Token、订单号） ──

    private fun sourceLog(source: PickupSource, action: String, detail: String = ""): String =
        if (detail.isBlank()) "${source.displayName} · $action" else "${source.displayName} · $action · $detail"

    private fun logLoginOperation(source: PickupSource, action: String, detail: String = "") =
        AppLog.operation(TAG_LOGIN, sourceLog(source, action, detail))

    private fun logLoginBehavior(source: PickupSource, action: String, detail: String = "") =
        AppLog.behavior(TAG_LOGIN, sourceLog(source, action, detail))

    private fun logSync(source: PickupSource, action: String, detail: String = "") =
        AppLog.behavior(TAG_SYNC, sourceLog(source, action, detail))

    private fun logSyncSummary(action: String, detail: String = "") =
        AppLog.behavior(TAG_SYNC, if (detail.isBlank()) action else "$action · $detail")

    private fun logPickupOperation(action: String, detail: String = "") =
        AppLog.operation(TAG_PICKUP, if (detail.isBlank()) action else "$action · $detail")

    private fun logPickupBehavior(action: String, detail: String = "") =
        AppLog.behavior(TAG_PICKUP, if (detail.isBlank()) action else "$action · $detail")

    private fun safeError(e: Throwable): String {
        val raw = e.message.orEmpty()
            .replace(PHONE_REGEX, "1**********")
            .replace(SENSITIVE_KV_REGEX) { m -> "${m.groupValues[1]}=***" }
            .replace('\n', ' ')
            .replace('\r', ' ')
            .trim()
        return if (raw.isBlank()) e.javaClass.simpleName else "${e.javaClass.simpleName}: ${raw.take(120)}"
    }

    /**
     * 无码待取件按快递单号查菜鸟补取件码（跨来源：拼多多 / 淘宝 / 自定义 / 短信件都能查）。
     *
     * - 候选：待取件 + 无有效取件码 + 有快递单号；单次最多 [MAX_CODE_FETCH] 条；
     * - 「暂未入库」的包裹 24 小时内不重查（[CODE_RECHECK_MS]），手动指定 [targetId] 时忽略节流；
     * - 查到已取件 → 移到「已签收」；查到码 → 回填取件码与驿站（来源标签不变）；
     *   查不到 → 记 [PickupPackage.codeCheckedAt]，界面标「暂未入库」；
     * - 淘宝未登录：返回 [PickupCodeBackfill.needLogin]（自动补码静默跳过，仅手动触发时提示）；
     * - 淘宝登录失效 / 风控：立即停止本次补码并标记需重新登录，**不影响平台同步结果**。
     */
    suspend fun backfillPickupCodes(manual: Boolean = false, targetId: String? = null): PickupCodeBackfill {
        val adapter = adapters[PickupSource.TAOBAO]
        val state = mutex.withLock { _loginStates.value[PickupSource.TAOBAO] }
        val credential = usableCredsSnapshot()[PickupSource.TAOBAO]
        if (adapter == null) return PickupCodeBackfill(needLogin = true)
        if (credential == null) {
            // 之前被判定失效 / 风控：提示重新登录，而不是「未登录」
            return if (state?.needRelogin == true) {
                PickupCodeBackfill(relogin = true)
            } else {
                PickupCodeBackfill(needLogin = true)
            }
        }

        val now = clock()
        val all = mutex.withLock {
            _packages.value.filter {
                it.status == PickupUiStatus.WAIT_PICKUP &&
                    !PickupGrouping.isValidPickupCode(it.code) &&
                    PickupTrackingRules.normalizeTrackingNo(it.trackingNo.orEmpty()).isNotEmpty()
            }
        }
        if (all.isEmpty()) return PickupCodeBackfill()
        val targeted = if (targetId != null) all.filter { it.id == targetId } else all
        if (targeted.isEmpty()) return PickupCodeBackfill()
        val throttled = if (targetId != null) {
            emptyList()
        } else {
            targeted.filter { it.codeCheckedAt != null && now - it.codeCheckedAt!! < CODE_RECHECK_MS }
        }
        val candidates = targeted.filterNot { it in throttled }.take(MAX_CODE_FETCH)
        if (candidates.isEmpty()) return PickupCodeBackfill(throttled = throttled.size)

        var checked = 0
        var filled = 0
        var picked = 0
        var notArrived = 0
        var relogin = false
        val updates = ArrayList<PickupPackage>()
        for (pkg in candidates) {
            val no = PickupTrackingRules.normalizeTrackingNo(pkg.trackingNo.orEmpty())
            checked++
            val lookup = try {
                adapter.lookupStation(credential, no)
            } catch (e: CancellationException) {
                throw e
            } catch (e: PickupError.NeedsRelogin) {
                relogin = true
                break
            } catch (e: PickupError.RateLimited) {
                relogin = true
                break
            } catch (e: Exception) {
                // 网络 / 解析类失败不记「暂未入库」，下次同步可重试
                logSync(PickupSource.TAOBAO, "补取件码失败", safeError(e))
                continue
            } finally {
                persistRefreshedCredential(PickupSource.TAOBAO, adapter, credential)
            }
            when {
                lookup == null -> {
                    notArrived++
                    updates += pkg.copy(codeCheckedAt = now)
                }
                lookup.picked -> {
                    picked++
                    updates += pkg.copy(
                        status = PickupUiStatus.PICKED,
                        pickedAt = now,
                        code = lookup.code?.takeIf { PickupGrouping.isValidPickupCode(it) } ?: pkg.code,
                        station = lookup.station?.takeIf { it.isNotBlank() } ?: pkg.station,
                        updatedAt = now,
                        codeCheckedAt = now,
                    )
                }
                PickupGrouping.isValidPickupCode(lookup.code) -> {
                    filled++
                    val code = lookup.code.orEmpty()
                    updates += pkg.copy(
                        code = code,
                        station = PickupStationRules.stationForPickupCode(code)
                            ?: lookup.station?.takeIf { it.isNotBlank() }
                            ?: pkg.station,
                        updatedAt = now,
                        codeCheckedAt = null,
                    )
                }
                else -> {
                    notArrived++
                    updates += pkg.copy(codeCheckedAt = now)
                }
            }
        }

        if (updates.isNotEmpty()) {
            mutex.withLock {
                val merged = PickupGrouping.mergeList(_packages.value, updates)
                _packages.value = merged
                persistPackages(merged)
            }
        }
        if (relogin) {
            mutex.withLock {
                _loginStates.value = _loginStates.value +
                    (PickupSource.TAOBAO to PlatformLoginState(PickupSource.TAOBAO, false, true, now))
            }
            logLoginBehavior(PickupSource.TAOBAO, "登录态失效", "补取件码触发重登/风控，已停止本次补码")
        }
        logSync(
            PickupSource.TAOBAO,
            "补取件码",
            "查 $checked · 补 $filled · 已取 $picked · 未入库 $notArrived" + if (relogin) " · 需重登" else "",
        )
        return PickupCodeBackfill(
            checked = checked,
            filled = filled,
            picked = picked,
            notArrived = notArrived,
            throttled = throttled.size,
            relogin = relogin,
            limitReached = !relogin && candidates.size == MAX_CODE_FETCH && targeted.size > candidates.size,
        )
    }

    /**
     * 复核「有取件码的待取件件」是否已被取走（菜鸟端已取件后驿站列表不再返回该件，
     * 但本机会保留旧待取件卡，必须按单号主动回查才能自动转已签收）。
     *
     * 与 [backfillPickupCodes] 的差异：后者只查无码件补码；这里只查有码件是否已取，
     * 用独立节流字段 [PickupPackage.pickedCheckedAt]，不触发「暂未入库」UI 标记。
     *
     * - 候选：待取件 + 有有效取件码 + 有快递单号；单次最多 [MAX_PICKED_RECHECK] 条；
     * - 节流：[PICKED_RECHECK_MS] 内不重查，手动触发 [manual] 时忽略节流；
     * - 命中 `picked` → 转 `PICKED` 并记 `pickedAt`；未命中/查不到 → 仅记复核时间；
     * - 淘宝未登录 / 风控 / 网络失败都静默，不影响平台同步结果。
     */
    suspend fun recheckPickedStatus(manual: Boolean = false): PickupCodeBackfill {
        val adapter = adapters[PickupSource.TAOBAO]
        val state = mutex.withLock { _loginStates.value[PickupSource.TAOBAO] }
        val credential = usableCredsSnapshot()[PickupSource.TAOBAO]
        if (adapter == null || credential == null) {
            return PickupCodeBackfill(needLogin = state?.needRelogin != true)
        }

        val now = clock()
        val all = mutex.withLock {
            _packages.value.filter {
                it.status == PickupUiStatus.WAIT_PICKUP &&
                    PickupGrouping.isValidPickupCode(it.code) &&
                    PickupTrackingRules.normalizeTrackingNo(it.trackingNo.orEmpty()).isNotEmpty()
            }
        }
        if (all.isEmpty()) return PickupCodeBackfill()
        val throttled = if (manual) {
            emptyList()
        } else {
            all.filter { it.pickedCheckedAt != null && now - it.pickedCheckedAt!! < PICKED_RECHECK_MS }
        }
        val candidates = all.filterNot { it in throttled }.take(MAX_PICKED_RECHECK)
        if (candidates.isEmpty()) return PickupCodeBackfill(throttled = throttled.size)

        var checked = 0
        var filled = 0
        var picked = 0
        var relogin = false
        val updates = ArrayList<PickupPackage>()
        for (pkg in candidates) {
            val no = PickupTrackingRules.normalizeTrackingNo(pkg.trackingNo.orEmpty())
            checked++
            val lookup = try {
                adapter.lookupStation(credential, no)
            } catch (e: CancellationException) {
                throw e
            } catch (e: PickupError.NeedsRelogin) {
                relogin = true
                break
            } catch (e: PickupError.RateLimited) {
                relogin = true
                break
            } catch (e: Exception) {
                logSync(PickupSource.TAOBAO, "复核已取件失败", safeError(e))
                continue
            } finally {
                persistRefreshedCredential(PickupSource.TAOBAO, adapter, credential)
            }
            when {
                lookup?.picked == true -> {
                    picked++
                    updates += pkg.copy(
                        status = PickupUiStatus.PICKED,
                        pickedAt = now,
                        updatedAt = now,
                        pickedCheckedAt = now,
                    )
                }
                lookup != null && PickupGrouping.isValidPickupCode(lookup.code) && lookup.code != pkg.code -> {
                    // 菜鸟返回了不同取件码：以最新查询为准回填（来源/单号不变）
                    filled++
                    updates += pkg.copy(
                        code = lookup.code!!,
                        station = PickupStationRules.stationForPickupCode(lookup.code!!)
                            ?: lookup.station?.takeIf { it.isNotBlank() }
                            ?: pkg.station,
                        updatedAt = now,
                        pickedCheckedAt = now,
                    )
                }
                else -> updates += pkg.copy(pickedCheckedAt = now)
            }
        }

        if (updates.isNotEmpty()) {
            mutex.withLock {
                val merged = PickupGrouping.mergeList(_packages.value, updates)
                _packages.value = merged
                persistPackages(merged)
            }
        }
        if (relogin) {
            mutex.withLock {
                _loginStates.value = _loginStates.value +
                    (PickupSource.TAOBAO to PlatformLoginState(PickupSource.TAOBAO, false, true, now))
            }
            logLoginBehavior(PickupSource.TAOBAO, "登录态失效", "复核已取件触发重登/风控，已停止")
        }
        logSync(
            PickupSource.TAOBAO,
            "复核已取件",
            "查 $checked · 已取 $picked · 改码 $filled" + if (relogin) " · 需重登" else "",
        )
        return PickupCodeBackfill(
            checked = checked,
            filled = filled,
            picked = picked,
            throttled = throttled.size,
            relogin = relogin,
            limitReached = !relogin && candidates.size == MAX_PICKED_RECHECK && all.size > candidates.size,
        )
    }

    private companion object {
        private const val KEY_PDD_AUTO_RELOGIN = "pdd_auto_relogin_enabled"
        private const val KEY_PDD_AUTO_SMS_TIMES = "pdd_auto_sms_times"
        private const val AUTO_SMS_WINDOW_MS = 30L * 60 * 1000L
        private const val AUTO_SMS_MAX_COUNT = 2
        private const val AUTO_SMS_POLLS = 30
        private const val AUTO_SMS_POLL_INTERVAL_MS = 2000L
        const val TAG = "PickupRepository"
        const val TAG_LOGIN = "PICKUP_LOGIN"
        const val TAG_SYNC = "PICKUP_SYNC"
        const val TAG_PICKUP = "PICKUP"
        const val FOREGROUND_THROTTLE_MS = 10 * 60 * 1000L
        const val MAX_PAGES = 3
        const val MAX_MANUAL_REFRESH = 10
        /** 每次同步每平台回查取件码的最大条数（限流，避免驿站接口压力） */
        const val MAX_CODE_FETCH = 6
        /** 「暂未入库」包裹的重查间隔：每天最多重查一次 */
        const val CODE_RECHECK_MS = 24 * 60 * 60 * 1000L
        /** 有码待取件复核「是否已取」的单次上限（每次同步最多查这么多条，限流） */
        const val MAX_PICKED_RECHECK = 6
        /** 已取件复核间隔：每天最多复核一次（手动触发忽略） */
        const val PICKED_RECHECK_MS = 24 * 60 * 60 * 1000L
        /** 日志脱敏：11 位手机号只保留首尾（避免把登录手机号写进导出日志） */
        val PHONE_REGEX = Regex("""(?<!\d)1[3-9]\d{9}(?!\d)""")
        /** 日志脱敏兜底：任何异常文案带出 Cookie / Token 键值对时一律抹掉值 */
        val SENSITIVE_KV_REGEX = Regex(
            """(?i)\b(cookie2|unb|_m_h5_tk(?:_enc)?|ck_[A-Za-z0-9_]+|[A-Za-z0-9_]*token[A-Za-z0-9_]*|anti_content|t)=([^;\s|&]+)""",
        )
        /** 当前支持短信登录的平台（仅保留受支持且可用的三种登录方式，不包含 JD）。 */
        val PLATFORM_ORDER = listOf(PickupSource.PDD, PickupSource.TAOBAO, PickupSource.SF)
        val SEARCH_ORDER = listOf(PickupSource.TAOBAO, PickupSource.PDD, PickupSource.SF)
    }
}