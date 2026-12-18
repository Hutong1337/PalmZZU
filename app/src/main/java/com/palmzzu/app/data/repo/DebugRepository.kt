package com.palmzzu.app.data.repo

import android.content.Context
import android.content.Intent
import androidx.room.withTransaction
import com.palmzzu.app.data.db.AppDatabase
import com.palmzzu.app.data.db.LiuShuiTxnEntity
import com.palmzzu.app.data.db.PeriodEntity
import com.palmzzu.app.data.db.SemesterEntity
import com.palmzzu.app.data.debug.DebugPrefsStore
import com.palmzzu.app.data.pickup.PickupPrefsStore
import com.palmzzu.app.data.pickup.PickupRepository
import com.palmzzu.app.data.prefs.UiPrefsStore
import com.palmzzu.app.data.xuexitong.XuexitongLocalStore
import com.palmzzu.app.domain.Course
import com.palmzzu.app.domain.DarkMode
import com.palmzzu.app.domain.FocusRecord
import com.palmzzu.app.domain.Phase
import com.palmzzu.app.domain.Session
import com.palmzzu.app.domain.TokenStatus
import com.palmzzu.app.domain.debug.DebugBoard
import com.palmzzu.app.domain.debug.DebugCatalog
import com.palmzzu.app.domain.debug.DebugDataStoreSummary
import com.palmzzu.app.domain.debug.DebugModule
import com.palmzzu.app.domain.debug.DebugModuleState
import com.palmzzu.app.domain.debug.DebugOpResult
import com.palmzzu.app.domain.debug.DebugSessionFlag
import com.palmzzu.app.domain.debug.DebugSnapshotMeta
import com.palmzzu.app.domain.debug.DebugTableCount
import com.palmzzu.app.domain.debug.PreferenceProto
import com.palmzzu.app.domain.pickup.PickupDetail
import com.palmzzu.app.domain.pickup.PickupPackage
import com.palmzzu.app.domain.pickup.PickupSource
import com.palmzzu.app.domain.pickup.PickupUiStatus
import com.palmzzu.app.domain.pickup.TrackPoint
import com.palmzzu.app.domain.xuexitong.NoticeCategory
import com.palmzzu.app.domain.xuexitong.XuexitongLocalSnapshot
import com.palmzzu.app.domain.xuexitong.XuexitongNotice
import com.palmzzu.app.domain.xuexitong.XuexitongRules
import com.palmzzu.app.domain.xuexitong.XuexitongSessionState
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 「调试」功能的唯一数据入口（调试页只经 `AppGraph.debugRepository` 调它）。
 *
 * 职责：
 * 1. 测试数据种子：直接写真实 DataStore / Room，写入前自动快照（每模块只留最近 1 份）；
 * 2. 模块清空 / 单模块还原 / 全部还原；
 * 3. 状态看板：9 个 DataStore 的**脱敏摘要**（只 key + 类型 + 长度/计数）+ 数据库各表行数 + 会话状态；
 * 4. 解锁开关（DebugPrefsStore）与一键重启应用。
 *
 * 快照落盘在 `filesDir/debug/snapshots/<module>.json`，不进 DataStore（避免自我引用）。
 */
class DebugRepository(
    context: Context,
    private val json: Json,
    private val db: AppDatabase,
    private val uiPrefsStore: UiPrefsStore,
    private val pickupPrefsStore: PickupPrefsStore,
    private val pickupRepository: PickupRepository,
    private val xuexitongRepository: XuexitongRepository,
    private val xuexitongLocal: XuexitongLocalStore,
    private val scheduleRepository: ScheduleRepository,
    private val focusRepository: FocusRepository,
    private val tokenStatus: () -> TokenStatus,
    private val gmsHasSession: () -> Boolean,
    private val libCapturedAt: () -> Long,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private val appContext = context.applicationContext
    private val prefs = DebugPrefsStore(appContext)
    private val snapDir = File(appContext.filesDir, "debug/snapshots")

    /** 调试入口是否可见（debug 包默认 true；release 默认 false，连点 7 次解锁后持久化为 true） */
    val unlocked: Flow<Boolean> = prefs.unlocked

    suspend fun setUnlocked(value: Boolean) = prefs.setUnlocked(value)

    // ── 状态看板 ─────────────────────────────────────────────────────────

    suspend fun board(): DebugBoard = withContext(Dispatchers.IO) {
        val modules = DebugModule.entries.map { m ->
            DebugModuleState(
                module = m,
                summary = runCatching { summaryOf(m) }.getOrElse { "（读取失败）" },
                snapshot = meta(m),
            )
        }
        DebugBoard(
            loadedAt = clock(),
            modules = modules,
            dataStores = datastoreSummaries(),
            tables = tableCounts(),
            sessions = sessionFlags(),
        )
    }

    private suspend fun summaryOf(module: DebugModule): String = when (module) {
        DebugModule.PICKUP -> {
            val s = pickupPrefsStore.load()
            val wait = s.packages.count { it.status == PickupUiStatus.WAIT_PICKUP }
            val transit = s.packages.count { it.status == PickupUiStatus.IN_TRANSIT }
            "包裹 ${s.packages.size} 件（待取件 $wait · 在途 $transit）"
        }
        DebugModule.XUEXITONG -> {
            val s = xuexitongLocal.snapshot()
            val unread = XuexitongRules.unreadCount(s.notices, s.readIds, s.archivedIds)
            "通知 ${s.notices.size} 条（未读 $unread · 归档 ${s.archivedIds.size}）"
        }
        DebugModule.HOME_APPEARANCE -> {
            val p = uiPrefsStore.flow.first()
            val mode = when (p.darkMode) {
                DarkMode.SYSTEM -> "跟随系统"
                DarkMode.LIGHT -> "浅色"
                DarkMode.DARK -> "深色"
            }
            "外观：$mode · 已隐藏 ${p.todayModulesHidden.size} 项"
        }
        DebugModule.SCHEDULE -> {
            val cur = db.semesterDao().current()
            if (cur == null) {
                "当前没有选中学期"
            } else if (cur.id == DEBUG_SEMESTER_ID) {
                val n = db.courseSessionDao().bySemesterAndSource(DEBUG_SEMESTER_ID, DEBUG_SEMESTER_SOURCE).size
                "当前学期：调试学期（$n 节）"
            } else {
                "当前学期：${cur.nameZh}"
            }
        }
        DebugModule.LIUSHUI -> "流水 ${db.liuShuiTxnDao().observeAll().first().size} 条"
        DebugModule.FOCUS -> "专注记录 ${focusRepository.records().size} 条"
    }

    private fun datastoreSummaries(): List<DebugDataStoreSummary> {
        val dir = File(appContext.filesDir, "datastore")
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".preferences_pb") }?.toList().orEmpty()
        val priority = listOf(
            "ui_prefs", "pickup_local", "pickup_addresses", "xuexitong", "focus_prefs",
            "login_prefs", "news_prefs", "sponsor_prefs", "card_balance", "debug_prefs",
        )
        return files
            .sortedWith(
                compareBy(
                    { f -> priority.indexOf(f.nameWithoutExtension).let { if (it < 0) Int.MAX_VALUE else it } },
                    { f -> f.name },
                ),
            )
            .map { f ->
                val entries = runCatching { PreferenceProto.parseSafely(f.readBytes()) }.getOrDefault(emptyList())
                DebugDataStoreSummary(fileName = f.name, sizeBytes = f.length(), entries = entries)
            }
    }

    private fun tableCounts(): List<DebugTableCount> {
        val dbh = db.openHelper.readableDatabase
        val names = ArrayList<String>()
        dbh.query("SELECT name FROM sqlite_master WHERE type='table'").use { c ->
            while (c.moveToNext()) names += c.getString(0)
        }
        val skip = setOf("android_metadata", "room_master_table", "sqlite_sequence")
        return names
            .filter { it !in skip && !it.startsWith("sqlite_") && it.matches(Regex("[A-Za-z0-9_]+")) }
            .sorted()
            .map { t ->
                val n = dbh.query("SELECT COUNT(*) FROM \"$t\"").use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
                DebugTableCount(table = t, rows = n)
            }
    }

    private fun sessionFlags(): List<DebugSessionFlag> {
        val status = tokenStatus()
        val xxt = xuexitongRepository.sessionState.value
        return listOf(
            DebugSessionFlag(
                label = "统一身份认证（CAS）",
                ok = status.loggedIn,
                detail = if (status.loggedIn) "已登录" else "未登录 / 已过期",
            ),
            DebugSessionFlag(
                label = "一卡通",
                ok = status.ecardTokenAt > 0L,
                detail = if (status.ecardTokenAt > 0L) "有令牌" else "无令牌",
            ),
            DebugSessionFlag(
                label = "图书馆预约",
                ok = libCapturedAt() > 0L,
                detail = if (libCapturedAt() > 0L) "会话已捕获" else "未捕获",
            ),
            DebugSessionFlag(
                label = "研究生教务",
                ok = gmsHasSession(),
                detail = if (gmsHasSession()) "已登录" else "未登录",
            ),
            DebugSessionFlag(
                label = "学习通通知",
                ok = xxt == XuexitongSessionState.CONNECTED,
                detail = when (xxt) {
                    XuexitongSessionState.CONNECTED -> "已连接"
                    XuexitongSessionState.EXPIRED -> "登录已失效"
                    XuexitongSessionState.NOT_CONNECTED -> "未连接"
                },
            ),
        )
    }

    // ── 种子 / 清空 / 还原 ───────────────────────────────────────────────

    suspend fun applySeed(module: DebugModule, scenarioId: String): DebugOpResult =
        withContext(Dispatchers.IO) {
            runCatching {
                captureSnapshot(module)
                when (module) {
                    DebugModule.PICKUP -> seedPickup(scenarioId)
                    DebugModule.XUEXITONG -> seedXuexitong(scenarioId)
                    DebugModule.HOME_APPEARANCE -> seedHome(scenarioId)
                    DebugModule.SCHEDULE -> seedSchedule(scenarioId)
                    DebugModule.LIUSHUI -> seedLiuShui(scenarioId)
                    DebugModule.FOCUS -> seedFocus(scenarioId)
                }
                DebugOpResult(true, "已写入「${module.title} · ${DebugCatalog.labelOf(module, scenarioId)}」")
            }.getOrElse { e -> DebugOpResult(false, "写入失败：${e.message ?: e.javaClass.simpleName}") }
        }

    suspend fun clearModule(module: DebugModule): DebugOpResult = withContext(Dispatchers.IO) {
        runCatching {
            captureSnapshot(module)
            when (module) {
                DebugModule.PICKUP -> {
                    pickupPrefsStore.clear()
                    pickupRepository.load()
                }
                DebugModule.XUEXITONG -> {
                    val cur = xuexitongLocal.snapshot()
                    xuexitongLocal.write(
                        XuexitongLocalSnapshot(
                            baselineDone = true,
                            lastFetchAt = clock(),
                            sessionSig = cur.sessionSig,
                        ),
                    )
                    xuexitongRepository.reload()
                }
                DebugModule.HOME_APPEARANCE -> {
                    uiPrefsStore.setDarkMode(DarkMode.SYSTEM)
                    uiPrefsStore.setTodayModules(emptyList(), emptySet())
                }
                DebugModule.SCHEDULE -> clearSchedule()
                DebugModule.LIUSHUI -> db.liuShuiTxnDao().clear()
                DebugModule.FOCUS -> clearFocus()
            }
            DebugOpResult(true, "已清空「${module.title}」")
        }.getOrElse { e -> DebugOpResult(false, "清空失败：${e.message ?: e.javaClass.simpleName}") }
    }

    suspend fun restoreModule(module: DebugModule): DebugOpResult = withContext(Dispatchers.IO) {
        if (!snapFile(module).isFile) return@withContext DebugOpResult(false, "「${module.title}」没有可还原的快照")
        runCatching {
            when (module) {
                DebugModule.PICKUP -> restorePickup(readSnap(module, PickupSnap.serializer()) ?: error("快照损坏"))
                DebugModule.XUEXITONG -> restoreXuexitong(readSnap(module, XuexitongSnap.serializer()) ?: error("快照损坏"))
                DebugModule.HOME_APPEARANCE -> restoreHome(readSnap(module, HomeSnap.serializer()) ?: error("快照损坏"))
                DebugModule.SCHEDULE -> restoreSchedule(readSnap(module, ScheduleSnap.serializer()) ?: error("快照损坏"))
                DebugModule.LIUSHUI -> restoreLiuShui(readSnap(module, LiuShuiSnap.serializer()) ?: error("快照损坏"))
                DebugModule.FOCUS -> restoreFocus(readSnap(module, FocusSnap.serializer()) ?: error("快照损坏"))
            }
            snapFile(module).delete()
            DebugOpResult(true, "已还原「${module.title}」到注入前状态")
        }.getOrElse { e -> DebugOpResult(false, "还原失败：${e.message ?: e.javaClass.simpleName}") }
    }

    suspend fun restoreAll(): DebugOpResult = withContext(Dispatchers.IO) {
        val pending = DebugModule.entries.filter { snapFile(it).isFile }
        if (pending.isEmpty()) return@withContext DebugOpResult(false, "没有可还原的快照")
        val failed = ArrayList<String>()
        for (m in pending) {
            val r = restoreModule(m)
            if (!r.ok) failed += m.title
        }
        if (failed.isEmpty()) {
            DebugOpResult(true, "已还原 ${pending.size} 个模块到注入前状态")
        } else {
            DebugOpResult(false, "部分还原失败：${failed.joinToString("、")}")
        }
    }

    // ── 快照文件 ─────────────────────────────────────────────────────────

    private fun snapFile(module: DebugModule) = File(snapDir, "${module.id}.json")

    private fun meta(module: DebugModule): DebugSnapshotMeta {
        val f = snapFile(module)
        return if (f.isFile && f.length() > 0L) {
            DebugSnapshotMeta(exists = true, savedAt = f.lastModified(), sizeBytes = f.length())
        } else {
            DebugSnapshotMeta()
        }
    }

    private fun writeSnap(module: DebugModule, payload: String) {
        snapDir.mkdirs()
        val f = snapFile(module)
        val tmp = File(snapDir, "${module.id}.json.tmp")
        tmp.writeText(payload)
        if (!tmp.renameTo(f)) {
            f.writeText(payload)
            tmp.delete()
        }
    }

    private fun <T> readSnap(
        module: DebugModule,
        deserializer: kotlinx.serialization.DeserializationStrategy<T>,
    ): T? {
        val f = snapFile(module)
        if (!f.isFile) return null
        return runCatching { json.decodeFromString(deserializer, f.readText()) }.getOrNull()
    }

    private suspend fun captureSnapshot(module: DebugModule) {
        val payload = when (module) {
            DebugModule.PICKUP -> json.encodeToString(PickupSnap.serializer(), pickupSnap())
            DebugModule.XUEXITONG -> json.encodeToString(XuexitongSnap.serializer(), xuexitongSnap())
            DebugModule.HOME_APPEARANCE -> json.encodeToString(HomeSnap.serializer(), homeSnap())
            DebugModule.SCHEDULE -> json.encodeToString(ScheduleSnap.serializer(), scheduleSnap())
            DebugModule.LIUSHUI -> json.encodeToString(LiuShuiSnap.serializer(), liuShuiSnap())
            DebugModule.FOCUS -> json.encodeToString(FocusSnap.serializer(), focusSnap())
        }
        writeSnap(module, payload)
    }

    // ── 模块 1：快递取件 ─────────────────────────────────────────────────

    private suspend fun pickupSnap(): PickupSnap {
        val s = pickupPrefsStore.load()
        return PickupSnap(
            packages = s.packages,
            notifiedIds = s.notifiedIds,
            lastSyncAt = s.lastSyncAt,
            lastForegroundSyncAt = s.lastForegroundSyncAt,
            baselineSources = s.baselineSources,
            unseenArrivalIds = s.unseenArrivalIds,
        )
    }

    private suspend fun restorePickup(snap: PickupSnap) {
        pickupPrefsStore.clear()
        if (snap.packages.isNotEmpty()) pickupPrefsStore.savePackages(snap.packages)
        pickupPrefsStore.saveNotifiedIds(snap.notifiedIds)
        pickupPrefsStore.setLastSyncAt(snap.lastSyncAt)
        pickupPrefsStore.setLastForegroundSyncAt(snap.lastForegroundSyncAt)
        pickupPrefsStore.saveBaselineSources(snap.baselineSources)
        pickupPrefsStore.saveUnseenArrivalIds(snap.unseenArrivalIds)
        pickupRepository.load()
    }

    private suspend fun seedPickup(scenarioId: String) {
        val now = clock()
        val packages = when (scenarioId) {
            DebugCatalog.PICKUP_PENDING_AND_TRANSIT -> listOf(
                seedPackagePendingPdd(now),
                seedPackagePendingTaobao(now),
                seedPackageTransitTaobao(now),
                seedPackageTransitPdd(now),
            )
            DebugCatalog.PICKUP_PENDING_ONLY -> listOf(
                seedPackagePendingPdd(now),
                seedPackagePendingTaobao(now),
            )
            else -> emptyList()
        }
        pickupPrefsStore.clear()
        if (packages.isNotEmpty()) {
            pickupPrefsStore.savePackages(packages)
            pickupPrefsStore.saveNotifiedIds(packages.map { it.id }.toSet())
            pickupPrefsStore.saveBaselineSources(packages.map { it.source.name }.toSet())
        }
        pickupPrefsStore.setLastSyncAt(now)
        pickupPrefsStore.setLastForegroundSyncAt(now)
        pickupPrefsStore.saveUnseenArrivalIds(emptySet())
        pickupRepository.load()
    }

    private fun seedPackagePendingPdd(now: Long): PickupPackage {
        val summary = "小猫刺绣补丁贴自粘免缝羽绒服衣服包包修补贴高端可水洗可爱布贴"
        return PickupPackage(
            id = "debug:pdd:JT5558472700371",
            source = PickupSource.PDD,
            code = "617-4-5403",
            station = "柳园驿站",
            summary = summary,
            trackingNo = "JT5558472700371",
            orderNo = "261215-066521689702302",
            courier = "极兔速递",
            arrivedAt = now - 60 * 60 * 1000L,
            status = PickupUiStatus.WAIT_PICKUP,
            updatedAt = now - 60 * 1000L,
            detail = PickupDetail(
                courier = "极兔速递",
                goodsName = summary,
                statusDesc = "已送达驿站，待取件",
                trackingNo = "JT5558472700371",
                tracks = listOf(
                    TrackPoint(time = "12-18 14:05", opName = "", description = "快件已到达柳园驿站，请及时取件"),
                    TrackPoint(time = "12-18 09:12", opName = "", description = "快件正在派送中"),
                    TrackPoint(time = "12-17 21:40", opName = "", description = "快件已到达郑州转运中心"),
                ),
            ),
        )
    }

    private fun seedPackagePendingTaobao(now: Long): PickupPackage {
        val summary = "维达抽纸整箱装3层100抽24包家庭实惠装餐巾纸面巾纸"
        return PickupPackage(
            id = "debug:taobao:order:5127974497251000912",
            source = PickupSource.TAOBAO,
            code = "A-12-3308",
            station = "菜鸟驿站(柳园店)",
            summary = summary,
            trackingNo = "YT7663033696188",
            orderNo = "5127974497251000912",
            courier = "圆通速递",
            arrivedAt = now - 3 * 60 * 60 * 1000L,
            status = PickupUiStatus.WAIT_PICKUP,
            updatedAt = now - 20 * 60 * 1000L,
            detail = PickupDetail(
                courier = "圆通速递",
                goodsName = summary,
                statusDesc = "已送达驿站，待取件",
                trackingNo = "YT7663033696188",
                tracks = listOf(
                    TrackPoint(time = "12-18 11:30", opName = "", description = "已由菜鸟驿站代收，请凭取件码取件"),
                    TrackPoint(time = "12-18 08:05", opName = "", description = "派件员正在为您派送"),
                ),
            ),
        )
    }

    private fun seedPackageTransitTaobao(now: Long): PickupPackage {
        val summary = "艾本 C-200A大学英语四六级考试调频耳机无线FM专用四级听力耳机"
        return PickupPackage(
            id = "debug:taobao:order:5127974497251000911",
            source = PickupSource.TAOBAO,
            code = "",
            summary = summary,
            trackingNo = "YT7663033696189",
            orderNo = "5127974497251000911",
            courier = "圆通速递",
            arrivedAt = now - 10 * 60 * 60 * 1000L,
            status = PickupUiStatus.IN_TRANSIT,
            updatedAt = now - 2 * 60 * 60 * 1000L,
            detail = PickupDetail(
                courier = "圆通速递",
                goodsName = summary,
                statusDesc = "运输中",
                trackingNo = "YT7663033696189",
                tracks = listOf(
                    TrackPoint(time = "12-18 10:40", opName = "", description = "快件已由郑州转运中心发出"),
                    TrackPoint(time = "12-18 03:44", opName = "", description = "商家已发货，等待揽收"),
                ),
            ),
        )
    }

    private fun seedPackageTransitPdd(now: Long): PickupPackage {
        val summary = "爱国者TypeC数据线100W/66W超级快充线6A华为P50Mate荣耀小米通用"
        return PickupPackage(
            id = "debug:pdd:79170658606858",
            source = PickupSource.PDD,
            code = "",
            summary = summary,
            trackingNo = "79170658606858",
            orderNo = "261218-187317634662302",
            courier = "中通快递",
            arrivedAt = now - 8 * 60 * 60 * 1000L,
            status = PickupUiStatus.IN_TRANSIT,
            updatedAt = now - 3 * 60 * 60 * 1000L,
            detail = PickupDetail(
                courier = "中通快递",
                goodsName = summary,
                statusDesc = "已揽件",
                trackingNo = "79170658606858",
                tracks = listOf(
                    TrackPoint(time = "12-18 12:57", opName = "已揽件", description = "快件已由东莞塘厦镇揽收"),
                    TrackPoint(time = "12-18 11:45", opName = "已发货", description = "商家已发货，正在通知中通快递取件"),
                ),
            ),
        )
    }

    // ── 模块 2：学习通通知 ───────────────────────────────────────────────

    private suspend fun xuexitongSnap(): XuexitongSnap {
        val s = xuexitongLocal.snapshot()
        return XuexitongSnap(
            notices = s.notices,
            readIds = s.readIds,
            archivedIds = s.archivedIds,
            baselineDone = s.baselineDone,
            lastFetchAt = s.lastFetchAt,
            notifiedIds = s.notifiedIds,
            sessionSig = s.sessionSig,
        )
    }

    private suspend fun restoreXuexitong(snap: XuexitongSnap) {
        xuexitongLocal.write(
            XuexitongLocalSnapshot(
                notices = snap.notices,
                readIds = snap.readIds,
                archivedIds = snap.archivedIds,
                baselineDone = snap.baselineDone,
                lastFetchAt = snap.lastFetchAt,
                notifiedIds = snap.notifiedIds,
                sessionSig = snap.sessionSig,
            ),
        )
        xuexitongRepository.reload()
    }

    private suspend fun seedXuexitong(scenarioId: String) {
        val cur = xuexitongLocal.snapshot()
        val now = clock()
        val notices = sampleNotices(now)
        val keys = notices.map { XuexitongRules.noticeKey(it) }
        val (kept, readIds, archivedIds) = when (scenarioId) {
            DebugCatalog.XXT_UNREAD3 -> Triple(notices, setOf(keys[3]), emptySet<String>())
            DebugCatalog.XXT_ALL_READ -> Triple(notices, keys.toSet(), emptySet())
            DebugCatalog.XXT_ARCHIVED1 -> Triple(notices, keys.drop(1).toSet(), setOf(keys[0]))
            else -> Triple(emptyList(), emptySet<String>(), emptySet())
        }
        val snap = XuexitongLocalSnapshot(
            notices = kept,
            readIds = readIds,
            archivedIds = archivedIds,
            baselineDone = true,
            lastFetchAt = now,
            notifiedIds = kept.map { it.id }.toSet(),
            // 保留原会话签名：否则 reconcileAccount 会以为换了账号把快照清掉
            sessionSig = cur.sessionSig,
        )
        xuexitongLocal.write(snap)
        xuexitongRepository.reload()
    }

    private fun sampleNotices(now: Long): List<XuexitongNotice> {
        val hour = 60 * 60 * 1000L
        val day = 24 * hour
        return listOf(
            XuexitongNotice(
                id = "debug-xxt-1",
                title = "《大学英语（三）》第 15 周作业已发布",
                content = "请完成 Unit 6 的课后练习与听力任务，12 月 25 日 23:59 前提交。",
                sender = "大学英语（三）",
                timeText = "12-18 09:30",
                timeMillis = now - 2 * hour,
                serverUnread = true,
                category = NoticeCategory.HOMEWORK,
                deadline = "12-25 23:59",
            ),
            XuexitongNotice(
                id = "debug-xxt-2",
                title = "第 16 周周三《高等数学》调课通知",
                content = "因教学楼检修，周三第 1-2 节调至周四同一时间，上课地点不变。",
                sender = "教务处",
                timeText = "12-17 16:20",
                timeMillis = now - 18 * hour,
                serverUnread = true,
                category = NoticeCategory.ANNOUNCEMENT,
            ),
            XuexitongNotice(
                id = "debug-xxt-3",
                title = "签到：程序设计基础（今天 10:00-10:20）",
                content = "请在规定时间内完成课堂签到，逾期记为缺勤。",
                sender = "程序设计基础",
                timeText = "12-18 10:00",
                timeMillis = now - 6 * hour,
                serverUnread = true,
                category = NoticeCategory.SIGNIN,
            ),
            XuexitongNotice(
                id = "debug-xxt-4",
                title = "图书馆周末座位预约开放时间调整",
                content = "本周末图书馆三楼座位提前至 07:30 开放预约。",
                sender = "图书馆",
                timeText = "12-16 08:00",
                timeMillis = now - 2 * day,
                serverUnread = false,
                category = NoticeCategory.ANNOUNCEMENT,
            ),
        )
    }

    // ── 模块 3：首页 + 外观 ──────────────────────────────────────────────

    private suspend fun homeSnap(): HomeSnap {
        val p = uiPrefsStore.flow.first()
        return HomeSnap(darkMode = p.darkMode.name, order = p.todayModuleOrder, hidden = p.todayModulesHidden)
    }

    private suspend fun restoreHome(snap: HomeSnap) {
        val mode = DarkMode.entries.firstOrNull { it.name == snap.darkMode } ?: DarkMode.SYSTEM
        uiPrefsStore.setDarkMode(mode)
        uiPrefsStore.setTodayModules(snap.order, snap.hidden)
    }

    private suspend fun seedHome(scenarioId: String) {
        // 与 TodayModules 的 id 一致（data 层不能 import ui.today.TodayModules）
        val timeline = "timeline"
        val pickup = "pickup"
        val customSchedule = "customSchedule"
        val library = "library"
        val rooms = "rooms"
        val electricity = "electricity"
        when (scenarioId) {
            DebugCatalog.HOME_HIDDEN_SOME -> {
                uiPrefsStore.setDarkMode(DarkMode.SYSTEM)
                uiPrefsStore.setTodayModules(
                    order = listOf(timeline, pickup, electricity, library, rooms, customSchedule),
                    hidden = setOf(customSchedule),
                )
            }
            DebugCatalog.HOME_DARK -> {
                uiPrefsStore.setDarkMode(DarkMode.DARK)
                uiPrefsStore.setTodayModules(emptyList(), emptySet())
            }
            DebugCatalog.HOME_LIGHT -> {
                uiPrefsStore.setDarkMode(DarkMode.LIGHT)
                uiPrefsStore.setTodayModules(emptyList(), emptySet())
            }
            else -> {
                uiPrefsStore.setDarkMode(DarkMode.SYSTEM)
                uiPrefsStore.setTodayModules(emptyList(), emptySet())
            }
        }
    }

    // ── 模块 4：课表（独立调试学期，不删真实课表） ────────────────────────

    private suspend fun scheduleSnap(): ScheduleSnap {
        val current = db.semesterDao().current()?.id
        val previous = readSnap(DebugModule.SCHEDULE, ScheduleSnap.serializer())?.prevCurrentId
        val prev = when {
            current == null -> null
            current == DEBUG_SEMESTER_ID -> previous
            else -> current
        }
        return ScheduleSnap(prevCurrentId = prev)
    }

    private suspend fun restoreSchedule(snap: ScheduleSnap) {
        deleteDebugSemesterRows()
        applyPreviousCurrent(snap.prevCurrentId)
    }

    private suspend fun clearSchedule() {
        val prev = readSnap(DebugModule.SCHEDULE, ScheduleSnap.serializer())?.prevCurrentId
        deleteDebugSemesterRows()
        applyPreviousCurrent(prev)
    }

    private suspend fun applyPreviousCurrent(prevId: Int?) {
        if (prevId != null && db.semesterDao().all().any { it.id == prevId }) {
            db.semesterDao().markCurrent(prevId)
        } else {
            db.semesterDao().clearCurrent()
        }
    }

    private suspend fun deleteDebugSemesterRows() {
        db.withTransaction {
            db.courseSessionDao().deleteBySemesterAndSource(DEBUG_SEMESTER_ID, DEBUG_SEMESTER_SOURCE)
            db.courseDao().deleteBySemester(DEBUG_SEMESTER_ID)
            db.displayOverrideDao().deleteBySemester(DEBUG_SEMESTER_ID)
        }
        db.openHelper.writableDatabase.execSQL(
            "DELETE FROM timetable_sync WHERE source = ? AND semesterId = ?",
            arrayOf(DEBUG_SEMESTER_SOURCE, DEBUG_SEMESTER_ID),
        )
        db.openHelper.writableDatabase.execSQL(
            "DELETE FROM semesters WHERE id = ?",
            arrayOf(DEBUG_SEMESTER_ID),
        )
    }

    private suspend fun seedSchedule(scenarioId: String) {
        val now = clock()
        val today = LocalDate.now()
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weekIndices = (1..20).toList()
        val semester = SemesterEntity(
            id = DEBUG_SEMESTER_ID,
            code = "DEBUG",
            nameZh = "调试学期",
            schoolYear = "2026-2027",
            startDate = monday.toString(),
            endDate = monday.plusWeeks(20).minusDays(1).toString(),
            weekStartOnSunday = false,
            weekIndicesCsv = weekIndices.joinToString(","),
            isCurrent = true,
            updatedAt = now,
        )
        db.semesterDao().clearCurrent()
        db.semesterDao().upsertAll(listOf(semester))
        db.periodDao().upsertAll(debugPeriods(now))

        val todayWd = today.dayOfWeek.value
        val prevWd = if (todayWd == 1) 7 else todayWd - 1
        val nextWd = if (todayWd == 7) 1 else todayWd + 1
        val specs: List<SeedCourse> = when (scenarioId) {
            DebugCatalog.SCHEDULE_WEEK_WITH_TODAY -> listOf(
                SeedCourse("D01", "高等数学（调试）", "王建国", "数理楼301", listOf(SeedSlot(todayWd, 1, 2), SeedSlot(prevWd, 3, 4))),
                SeedCourse("D02", "大学英语（调试）", "李红梅", "外语楼210", listOf(SeedSlot(todayWd, 3, 4), SeedSlot(nextWd, 1, 2))),
                SeedCourse("D03", "程序设计基础（调试）", "赵鹏", "计算机楼402", listOf(SeedSlot(prevWd, 5, 6), SeedSlot(nextWd, 5, 6))),
            )
            DebugCatalog.SCHEDULE_TODAY_FREE -> listOf(
                SeedCourse("D01", "高等数学（调试）", "王建国", "数理楼301", listOf(SeedSlot(prevWd, 1, 2), SeedSlot(prevWd, 5, 6))),
                SeedCourse("D02", "大学英语（调试）", "李红梅", "外语楼210", listOf(SeedSlot(nextWd, 1, 2), SeedSlot(nextWd, 3, 4))),
                SeedCourse("D03", "程序设计基础（调试）", "赵鹏", "计算机楼402", listOf(SeedSlot(prevWd, 3, 4))),
            )
            else -> emptyList()
        }

        val source = DEBUG_SEMESTER_SOURCE
        val sessions = ArrayList<Session>()
        for (week in 1..4) {
            for (spec in specs) {
                for (slot in spec.slots) {
                    sessions += Session(
                        id = "debug:${spec.code}:$week:${slot.weekday}:${slot.startUnit}",
                        semesterId = DEBUG_SEMESTER_ID,
                        source = source,
                        courseCode = spec.code,
                        courseName = spec.name,
                        weekIndex = week,
                        weekday = slot.weekday,
                        startUnit = slot.startUnit,
                        endUnit = slot.endUnit,
                        date = null,
                        startTime = null,
                        endTime = null,
                        teacherName = spec.teacher,
                        roomText = spec.room,
                        campusText = null,
                        color = null,
                        experiment = false,
                    )
                }
            }
        }
        val courses = specs.map { spec ->
            Course(
                key = "$DEBUG_SEMESTER_ID:${spec.code}",
                semesterId = DEBUG_SEMESTER_ID,
                code = spec.code,
                nameZh = spec.name,
                credits = 2.0,
                openDepartment = null,
                teachers = listOf(spec.teacher),
                sessions = sessions.filter { it.courseCode == spec.code },
            )
        }
        scheduleRepository.saveTimetable(
            source = source,
            semesterId = DEBUG_SEMESTER_ID,
            sessions = sessions,
            courses = courses,
            fetchedAt = now,
        )
    }

    private fun debugPeriods(now: Long): List<PeriodEntity> {
        // (indexNo, nameZh, start, end, dayPart, segmentIndex)
        val raw = listOf(
            listOf(1, "第1节", 800, 845, "MORNING", 1),
            listOf(2, "第2节", 855, 940, "MORNING", 1),
            listOf(3, "第3节", 1000, 1045, "MORNING", 2),
            listOf(4, "第4节", 1055, 1140, "MORNING", 2),
            listOf(5, "第5节", 1400, 1445, "AFTERNOON", 3),
            listOf(6, "第6节", 1455, 1540, "AFTERNOON", 3),
            listOf(7, "第7节", 1600, 1645, "AFTERNOON", 4),
            listOf(8, "第8节", 1655, 1740, "AFTERNOON", 4),
            listOf(9, "第9节", 1900, 1945, "EVENING", 5),
            listOf(10, "第10节", 1955, 2040, "EVENING", 5),
        )
        return raw.map { r ->
            PeriodEntity(
                indexNo = r[0] as Int,
                nameZh = r[1] as String,
                startTime = r[2] as Int,
                endTime = r[3] as Int,
                dayPart = r[4] as String,
                segmentIndex = r[5] as Int,
                updatedAt = now,
            )
        }
    }

    // ── 模块 5：流水 ─────────────────────────────────────────────────────

    private suspend fun liuShuiSnap(): LiuShuiSnap =
        LiuShuiSnap(rows = db.liuShuiTxnDao().observeAll().first().map { it.toDto() })

    private suspend fun restoreLiuShui(snap: LiuShuiSnap) {
        val dao = db.liuShuiTxnDao()
        dao.clear()
        val rows = snap.rows.mapNotNull { runCatching { it.toEntity() }.getOrNull() }
        if (rows.isNotEmpty()) dao.insertIgnore(rows)
    }

    private suspend fun seedLiuShui(scenarioId: String) {
        val dao = db.liuShuiTxnDao()
        dao.clear()
        if (scenarioId == DebugCatalog.LIUSHUI_RECENT30) {
            val now = clock()
            val rows = sampleLiuShui(now).map { it.toEntity() }
            dao.insertIgnore(rows)
        }
    }

    private fun sampleLiuShui(now: Long): List<LiuShuiTxnDto> {
        val day = 24 * 60 * 60 * 1000L
        // (daysAgo, hour, source, counterpart, goods, type, direction, amountCents)
        val samples = listOf(
            SampleTxn(0, 7, "alipay", "校园食堂", "早餐", "餐饮美食", -1, 800),
            SampleTxn(0, 12, "alipay", "郑州大学食堂", "午餐", "餐饮美食", -1, 1500),
            SampleTxn(0, 18, "wechat", "蜜雪冰城", "冰鲜柠檬水", "餐饮美食", -1, 400),
            SampleTxn(0, 20, "manual", "同学转账", "AA 聚餐", "转账红包", -1, 4500),
            SampleTxn(1, 12, "alipay", "美团外卖-炸鸡", "炸鸡套餐", "餐饮美食", -1, 2390),
            SampleTxn(1, 19, "card", "校园超市", "矿泉水", "日用百货", -1, 350),
            SampleTxn(2, 8, "alipay", "全家便利店", "早餐", "日用百货", -1, 900),
            SampleTxn(2, 21, "alipay", "淘宝网", "日用品订单", "电商购物", -1, 4990),
            SampleTxn(3, 12, "wechat", "郑州大学食堂", "午餐", "餐饮美食", -1, 1400),
            SampleTxn(3, 17, "alipay", "郑州地铁", "地铁乘车", "交通出行", -1, 400),
            SampleTxn(3, 20, "alipay", "家长转账", "生活费", "转账红包", 1, 200000),
            SampleTxn(4, 9, "alipay", "京东商城", "数码配件", "电商购物", -1, 8900),
            SampleTxn(5, 12, "card", "校园食堂", "午餐", "餐饮美食", -1, 1300),
            SampleTxn(6, 20, "alipay", "拼多多", "水果零食", "电商购物", -1, 2680),
            SampleTxn(7, 10, "wechat", "校园打印店", "资料打印", "其他", -1, 600),
            SampleTxn(8, 9, "alipay", "奖学金发放", "奖学金", "奖金收入", 1, 100000),
            SampleTxn(8, 12, "alipay", "郑州大学食堂", "午餐", "餐饮美食", -1, 1600),
            SampleTxn(9, 15, "card", "UjingDevice", "宿舍水费", "生活缴费", -1, 5000),
            SampleTxn(10, 19, "alipay", "美团外卖-炸鸡", "晚餐", "餐饮美食", -1, 3100),
            SampleTxn(12, 9, "alipay", "校医院药房", "感冒药", "医药健康", -1, 2350),
            SampleTxn(14, 12, "wechat", "蜜雪冰城", "冰鲜柠檬水", "餐饮美食", -1, 700),
            SampleTxn(15, 10, "alipay", "校内勤工助学", "助理补贴", "工资收入", 1, 60000),
            SampleTxn(16, 20, "alipay", "淘宝网", "日用品订单", "电商购物", -1, 3290),
            SampleTxn(19, 12, "card", "校园食堂", "午餐", "餐饮美食", -1, 1500),
            SampleTxn(22, 18, "alipay", "企鹅科技", "饮水机充值", "生活缴费", -1, 2000),
            SampleTxn(24, 14, "alipay", "淘宝退款", "退货退款", "退款", 1, 4990),
            SampleTxn(26, 11, "wechat", "京东商城", "数码配件", "电商购物", -1, 12900),
            SampleTxn(29, 12, "alipay", "郑州大学食堂", "午餐", "餐饮美食", -1, 1450),
        )
        return samples.mapIndexed { i, s ->
            LiuShuiTxnDto(
                id = "debug-liushui-${i.toString().padStart(2, '0')}",
                source = s.source,
                ts = now - s.daysAgo * day + (s.hour - 8) * 60 * 60 * 1000L,
                direction = s.direction,
                amountCents = s.amountCents,
                counterpart = s.counterpart,
                goods = s.goods,
                type = s.type,
                status = "交易成功",
                refundCents = 0L,
                counted = true,
                importedAt = now,
                userSource = if (s.direction > 0 && s.type == "转账红包") "生活费" else "",
                note = if (s.counterpart == "同学转账") "备注：和同学一起吃饭" else "",
                manualCategory = if (s.source == "manual") "OTHER" else "",
            )
        }
    }

    // ── 模块 6：专注记录 ─────────────────────────────────────────────────

    private suspend fun focusSnap(): FocusSnap =
        FocusSnap(records = focusRepository.records().map { it.toDto() })

    private suspend fun restoreFocus(snap: FocusSnap) {
        clearFocus()
        val rows = snap.records.mapNotNull { runCatching { it.toRecord() }.getOrNull() }
        if (rows.isNotEmpty()) focusRepository.restoreRecords(rows)
    }

    private suspend fun clearFocus() {
        focusRepository.records().forEach { focusRepository.deleteSession(it.id) }
    }

    private suspend fun seedFocus(scenarioId: String) {
        clearFocus()
        if (scenarioId != DebugCatalog.FOCUS_HISTORY) return
        val tag = runCatching { focusRepository.ensureDefaultTags() }.getOrElse { emptyList() }.firstOrNull()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        // (daysAgo, hour, minutes, note)
        val samples = listOf(
            SampleFocus(0, 9, 25, "晨间背单词"),
            SampleFocus(0, 14, 40, "高数刷题"),
            SampleFocus(1, 10, 30, "英语听力"),
            SampleFocus(2, 15, 25, "程序设计实验"),
            SampleFocus(3, 9, 45, "图书馆自习"),
            SampleFocus(4, 16, 20, "复习线代"),
            SampleFocus(5, 10, 35, "整理笔记"),
            SampleFocus(6, 14, 30, "阅读"),
        )
        for (s in samples) {
            val startedAt = today.minusDays(s.daysAgo.toLong()).atTime(s.hour, 0)
                .atZone(zone).toInstant().toEpochMilli()
            focusRepository.addManualSession(
                startedAt = startedAt,
                actualSeconds = s.minutes * 60,
                tagId = tag?.id,
                tagName = tag?.name ?: "学习",
                note = s.note,
            )
        }
    }

    // ── 一键重启应用 ─────────────────────────────────────────────────────

    /**
     * 一键重启应用（relaunch Activity）：以 NEW_TASK | CLEAR_TASK 重新拉起 MainActivity，
     * 整棵 Activity / Compose / ViewModel 栈重建并从根路由开始；各数据源在写入后已即时重载
     * （ui_prefs 等走 Flow，pickupRepository.load() / xuexitongRepository.reload() 在种子与还原里调用），
     * 因此效果与冷启动一致。
     *
     * 不用「AlarmManager + exit(0)」：Android 14 起后台拉起 Activity 会被 BAL 拦截（实测 BAL_BLOCK）。
     */
    fun restartApp() {
        val ctx = appContext
        val launch = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)
            ?: Intent().setClassName(ctx.packageName, "${ctx.packageName}.MainActivity")
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        ctx.startActivity(launch)
    }

    // ── 内部小结构 ───────────────────────────────────────────────────────

    private data class SeedSlot(val weekday: Int, val startUnit: Int, val endUnit: Int)

    private data class SeedCourse(
        val code: String,
        val name: String,
        val teacher: String,
        val room: String,
        val slots: List<SeedSlot>,
    )

    private data class SampleTxn(
        val daysAgo: Int,
        val hour: Int,
        val source: String,
        val counterpart: String,
        val goods: String,
        val type: String,
        val direction: Int,
        val amountCents: Long,
    )

    private data class SampleFocus(
        val daysAgo: Int,
        val hour: Int,
        val minutes: Int,
        val note: String,
    )

    private companion object {
        const val DEBUG_SEMESTER_ID = 990001
        const val DEBUG_SEMESTER_SOURCE = "eas"
    }
}

// ── 快照 DTO（只在本文件内使用） ─────────────────────────────────────────

@Serializable
private data class PickupSnap(
    val packages: List<PickupPackage> = emptyList(),
    val notifiedIds: Set<String> = emptySet(),
    val lastSyncAt: Long = 0L,
    val lastForegroundSyncAt: Long = 0L,
    val baselineSources: Set<String> = emptySet(),
    val unseenArrivalIds: Set<String> = emptySet(),
)

@Serializable
private data class XuexitongSnap(
    val notices: List<XuexitongNotice> = emptyList(),
    val readIds: Set<String> = emptySet(),
    val archivedIds: Set<String> = emptySet(),
    val baselineDone: Boolean = false,
    val lastFetchAt: Long = 0L,
    val notifiedIds: Set<String> = emptySet(),
    val sessionSig: String = "",
)

@Serializable
private data class HomeSnap(
    val darkMode: String = "SYSTEM",
    val order: List<String> = emptyList(),
    val hidden: Set<String> = emptySet(),
)

@Serializable
private data class ScheduleSnap(
    val prevCurrentId: Int? = null,
)

@Serializable
private data class LiuShuiSnap(
    val rows: List<LiuShuiTxnDto> = emptyList(),
)

@Serializable
private data class LiuShuiTxnDto(
    val id: String,
    val source: String,
    val ts: Long,
    val direction: Int,
    val amountCents: Long,
    val counterpart: String,
    val goods: String,
    val type: String,
    val status: String,
    val refundCents: Long = 0L,
    val counted: Boolean = true,
    val importedAt: Long = 0L,
    val userSource: String = "",
    val note: String = "",
    val manualCategory: String = "",
) {
    fun toEntity(): LiuShuiTxnEntity = LiuShuiTxnEntity(
        id = id,
        source = source,
        ts = ts,
        direction = direction,
        amountCents = amountCents,
        counterpart = counterpart,
        goods = goods,
        type = type,
        status = status,
        refundCents = refundCents,
        counted = counted,
        importedAt = importedAt,
        userSource = userSource,
        note = note,
        manualCategory = manualCategory,
    )
}

@Serializable
private data class FocusSnap(
    val records: List<FocusRecordDto> = emptyList(),
)

@Serializable
private data class FocusRecordDto(
    val id: Long,
    val tagId: Long? = null,
    val tagName: String = "",
    val phase: String = "FOCUS",
    val startedAt: Long = 0L,
    val endedAt: Long = 0L,
    val actualSeconds: Int = 0,
    val completed: Boolean = false,
    val contextRef: String = "",
    val note: String = "",
    val isBackfilled: Boolean = false,
    val placeKind: String = "",
    val placeDetail: String = "",
    val plannedSeconds: Int = 0,
    val pausedTotalMs: Long = 0L,
    val sequenceInDay: Int = 0,
)

private fun LiuShuiTxnEntity.toDto(): LiuShuiTxnDto = LiuShuiTxnDto(
    id = id,
    source = source,
    ts = ts,
    direction = direction,
    amountCents = amountCents,
    counterpart = counterpart,
    goods = goods,
    type = type,
    status = status,
    refundCents = refundCents,
    counted = counted,
    importedAt = importedAt,
    userSource = userSource,
    note = note,
    manualCategory = manualCategory,
)

private fun FocusRecord.toDto(): FocusRecordDto = FocusRecordDto(
    id = id,
    tagId = tagId,
    tagName = tagName,
    phase = phase.name,
    startedAt = startedAt,
    endedAt = endedAt,
    actualSeconds = actualSeconds,
    completed = completed,
    contextRef = contextRef,
    note = note,
    isBackfilled = isBackfilled,
    placeKind = placeKind,
    placeDetail = placeDetail,
    plannedSeconds = plannedSeconds,
    pausedTotalMs = pausedTotalMs,
    sequenceInDay = sequenceInDay,
)

private fun FocusRecordDto.toRecord(): FocusRecord = FocusRecord(
    id = id,
    tagId = tagId,
    tagName = tagName,
    phase = Phase.fromDb(phase),
    startedAt = startedAt,
    endedAt = endedAt,
    actualSeconds = actualSeconds,
    completed = completed,
    contextRef = contextRef,
    note = note,
    isBackfilled = isBackfilled,
    placeKind = placeKind,
    placeDetail = placeDetail,
    plannedSeconds = plannedSeconds,
    pausedTotalMs = pausedTotalMs,
    sequenceInDay = sequenceInDay,
)