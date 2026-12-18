package com.palmzzu.app.data.pickup

import com.palmzzu.app.data.pickup.notify.ArrivalNotifier
import com.palmzzu.app.data.pickup.platform.PlatformAdapter
import com.palmzzu.app.data.pickup.sms.PickupSmsScanner
import com.palmzzu.app.domain.pickup.Address
import com.palmzzu.app.domain.pickup.AddressDraft
import com.palmzzu.app.domain.pickup.PickupCodeRules
import com.palmzzu.app.domain.pickup.PickupCredential
import com.palmzzu.app.domain.pickup.PickupDetail
import com.palmzzu.app.domain.pickup.PickupError
import com.palmzzu.app.domain.pickup.PickupLoginMode
import com.palmzzu.app.domain.pickup.PickupPackage
import com.palmzzu.app.domain.pickup.PickupSearchOutcome
import com.palmzzu.app.domain.pickup.PickupSource
import com.palmzzu.app.domain.pickup.PickupUiStatus
import com.palmzzu.app.domain.pickup.PlatformLoginState
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 快递取件仓库（本地提取阶段）：用内存假 store / 扫描器 / 时钟钉住语义。 */
class PickupRepositoryTest {

    private val dayMs = 86_400_000L
    private val baseNow = 1_000 * dayMs

    private class FakePrefs(initial: PickupLocalSnapshot = PickupLocalSnapshot()) : PickupLocalDataSource {
        var stored = initial
        var packageWrites = 0
        var notifiedWrites = 0
        override suspend fun load(): PickupLocalSnapshot = stored
        override suspend fun savePackages(packages: List<PickupPackage>) {
            stored = stored.copy(packages = packages)
            packageWrites++
        }

        override suspend fun saveNotifiedIds(ids: Set<String>) {
            stored = stored.copy(notifiedIds = ids)
            notifiedWrites++
        }

        override suspend fun setLastSyncAt(ms: Long) {
            stored = stored.copy(lastSyncAt = ms)
        }

        override suspend fun setLastForegroundSyncAt(ms: Long) {
            stored = stored.copy(lastForegroundSyncAt = ms)
        }

        override suspend fun saveBaselineSources(ids: Set<String>) {
            stored = stored.copy(baselineSources = ids)
        }

        override suspend fun saveUnseenArrivalIds(ids: Set<String>) {
            stored = stored.copy(unseenArrivalIds = ids)
        }

        override suspend fun clear() {
            stored = PickupLocalSnapshot()
        }
    }

    private class FakeAddressStore : PickupAddressDataSource {
        var stored: List<Address> = emptyList()
        var writes = 0
        override suspend fun load(): List<Address> = stored
        override suspend fun save(addresses: List<Address>) {
            stored = addresses
            writes++
        }

        override suspend fun clear() {
            stored = emptyList()
        }
    }

    private class FakeScanner : PickupSmsScanner {
        var result: List<PickupCodeRules.ExtractedPickup> = emptyList()
        var calls = 0
        var lastHasPermission: Boolean? = null
        override suspend fun scanSms(now: Long, hasPermission: Boolean): List<PickupCodeRules.ExtractedPickup> {
            calls++
            lastHasPermission = hasPermission
            return result
        }
    }

    private class FakeCredentialStore : PickupCredentialDataSource {
        var stored = LinkedHashMap<PickupSource, PickupCredential>()
        var clears = 0
        override suspend fun loadAll(): Map<PickupSource, PickupCredential> = stored.toMap()
        override suspend fun save(credential: PickupCredential) {
            stored[credential.source] = credential
        }

        override suspend fun clear(source: PickupSource) {
            stored.remove(source)
            clears++
        }

        override suspend fun clearAll() {
            stored.clear()
            clears++
        }
    }

    private class FakeAdapter(
        override val source: PickupSource,
        override val supportsTrackingSearch: Boolean = true,
        override val pageSize: Int = 10,
    ) : PlatformAdapter {
        override val loginMode = PickupLoginMode.SMS_CODE
        override val supportsDetail = true
        override val supportsIdentityCode = false
        var rows: List<PickupPackage> = emptyList()
        var fetchCalls = 0
        var failure: Exception? = null
        var searchResult: PickupDetail? = null
        var searchFailure: Exception? = null
        var loginResult: PickupCredential? = null
        var lastPhoneTail: String? = null

        override suspend fun loginWithSmsCode(
            phone: String,
            code: String,
            payload: Map<String, String>,
        ): PickupCredential = loginResult ?: PickupCredential(source, "tok-$phone", capturedAt = 1L)

        override suspend fun checkAlive(credential: PickupCredential): Boolean = true
        override suspend fun fetchExpressList(credential: PickupCredential, page: Int): List<PickupPackage> {
            fetchCalls++
            failure?.let { throw it }
            return rows.drop((page - 1) * pageSize).take(pageSize)
        }

        override suspend fun searchByTrackingNo(
            credential: PickupCredential,
            trackingNo: String,
            phoneTail: String?,
        ): PickupDetail {
            lastPhoneTail = phoneTail
            searchFailure?.let { throw it }
            return searchResult ?: PickupDetail(trackingNo = trackingNo, statusDesc = "运输中")
        }
    }

    private class FakeNotifier : ArrivalNotifier {
        val sent = ArrayList<List<PickupPackage>>()
        var result = true
        override fun send(arrivals: List<PickupPackage>): Boolean {
            sent += arrivals
            return result
        }
    }

    private class Harness(
        scope: TestScope,
        initial: PickupLocalSnapshot = PickupLocalSnapshot(),
        creds: Map<PickupSource, PickupCredential> = emptyMap(),
        adapterList: List<PlatformAdapter> = emptyList(),
    ) {
        val prefs = FakePrefs(initial)
        val addresses = FakeAddressStore()
        val scanner = FakeScanner()
        val credentialStore = FakeCredentialStore().apply { stored.putAll(creds) }
        val adapters = adapterList.associateBy { it.source }
        val notifier = FakeNotifier()
        var now = 1_000 * 86_400_000L
        val repo = PickupRepository(
            prefs = prefs,
            addressStore = addresses,
            smsScanner = scanner,
            credentialStore = credentialStore,
            adapters = adapters,
            arrivalNotifier = notifier,
            clock = { now },
            scope = scope.backgroundScope,
        )
    }

    private fun pkg(
        id: String,
        source: PickupSource = PickupSource.PDD,
        station: String = "菜鸟驿站",
        arrivedAt: Long = baseNow,
        status: PickupUiStatus = PickupUiStatus.WAIT_PICKUP,
        pickedAt: Long? = null,
        updatedAt: Long = arrivedAt,
    ) = PickupPackage(
        id = id,
        source = source,
        code = "5-2-0911",
        station = station,
        arrivedAt = arrivedAt,
        status = status,
        pickedAt = pickedAt,
        updatedAt = updatedAt,
    )

    private fun extracted(code: String = "5-2-0911", station: String = "菜鸟驿站", at: Long = baseNow) =
        PickupCodeRules.ExtractedPickup(
            id = "$code|$station|${at / dayMs}",
            code = code,
            carrier = "菜鸟驿站",
            station = station,
            content = "取件码 $code",
            receivedAt = at,
        )

    @Test
    fun `启动 load 清理过期包裹并落盘 地址按默认置顶`() = runTest {
        val old = pkg(id = "local-old", source = PickupSource.SMS, arrivedAt = baseNow - 8 * dayMs, updatedAt = baseNow - 8 * dayMs)
        val fresh = pkg(id = "fresh", arrivedAt = baseNow - dayMs)
        val h = Harness(
            this,
            PickupLocalSnapshot(packages = listOf(old, fresh), notifiedIds = setOf("fresh", "gone"), lastSyncAt = 777L),
        )
        h.addresses.stored = listOf(
            Address(id = "a", label = "家", name = "张三", phone = "13800000000", detail = "A", isDefault = false, updatedAt = 100L),
            Address(id = "b", label = "学校", name = "李四", phone = "13900000000", detail = "B", isDefault = true, updatedAt = 200L),
        )
        runCurrent()

        assertEquals(listOf("fresh"), h.repo.packages.value.map { it.id })
        assertEquals(listOf("b", "a"), h.repo.addresses.value.map { it.id })
        assertEquals(777L, h.repo.lastSyncAt.value)
        // 清理结果与瘦身后的已提醒集合都落盘
        assertEquals(listOf("fresh"), h.prefs.stored.packages.map { it.id })
        assertEquals(setOf("fresh"), h.prefs.stored.notifiedIds)
    }

    @Test
    fun `refreshLocal 无权限不扫短信 有权限合并短信来源`() = runTest {
        val h = Harness(this)
        runCurrent()
        h.repo.refreshLocal(hasSmsPermission = false)
        assertEquals(0, h.scanner.calls)

        h.scanner.result = listOf(extracted(code = "5-2-0911"))
        h.repo.refreshLocal(hasSmsPermission = true)
        assertEquals(1, h.scanner.calls)
        assertEquals(true, h.scanner.lastHasPermission)
        val pkg = h.repo.packages.value.single()
        assertEquals(PickupSource.SMS, pkg.source)
        assertEquals("5-2-0911", pkg.code)
        assertEquals("菜鸟驿站", pkg.station)
        assertTrue(h.prefs.stored.packages.any { it.id == pkg.id })

        // 再扫一次同一批：不重复入库
        h.repo.refreshLocal(hasSmsPermission = true)
        assertEquals(1, h.repo.packages.value.size)
    }

    @Test
    fun `mergeLocal 通知入库去重 已取不被同 id 待取件回退`() = runTest {
        val h = Harness(this)
        runCurrent()
        val item = extracted(code = "A1-8823", station = "多多驿站")
        h.repo.mergeLocal(item, PickupSource.NOTIFICATION)
        val first = h.repo.packages.value.single()
        assertEquals(PickupSource.NOTIFICATION, first.source)

        // 标记已取后，同一通知再来一次：状态保持已取
        h.now = baseNow + 1000L
        h.repo.markPicked(first.id)
        assertEquals(PickupUiStatus.PICKED, h.repo.packages.value.single().status)
        assertEquals(h.now, h.repo.packages.value.single().pickedAt)

        h.repo.mergeLocal(item, PickupSource.NOTIFICATION)
        val after = h.repo.packages.value.single()
        assertEquals(PickupUiStatus.PICKED, after.status)
        assertEquals(h.now, after.pickedAt)
    }

    @Test
    fun `mergeLocal 非本地来源被忽略`() = runTest {
        val h = Harness(this)
        runCurrent()
        h.repo.mergeLocal(extracted(), PickupSource.PDD)
        assertTrue(h.repo.packages.value.isEmpty())
    }

    @Test
    fun `markPicked restore delete 状态流转与落盘`() = runTest {
        val h = Harness(this)
        h.prefs.stored = PickupLocalSnapshot(packages = listOf(pkg(id = "p1")), lastSyncAt = 1L)
        runCurrent()
        val before = h.repo.packages.value.single()

        h.repo.markPicked("p1")
        val picked = h.repo.packages.value.single()
        assertEquals(PickupUiStatus.PICKED, picked.status)
        assertEquals(h.now, picked.pickedAt)
        assertTrue(h.prefs.stored.packages.single().status == PickupUiStatus.PICKED)

        // 撤销：恢复成之前的样子
        h.repo.restore(before)
        assertEquals(before, h.repo.packages.value.single())
        assertEquals(before, h.prefs.stored.packages.single())

        // 删除 + 撤销（恢复回去）
        h.repo.delete("p1")
        assertTrue(h.repo.packages.value.isEmpty())
        h.repo.restore(before)
        assertEquals(listOf("p1"), h.repo.packages.value.map { it.id })
    }

    @Test
    fun `merge 平台件 本地已取不回退`() = runTest {
        val h = Harness(this)
        runCurrent()
        h.repo.merge(pkg(id = "pdd:1", source = PickupSource.PDD))
        assertEquals(1, h.repo.packages.value.size)

        h.repo.markPicked("pdd:1")
        h.repo.merge(pkg(id = "pdd:1", source = PickupSource.PDD))
        assertEquals(PickupUiStatus.PICKED, h.repo.packages.value.single().status)

        // 平台返回已签收：覆盖为已签收（保留 pickedAt）
        h.repo.merge(pkg(id = "pdd:1", source = PickupSource.PDD, status = PickupUiStatus.PICKED, updatedAt = h.now + 500))
        assertEquals(PickupUiStatus.PICKED, h.repo.packages.value.single().status)
        assertEquals(h.now, h.repo.packages.value.single().pickedAt)
    }

    @Test
    fun `地址本增删改 默认唯一置顶 并落盘`() = runTest {
        val h = Harness(this)
        runCurrent()
        h.now = 1000L
        h.repo.upsertAddress(AddressDraft(label = "家", name = "张三", phone = "13800000000", detail = "柳园20号楼101"))
        assertEquals(1, h.addresses.stored.size)
        assertTrue(h.addresses.stored.single().isDefault)

        h.now = 2000L
        h.repo.upsertAddress(AddressDraft(label = "学校", name = "李四", phone = "13900000000", detail = "荷园1号楼", isDefault = true))
        assertEquals(2, h.addresses.stored.size)
        assertEquals("addr:2000", h.repo.addresses.value.first().id)
        assertTrue(h.repo.addresses.value.first().isDefault)
        assertEquals(1, h.repo.addresses.value.count { it.isDefault })

        h.repo.setDefaultAddress("addr:1000")
        assertEquals("addr:1000", h.repo.addresses.value.first().id)
        assertEquals(1, h.repo.addresses.value.count { it.isDefault })

        h.repo.deleteAddress("addr:1000")
        val left = h.repo.addresses.value.single()
        assertEquals("addr:2000", left.id)
        assertTrue("删掉默认后剩下的要顶上默认", left.isDefault)
        assertFalse(h.addresses.stored.isEmpty())
    }

    @Test
    fun `平台首次同步只建基线不提醒 新到才提醒并记红点`() = runTest {
        val adapter = FakeAdapter(PickupSource.PDD)
        adapter.rows = listOf(pkg(id = "pdd:1", source = PickupSource.PDD, arrivedAt = baseNow - 100))
        val h = Harness(
            this,
            creds = mapOf(PickupSource.PDD to PickupCredential(PickupSource.PDD, "tok", capturedAt = baseNow)),
            adapterList = listOf(adapter),
        )
        runCurrent()

        h.repo.refreshPlatforms(force = true)
        assertEquals(1, h.repo.packages.value.size)
        assertEquals(listOf("pdd:1"), h.prefs.stored.notifiedIds.toList())
        assertTrue(h.notifier.sent.isEmpty())
        assertTrue(h.repo.unseenArrivalIds.value.isEmpty())
        assertEquals(true, h.repo.loginStates.value[PickupSource.PDD]?.loggedIn)
        assertTrue("PDD" in h.prefs.stored.baselineSources)

        // 第二次出现新待取件 → 发通知 + 红点
        h.now = baseNow + 1000
        adapter.rows = adapter.rows + pkg(id = "pdd:2", source = PickupSource.PDD, arrivedAt = baseNow + 1000)
        h.repo.refreshPlatforms(force = true)
        assertEquals(1, h.notifier.sent.size)
        assertEquals(listOf("pdd:2"), h.notifier.sent.single().map { it.id })
        assertEquals(setOf("pdd:2"), h.repo.unseenArrivalIds.value)
        assertTrue("pdd:2" in h.prefs.stored.notifiedIds)

        // 看过后红点清除
        h.repo.markArrivalsSeen()
        assertTrue(h.repo.unseenArrivalIds.value.isEmpty())
        assertTrue(h.prefs.stored.unseenArrivalIds.isEmpty())
    }

    @Test
    fun `通知发送失败不记已通知 下次还会提醒`() = runTest {
        val adapter = FakeAdapter(PickupSource.TAOBAO)
        adapter.rows = listOf(pkg(id = "tb:1", source = PickupSource.TAOBAO, arrivedAt = baseNow - 100))
        val h = Harness(
            this,
            initial = PickupLocalSnapshot(baselineSources = setOf("TAOBAO")),
            creds = mapOf(PickupSource.TAOBAO to PickupCredential(PickupSource.TAOBAO, "tok")),
            adapterList = listOf(adapter),
        )
        h.notifier.result = false
        runCurrent()
        h.repo.refreshPlatforms(force = true)
        assertTrue(h.notifier.sent.isNotEmpty())
        assertFalse("tb:1" in h.prefs.stored.notifiedIds)
        assertTrue(h.repo.unseenArrivalIds.value.isEmpty())
    }

    @Test
    fun `平台首次同步失败不建基线 后续成功仍按基线处理`() = runTest {
        val adapter = FakeAdapter(PickupSource.PDD)
        adapter.failure = PickupError.Network(PickupSource.PDD, RuntimeException("x"))
        adapter.rows = listOf(pkg(id = "pdd:1", source = PickupSource.PDD))
        val h = Harness(
            this,
            creds = mapOf(PickupSource.PDD to PickupCredential(PickupSource.PDD, "tok")),
            adapterList = listOf(adapter),
        )
        runCurrent()
        h.repo.refreshPlatforms(force = true)
        assertFalse("PDD" in h.prefs.stored.baselineSources)
        assertTrue(h.repo.platformErrors.value.containsKey(PickupSource.PDD))
        assertTrue(h.notifier.sent.isEmpty())

        adapter.failure = null
        h.now = baseNow + 2000
        h.repo.refreshPlatforms(force = true)
        assertTrue("PDD" in h.prefs.stored.baselineSources)
        assertTrue(h.notifier.sent.isEmpty())
        assertTrue(h.repo.platformErrors.value.isEmpty())
    }

    @Test
    fun `登录失效标记 needRelogin 且不清已有包裹`() = runTest {
        val adapter = FakeAdapter(PickupSource.SF)
        adapter.failure = PickupError.NeedsRelogin(PickupSource.SF)
        val h = Harness(
            this,
            initial = PickupLocalSnapshot(packages = listOf(pkg(id = "sf:1", source = PickupSource.SF))),
            creds = mapOf(PickupSource.SF to PickupCredential(PickupSource.SF, "tok")),
            adapterList = listOf(adapter),
        )
        runCurrent()
        h.repo.refreshPlatforms(force = true)
        val state = h.repo.loginStates.value[PickupSource.SF]
        assertEquals(PlatformLoginState(PickupSource.SF, loggedIn = false, needRelogin = true, lastCheckAt = h.now), state)
        assertEquals(listOf("sf:1"), h.repo.packages.value.map { it.id })
    }

    @Test
    fun `10 分钟节流 force 可绕过`() = runTest {
        val adapter = FakeAdapter(PickupSource.PDD)
        adapter.rows = listOf(pkg(id = "pdd:1", source = PickupSource.PDD))
        val h = Harness(
            this,
            creds = mapOf(PickupSource.PDD to PickupCredential(PickupSource.PDD, "tok")),
            adapterList = listOf(adapter),
        )
        runCurrent()
        h.repo.refreshPlatforms(force = false)
        assertEquals(1, adapter.fetchCalls)
        h.now += 60_000L
        h.repo.refreshPlatforms(force = false)
        assertEquals(1, adapter.fetchCalls)
        h.repo.refreshPlatforms(force = true)
        assertEquals(2, adapter.fetchCalls)
        assertEquals(h.now, h.repo.lastSyncAt.value)
        assertEquals(h.now, h.repo.lastForegroundSyncAt.value)
    }

    @Test
    fun `标记已取退出 清凭证 删平台包裹 移出基线`() = runTest {
        val adapter = FakeAdapter(PickupSource.PDD)
        val h = Harness(
            this,
            initial = PickupLocalSnapshot(
                packages = listOf(
                    pkg(id = "pdd:1", source = PickupSource.PDD),
                    pkg(id = "sms:1", source = PickupSource.SMS),
                ),
                baselineSources = setOf("PDD"),
                notifiedIds = setOf("pdd:1"),
                unseenArrivalIds = setOf("pdd:1"),
            ),
            creds = mapOf(PickupSource.PDD to PickupCredential(PickupSource.PDD, "tok")),
            adapterList = listOf(adapter),
        )
        runCurrent()
        h.repo.logout(PickupSource.PDD)
        assertEquals(1, h.credentialStore.clears)
        assertTrue(h.credentialStore.stored.isEmpty())
        assertEquals(listOf("sms:1"), h.repo.packages.value.map { it.id })
        assertFalse("PDD" in h.prefs.stored.baselineSources)
        assertTrue(h.prefs.stored.notifiedIds.isEmpty())
        assertTrue(h.repo.unseenArrivalIds.value.isEmpty())
        assertFalse(h.repo.loginStates.value.containsKey(PickupSource.PDD))
    }

    @Test
    fun `登录成功保存凭证并触发同步`() = runTest {
        val adapter = FakeAdapter(PickupSource.TAOBAO)
        adapter.rows = listOf(pkg(id = "tb:1", source = PickupSource.TAOBAO))
        val h = Harness(this, adapterList = listOf(adapter))
        runCurrent()
        h.repo.loginWithSmsCode(PickupSource.TAOBAO, "13800000000", "123456")
        assertEquals("tok-13800000000", h.credentialStore.stored[PickupSource.TAOBAO]?.token)
        assertEquals(true, h.repo.loginStates.value[PickupSource.TAOBAO]?.loggedIn)
        runCurrent()
        assertEquals(1, adapter.fetchCalls)
        assertEquals(listOf("tb:1"), h.repo.packages.value.map { it.id })
    }

    @Test
    fun `单号查询 无效输入 本地命中 无平台 顺丰需尾号 成功签收`() = runTest {
        val sf = FakeAdapter(PickupSource.SF)
        sf.searchFailure = PickupError.PhoneTailRequired(PickupSource.SF)
        val tb = FakeAdapter(PickupSource.TAOBAO)
        tb.searchResult = PickupDetail(trackingNo = "YT1234567890123", statusDesc = "已签收", courier = "圆通")
        val h = Harness(
            this,
            creds = mapOf(
                PickupSource.SF to PickupCredential(PickupSource.SF, "a"),
                PickupSource.TAOBAO to PickupCredential(PickupSource.TAOBAO, "b"),
            ),
            adapterList = listOf(sf, tb),
        )
        runCurrent()

        val invalid = h.repo.searchByTrackingNo("abc")
        assertTrue(invalid is PickupSearchOutcome.Failed)

        // YT 前缀优先淘宝 → 成功且按文案判已签收
        val found = h.repo.searchByTrackingNo("yt-1234-5678-90123")
        assertTrue(found is PickupSearchOutcome.Found)
        found as PickupSearchOutcome.Found
        assertEquals(PickupSource.TAOBAO, found.source)
        assertEquals(PickupUiStatus.PICKED, found.suggestedStatus)

        // SF 前缀 → 需要手机后四位
        val needTail = h.repo.searchByTrackingNo("SF1234567890123")
        assertEquals(PickupSearchOutcome.NeedPhoneTail(PickupSource.SF), needTail)

        // 无可用平台（未登录）
        val h2 = Harness(this)
        runCurrent()
        assertEquals(PickupSearchOutcome.NoPlatform, h2.repo.searchByTrackingNo("SF1234567890123"))
    }

    @Test
    fun `保存手动包裹 归一化单号 同单号合并`() = runTest {
        val h = Harness(this)
        runCurrent()
        val detail = PickupDetail(
            trackingNo = "sf-1234-5678-90123",
            courier = "顺丰",
            goodsName = "书",
            statusDesc = "运输中",
        )
        val saved = h.repo.saveManualPackage(detail)
        assertEquals("manual:SF1234567890123", saved.id)
        assertEquals(PickupSource.MANUAL, saved.source)
        assertEquals("SF1234567890123", saved.trackingNo)
        assertEquals("运输中", saved.station)
        assertEquals(1, h.repo.packages.value.size)
    }
}
