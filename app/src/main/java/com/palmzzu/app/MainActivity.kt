package com.palmzzu.app

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.palmzzu.app.data.prefs.DarkMode
import com.palmzzu.app.data.prefs.UiPrefs
import com.palmzzu.app.domain.AppTheme
import com.palmzzu.app.domain.ThemePreset
import com.palmzzu.app.domain.effectiveTheme
import com.palmzzu.app.reminder.ClassReminderScheduler
import com.palmzzu.app.reminder.TodoReminderScheduler
import com.palmzzu.app.ui.components.LocalLampTheme
import com.palmzzu.app.ui.nav.AppNav
import com.palmzzu.app.ui.nav.AppRoutes
import com.palmzzu.app.ui.theme.LocalUiTheme
import com.palmzzu.app.ui.theme.PalmZZUTheme
import com.palmzzu.app.ui.widget.Widgets
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    /**
     * 桌面小组件带进来的目标路由（点课表 → 课表页、点电量 → 电费页、点余额 → 校园卡页）。
     *
     * [routeToken] 每收到一次组件点击就 +1。**必须有个会变的 key**：同一个路由连点两次时
     * 只看路由字符串是看不出区别的，`LaunchedEffect` 不会重跑，用户会觉得"点组件没反应"。
     *
     * 路由本身**不置空**：转屏、切深浅色这类 Activity 重建时不该再跳一次 ——
     * effect 的 key 是 (路由, token)，重建后两者都没变，自然不会重跑。
     */
    private var widgetRoute by mutableStateOf<String?>(null)
    private var routeToken by mutableStateOf(0)
    private var pickupHighlightId by mutableStateOf<String?>(null)

    /** 回前台重排提醒的限流时间戳：60 秒内多次 onResume 只排一次，省掉重复的全量扫描 */
    private var lastReminderResumeUptime = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // 系统栏图标外观跟「生效深浅」走：enableEdgeToEdge 只在进 App 时按系统档
        // 定一次，外观页强制深/浅后界面立刻换色，但状态栏/手势区图标还停在系统档
        // —— 深色界面配深色图标（时间/电量看不见）。持续同步到 prefs 变化。
        lifecycleScope.launch {
            AppGraph.uiPrefsStore.flow.collect { prefs ->
                val systemDark = resources.configuration.uiMode and
                    Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
                val effectiveDark = when (prefs.darkMode) {
                    DarkMode.SYSTEM -> systemDark
                    DarkMode.LIGHT -> false
                    DarkMode.DARK -> true
                }
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !effectiveDark
                    isAppearanceLightNavigationBars = !effectiveDark
                }
            }
        }

        consumeWidgetRoute(intent)

        // 赞助状态影响「掌灯」主题是否可用：开屏先读一次，过期立即回落
        lifecycleScope.launch { AppGraph.sponsorCenter.refresh() }

        setContent {
            // 配色与深浅色是全局设置，直接在这里喂给主题（改完立刻全应用生效）
            val prefs by AppGraph.uiPrefsStore.flow
                .collectAsStateWithLifecycle(initialValue = UiPrefs())
            val sponsorActive by AppGraph.sponsorCenter.isSponsor
                .collectAsStateWithLifecycle(initialValue = false)
            // 渲染层兜底：赞助失效后即使偏好里还留着 LAMP，也立刻按默认主题画
            val effectivePreset = if (prefs.themePreset == ThemePreset.LAMP && !sponsorActive) {
                ThemePreset.DYNAMIC
            } else {
                prefs.themePreset
            }
            // AUI-1.0 / DUI-1.0 免费生效；AUI-2.0 仅赞助者生效，非赞助者一律回落 AUI-1.0
            val uiTheme = effectiveTheme(prefs.appTheme, sponsorActive)
            CompositionLocalProvider(
                LocalUiTheme provides uiTheme,
                // 旧 AUI 组件继续读 LocalLampTheme：仅 AUI-2.0 开启掌灯视觉
                LocalLampTheme provides (uiTheme == AppTheme.AUI_2_0),
            ) {
                PalmZZUTheme(
                    darkMode = prefs.darkMode,
                    preset = effectivePreset,
                    darkContrast = prefs.darkContrast,
                    darkTinted = prefs.darkTinted,
                    // 开了统一背景就让页面底色透明，否则二级页面会把背景盖住
                    transparentBackground = prefs.appBackgroundEnabled,
                ) {
                    AppNav(initialRoute = widgetRoute, routeToken = routeToken, pickupHighlightId = pickupHighlightId)
                }
            }
        }

        // 打开 App 就顺手把桌面组件刷一遍。
        //
        // 为什么必须在这里做：组件自己不能随时刷新（系统的定时刷新下限是 30 分钟），
        // 所以"用户刚同步完课表 / 刚查完余额 / 刚改完配色"这些时刻，
        // 只有 App 醒着的时候才能把桌面推到最新。
        // 顺带一个好处：从组件点进来必然会走到这里，于是"点组件"同时完成了刷新和导航。
        // 失败也无所谓（组件保持上一次的内容），所以整个调用包在 runCatching 里 ——
        // 桌面组件的问题绝不该影响 App 本身。
        lifecycleScope.launch {
            runCatching { Widgets.refreshAll(this@MainActivity) }
        }
        // 开屏问一次 GitHub 有没有新 release（自动弹提示、更多页红点都靠它）。
        // 每个进程只查一次；开关关掉时内部直接跳过。失败无声：红点不误报。
        runCatching { com.palmzzu.app.data.update.UpdateCenter.checkOnLaunch() }
    }

    /**
     * 组件点击是 `PendingIntent.getActivity`，两种到达方式都要接：
     *  · App 没在运行时 → `onCreate`；
     *  · App 已经在运行时 → `onNewIntent`（组件的 Intent 带 CLEAR_TOP，系统会重建本 Activity）。
     * 只处理 `onCreate` 的话，第二种情况会被静默丢掉。
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeWidgetRoute(intent)
    }

    override fun onResume() {
        super.onResume()
        // App 回到前台时重排一次课程提醒：闹钟可能被 ROM 回收、课表可能在后台更新，
        // 这也是国产省电策略下最廉价的一道补偿（无常驻服务）。
        // 60 秒限流：切 tab / 锁屏解锁会频繁触发 onResume，不必每次都重排。
        val uptime = SystemClock.elapsedRealtime()
        if (uptime - lastReminderResumeUptime >= 60_000L) {
            lastReminderResumeUptime = uptime
            ClassReminderScheduler.rescheduleAsync(this)
            TodoReminderScheduler.rescheduleAsync(this)
        }
    }

    private fun consumeWidgetRoute(intent: Intent?) {
        val route = intent?.getStringExtra(AppRoutes.EXTRA_ROUTE)
        val highlight = intent?.getStringExtra(AppRoutes.EXTRA_PICKUP_HIGHLIGHT)
        // 读完就把 extra 从 Intent 里删掉：这条 Intent 会被系统留着，
        // 重建时不该再取到它（否则每次重建都要跳一次）
        if (route != null) intent.removeExtra(AppRoutes.EXTRA_ROUTE)
        if (highlight != null) intent.removeExtra(AppRoutes.EXTRA_PICKUP_HIGHLIGHT)
        if (route != null) {
            widgetRoute = route
            pickupHighlightId = highlight
            routeToken++
        }
    }
}
