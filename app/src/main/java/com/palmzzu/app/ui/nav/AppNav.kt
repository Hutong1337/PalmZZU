package com.palmzzu.app.ui.nav

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.palmzzu.app.AppGraph
import com.palmzzu.app.core.AppVersion
import com.palmzzu.app.domain.DockThirdSlot
import com.palmzzu.app.domain.UiPrefs
import com.palmzzu.app.domain.news.NewsArticle
import com.palmzzu.app.ui.news.NewsAiDetailSheet
import com.palmzzu.app.ui.news.NewsDetailScreen
import com.palmzzu.app.ui.news.NewsScreen
import com.palmzzu.app.ui.news.NewsViewModel
import com.palmzzu.app.ui.news.canOpenAiDetail
import com.palmzzu.app.ui.about.AboutScreen
import com.palmzzu.app.ui.liushui.LiuShuiScreen
import com.palmzzu.app.ui.liushui.LiuShuiViewModel
import com.palmzzu.app.ui.settings.AiProviderScreen
import com.palmzzu.app.ui.settings.ClassReminderSettingsScreen
import com.palmzzu.app.ui.settings.WidgetSettingsScreen
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import com.palmzzu.app.ui.components.AppBackgroundSpec
import com.palmzzu.app.ui.components.AuiDock
import com.palmzzu.app.ui.components.AuiDockItem
import com.palmzzu.app.ui.components.LocalAppBackground
import com.palmzzu.app.ui.components.LocalCardAlpha
import com.palmzzu.app.ui.components.LocalLampTheme
import com.palmzzu.app.ui.components.dui.DuiDock
import com.palmzzu.app.ui.components.dui.DuiDockItem
import com.palmzzu.app.ui.theme.LocalDuiTheme
import com.palmzzu.app.ui.components.LocalMotionScale
import com.palmzzu.app.ui.components.PhotoBackgroundLayers
import com.palmzzu.app.ui.components.motionTween
import com.palmzzu.app.ui.liushui.LiuShuiDetailStyle
import com.palmzzu.app.ui.liushui.LocalLiuShuiDetail
import com.palmzzu.app.ui.theme.rememberAppBackground
import com.palmzzu.app.ui.theme.rememberEffectiveDark
import com.palmzzu.app.ui.components.LocalShowDescriptions
import com.palmzzu.app.domain.homework.HomeworkExamPolicy
import com.palmzzu.app.ui.campus.CampusScreen
import com.palmzzu.app.ui.campus.CardScreen
import com.palmzzu.app.ui.campus.ElectricityScreen
import com.palmzzu.app.ui.campus.RoomScreen
import com.palmzzu.app.ui.homework.HomeworkScreen
import com.palmzzu.app.ui.pickup.PickupAddressesScreen
import com.palmzzu.app.ui.pickup.PickupAccountsScreen
import com.palmzzu.app.ui.pickup.PickupScreen
import com.palmzzu.app.ui.pickup.PickupSearchScreen
import com.palmzzu.app.ui.xuexitong.XuexitongScreen
import com.palmzzu.app.ui.xuexitong.XuexitongSignScreen
import com.palmzzu.app.ui.library.LibRecordsScreen
import com.palmzzu.app.ui.library.LibraryScreen
import com.palmzzu.app.ui.diag.DiagnosticsScreen
import com.palmzzu.app.ui.debug.DebugScreen
import com.palmzzu.app.ui.focus.FocusScreen
import com.palmzzu.app.ui.focus.FocusStatsScreen
import com.palmzzu.app.ui.login.LoginScreen
import com.palmzzu.app.ui.schedule.BackgroundCropScreen
import com.palmzzu.app.ui.schedule.CourseOverviewScreen
import com.palmzzu.app.ui.sponsor.SponsorScreen
import com.palmzzu.app.ui.schedule.DisplaySettingsScreen
import com.palmzzu.app.ui.schedule.ScheduleScreen
import com.palmzzu.app.ui.settings.AppearanceScreen
import com.palmzzu.app.ui.schedule.WallpaperLayers
import com.palmzzu.app.ui.schedule.rememberScheduleBackground
import com.palmzzu.app.ui.today.TodayScreen
import com.palmzzu.app.ui.todo.TodoScreen
import com.palmzzu.app.ui.update.AppUpdateDialog
import com.palmzzu.app.ui.update.ReleaseNotesScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** 共用统一背景的四个页面（课表不在此列，它有独立壁纸） */
private val APP_BACKGROUND_ROUTES = setOf(
    AppRoutes.TODAY,
    AppRoutes.LIUSHUI,
    "homework_upload",
    AppRoutes.CAMPUS,
)

enum class Destination(
    val route: String,
    val label: String,
    val icon: ImageVector,
    /** 未选中态用线性版本（M3 惯例：outlined ↔ filled 区分选中），悬浮胶囊 dock 用 */
    val outlinedIcon: ImageVector,
) {
    TODAY(AppRoutes.TODAY, "首页", Icons.Filled.Today, Icons.Outlined.Today),
    SCHEDULE(AppRoutes.SCHEDULE, "课表", Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth),
    // 模块名已从「专注」改成「学习记录」：番茄钟那套配置删掉之后，这一格记的是
    // "什么时候、在哪儿、学了多久"，叫"专注"会让人以为还是番茄钟。底栏只有两个字的位置，
    // 用「记录」。
    /** 底栏第三格的两个候选；具体显示哪一个由 [UiPrefs.dockThirdSlot] 决定 */
    FOCUS(AppRoutes.FOCUS, "记录", Icons.Filled.Timer, Icons.Outlined.Timer),
    NEWS(AppRoutes.NEWS, "资讯雷达", Icons.Filled.Radar, Icons.Outlined.Radar),
    // 流水：直接用 Material 的 ReceiptLong（票据 + 明细线），filled/outlined 区分选中态；
    // 页面本体后续开发，先进底栏占位，图标规范见《流水图标实装交接包.md》。
    LIUSHUI(
        AppRoutes.LIUSHUI,
        "流水",
        Icons.AutoMirrored.Filled.ReceiptLong,
        Icons.AutoMirrored.Outlined.ReceiptLong,
    ),
    /**
     * 「作业系统」：底栏正中一格，替代原先藏在「更多 → 学习空间」里的「作业上传」。
     * 它是内嵌的雨课堂/学习通网页，用 tab 承载是为了"随时能回去提交"。
     */
    HOMEWORK("homework_upload", "作业系统", Icons.Filled.Assignment, Icons.Filled.Assignment),
    /** 可选底栏 tab：默认关（外观设置开启后插在「流水」与「更多」之间） */
    PICKUP(AppRoutes.PICKUP, "快递", Icons.Filled.LocalShipping, Icons.Outlined.LocalShipping),
    CAMPUS(AppRoutes.CAMPUS, "更多", Icons.Filled.Apps, Icons.Outlined.Apps),
}

/** 非 tab 的全屏页面：这些路由下不显示底部导航栏 */
private const val ROUTE_LOGIN = "login"
private const val ROUTE_DIAGNOSTICS = "diagnostics"
private const val ROUTE_DEBUG = AppRoutes.DEBUG
private const val ROUTE_OVERVIEW = "course_overview"
private const val ROUTE_DISPLAY = "display_settings"
private const val ROUTE_FOCUS_STATS = "focus_stats"
private const val ROUTE_BG_CROP = "background_crop"
private const val ROUTE_ROOMS = "room_occupancy"

/** 更多 → 网关认证（学校统一身份验证的管理页） */
private const val ROUTE_GATEWAY = "gateway_auth"

// 这两个路由同时被桌面小组件用到（点电量去电费页、点余额去校园卡页），
// 所以统一从 AppRoutes 取，避免两边各写一份字面量、改名时静默失效。
private const val ROUTE_ELECTRICITY = AppRoutes.ELECTRICITY
private const val ROUTE_CARD = AppRoutes.CARD
private const val ROUTE_LIBRARY = "library_web"
private const val ROUTE_LIB_RECORDS = "library_records"
private const val ROUTE_HOMEWORK = "homework_upload"
private const val ROUTE_ABOUT = "about"
private const val ROUTE_RELEASE_NOTES = "release_notes"
private const val ROUTE_SPONSOR = "sponsor"
private const val ROUTE_APPEARANCE = "appearance"
private const val ROUTE_WIDGET_SETTINGS = "widget_settings"
private const val ROUTE_AI_PROVIDER = "ai_provider"
private const val ROUTE_CLASS_REMINDER = "class_reminder"
private const val ROUTE_TODO = AppRoutes.TODO

// 学习通通知页与任务打开页（同时被新通知深链通过 EXTRA_ROUTE 用到，统一从 AppRoutes 取）
private const val ROUTE_XUEXITONG = AppRoutes.XUEXITONG
private const val ROUTE_XUEXITONG_TASK = AppRoutes.XUEXITONG_TASK
private const val ROUTE_XUEXITONG_SIGN = AppRoutes.XUEXITONG_SIGN

// 快递取件（非 tab 子页）与地址本、账号页、单号查询
private const val ROUTE_PICKUP = AppRoutes.PICKUP
private const val ROUTE_PICKUP_ADDRESSES = AppRoutes.PICKUP_ADDRESSES
private const val ROUTE_PICKUP_ACCOUNTS = AppRoutes.PICKUP_ACCOUNTS
private const val ROUTE_PICKUP_SEARCH = AppRoutes.PICKUP_SEARCH

/** "重新裁剪"时用这个占位值代替相册 URI */
private const val CROP_SOURCE_SAVED = "saved"

/**
 * 资讯详情退场：跟随返回手势缩到 75%、压暗 30%、圆角 26dp、投影 24dp。
 *
 * 缩放锚点偏左、位移仍按整屏宽算，卡片会先"脱离"右边缘再整张抽走；
 * 实机若觉得 75% 太小，先只调 [DETAIL_EXIT_SCALE]。
 */
private const val DETAIL_EXIT_SCALE = 0.75f
private const val DETAIL_EXIT_DIM = 0.30f
private val DETAIL_EXIT_RADIUS = 26.dp
private val DETAIL_EXIT_SHADOW = 24.dp

@Composable
fun AppNav(initialRoute: String? = null, routeToken: Int = 0, pickupHighlightId: String? = null) {
    val isDui = LocalDuiTheme
    val motionScale = LocalMotionScale.current
    val navController = rememberNavController()
    // 流水分区在 AppNav 级共享同一个 ViewModel：应用启动即后台预加载数据与默认派生结果，
    // 切 tab / 连续快速切换时不会重复创建实例或重新订阅 Room。
    val liuShuiViewModel: LiuShuiViewModel = viewModel()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    // 近期操作/行为日志：记录页面级导航，供「更多 → 导出日志」排查问题。
    LaunchedEffect(currentRoute) {
        val route = currentRoute ?: return@LaunchedEffect
        val label = Destination.entries.firstOrNull { it.route == route }?.label
        if (label != null) {
            AppGraph.appLogStore.behavior("NAV", "切换页面：$label（$route）")
        } else {
            AppGraph.appLogStore.behavior("NAV", "进入页面：$route")
        }
    }
    var pickupHighlight by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pickupHighlightId, routeToken) {
        if (pickupHighlightId != null) pickupHighlight = pickupHighlightId
    }

    // 「进入作业系统」只在**点底栏那一格**时计数。
    //
    // 之前用"当前路由变了就 +1"判断，从检查页返回也会触发，结果退回来又弹一次
    // 选择平台。点底栏是唯一明确的"从别的页面进入"动作，不会误判。
    var homeworkEntryTick by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val prefs by AppGraph.uiPrefsStore.flow.collectAsStateWithLifecycle(initialValue = UiPrefs())
    // 底栏第三格三态：记录（默认，和 0.36.x 一致）/ 资讯雷达 / 隐藏。
    // 隐藏时收成四格（首页 / 课表 / 流水 / 更多），四格均匀排布；选中哪一格由下面的 currentRoute 判定。
    // 「流水」固定占第 4 格，不参与这套设置，这样「第三格」的说法和设置页文案都不用改。
    // 底栏默认五格：首页 / 课表 / 作业系统 / 流水 / 更多。
    // 外观设置开启「底部导航栏显示快递」后变为六格：快递插在「流水」和「更多」之间。
    val dockDestinations = buildList {
        add(Destination.TODAY)
        add(Destination.SCHEDULE)
        add(Destination.HOMEWORK)
        add(Destination.LIUSHUI)
        if (prefs.dockPickupEnabled) add(Destination.PICKUP)
        add(Destination.CAMPUS)
    }
    // 资讯雷达是 tab，但文章详情是全屏页：详情打开时隐藏 dock，否则会压在正文上。
    // 状态放在 NavHost 外面，才能参与 showBottomBar 的计算。
    var newsDetailArticle by remember { mutableStateOf<NewsArticle?>(null) }
    val showBottomBar = dockDestinations.any { it.route == currentRoute } &&
        (currentRoute != Destination.NEWS.route || newsDetailArticle == null)

    /**
     * 切到某个 tab。
     *
     * ⚠️ **所有"进 tab"的路径都必须走这里**，包括桌面小组件带进来的路由。
     *
     * 曾经小组件是用裸 `navController.navigate("schedule")` 把课表压栈的，
     * 绕过了下面这套 saveState/restoreState 记账；结果"今天"那一格保存的回退栈里
     * 夹着一个课表条目，之后每次点「今天」都会被 `restoreState` 原样恢复成课表 ——
     * 表现出来就是"从组件进来以后点今天没反应"（真机复现：课表页点今天仍在课表页，
     * 从专注页点今天又被弹回课表页）。对照组：正常从今天页点课表再点回来，一切正常。
     */
    // 进入作业系统前停在哪个 tab：在选择平台界面按返回时回到那里，
    // 而不是 popBackStack（tab 之间没有栈，会把 App 直接退掉）。
    var previousTabRoute by remember { mutableStateOf(AppRoutes.TODAY) }

    fun switchTab(route: String) {
        // 从雷达详情切走再回来，应该回到列表，而不是残留上一篇的详情。
        newsDetailArticle = null
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    // 桌面小组件点进来时带的路由（点课表 → 课表页、点电量 → 电费页、点余额 → 校园卡页）。
    //
    // 刻意**不把它当成 NavHost 的 startDestination**：那样返回栈里就只剩目标页一个，
    // 按返回键会直接退出 App。这里是先落到今天页（startDestination），再把目标页压上去 ——
    // 和用户从「更多 → 电费」点进去的手感一致，返回键回到今天页。
    //
    // routeToken 每收到一次组件点击就 +1：同一个路由连点两次也得能再跳一次
    // （只拿路由字符串当 key 的话值没变、effect 不重跑，看起来就是"点组件没反应"）。
    LaunchedEffect(initialRoute, routeToken) {
        if (initialRoute == null || initialRoute == Destination.TODAY.route) return@LaunchedEffect
        if (Destination.entries.any { it.route == initialRoute }) {
            // tab 路由：必须和点底栏走同一条路径，否则会污染 tab 的 save/restore 状态（见 switchTab）
            switchTab(initialRoute)
        } else {
            // 非 tab 的整页（电费/校园卡）：就是普通压栈，和 App 内点进去一样
            navController.navigate(initialRoute)
        }
    }

    // 壁纸只认「课表」这一页；切到别的 tab 就不画。
    // ⚠️ 图片要**一直加载**，不能按路由把 path 置空 —— 那样每次切进/切出课表都会
    // 重新解码，中间有一帧是 null，背景会肉眼可见地闪一下（用户反馈的频闪）。
    val onSchedule = currentRoute == Destination.SCHEDULE.route
    val wallpaperActive = onSchedule && prefs.backgroundPath != null
    val wallpaper = rememberScheduleBackground(
        context = context,
        path = prefs.backgroundPath,
        version = prefs.backgroundVersion,
    )
    // 四个主页面共用一张背景（首页 / 流水 / 作业系统 / 更多）；
    // 课表仍走上面的 wallpaperActive，两套互不影响。
    // 统一背景对其余页面生效；**课表除外** —— 课表有自己的壁纸，
    // 两套叠在一起会让"课表背景设置"看起来不生效（用户反馈）。
    val appBgActive = prefs.appBackgroundEnabled && !onSchedule
    // 同理：位图常驻，切路由只切"画不画"，避免重新解码导致的闪白
    val appBackground = rememberAppBackground(
        path = prefs.appBackgroundPath,
        version = prefs.appBackgroundVersion,
        dark = when (prefs.appBackgroundTone) {
            "LIGHT" -> false
            "DARK" -> true
            else -> rememberEffectiveDark(prefs.darkMode)
        },
    )

    // 「底部导航栏一起透明」不再只限课表：只要有背景（课表壁纸或统一背景）就生效
    val anyBackground = (wallpaperActive && wallpaper != null) ||
        (appBgActive && appBackground != null)
    val transparentBar = anyBackground && prefs.wallpaperNavBar
    // dock 胶囊的透明度：按 AUI 决策 1 收到 0.72–0.78，壁纸透明档取更透的一侧。
    // 保留细描边与轻影，避免内容从图标/标签下透出来打架。
    val dockAlpha = if (transparentBar) 0.72f else 0.78f
    // dock 同样跟「生效深浅」同口径：深色非壁纸档直接用页面的 surface（保留颜色/
    // 对比度染色后也一致），无手工混合。rc6 又拆掉两处深色暗源：
    // ① 6dp 投影在深底上是一圈"更黑的晕"，深色非壁纸档降到 1dp tonal 微浮起；
    // ② 壁纸透明档是刻意浮在照片上的，保留 6dp 自由浮起。
    val dockDark = rememberEffectiveDark(prefs.darkMode)
    val dockColor = when {
        transparentBar -> MaterialTheme.colorScheme.surface.copy(alpha = dockAlpha)
        dockDark -> MaterialTheme.colorScheme.surface
        else -> MaterialTheme.colorScheme.surface.copy(alpha = dockAlpha)
    }
    val dockElevation = when {
        transparentBar -> 6.dp
        dockDark -> 1.dp
        else -> 6.dp
    }
    // 决策 1：大字号下 dock 退化为纯图标，避免标签被裁。
    val showDockLabels = LocalDensity.current.fontScale < 1.3f

    // 「更多」图标的更新红点：开屏静默查一次（MainActivity），更多页手动查也共享同一份状态。
    // 判定口径在 core.AppVersion.shouldShowDot：屏蔽只认具体版本，之后出的新版仍会提醒。
    val currentVersion = remember { AppGraph.localVersionName() }
    val remoteRelease by AppGraph.updateCenter.release.collectAsState(initial = null)
    val mutedVersion by AppGraph.updateCenter.mutedVersion.collectAsState(initial = null)
    val hasUpdate = AppVersion.shouldShowDot(currentVersion, remoteRelease?.version, mutedVersion)

    // ── 更新弹窗：自动提示与「更多 → 检测更新」共用同一个实例 ──
    //
    // 为什么放在 AppNav 而不是更多页：自动提示要在任意页面弹，
    // 而且两处各自持有一个 AlertDialog 时，"刚自动弹过、用户又点进手动入口"
    // 会同时叠出两个一样的弹窗。
    val scope = rememberCoroutineScope()
    val autoCheck by AppGraph.updateCenter.autoCheckEnabled.collectAsState(initial = true)
    var updateDialogVisible by remember { mutableStateOf(false) }
    // 手动进来的弹窗才显示「启动时自动检测」开关；自动提示保持干净
    var updateDialogFromEntry by remember { mutableStateOf(false) }

    LaunchedEffect(remoteRelease, mutedVersion, autoCheck) {
        val should = AppVersion.shouldAutoPrompt(
            current = currentVersion,
            latest = remoteRelease?.version,
            muted = mutedVersion,
            autoCheckEnabled = autoCheck,
            // 进程级标记：转屏/切深色重建 Activity 也不会再弹一次
            alreadyPrompted = AppGraph.updateCenter.autoPromptedThisRun(),
        )
        if (should) {
            AppGraph.updateCenter.markAutoPrompted()
            updateDialogFromEntry = false
            updateDialogVisible = true
        }
    }

    // 掌灯视觉层由 MainActivity 按生效主题统一下发（仅 AUI-2.0 为 true）。
    // AppNav 不再自行采集赞助态或读旧 themeStyle，避免双真源。

    // 「显示描述」下发到整棵 Compose 树（含各页面自己的 AlertDialog）：
    // 开关一拨 → prefs 发新值 → 这里重组 → 所有 DescriptionText 立刻随之出现/消失。
    CompositionLocalProvider(
        LocalShowDescriptions provides prefs.showDescriptions,
        LocalCardAlpha provides prefs.cardAlpha,
        LocalAppBackground provides if (appBgActive && appBackground != null) {
            AppBackgroundSpec(
                image = appBackground!!,
                opacity = prefs.appBgOpacity,
                blurDp = prefs.appBgBlur,
                scrim = prefs.appBgScrim,
            )
        } else {
            null
        },
        LocalLiuShuiDetail provides LiuShuiDetailStyle(
            fontScale = prefs.liushuiFontScale,
            lightTone = prefs.liushuiLightTone,
            darkTone = prefs.liushuiDarkTone,
        ),
    ) {
    Box(
        Modifier
            .fillMaxSize()
            // 悬浮胶囊四周露出的 window 底色默认纯白，和动态取色后的页面 surface
            // （带主题色调）对不上——尤其 dock 脚下那条，看着像"另一块白色"。
            // 浅色壁纸模式下这层被壁纸盖住，无感；普通页面统一成主题 surface。
            .background(if (appBgActive) Color.Transparent else MaterialTheme.colorScheme.surface),
    ) {
        // ①～③ 壁纸图层：铺满整屏，包括顶部栏和底部导航栏的下面
        if (wallpaperActive && wallpaper != null) {
            WallpaperLayers(image = wallpaper, prefs = prefs)
        } else if (appBgActive && appBackground != null) {
            // 与课表壁纸同一套图层：浓淡 / 模糊 / 底色浓度都可调
            PhotoBackgroundLayers(
                image = appBackground,
                opacity = prefs.appBgOpacity,
                blurDp = prefs.appBgBlur,
                scrim = prefs.appBgScrim,
            )
        }

        // ④ 页面内容。外壳透明；**不再挂 Scaffold.bottomBar** —— 那会把内容区
        // 扣掉 dock 高度，滚动到底就能看出底部"被占用了一块"（用户 10-26 反馈）。
        // dock 改为下面的覆盖层：内容全高铺满，滚动时从胶囊底下穿过，才是真悬浮。
        Scaffold(
            // ⚠️ 把外层内边距全量清零：顶部内边距由各页面自己的 TopAppBar 处理，
            // 底部由覆盖层自己的 navigationBarsPadding 处理。
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) { innerPadding ->
            Box(
                Modifier.fillMaxSize().padding(innerPadding).then(
                    if (isDui) {
                        // DUI：页面统一垫一层半透明表面纱，压住壁纸花纹，
                        // 让没有包卡片的旧页面文字也能保持对比度；卡片仍浮在纱之上。
                        Modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = 0.64f))
                    } else {
                        Modifier
                    },
                ),
            ) {
                NavHost(
                    navController = navController,
                    startDestination = Destination.TODAY.route,
                    // 默认转场是 700ms 的淡入淡出，tab 之间来回切显得拖沓；
                    // 收到 130/110ms 并统一走全局 EaseOut。
                    enterTransition = { fadeIn(motionTween(130, motionScale)) },
                    exitTransition = { fadeOut(motionTween(110, motionScale)) },
                    popEnterTransition = { fadeIn(motionTween(130, motionScale)) },
                    popExitTransition = { fadeOut(motionTween(110, motionScale)) },
                ) {
                composable(Destination.TODAY.route) {
                    TodayScreen(
                        onOpenLogin = { navController.navigate(ROUTE_LOGIN) },
                        onOpenDiagnostics = { navController.navigate(ROUTE_DIAGNOSTICS) },
                        onOpenSchedule = { switchTab(Destination.SCHEDULE.route) },
                        onOpenElectricity = { navController.navigate(ROUTE_ELECTRICITY) },
                        onOpenLibrary = { navController.navigate(ROUTE_LIBRARY) },
                        onOpenRooms = { navController.navigate(ROUTE_ROOMS) },
                        onOpenFocus = { navController.navigate(AppRoutes.FOCUS_FROM_MORE) },
                        onOpenPickup = { navController.navigate(ROUTE_PICKUP) },
                        // 首页顶栏「学习通通知」图标：与「更多 → 学习通通知」同一路由
                        onOpenXuexitong = { navController.navigate(AppRoutes.XUEXITONG) },
                        onOpenTodo = { navController.navigate(ROUTE_TODO) },
                        onOpenTodoTask = { taskId ->
                            navController.navigate(AppRoutes.todoRoute(taskId))
                        },
                    )
                }
                composable(Destination.SCHEDULE.route) {
                    ScheduleScreen(
                        onOpenLogin = { navController.navigate(ROUTE_LOGIN) },
                        onOpenOverview = { semesterId ->
                            navController.navigate("$ROUTE_OVERVIEW/$semesterId")
                        },
                        onOpenDisplaySettings = { navController.navigate(ROUTE_DISPLAY) },
                        // 显示偏好复用外壳已收集的那份：课表页自己再订阅一次 DataStore 时，
                        // 首帧只能拿到默认值，真值到达后再整页重组（进场白算一遍网格）。
                        prefs = prefs,
                    )
                }
                composable(Destination.LIUSHUI.route) {
                    // 流水分区：本轮落「图标 + 底栏入口 + 路由骨架 + 校园卡消费入口迁移」，
                    // 收支读取 / 汇总 / 明细等主功能待方案确认后再开发。
                    // 路由排在这里（课表之后）只是源码顺序，底栏位置由 dockDestinations 决定。
                    LiuShuiScreen(
                        onOpenCard = { navController.navigate(ROUTE_CARD) },
                        vm = liuShuiViewModel,
                    )
                }
                composable(AppRoutes.FOCUS) {
                    // 底栏 tab（第三格选「记录」时）与「更多 → 学习记录」共用同一页。
                    // FocusScreen 保持上游原样：没有返回箭头，尾部保留 dock 的滚动余量。
                    FocusScreen(onOpenStats = { navController.navigate(ROUTE_FOCUS_STATS) })
                }
                composable(AppRoutes.FOCUS_FROM_MORE) {
                    FocusScreen(onOpenStats = { navController.navigate(ROUTE_FOCUS_STATS) })
                }
                composable(Destination.CAMPUS.route) {
                    CampusScreen(
                        onOpenLogin = { navController.navigate(ROUTE_LOGIN) },
                        onOpenDiagnostics = { navController.navigate(ROUTE_DIAGNOSTICS) },
                        onOpenGateway = { navController.navigate(ROUTE_GATEWAY) },
                        // 电费 / 校园卡 / 图书馆 / 空教室 / 学习记录不再从「更多」进：
                        // 它们各自有常驻入口，路由本身保留（首页卡片、流水卡、桌面组件仍在用）。
                        onOpenNews = { navController.navigate(AppRoutes.NEWS_FROM_MORE) },
                        onOpenClassReminder = { navController.navigate(ROUTE_CLASS_REMINDER) },
                        onOpenXuexitong = { navController.navigate(AppRoutes.XUEXITONG) },
                        onOpenXuexitongSign = { navController.navigate(AppRoutes.XUEXITONG_SIGN) },
                        onOpenTodo = { navController.navigate(ROUTE_TODO) },
                        onOpenPickup = { navController.navigate(ROUTE_PICKUP) },
                        onOpenAiProvider = { navController.navigate(ROUTE_AI_PROVIDER) },
                        onOpenAbout = { navController.navigate(ROUTE_ABOUT) },
                        onOpenReleaseNotes = { navController.navigate(ROUTE_RELEASE_NOTES) },
                        onOpenSponsor = { navController.navigate(ROUTE_SPONSOR) },
                        onOpenAppearance = { navController.navigate(ROUTE_APPEARANCE) },
                        onOpenWidgetSettings = { navController.navigate(ROUTE_WIDGET_SETTINGS) },
                        hasUpdate = hasUpdate,
                        latestVersion = remoteRelease?.version,
                        autoCheckEnabled = autoCheck,
                        onOpenUpdate = {
                            updateDialogFromEntry = true
                            updateDialogVisible = true
                            // 手动入口永远重新查一次：被「不再提醒」过、或自动检测已关，
                            // 用户点进来就应该拿到 GitHub 上的真实最新版本。
                            AppGraph.updateCenter.checkExplicit()
                        },
                    )
                }
                composable(ROUTE_GATEWAY) {
                    com.palmzzu.app.ui.login.GatewayAuthScreen(
                        onBack = { navController.popBackStack() },
                        onOpenLogin = { navController.navigate(ROUTE_LOGIN) },
                    )
                }
                composable(ROUTE_APPEARANCE) {
                    AppearanceScreen(
                        onBack = { navController.popBackStack() },
                        onOpenWidgetSettings = { navController.navigate(ROUTE_WIDGET_SETTINGS) },
                        onOpenScheduleSettings = { navController.navigate(ROUTE_DISPLAY) },
                        // 课表背景的设置已经搬进外观页，选图/裁剪仍走原来那条链路
                        onOpenCrop = { uri ->
                            navController.navigate("$ROUTE_BG_CROP/${Uri.encode(uri.toString())}")
                        },
                        onRecrop = {
                            navController.navigate("$ROUTE_BG_CROP/$CROP_SOURCE_SAVED")
                        },
                    )
                }
                composable(ROUTE_WIDGET_SETTINGS) {
                    WidgetSettingsScreen(onBack = { navController.popBackStack() })
                }
                composable(ROUTE_CLASS_REMINDER) {
                    ClassReminderSettingsScreen(onBack = { navController.popBackStack() })
                }
                composable(ROUTE_ABOUT) {
                    AboutScreen(onBack = { navController.popBackStack() })
                }
                composable(ROUTE_RELEASE_NOTES) {
                    ReleaseNotesScreen(onBack = { navController.popBackStack() })
                }
                composable(ROUTE_SPONSOR) {
                    SponsorScreen(onBack = { navController.popBackStack() })
                }
                composable(ROUTE_AI_PROVIDER) {
                    AiProviderScreen(onBack = { navController.popBackStack() })
                }
                composable(
                    route = AppRoutes.TODO_PATTERN,
                    arguments = listOf(
                        navArgument("openId") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                    ),
                ) { entry ->
                    TodoScreen(
                        onBack = { navController.popBackStack() },
                        onOpenAiSettings = { navController.navigate(ROUTE_AI_PROVIDER) },
                        openId = entry.arguments?.getString("openId"),
                    )
                }
                composable(
                    route = "$ROUTE_OVERVIEW/{semesterId}",
                    arguments = listOf(navArgument("semesterId") { type = NavType.IntType }),
                ) { entry ->
                    val semesterId = entry.arguments?.getInt("semesterId") ?: return@composable
                    CourseOverviewScreen(
                        semesterId = semesterId,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(ROUTE_DISPLAY) {
                    DisplaySettingsScreen(
                        onBack = { navController.popBackStack() },
                        onOpenCrop = { uri ->
                            navController.navigate("$ROUTE_BG_CROP/${Uri.encode(uri.toString())}")
                        },
                        onRecrop = {
                            navController.navigate("$ROUTE_BG_CROP/$CROP_SOURCE_SAVED")
                        },
                        // 「课程总览」从顶栏移到设置页里（顶栏只留一个设置入口）
                        onOpenOverview = { semesterId ->
                            navController.navigate("$ROUTE_OVERVIEW/$semesterId")
                        },
                    )
                }
                composable(
                    route = "$ROUTE_BG_CROP/{source}",
                    arguments = listOf(navArgument("source") { type = NavType.StringType }),
                ) { entry ->
                    val raw = entry.arguments?.getString("source") ?: return@composable
                    BackgroundCropScreen(
                        sourceUri = if (raw == CROP_SOURCE_SAVED) {
                            null
                        } else {
                            Uri.parse(Uri.decode(raw))
                        },
                        useSavedSource = raw == CROP_SOURCE_SAVED,
                        // 裁剪完回设置页，能立刻看到缩略图和三个滑块的效果
                        onSaved = { navController.popBackStack() },
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(ROUTE_FOCUS_STATS) {
                    FocusStatsScreen(onBack = { navController.popBackStack() })
                }
                composable(ROUTE_ELECTRICITY) {
                    ElectricityScreen(onBack = { navController.popBackStack() })
                }
                composable(ROUTE_CARD) {
                    CardScreen(onBack = { navController.popBackStack() })
                }
                composable(ROUTE_ROOMS) {
                    RoomScreen(
                        onBack = { navController.popBackStack() },
                        // 网关认证提示 → 补录密码入口（老用户已登录且无登出功能，这是唯一能到登录表单的路）
                        onOpenLogin = { navController.navigate(ROUTE_LOGIN) },
                    )
                }
                composable(ROUTE_LIBRARY) {
                    LibraryScreen(
                        onBack = { navController.popBackStack() },
                        onOpenRecords = { navController.navigate(ROUTE_LIB_RECORDS) },
                    )
                }
                composable(ROUTE_LIB_RECORDS) {
                    LibRecordsScreen(
                        onBack = { navController.popBackStack() },
                        onOpenLibrary = {
                            navController.navigate(ROUTE_LIBRARY) { launchSingleTop = true }
                        },
                    )
                }
                composable(ROUTE_HOMEWORK) {
                    HomeworkScreen(
                        // 作业系统的返回手势统一回首页（见 HomeworkScreen 里的说明），
                        // 不再回到"进入前那一页"
                        onBack = { switchTab(Destination.TODAY.route) },
                        entryToken = homeworkEntryTick,
                        onOpenAiSettings = { navController.navigate(ROUTE_AI_PROVIDER) },
                    )
                }
                // 学习通通知页（非 tab 子页：更多 → 校园服务进入，或点新通知深链落到这里）
                composable(ROUTE_XUEXITONG) {
                    XuexitongScreen(
                        onBack = { navController.popBackStack() },
                        onOpenHomework = { switchTab(Destination.HOMEWORK.route) },
                        onOpenTask = { url, kind ->
                            navController.navigate(
                                "xuexitong_task/${Uri.encode(url)}?kind=${Uri.encode(kind)}",
                            )
                        },
                    )
                }
                // 学习通定位签到页（非 tab 子页：仅「更多 → 校园服务 → 学习通签到」进入）
                composable(ROUTE_XUEXITONG_SIGN) {
                    XuexitongSignScreen(
                        onBack = { navController.popBackStack() },
                        onOpenHomework = { switchTab(Destination.HOMEWORK.route) },
                    )
                }
                // 通知条目点开任务页：复用现有作业系统 WebView（不新增 Activity）
                composable(
                    route = ROUTE_XUEXITONG_TASK,
                    arguments = listOf(
                        navArgument("url") { type = NavType.StringType },
                        navArgument("kind") {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                    ),
                ) { entry ->
                    val raw = entry.arguments?.getString("url") ?: return@composable
                    val rawKind = entry.arguments?.getString("kind").orEmpty()
                    HomeworkScreen(
                        onBack = { navController.popBackStack() },
                        entryToken = 0,
                        startUrl = Uri.decode(raw),
                        examHint = HomeworkExamPolicy.isExamTaskKind(Uri.decode(rawKind)),
                        onOpenAiSettings = { navController.navigate(ROUTE_AI_PROVIDER) },
                    )
                }
                // 快递取件：默认是子页（更多页/首页卡片/通知深链进入，带返回箭头、不显示底栏）；
                // 外观设置开启底栏「快递」后同一路由兼作底栏 tab（无返回箭头、点亮快递格、留出 dock 底部余量）。
                composable(ROUTE_PICKUP) {
                    PickupScreen(
                        onBack = { if (!navController.popBackStack()) switchTab(Destination.TODAY.route) },
                        onOpenAddresses = { navController.navigate(ROUTE_PICKUP_ADDRESSES) },
                        onOpenAccounts = { navController.navigate(ROUTE_PICKUP_ACCOUNTS) },
                        onOpenSearch = { navController.navigate(ROUTE_PICKUP_SEARCH) },
                        highlightId = pickupHighlight,
                        isTab = prefs.dockPickupEnabled,
                    )
                }
                composable(ROUTE_PICKUP_ACCOUNTS) {
                    PickupAccountsScreen(onBack = { navController.popBackStack() })
                }
                composable(ROUTE_PICKUP_SEARCH) {
                    PickupSearchScreen(
                        onBack = { navController.popBackStack() },
                        onOpenAccounts = { navController.navigate(ROUTE_PICKUP_ACCOUNTS) },
                    )
                }
                composable(ROUTE_PICKUP_ADDRESSES) {
                    PickupAddressesScreen(onBack = { navController.popBackStack() })
                }
                // 底栏 tab（第三格选「资讯雷达」时）
                composable(Destination.NEWS.route) {
                    NewsRadarHost(
                        isTab = true,
                        onBack = null,
                        detailArticle = newsDetailArticle,
                        onDetailArticleChange = { newsDetailArticle = it },
                        onOpenAiProvider = { navController.navigate(ROUTE_AI_PROVIDER) },
                    )
                }
                // 「更多 → 资讯雷达」：普通子页；顶栏返回与系统返回都回到「更多」，
                // 不点亮底栏第三格，也不改变「更多」的选中态。
                composable(AppRoutes.NEWS_FROM_MORE) {
                    NewsRadarHost(
                        isTab = false,
                        onBack = { navController.popBackStack() },
                        detailArticle = newsDetailArticle,
                        onDetailArticleChange = { newsDetailArticle = it },
                        onOpenAiProvider = { navController.navigate(ROUTE_AI_PROVIDER) },
                    )
                }
                composable(ROUTE_LOGIN) {
                    LoginScreen(
                        onDone = { navController.popBackStack() },
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(ROUTE_DIAGNOSTICS) {
                    DiagnosticsScreen(
                        onBack = { navController.popBackStack() },
                        onLoggedOut = { navController.popBackStack() },
                        onOpenDebug = { navController.navigate(ROUTE_DEBUG) },
                    )
                }
                composable(ROUTE_DEBUG) {
                    DebugScreen(onBack = { navController.popBackStack() })
                }
                }

                // ⑤ 悬浮胶囊 dock —— 覆盖层（对齐内容 Box 的底部）：
                // 所有页面同一配方：半透明面板 + 玻璃边 + 窄软落地影。
                // 之前的深度线索教训仍有效（阴影=tonal 大面积泛光的错，不是阴影本身的错；
                // 窄软方向影 + 上缘受光的 bevel 才是"物体浮在纸上"的读法）。
                // 现在它不再吃掉内容区，滚动内容从胶囊底下穿过 —— 真正的悬浮。
                if (showBottomBar) {
                    // dock 覆盖层化（0.33.0）后内容从胶囊底下穿过：胶囊以外的带子
                    // （左右 20dp、上下 8dp、四个圆角切角）既不绘制也不吃事件，
                    // 点击会穿透到底下的内容（issue #12：更多页滚到底，点胶囊上缘
                    // 留白会把「检测更新」弹窗拉起来）。给外层 Box 吸一层只吞 tap
                    // 的手势——不用 clickable，那会进语义树、被 TalkBack 读成
                    // 一个可点控件；detectTapGestures 也不消费 move，带子上起手
                    // 滑列表仍交给父级 scrollable。fillMaxWidth 是保险带：bounds
                    // 若随内部 Surface 改动缩水，吞 tap 也不漏。
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .pointerInput(Unit) {
                                detectTapGestures { /* 消费掉 tap，不下传 */ }
                            },
                    ) {
                        val onDockSelect: (Int) -> Unit = { index ->
                            val destination = dockDestinations[index]
                            if (destination.route == Destination.HOMEWORK.route) {
                                homeworkEntryTick++
                                // 记住"从哪来"，供选择平台界面的返回手势使用
                                currentRoute?.let { previousTabRoute = it }
                            }
                            switchTab(destination.route)
                        }
                        val dockModifier = Modifier
                            .navigationBarsPadding()
                            .padding(
                                start = 12.dp,
                                end = 12.dp,
                                top = 8.dp,
                                bottom = if (isDui) 10.dp else 12.dp,
                            )
                            .fillMaxWidth()
                        if (isDui) {
                            DuiDock(
                                items = dockDestinations.map { destination ->
                                    DuiDockItem(
                                        label = if (destination == Destination.HOMEWORK) "作业" else destination.label,
                                        icon = destination.icon,
                                        outlinedIcon = destination.outlinedIcon,
                                        contentDescription = destination.label,
                                        badge = destination == Destination.CAMPUS && hasUpdate,
                                    )
                                },
                                selectedIndex = dockDestinations.indexOfFirst { it.route == currentRoute },
                                onSelect = onDockSelect,
                                showLabels = showDockLabels,
                                modifier = dockModifier,
                            )
                        } else {
                            AuiDock(
                                items = dockDestinations.map { destination ->
                                    AuiDockItem(
                                        label = if (destination == Destination.HOMEWORK) {
                                            "作业"
                                        } else {
                                            destination.label
                                        },
                                        icon = destination.icon,
                                        outlinedIcon = destination.outlinedIcon,
                                        contentDescription = destination.label,
                                        badge = destination == Destination.CAMPUS && hasUpdate,
                                    )
                                },
                                selectedIndex = dockDestinations.indexOfFirst { it.route == currentRoute },
                                onSelect = onDockSelect,
                                showLabels = showDockLabels,
                                containerColor = dockColor,
                                shadowElevation = dockElevation,
                                modifier = dockModifier,
                            )
                        }
                    }
                }
            }
        }
    }

    if (updateDialogVisible) {
        AppUpdateDialog(
            current = currentVersion,
            onDismiss = { updateDialogVisible = false },
            onMute = { version ->
                scope.launch { AppGraph.updateCenter.setUpdateMutedVersion(version) }
            },
            showAutoCheckToggle = updateDialogFromEntry,
        )
    }
    } // CompositionLocalProvider
}

/**
 * 悬浮 dock 为「滚动内容」预留下的底部余量：胶囊 58 + 上 8/下 12 = 78，再加 14 呼吸。
 * dock 是覆盖层后内容全高滚动（从胶囊底下穿过），达各滚动容器把这个值挂到
 * contentPadding 上，**最后一条内容才能完整滚出胶囊、不再永远压在 dock 底下**。
 */
val DOCK_CLEARANCE = 92.dp


/**
 * 资讯雷达的页面主体：底栏 tab 与「更多 → 资讯雷达」共用。
 *
 * 两者只有 [isTab]/[onBack] 不同：tab 不显示顶栏返回、列表底部留 dock 余量；
 * 从「更多」进入时顶栏带返回箭头、底部只留普通呼吸。文章详情仍是覆盖层，
 * 系统返回先关详情再退出页面。
 */
@Composable
private fun NewsRadarHost(
    isTab: Boolean,
    onBack: (() -> Unit)?,
    detailArticle: NewsArticle?,
    onDetailArticleChange: (NewsArticle?) -> Unit,
    onOpenAiProvider: () -> Unit,
) {
    val motionScale = LocalMotionScale.current
    val vm: NewsViewModel = viewModel()
    val context = LocalContext.current
    val state by vm.state.collectAsStateWithLifecycle()
    val aiConfigured by vm.aiConfigured.collectAsStateWithLifecycle()
    val aiDetails by vm.aiDetails.collectAsStateWithLifecycle()
    val aiOverview by vm.aiOverview.collectAsStateWithLifecycle()
    val aiOverviewOpen by vm.aiOverviewOpen.collectAsStateWithLifecycle()
    val aiOverviewFilterKey by vm.aiOverviewFilterKey.collectAsStateWithLifecycle()
    var detailLoading by remember { mutableStateOf(false) }
    var detailError by remember { mutableStateOf<String?>(null) }
    var detailReloadKey by remember { mutableStateOf(0) }
    // 详情页的 AI 提炼弹层；关闭只收起弹层，缓存留在 VM/DataStore。
    var detailAiSheetOpen by remember { mutableStateOf(false) }
    // 详情返回手势进度：0 完全盖住列表，1 完全移出屏幕。
    val detailBackProgress = remember { Animatable(0f) }
    val backScope = rememberCoroutineScope()
    // 换文章或关掉详情时把进度归零，避免下一次打开带着上一张卡片的位移。
    LaunchedEffect(detailArticle?.id) { detailBackProgress.snapTo(0f) }
    val openOriginal: (String) -> Unit = { url ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }
    // 列表的匹配分/分类变化也同步到详情；正文只在切换文章时请求一次。
    // 首屏预取可能比用户点开更快地补上正文/要点；这里合并最新快照，
    // 避免详情页重复请求，也避免"列表已有摘要、详情却是空的"。
    val displayedArticle = detailArticle?.let { article ->
        state.articles.firstOrNull { it.id == article.id }?.let { matched ->
            article.copy(
                matchScore = matched.matchScore,
                matchReasons = matched.matchReasons,
                category = matched.category,
                body = matched.body.ifBlank { article.body },
                excerpt = matched.excerpt.ifBlank { article.excerpt },
                keyPoints = matched.keyPoints.ifEmpty { article.keyPoints },
                eventDate = matched.eventDate ?: article.eventDate,
                eventPlace = matched.eventPlace ?: article.eventPlace,
            )
        } ?: article
    }
    Box(Modifier.fillMaxSize()) {
        // 列表始终留在组合中：打开详情只覆盖，不销毁 LazyColumn/滚动位置。
        NewsScreen(
            state = state,
            onToggleTopic = vm::toggleTopic,
            onOnlyFollowedChange = vm::setOnlyFollowed,
            onSortModeChange = vm::setSortMode,
            onRefresh = vm::refresh,
            onApplyPending = vm::applyPendingNews,
            onResetFilters = vm::resetFilters,
            onClearFilters = vm::clearFilters,
            onOpenArticle = { article ->
                detailError = null
                detailAiSheetOpen = false
                // 首帧就进入加载态，避免"空正文渲染一帧再显示加载中"。
                detailLoading = article.body.isBlank()
                detailReloadKey = 0
                onDetailArticleChange(article)
            },
            onOpenOriginal = { openOriginal(it.url) },
            onBack = onBack,
            isTab = isTab,
            aiOverview = aiOverview,
            aiOverviewOpen = aiOverviewOpen,
            aiOverviewFilterKey = aiOverviewFilterKey,
            aiConfigured = aiConfigured,
            onAiOverview = { vm.openAiOverview() },
            onRegenerateAiOverview = { vm.generateAiOverview() },
            onOpenAiSettings = {
                // 先收起速览并取消请求；配置成功返回后再打开时状态是干净的。
                vm.dismissAiOverview()
                onOpenAiProvider()
            },
            onDismissAiOverview = vm::dismissAiOverview,
            modifier = if (detailArticle != null) {
                Modifier.clearAndSetSemantics { }
            } else {
                Modifier
            },
        )
        AnimatedVisibility(
            visible = detailArticle != null,
            enter = fadeIn(motionTween(180, motionScale)) +
                slideInVertically(
                    animationSpec = motionTween(180, motionScale),
                    initialOffsetY = { it / 12 },
                ),
            // 返回立即露出仍在组合中的列表，避免退场过程与底部导航栏抢帧。
            exit = ExitTransition.None,
            modifier = Modifier.fillMaxSize(),
        ) {
            val article = displayedArticle ?: return@AnimatedVisibility
            val ai = aiDetails[article.id]
            Box(
                Modifier
                    .fillMaxSize()
                    // 返回手势进度驱动整张详情右移、缩小并压暗，像卡片被抽走。
                    .graphicsLayer {
                        val p = detailBackProgress.value
                        val scale = 1f - (1f - DETAIL_EXIT_SCALE) * p
                        transformOrigin = TransformOrigin(0.42f, 0.48f)
                        translationX = size.width * p
                        scaleX = scale
                        scaleY = scale
                        shape = RoundedCornerShape(DETAIL_EXIT_RADIUS * p)
                        clip = true
                        shadowElevation = DETAIL_EXIT_SHADOW.toPx() * p
                    }
                    // 压暗在绘制阶段读进度，避免每帧重组。
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            Color.Black,
                            alpha = DETAIL_EXIT_DIM * detailBackProgress.value,
                        )
                    }
                    .background(MaterialTheme.colorScheme.surface),
            ) {
                // 详情完全盖住列表，空白区域的点按/滑动也不能漏给后面的列表。
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) { detectTapGestures { } },
                )
                NewsDetailScreen(
                    article = article,
                    loading = detailLoading,
                    error = detailError,
                    aiLoading = ai?.loading == true,
                    onOpenAi = {
                        // 正文仍为空且正在加载时，按钮是禁用的；这里再兜一层，
                        // 避免状态竞态下 VM 用列表导语生成残稿。
                        if (canOpenAiDetail(detailLoading, article.body)) {
                            detailAiSheetOpen = true
                            // 有缓存且 sourceKey 未变时 VM 会直接复用；正文/模型变了才重新请求。
                            if (aiConfigured) vm.generateAiDetail(article)
                        }
                    },
                    onRetryDetail = { detailReloadKey++ },
                    onBack = {
                        detailAiSheetOpen = false
                        backScope.launch {
                            detailBackProgress.animateTo(1f, motionTween(160, motionScale))
                            onDetailArticleChange(null)
                        }
                    },
                    onOpenOriginal = openOriginal,
                )
            }
            LaunchedEffect(article.id, detailReloadKey) {
                if (article.body.isNotBlank()) {
                    detailLoading = false
                    return@LaunchedEffect
                }
                detailLoading = true
                detailError = null
                try {
                    val loaded = vm.detail(article)
                    // 用户在请求期间已经返回时，不能把详情重新打开。
                    if (detailArticle?.id == article.id) {
                        onDetailArticleChange(loaded)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (detailArticle?.id == article.id) {
                        detailError = e.message ?: "正文加载失败"
                    }
                } finally {
                    if (detailArticle?.id == article.id) {
                        detailLoading = false
                    }
                }
            }
        }
        if (detailAiSheetOpen && displayedArticle != null) {
            val sheetAi = aiDetails[displayedArticle.id]
            NewsAiDetailSheet(
                summary = sheetAi?.text,
                loading = sheetAi?.loading == true,
                error = sheetAi?.error,
                model = sheetAi?.model.orEmpty(),
                at = sheetAi?.at ?: 0,
                configured = aiConfigured,
                onGenerate = { vm.generateAiDetail(displayedArticle, force = true) },
                onOpenSettings = {
                    detailAiSheetOpen = false
                    onOpenAiProvider()
                },
                onOpenOriginal = { openOriginal(displayedArticle.url) },
                onDismiss = { detailAiSheetOpen = false },
            )
        }
    }
    // 系统返回键/手势与页面返回按钮一致：先退回资讯列表，而不是直接退出雷达。
    // 手势进度驱动详情右移缩小；松手完成关闭，取消则弹回。
    PredictiveBackHandler(enabled = detailArticle != null && !detailAiSheetOpen) { events ->
        try {
            events.collect { detailBackProgress.snapTo(it.progress) }
            detailBackProgress.animateTo(1f, motionTween(120, motionScale))
            onDetailArticleChange(null)
        } catch (e: CancellationException) {
            backScope.launch {
                detailBackProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f),
                )
            }
            throw e
        }
    }
}
