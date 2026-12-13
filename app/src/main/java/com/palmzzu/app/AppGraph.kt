package com.palmzzu.app

import android.content.Context
import com.palmzzu.app.data.auth.AuthRepository
import com.palmzzu.app.data.auth.CasClient
import com.palmzzu.app.data.auth.TokenStore
import com.palmzzu.app.data.db.AppDatabase
import com.palmzzu.app.data.eas.EasAuthProbe
import com.palmzzu.app.data.eas.EasClient
import com.palmzzu.app.data.eas.RoomProbe
import com.palmzzu.app.data.ecard.EcardClient
import com.palmzzu.app.data.ecard.EcardProbe
import com.palmzzu.app.data.homework.CaptureStore
import com.palmzzu.app.data.homework.HomeworkAiRepository
import com.palmzzu.app.data.prefs.CardBalanceStore
import com.palmzzu.app.data.prefs.FocusPrefsStore
import com.palmzzu.app.data.prefs.HomeworkFabStore
import com.palmzzu.app.data.prefs.HomeworkTargetStore
import com.palmzzu.app.data.prefs.LoginPrefsStore
import com.palmzzu.app.data.prefs.SponsorStore
import com.palmzzu.app.data.prefs.UiPrefsStore
import com.palmzzu.app.data.room.RoomCatalog
import com.palmzzu.app.data.repo.CardRepository
import com.palmzzu.app.data.repo.ElectricityRepository
import com.palmzzu.app.data.repo.FocusRepository
import com.palmzzu.app.data.repo.LiuShuiRepository
import com.palmzzu.app.data.repo.RoomRepository
import com.palmzzu.app.data.repo.ScheduleRepository
import com.palmzzu.app.core.net.HttpClients
import com.palmzzu.app.focus.PomodoroEngine
import com.palmzzu.app.focus.PomodoroNotifications
import com.palmzzu.app.reminder.ClassReminderNotifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json

/**
 * 极简手动依赖容器。
 *
 * P1 刻意不上 Hilt：当前依赖只有 6 个，而 P1 最大的风险是认证协议能否跑通、
 * 不是依赖注入。等 P2 依赖变多、结构稳定后再引入 Hilt，改动面也很小
 * （各 Repository/Client 已经是构造器注入的写法）。
 */
object AppGraph {

    private lateinit var appContext: Context

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /**
     * 应用级协程作用域：给"离开页面也要跑完"的后台任务用（空教室快照预取）。
     *
     * 为什么不用 viewModelScope：预取跑一半用户翻出页面，作用域即被取消——
     * 分批管线"逐批落库"的设计本可保住已完成批，但"补全其余批"就只剩下次进页了；
     * 放 app scope 让一轮预取完整跑完。进程被杀属尽力而为，下次进页按批自愈。
     * （先例：UpdateCenter 自带 scope 的模式，AppUpdate.kt。）
     */
    val applicationScope: CoroutineScope by lazy {
        CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    /**
     * 统一认证的 deviceId：**每台设备唯一**。
     *
     * 学校按它判定"是不是可信设备"（决定要不要短信验证码），统一认证「安全中心」里显示的设备名也是它。
     *
     * ⚠️ 这里曾经是一个固定字符串 `"com.palmzzu.app"` —— 那等于**所有装本 App 的人共用同一台设备**：
     * 只要有人把这个"设备"设为可信设备，别人登录时学校就会认为设备已可信、可能免掉短信验证
     * （等于把一个人的信任借给了所有人）；学校将来做"每账号限设备数/异地登录校验"时也会互相干扰。
     *
     * 现在用 SSAID（`Settings.Secure.ANDROID_ID`）：同一签名 + 同一设备 + 同一用户下**稳定**，
     * 重装/升级都不会变 —— 所以用户不会因为重装而突然变成"新设备"、被再次索要短信验证码。
     */
    val deviceId: String by lazy {
        val ssaid = runCatching {
            android.provider.Settings.Secure.getString(
                appContext.contentResolver,
                android.provider.Settings.Secure.ANDROID_ID,
            )
        }.getOrNull().orEmpty()
        // SSAID 拿不到（极罕见）时退回随机值：仍然保证"每台设备唯一"，只是重装后会变
        if (ssaid.isBlank()) {
            "palmzzu-" + java.util.UUID.randomUUID().toString().take(8)
        } else {
            "palmzzu-$ssaid"
        }
    }

    /** 给需要在非 Composable 环境里拿 Context 的地方用（比如 ViewModel 清理背景图文件） */
    fun appContextOrNull(): Context? = if (::appContext.isInitialized) appContext else null

    val json: Json by lazy {
        Json {
            ignoreUnknownKeys = true   // 学校改版加字段不应该让 App 崩
            isLenient = true
            coerceInputValues = true
            // ⚠️ 必须为 true：kotlinx.serialization 默认不序列化"等于默认值"的字段，
            // 而学校接口要求的空字符串字段（bigArea/unit/subArea）和 utilityType="electric"
            // 都恰好是默认值 —— 漏发 utilityType 会让一卡通返回一个空的 templateList，
            // 表现为"电量响应里没有 quantity 字段"，非常难猜。
            encodeDefaults = true
        }
    }

    val tokenStore: TokenStore by lazy { TokenStore(appContext) }

    val uiPrefsStore: UiPrefsStore by lazy { UiPrefsStore(appContext) }

    /**
     * 「赞助者」状态：决定更新默认走 GitHub 还是 CNB 国内镜像（见 `UpdateClient.fetch`）。
     * 无后端，状态只在本机；有效期 4 年，与档位说明一致。
     */
    val sponsorStore: SponsorStore by lazy { SponsorStore(appContext) }

    /** 作业系统「学习通」入口的默认落点（某个课程的作业页）。 */
    val homeworkTargetStore: HomeworkTargetStore by lazy { HomeworkTargetStore(appContext) }

    /** 作业系统「检查一下」悬浮球的位置与大小（用户可长按拖动、调尺寸）。 */
    val homeworkFabStore: HomeworkFabStore by lazy { HomeworkFabStore(appContext) }

    /** 登录流程的跨页面状态（目前只有"上一次发验证码的时刻"，用于冷却倒计时接着算） */
    val loginPrefsStore: LoginPrefsStore by lazy { LoginPrefsStore(appContext) }

    /**
     * 校园卡余额的本地缓存。
     *
     * 桌面组件不能联网，而余额只能联网查 —— 所以 App 每次查到就存一份，组件只读这份缓存。
     * 详见 `CardBalanceStore` 的注释。
     */
    val cardBalanceStore: CardBalanceStore by lazy { CardBalanceStore(appContext) }

    /** 宿舍房间表（assets/rooms.json）：电费页的"选楼栋 → 选房间"用它 */
    val roomCatalog: RoomCatalog by lazy { RoomCatalog(appContext) }

    val casClient: CasClient by lazy { CasClient(HttpClients.cas, json, deviceId) }

    val ecardClient: EcardClient by lazy { EcardClient(HttpClients.ecard, json) }

    /** 统一身份验证网关自动认证（学校 2026-11 新增网关；网关认证管理页与 EasClient 共用） */
    val noxGateway: com.palmzzu.app.data.auth.NoxGatewayClient by lazy {
        com.palmzzu.app.data.auth.NoxGatewayClient(tokenStore)
    }

    val easClient: EasClient by lazy {
        EasClient(HttpClients.eas, json, noxGateway)
    }

    /** 图书馆（order.lib.zzu.edu.cn）： WebView 抓会话 → 原生查询预约记录 */
    val libSessionSource: com.palmzzu.app.data.lib.LibSessionSource by lazy {
        com.palmzzu.app.data.lib.LibSessionSource(tokenStore)
    }

    val libClient: com.palmzzu.app.data.lib.LibClient by lazy {
        com.palmzzu.app.data.lib.LibClient(HttpClients.lib, json) { libSessionSource.current() }
    }

    /** 图书馆预约记录（原生「我的预约记录」页的数据源；带本地缓存，不登录也能看历史） */
    val libRecordRepository: com.palmzzu.app.data.repo.LibRecordRepository by lazy {
        com.palmzzu.app.data.repo.LibRecordRepository(libClient, db, json)
    }

    /** 研究生教务（gmsstu）的会话 Cookie 罐：WebView 登录后注入，接口请求自动带上 */
    val gmsCookieJar: com.palmzzu.app.data.gms.GmsCookieJar by lazy {
        com.palmzzu.app.data.gms.GmsCookieJar()
    }

    /**
     * 研究生课表数据源。协议、客户端与解析器由贡献者 Inspire2431 在真实会话里逆出（PR #3）；
     * 这里只接「会话从哪来」—— 走 App 内置 WebView 登录拿 Cookie，不碰密码。
     */
    val gmsScheduleSource: com.palmzzu.app.data.gms.GmsScheduleSource by lazy {
        com.palmzzu.app.data.gms.GmsScheduleSource(
            gms = com.palmzzu.app.data.gms.GmsClient(
                com.palmzzu.app.data.gms.GmsClient.newClient(gmsCookieJar),
                json,
            ),
            jar = gmsCookieJar,
            store = tokenStore,
        ).also { it.restore() }
    }

    val db: AppDatabase by lazy { AppDatabase.get(appContext) }

    val authRepository: AuthRepository by lazy {
        AuthRepository(tokenStore, casClient, ecardClient)
    }

    val electricityRepository: ElectricityRepository by lazy {
        ElectricityRepository(db, ecardClient, authRepository)
    }

    val scheduleRepository: ScheduleRepository by lazy {
        ScheduleRepository(db, easClient, authRepository)
    }

    val focusRepository: FocusRepository by lazy { FocusRepository(db) }

    val liuShuiRepository: LiuShuiRepository by lazy {
        LiuShuiRepository(db.liuShuiTxnDao())
    }

    val cardRepository: CardRepository by lazy {
        CardRepository(db, ecardClient, authRepository)
    }

    val focusPrefsStore: FocusPrefsStore by lazy { FocusPrefsStore(appContext, json) }

    /**
     * 作业素材库（应用内拍照的落盘位置）。
     *
     * 暴露在组装根上，ui 只调它的方法、不 import `data.homework` ——
     * 作业图和资讯摘要一样属于「本机私有数据」，不该让页面直接碰存储实现。
     */
    val captureStore: CaptureStore by lazy { CaptureStore(appContext) }

    /**
     * 作业辅助的 AI 入口（识别题面 / 判题）。
     *
     * 这里注入的是 `aiProviderStore` 的**当前值**，用户刚在设置页换 Key 也能立刻生效。
     */
    val homeworkAiRepository: HomeworkAiRepository by lazy {
        HomeworkAiRepository(
            captures = captureStore,
            configProvider = { aiProviderStore.config.value },
        )
    }

    val pomodoroNotifications: PomodoroNotifications by lazy { PomodoroNotifications(appContext) }

    /** 课程提醒：普通通知（默认提示音，不抢占闹铃） */
    val classReminderNotifications: ClassReminderNotifications by lazy {
        ClassReminderNotifications(appContext)
    }

    val pomodoroEngine: PomodoroEngine by lazy {
        PomodoroEngine(
            context = appContext,
            prefs = focusPrefsStore,
            repo = focusRepository,
            notifier = pomodoroNotifications,
        )
    }

    /** 一卡通接口自检（P4 开发期用，确认新接口的返回字段） */
    val ecardProbe: EcardProbe by lazy {
        EcardProbe(ecardClient, authRepository, db, json)
    }

    /** 图书馆记录接口自检（带会话，v2） */
    val libRecordsProbe: com.palmzzu.app.data.lib.LibRecordsProbe by lazy {
        com.palmzzu.app.data.lib.LibRecordsProbe(libClient, libSessionSource, json)
    }

    /** 教务「教室」接口自检（P5 开发期用，定位空教室/教室字典接口） */
    val roomProbe: RoomProbe by lazy {
        RoomProbe(easClient, authRepository, db, json)
    }

    /**
     * 教务鉴权自检：回答"是我们发得不对，还是服务端不认这个令牌"。
     * 起因是 2026-10-14 的报告 —— 一卡通正常、唯独教务 401/403，重新登录仍复现。
     */
    val easAuthProbe: EasAuthProbe by lazy {
        EasAuthProbe(authRepository)
    }

    val roomRepository: RoomRepository by lazy {
        RoomRepository(easClient, authRepository, db)
    }

    /**
     * 检测更新的进程内状态中心（「更多」页入口、更新弹窗、dock 角标共用）。
     *
     * 放在组装根上，ui 就能 `AppGraph.updateCenter` 取到它，不必 import `data.update`
     * ——那条链路上 ui 只消费它的 `StateFlow` 与两个方法。
     */
    val updateCenter: com.palmzzu.app.data.update.UpdateCenter by lazy {
        com.palmzzu.app.data.update.UpdateCenter
    }

    /**
     * 赞助状态与兑付（关于页的「赞助者」标识、订单号兑换）。
     *
     * 同样暴露在组装根上：ui 只消费 `StateFlow` 与两个方法，不 import `data.sponsor`。
     */
    val sponsorCenter: com.palmzzu.app.data.sponsor.SponsorCenter
        get() = com.palmzzu.app.data.sponsor.SponsorCenter

    /** 本机 versionName（红点判定/弹窗展示都要）；ui 通过组装根取，不必 import data.update */
    fun localVersionName(): String = com.palmzzu.app.data.update.AppUpdate.localVersion(appContext)

    /**
     * 「某一天有哪些课」的唯一口径（本科 + 研究生合并）。
     *
     * 今日页与桌面组件都要问同一个问题，两者都在 ui 层；暴露在组装根上，
     * 它们就不必 import `data.repo.TodayTimetable`。
     */
    val todayTimetable: com.palmzzu.app.data.repo.TodayTimetable
        get() = com.palmzzu.app.data.repo.TodayTimetable

    /**
     * 研究生系统 / 图书馆的**开发期自检探针**（诊断页用）。
     *
     * 它们是 data 层的只读探测工具；暴露成 AppGraph 属性后，诊断页
     * `AppGraph.gmsProbe.xxx` 即可，不必 import `data.gms.GmsProbe` 这类类型。
     */
    val gmsProbe: com.palmzzu.app.data.gms.GmsProbe
        get() = com.palmzzu.app.data.gms.GmsProbe

    val libProbe: com.palmzzu.app.data.lib.LibProbe
        get() = com.palmzzu.app.data.lib.LibProbe

    /**
     * 研究生课表的 DTO→领域映射器（创建 Session/Course/Semester、默认节次、教学周反推）。
     *
     * 课表页是唯一消费它的地方，但它是 data 层的协议细节；放在组装根上，
     * ui 的 ViewModel 就不必 `import data.gms.GmsScheduleMapper`。
     */
    val gmsScheduleMapper: com.palmzzu.app.data.gms.GmsScheduleMapper
        get() = com.palmzzu.app.data.gms.GmsScheduleMapper

    /**
     * 学籍层次探测（本科 / 研究生分流）：拿本校教务的用户信息接口问一次。
     *
     * 这是**真网络调用**，留在 data 层；课表页只关心「判定结论」，
     * 通过组装根拿到探测入口，就不必 `import data.eas.UndergradIdentityProbe`。
     */
    suspend fun detectAcademicTrack(token: String): com.palmzzu.app.domain.AcademicTrack? =
        com.palmzzu.app.data.eas.UndergradIdentityProbe
            .probe(token, com.palmzzu.app.core.net.HttpClients.eas)
            .track
    /** 公开校园资讯：独立数据源，不依赖校园账号登录；Room 只缓存公开网页快照。 */
    val newsRepository: com.palmzzu.app.data.news.NewsRepository by lazy {
        com.palmzzu.app.data.news.NewsRepository(db)
    }

    val newsPrefsStore: com.palmzzu.app.data.prefs.NewsPrefsStore by lazy {
        com.palmzzu.app.data.prefs.NewsPrefsStore(appContext, json)
    }

    /** AI 摘要配置：独立加密存储，不随校园账号登出清除。 */
    val aiProviderStore: com.palmzzu.app.data.ai.AiProviderStore by lazy {
        com.palmzzu.app.data.ai.AiProviderStore(appContext)
    }
}
