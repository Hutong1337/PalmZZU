package com.palmzzu.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.palmzzu.app.core.WeekSettings
import com.palmzzu.app.domain.AppTheme
import com.palmzzu.app.domain.BlockBorder
import com.palmzzu.app.domain.CourseColorMode
import com.palmzzu.app.domain.CourseTextMode
import com.palmzzu.app.domain.DarkContrast
import com.palmzzu.app.domain.DarkMode
import com.palmzzu.app.domain.GridDensity
import com.palmzzu.app.domain.NextClassRingColor
import com.palmzzu.app.domain.ThemePreset
import com.palmzzu.app.domain.TodoDateFormat
import com.palmzzu.app.domain.todo.TodoRepeat
import com.palmzzu.app.domain.UiPrefs
import com.palmzzu.app.core.WidgetStyleDefaults
import com.palmzzu.app.core.WeekSource
import com.palmzzu.app.core.WeekStartDay
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.uiPrefsStore: DataStore<Preferences> by preferencesDataStore(name = "ui_prefs")

class UiPrefsStore(context: Context) {

    private val store = context.applicationContext.uiPrefsStore

    val flow: Flow<UiPrefs> = store.data.map { p ->
        UiPrefs(
            showWeekend = p[KEY_SHOW_WEEKEND] ?: true,
            examSyncEnabled = p[KEY_EXAM_SYNC] ?: false,
            blockBorder = p[KEY_BLOCK_BORDER]?.let { runCatching { BlockBorder.valueOf(it) }.getOrNull() }
                ?: BlockBorder.DASHED,
            courseTextMode = p[KEY_TEXT_MODE]
                ?.let { runCatching { CourseTextMode.valueOf(it) }.getOrNull() }
                ?.takeIf { it != CourseTextMode.NAME_TEACHER_ROOM }   // 老设置自动降级
                ?: CourseTextMode.NAME_ROOM,
            density = p[KEY_DENSITY]?.let { runCatching { GridDensity.valueOf(it) }.getOrNull() }
                ?: GridDensity.STANDARD,
            liveOutlineEnabled = p[KEY_LIVE_OUTLINE] ?: true,
            liveOutlineWidth = p[KEY_LIVE_OUTLINE_WIDTH] ?: 2,
            nextClassRingEnabled = p[KEY_NEXT_RING] ?: true,
            nextClassRingLeadMinutes = p[KEY_NEXT_RING_LEAD] ?: 30,
            nextClassRingColor = p[KEY_NEXT_RING_COLOR]
                ?.let { runCatching { NextClassRingColor.valueOf(it) }.getOrNull() }
                ?: NextClassRingColor.GREEN,
            colorMode = p[KEY_COLOR_MODE]?.let { runCatching { CourseColorMode.valueOf(it) }.getOrNull() }
                ?: CourseColorMode.COLORFUL,
            nestedDisplayModeDefault = p[KEY_NESTED_MODE]?.let {
                runCatching { com.palmzzu.app.domain.NestedDisplayMode.valueOf(it) }.getOrNull()
            },
            enrollmentYearOverride = p[KEY_ENROLL_YEAR]?.takeIf { it > 0 },
            backgroundPath = p[KEY_BG_PATH],
            backgroundOpacity = p[KEY_BG_OPACITY] ?: 0.7f,
            backgroundBlur = p[KEY_BG_BLUR] ?: 6f,
            backgroundScrim = p[KEY_BG_SCRIM] ?: 0.4f,
            wallpaperNavBar = p[KEY_BG_NAVBAR] ?: true,
            energyPricePerKwh = p[KEY_ENERGY_PRICE] ?: 0.568f,
            backgroundVersion = p[KEY_BG_VERSION] ?: 0,
            themePreset = p[KEY_THEME_PRESET]?.let { runCatching { ThemePreset.valueOf(it) }.getOrNull() }
                ?: ThemePreset.DYNAMIC,
            appTheme = resolveStoredTheme(
                stored = p[KEY_APP_THEME],
                legacyThemeStyle = p[KEY_THEME_STYLE],
            ),
            darkMode = p[KEY_DARK_MODE]?.let { runCatching { DarkMode.valueOf(it) }.getOrNull() }
                ?: DarkMode.SYSTEM,
            darkContrast = p[KEY_DARK_CONTRAST]?.let { runCatching { DarkContrast.valueOf(it) }.getOrNull() }
                ?: DarkContrast.STANDARD,
            darkTinted = p[KEY_DARK_TINTED] ?: false,
            // 老用户的 DataStore 里没有这个键 → 默认 true，不需要迁移
            showDescriptions = p[KEY_SHOW_DESCRIPTIONS] ?: true,
            dockThirdSlot = resolveDockThirdSlot(
                stored = p[KEY_DOCK_THIRD_SLOT],
                legacyShowFocusInDock = p[KEY_SHOW_FOCUS_IN_DOCK],
            ),
            dockPickupEnabled = p[KEY_DOCK_PICKUP_ENABLED] ?: false,
            classReminderEnabled = p[KEY_CLASS_REMINDER_ENABLED] ?: false,
            classReminderLeadMinutes = p[KEY_CLASS_REMINDER_LEAD]?.takeIf { it in 1..60 } ?: 15,
            classReminderLateMinutes = p[KEY_CLASS_REMINDER_LATE]?.takeIf { it in 0..60 } ?: 5,
            xuexitongNotifyEnabled = p[KEY_XUEXITONG_NOTIFY_ENABLED] ?: true,
            widgetTimeAsPeriod = p[KEY_WIDGET_TIME_AS_PERIOD] ?: false,
            widgetRowMode = p[KEY_WIDGET_ROW_MODE]?.takeIf { it.isNotBlank() } ?: "auto",
            widgetShowPlace = p[KEY_WIDGET_SHOW_PLACE] ?: true,
            widgetShowTime = p[KEY_WIDGET_SHOW_TIME] ?: true,
            widgetWeekShowPlace = p[KEY_WIDGET_WEEK_SHOW_PLACE] ?: true,
            widgetWeekShowTime = p[KEY_WIDGET_WEEK_SHOW_TIME] ?: true,
            widgetWeekendStrip = p[KEY_WIDGET_WEEKEND_STRIP] ?: true,
            widgetFontTier = p[KEY_WIDGET_FONT_TIER]?.takeIf { it.isNotBlank() } ?: WidgetStyleDefaults.COMPACT_TIER_AUTO,
            widgetHeaderStyle = p[KEY_WIDGET_HEADER_STYLE]?.takeIf { it.isNotBlank() } ?: WidgetStyleDefaults.HEADER_CLASSIC,
            widgetTwoDayStyle = p[KEY_WIDGET_TWO_DAY_STYLE]?.takeIf { it.isNotBlank() } ?: "auto",
            lightRoomLabel = p[KEY_LIGHT_ROOM_LABEL]?.takeIf { it.isNotBlank() },
            acRoomLabel = p[KEY_AC_ROOM_LABEL]?.takeIf { it.isNotBlank() },
            homeworkPlatform = p[KEY_HOMEWORK_PLATFORM]?.takeIf { it.isNotBlank() } ?: "CHAOXING",
            appBackgroundEnabled = p[KEY_APP_BG_ENABLED] ?: true,
            appBackgroundTone = p[KEY_APP_BG_TONE]?.takeIf { it.isNotBlank() } ?: "LIGHT",
            cardAlpha = p[KEY_CARD_ALPHA] ?: 0.88f,
            appBgOpacity = p[KEY_APP_BG_OPACITY] ?: 0.7f,
            appBgBlur = p[KEY_APP_BG_BLUR] ?: 0f,
            appBgScrim = p[KEY_APP_BG_SCRIM] ?: 0.35f,
            liushuiFontScale = p[KEY_LIUSHUI_FONT] ?: 1f,
            liushuiLightTone = p[KEY_LIUSHUI_LIGHT]?.takeIf { it.isNotBlank() } ?: "AUTO",
            liushuiDarkTone = p[KEY_LIUSHUI_DARK]?.takeIf { it.isNotBlank() } ?: "AUTO",
            appBackgroundPath = p[KEY_APP_BG_PATH]?.takeIf { it.isNotBlank() },
            appBackgroundVersion = p[KEY_APP_BG_VERSION] ?: 0,
            updateMutedVersion = p[KEY_UPDATE_MUTED]?.takeIf { it.isNotBlank() },
            autoUpdateCheck = p[KEY_UPDATE_AUTO_CHECK] ?: true,
            updateLastCheckMs = p[KEY_UPDATE_LAST_CHECK] ?: 0L,
            todayModuleOrder = p[KEY_TODAY_MODULE_ORDER]?.split(',')?.filter { it.isNotBlank() } ?: emptyList(),
            todayModulesHidden = p[KEY_TODAY_MODULES_HIDDEN]?.split(',')?.filter { it.isNotBlank() }?.toSet()
                ?: emptySet(),
            liushuiDailyLimitCents = p[KEY_LIUSHUI_DAILY_LIMIT] ?: 0L,
            liushuiWeeklyLimitCents = p[KEY_LIUSHUI_WEEKLY_LIMIT] ?: 0L,
            liushuiMonthlyLimitCents = p[KEY_LIUSHUI_MONTHLY_LIMIT] ?: 0L,
            classNavPoints = p[KEY_CLASS_NAV_POINTS]
                ?.takeIf { it.isNotBlank() }
                ?.let { raw ->
                    runCatching {
                        Json.decodeFromString<Map<String, com.palmzzu.app.domain.NavPoint>>(raw)
                    }.getOrNull()
                }
                ?: emptyMap(),
            todoDateFormat = p[KEY_TODO_DATE_FORMAT]
                ?.let { runCatching { TodoDateFormat.valueOf(it) }.getOrNull() }
                ?: TodoDateFormat.YEAR_MONTH_DAY,
            todoNowLimit = (p[KEY_TODO_NOW_LIMIT] ?: 3).coerceIn(1, 6),
            todoDefaultRemind = p[KEY_TODO_DEFAULT_REMIND] ?: false,
            todoDefaultRepeat = p[KEY_TODO_DEFAULT_REPEAT]
                ?.let { runCatching { TodoRepeat.valueOf(it) }.getOrNull() }
                ?: TodoRepeat.NONE,
        )
    }

    /** 「不再提醒」该版本的红点；传 null 清掉全部屏蔽（给设置里未来可能的"重新开启提醒"用） */
    suspend fun setUpdateMutedVersion(v: String?) =
        store.edit { p -> p[KEY_UPDATE_MUTED] = v.orEmpty() }

    suspend fun setAppBackgroundEnabled(v: Boolean) = store.edit { it[KEY_APP_BG_ENABLED] = v }

    suspend fun setCardAlpha(v: Float) = store.edit { it[KEY_CARD_ALPHA] = v }

    suspend fun setAppBgOpacity(v: Float) = store.edit { it[KEY_APP_BG_OPACITY] = v }

    suspend fun setAppBgBlur(v: Float) = store.edit { it[KEY_APP_BG_BLUR] = v }

    suspend fun setAppBgScrim(v: Float) = store.edit { it[KEY_APP_BG_SCRIM] = v }

    suspend fun setLiushuiFontScale(v: Float) = store.edit { it[KEY_LIUSHUI_FONT] = v }

    suspend fun setLiushuiTone(light: Boolean, tone: String) = store.edit {
        if (light) it[KEY_LIUSHUI_LIGHT] = tone else it[KEY_LIUSHUI_DARK] = tone
    }

    /** 内置背景明暗：AUTO / LIGHT / DARK */
    suspend fun setAppBackgroundTone(tone: String) =
        store.edit { it[KEY_APP_BG_TONE] = tone }

    /** path 为 null = 回到内置背景；换图后自增版本号让缓存失效 */
    suspend fun setAppBackground(path: String?) = store.edit {
        it[KEY_APP_BG_PATH] = path.orEmpty()
        it[KEY_APP_BG_VERSION] = (it[KEY_APP_BG_VERSION] ?: 0) + 1
    }

    /** 记住作业系统上次用的平台：默认作业页按平台存，重启后要回到同一个 */
    suspend fun setHomeworkPlatform(name: String) = store.edit { it[KEY_HOMEWORK_PLATFORM] = name }

    /** 启动时自动检测更新：关掉后不再开屏请求，但手动入口仍能查 */
    suspend fun setAutoUpdateCheck(v: Boolean) = store.edit { it[KEY_UPDATE_AUTO_CHECK] = v }

    /** 记下「成功检查过更新」的时间；只由 UpdateCenter 在拿到远端结果后调用 */
    suspend fun setUpdateLastCheckMs(v: Long) = store.edit { it[KEY_UPDATE_LAST_CHECK] = v }

    suspend fun setShowWeekend(v: Boolean) = store.edit { it[KEY_SHOW_WEEKEND] = v }
    suspend fun setExamSyncEnabled(v: Boolean) = store.edit { it[KEY_EXAM_SYNC] = v }
    suspend fun setBlockBorder(v: BlockBorder) = store.edit { it[KEY_BLOCK_BORDER] = v.name }
    suspend fun setCourseTextMode(v: CourseTextMode) = store.edit { it[KEY_TEXT_MODE] = v.name }
    suspend fun setDensity(v: GridDensity) = store.edit { it[KEY_DENSITY] = v.name }

    /** 课内安排的全局默认显示方式；null = 恢复默认（课程 + 安排） */
    suspend fun setNestedDisplayModeDefault(v: com.palmzzu.app.domain.NestedDisplayMode?) = store.edit {
        if (v == null) it.remove(KEY_NESTED_MODE) else it[KEY_NESTED_MODE] = v.name
    }
    suspend fun setLiveOutline(v: Boolean) = store.edit { it[KEY_LIVE_OUTLINE] = v }
    suspend fun setLiveOutlineWidth(v: Int) = store.edit { it[KEY_LIVE_OUTLINE_WIDTH] = v }
    suspend fun setNextClassRingEnabled(v: Boolean) = store.edit { it[KEY_NEXT_RING] = v }
    suspend fun setNextClassRingLead(v: Int) = store.edit { it[KEY_NEXT_RING_LEAD] = v }
    suspend fun setNextClassRingColor(v: NextClassRingColor) =
        store.edit { it[KEY_NEXT_RING_COLOR] = v.name }
    suspend fun setColorMode(v: CourseColorMode) = store.edit { it[KEY_COLOR_MODE] = v.name }
    suspend fun setEnrollmentYear(v: Int?) = store.edit {
        if (v == null) it.remove(KEY_ENROLL_YEAR) else it[KEY_ENROLL_YEAR] = v
    }

    /** 换背景图：路径 + 版本号一起写 */
    suspend fun setBackground(path: String) = store.edit { p ->
        p[KEY_BG_PATH] = path
        p[KEY_BG_VERSION] = (p[KEY_BG_VERSION] ?: 0) + 1
    }

    suspend fun setBackgroundOpacity(v: Float) = store.edit { p ->
        p[KEY_BG_OPACITY] = v.coerceIn(0.15f, 0.95f)
    }

    suspend fun setBackgroundBlur(v: Float) = store.edit { p ->
        p[KEY_BG_BLUR] = v.coerceIn(0f, 20f)
    }

    suspend fun setBackgroundScrim(v: Float) = store.edit { p ->
        p[KEY_BG_SCRIM] = v.coerceIn(0f, 0.9f)
    }

    suspend fun setWallpaperNavBar(v: Boolean) = store.edit { p -> p[KEY_BG_NAVBAR] = v }

    suspend fun setThemePreset(v: ThemePreset) = store.edit { p -> p[KEY_THEME_PRESET] = v.name }

    /** 写新主题键；旧键 `theme_style` 保持只读不删除，降级回旧版本时仍可用 */
    suspend fun setAppTheme(v: AppTheme) = store.edit { p -> p[KEY_APP_THEME] = v.storageKey }

    /**
     * 绑定/清除一节课教室的导航点。
     *
     * 整张表以 JSON 存在一个键里（条目很少、都是「课程|教室 → 点」的小对象），
     * 读写都走这里，避免每加一门课就多一个偏好键。null = 删除该键。
     */
    suspend fun setClassNavPoint(key: String, point: com.palmzzu.app.domain.NavPoint?) = store.edit { p ->
        val current = p[KEY_CLASS_NAV_POINTS]
            ?.takeIf { it.isNotBlank() }
            ?.let { raw ->
                runCatching {
                    Json.decodeFromString<Map<String, com.palmzzu.app.domain.NavPoint>>(raw)
                }.getOrNull()
            }
            ?: emptyMap()
        val next = if (point == null) current - key else current + (key to point)
        if (next.isEmpty()) {
            p.remove(KEY_CLASS_NAV_POINTS)
        } else {
            p[KEY_CLASS_NAV_POINTS] = Json.encodeToString(next)
        }
    }

    suspend fun setDarkMode(v: DarkMode) = store.edit { p -> p[KEY_DARK_MODE] = v.name }

    suspend fun setDarkContrast(v: DarkContrast) = store.edit { p -> p[KEY_DARK_CONTRAST] = v.name }

    suspend fun setDarkTinted(v: Boolean) = store.edit { p -> p[KEY_DARK_TINTED] = v }

    /** 小组件时间显示为节次；写入后由调用方触发 Widgets.refreshAll */
    suspend fun setWidgetTimeAsPeriod(v: Boolean) = store.edit { p -> p[KEY_WIDGET_TIME_AS_PERIOD] = v }

    /** 「2×2 下一节课」行样式偏好（WidgetStyleDefaults.ROW_MODE_*）；写入后由调用方触发 Widgets.refreshAll */
    suspend fun setWidgetRowMode(v: String) = store.edit { p -> p[KEY_WIDGET_ROW_MODE] = v }

    /** 小组件行内显示地点；写入后由调用方触发 Widgets.refreshAll */
    suspend fun setWidgetShowPlace(v: Boolean) = store.edit { p -> p[KEY_WIDGET_SHOW_PLACE] = v }

    /** 小组件行内显示时间段；写入后由调用方触发 Widgets.refreshAll */
    suspend fun setWidgetShowTime(v: Boolean) = store.edit { p -> p[KEY_WIDGET_SHOW_TIME] = v }

    /** 周课表格子内显示地点；写入后由调用方触发 Widgets.refreshAll */
    suspend fun setWidgetWeekShowPlace(v: Boolean) = store.edit { p -> p[KEY_WIDGET_WEEK_SHOW_PLACE] = v }

    /** 周课表格子内显示开始时刻；写入后由调用方触发 Widgets.refreshAll */
    suspend fun setWidgetWeekShowTime(v: Boolean) = store.edit { p -> p[KEY_WIDGET_WEEK_SHOW_TIME] = v }

    /** 周课表周末明细条；写入后由调用方触发 Widgets.refreshAll */
    suspend fun setWidgetWeekendStrip(v: Boolean) = store.edit { p -> p[KEY_WIDGET_WEEKEND_STRIP] = v }

    /** 4×2 今明课表行样式；写入后由调用方触发 Widgets.refreshAll */
    suspend fun setWidgetTwoDayStyle(v: String) = store.edit { p -> p[KEY_WIDGET_TWO_DAY_STYLE] = v }

    /** 2×2 字号档；写入后由调用方触发 Widgets.refreshAll */
    suspend fun setWidgetFontTier(v: String) = store.edit { p -> p[KEY_WIDGET_FONT_TIER] = v }

    /** 2×2 表头样式；写入后由调用方触发 Widgets.refreshAll */
    suspend fun setWidgetHeaderStyle(v: String) = store.edit { p -> p[KEY_WIDGET_HEADER_STYLE] = v }

    /** 「更多 → 界面 → 显示描述」；写入后 AppNav 根部的 CompositionLocal 立刻全树重组 */
    suspend fun setShowDescriptions(v: Boolean) = store.edit { p -> p[KEY_SHOW_DESCRIPTIONS] = v }

    suspend fun setDockThirdSlot(v: DockThirdSlot) = store.edit { p -> p[KEY_DOCK_THIRD_SLOT] = v.name }

    suspend fun setDockPickupEnabled(v: Boolean) = store.edit { p -> p[KEY_DOCK_PICKUP_ENABLED] = v }

    /** 流水消费额度（分）；0 = 关闭该周期的警示。 */
    suspend fun setLiuShuiLimit(period: String, cents: Long) = store.edit { p ->
        when (period) {
            "day" -> p[KEY_LIUSHUI_DAILY_LIMIT] = cents.coerceAtLeast(0)
            "week" -> p[KEY_LIUSHUI_WEEKLY_LIMIT] = cents.coerceAtLeast(0)
            else -> p[KEY_LIUSHUI_MONTHLY_LIMIT] = cents.coerceAtLeast(0)
        }
    }

    suspend fun setClassReminderEnabled(v: Boolean) = store.edit { p -> p[KEY_CLASS_REMINDER_ENABLED] = v }

    suspend fun setXuexitongNotifyEnabled(v: Boolean) = store.edit { p -> p[KEY_XUEXITONG_NOTIFY_ENABLED] = v }

    suspend fun setClassReminderLeadMinutes(v: Int) = store.edit { p ->
        p[KEY_CLASS_REMINDER_LEAD] = v.coerceIn(1, 60)
    }

    suspend fun setClassReminderLateMinutes(v: Int) = store.edit { p ->
        p[KEY_CLASS_REMINDER_LATE] = v.coerceIn(0, 60)
    }

    /**
     * 课程提醒的「已提醒去重键」（课程唯一键 + 开始时间戳）。
     *
     * 不进 [UiPrefs]：它每次触发都会变，进 data class 会让全 App 无谓重组。
     * 闹钟触发后写一次，重排程时跳过已提醒过的那一节，避免同一节课被反复弹。
     */
    suspend fun classReminderLastKey(): String? = store.data.first()[KEY_CLASS_REMINDER_LAST_KEY]

    suspend fun setClassReminderLastKey(v: String) = store.edit { p ->
        p[KEY_CLASS_REMINDER_LAST_KEY] = v
    }

    /** 首页模块自定义（issue #19）：显示顺序 + 隐藏集合一起写 */
    suspend fun setTodayModules(order: List<String>, hidden: Set<String>) = store.edit { p ->
        p[KEY_TODAY_MODULE_ORDER] = order.joinToString(",")
        p[KEY_TODAY_MODULES_HIDDEN] = hidden.joinToString(",")
    }

    /** 任务设置：只存偏好，不改任何已保存任务的字段。 */
    suspend fun setTodoDateFormat(v: TodoDateFormat) = store.edit { p ->
        p[KEY_TODO_DATE_FORMAT] = v.name
    }

    suspend fun setTodoNowLimit(v: Int) = store.edit { p ->
        p[KEY_TODO_NOW_LIMIT] = v.coerceIn(1, 6)
    }

    suspend fun setTodoDefaultRemind(v: Boolean) = store.edit { p ->
        p[KEY_TODO_DEFAULT_REMIND] = v
    }

    suspend fun setTodoDefaultRepeat(v: TodoRepeat) = store.edit { p ->
        p[KEY_TODO_DEFAULT_REPEAT] = v.name
    }

    /**
     * 写**其中一路**的房间可读名。
     *
     * 只传要改的那一路 —— 另一路的房间名必须原样留着：
     * 两路可以是不同房间（见 [UiPrefs.lightRoomLabel] 的说明），
     * 一起覆盖就是"查了别的房间却显示自己的寝室名"那个 bug。
     * [light]/[ac] 传空串表示清掉（界面会退回按房间 ID 反查）。
     */
    suspend fun setRoomLabels(light: String? = null, ac: String? = null) = store.edit { p ->
        if (light != null) {
            if (light.isBlank()) p.remove(KEY_LIGHT_ROOM_LABEL) else p[KEY_LIGHT_ROOM_LABEL] = light
        }
        if (ac != null) {
            if (ac.isBlank()) p.remove(KEY_AC_ROOM_LABEL) else p[KEY_AC_ROOM_LABEL] = ac
        }
    }

    suspend fun setEnergyPricePerKwh(v: Float) = store.edit { p ->
        p[KEY_ENERGY_PRICE] = v.coerceIn(0.1f, 5f)
    }

    // ── 教学周参数（按学期分开存）──────────────────────────────────────

    /**
     * 读某个学期的周次参数。
     *
     * 为什么按学期存：不同学期开学日期不同；而且用户"手改过"这件事必须跟着学期走，
     * 否则新学期会被上学期的旧值粘住。
     */
    suspend fun weekSettings(semesterId: Int): WeekSettings {
        val p = store.data.first()
        return WeekSettings(
            weekOneStart = p[weekOneKey(semesterId)]?.let { LocalDate.ofEpochDay(it) },
            startDay = p[weekStartDayKey(semesterId)]
                ?.let { v -> runCatching { WeekStartDay.valueOf(v) }.getOrNull() }
                ?: WeekStartDay.MONDAY,
            totalWeeks = p[weekTotalKey(semesterId)]?.takeIf { it in 1..30 },
            confirmed = p[weekConfirmedKey(semesterId)] ?: false,
            source = p[weekSourceKey(semesterId)]
                ?.let { v -> runCatching { WeekSource.valueOf(v) }.getOrNull() }
                ?: WeekSource.INFERRED,
        )
    }

    suspend fun saveWeekSettings(semesterId: Int, s: WeekSettings) = store.edit { p ->
        if (s.weekOneStart != null) {
            p[weekOneKey(semesterId)] = s.weekOneStart.toEpochDay()
        } else {
            p.remove(weekOneKey(semesterId))
        }
        p[weekStartDayKey(semesterId)] = s.startDay.name
        if (s.totalWeeks != null) {
            p[weekTotalKey(semesterId)] = s.totalWeeks
        } else {
            p.remove(weekTotalKey(semesterId))
        }
        p[weekConfirmedKey(semesterId)] = s.confirmed
        p[weekSourceKey(semesterId)] = s.source.name
    }

    /**
     * 一次性清理 0.31.6 及以前那枚"自动推断"的研究生锚点。
     *
     * 那枚锚点是用课表内容反推出来的，实测存在 +1 周的错误（第 7 周被算成第 8 周）；
     * 如果不清理，它会被新逻辑当成"用户已确认"，错误就永远留着。
     */
    suspend fun migrateLegacyWeekAnchor() {
        val p = store.data.first()
        if (p[KEY_WEEK_SETTINGS_MIGRATED] == true) return
        store.edit { e ->
            e.remove(KEY_GMS_WEEK_ONE)
            e.remove(KEY_GMS_ANCHOR_TERM)
            e[KEY_WEEK_SETTINGS_MIGRATED] = true
        }
    }

    /** 清掉某学期的周次参数（「重置为自动值」用）：下次进入按「教务校历 → 推断」重填 */
    suspend fun clearWeekSettings(semesterId: Int) = store.edit { p ->
        p.remove(weekOneKey(semesterId))
        p.remove(weekStartDayKey(semesterId))
        p.remove(weekTotalKey(semesterId))
        p.remove(weekConfirmedKey(semesterId))
        p.remove(weekSourceKey(semesterId))
    }

    /** 恢复默认壁纸：清掉图片和所有调节项，版本号照旧 +1（缓存一样要失效） */
    suspend fun clearBackground() = store.edit { p ->
        p.remove(KEY_BG_PATH)
        p.remove(KEY_BG_OPACITY)
        p.remove(KEY_BG_BLUR)
        p.remove(KEY_BG_SCRIM)
        p[KEY_BG_VERSION] = (p[KEY_BG_VERSION] ?: 0) + 1
    }

    private companion object {
        val KEY_SHOW_WEEKEND = booleanPreferencesKey("show_weekend")
        /** 考试同步开关（默认关；关闭时同时清除考试缓存） */
        val KEY_EXAM_SYNC = booleanPreferencesKey("exam_sync_enabled")
        val KEY_BLOCK_BORDER = stringPreferencesKey("block_border")
        val KEY_TEXT_MODE = stringPreferencesKey("course_text_mode")
        val KEY_DENSITY = stringPreferencesKey("grid_density")
        /** 课内安排的全局默认显示方式（单格覆盖存在 display_overrides，优先级更高） */
        val KEY_NESTED_MODE = stringPreferencesKey("nested_display_mode_default")
        val KEY_LIVE_OUTLINE = booleanPreferencesKey("live_outline")
        val KEY_LIVE_OUTLINE_WIDTH = intPreferencesKey("live_outline_width")

        /** 次节课光圈：开关 / 提前分钟 / 颜色档（枚举名） */
        val KEY_NEXT_RING = booleanPreferencesKey("next_class_ring")
        val KEY_NEXT_RING_LEAD = intPreferencesKey("next_class_ring_lead")
        val KEY_NEXT_RING_COLOR = stringPreferencesKey("next_class_ring_color")
        val KEY_COLOR_MODE = stringPreferencesKey("color_mode")
        val KEY_ENROLL_YEAR = intPreferencesKey("enrollment_year")
        val KEY_BG_PATH = stringPreferencesKey("grid_bg_path")
        val KEY_BG_OPACITY = floatPreferencesKey("grid_bg_opacity")
        val KEY_BG_BLUR = floatPreferencesKey("grid_bg_blur")
        val KEY_BG_SCRIM = floatPreferencesKey("grid_bg_scrim")
        val KEY_BG_NAVBAR = booleanPreferencesKey("grid_bg_navbar")
        val KEY_ENERGY_PRICE = floatPreferencesKey("energy_price_per_kwh")
        val KEY_BG_VERSION = intPreferencesKey("grid_bg_version")
        val KEY_THEME_PRESET = stringPreferencesKey("theme_preset")
        /** 旧二元主题键（DEFAULT / LAMP）：只读兼容，新写入走 app_theme */
        val KEY_THEME_STYLE = stringPreferencesKey("theme_style")
        /** 新三主题键（AppTheme.storageKey） */
        val KEY_APP_THEME = stringPreferencesKey("app_theme")
        val KEY_DARK_MODE = stringPreferencesKey("dark_mode")
        val KEY_DARK_CONTRAST = stringPreferencesKey("dark_contrast")
        val KEY_DARK_TINTED = booleanPreferencesKey("dark_tinted")
        val KEY_WIDGET_TIME_AS_PERIOD = booleanPreferencesKey("widget_time_as_period")
        val KEY_WIDGET_ROW_MODE = stringPreferencesKey("widget_row_mode")
        val KEY_WIDGET_SHOW_PLACE = booleanPreferencesKey("widget_show_place")
        val KEY_WIDGET_SHOW_TIME = booleanPreferencesKey("widget_show_time")
        val KEY_WIDGET_WEEK_SHOW_PLACE = booleanPreferencesKey("widget_week_show_place")
        val KEY_WIDGET_WEEK_SHOW_TIME = booleanPreferencesKey("widget_week_show_time")
        val KEY_WIDGET_WEEKEND_STRIP = booleanPreferencesKey("widget_weekend_strip")
        val KEY_WIDGET_TWO_DAY_STYLE = stringPreferencesKey("widget_two_day_style")
        val KEY_WIDGET_FONT_TIER = stringPreferencesKey("widget_font_tier")
        val KEY_WIDGET_HEADER_STYLE = stringPreferencesKey("widget_header_style")
        val KEY_SHOW_DESCRIPTIONS = booleanPreferencesKey("show_descriptions")

        /** 底栏第三格三态（DockThirdSlot.name） */
        val KEY_DOCK_THIRD_SLOT = stringPreferencesKey("dock_third_slot")

        /** 底部导航栏「快递」tab 开关（默认 false） */
        val KEY_DOCK_PICKUP_ENABLED = booleanPreferencesKey("dock_pickup_enabled")

        /**
         * 0.36.x 的旧布尔键：**只读**，用于映射到 [DockThirdSlot]。
         * 不清除、不写回 —— 用户退回旧版本时偏好仍然有效。
         */
        val KEY_SHOW_FOCUS_IN_DOCK = booleanPreferencesKey("show_focus_in_dock")
        val KEY_CLASS_REMINDER_ENABLED = booleanPreferencesKey("class_reminder_enabled")
        val KEY_CLASS_REMINDER_LEAD = intPreferencesKey("class_reminder_lead_minutes")
        val KEY_CLASS_REMINDER_LATE = intPreferencesKey("class_reminder_late_minutes")
        val KEY_CLASS_REMINDER_LAST_KEY = stringPreferencesKey("class_reminder_last_key")
        val KEY_XUEXITONG_NOTIFY_ENABLED = booleanPreferencesKey("xuexitong_notify_enabled")

        /** 旧的单槽位房间名（历史遗留）：已不再读写，留着只是没去动老用户的存储 */
        val KEY_LIGHT_ROOM_LABEL = stringPreferencesKey("light_room_label")
        val KEY_AC_ROOM_LABEL = stringPreferencesKey("ac_room_label")
        val KEY_HOMEWORK_PLATFORM = stringPreferencesKey("homework_platform")
        val KEY_APP_BG_ENABLED =
            androidx.datastore.preferences.core.booleanPreferencesKey("app_bg_enabled")
        val KEY_APP_BG_PATH = stringPreferencesKey("app_bg_path")
        val KEY_APP_BG_TONE = stringPreferencesKey("app_bg_tone")
        val KEY_CARD_ALPHA =
            androidx.datastore.preferences.core.floatPreferencesKey("card_alpha")
        val KEY_APP_BG_OPACITY =
            androidx.datastore.preferences.core.floatPreferencesKey("app_bg_opacity")
        val KEY_APP_BG_BLUR =
            androidx.datastore.preferences.core.floatPreferencesKey("app_bg_blur")
        val KEY_APP_BG_SCRIM =
            androidx.datastore.preferences.core.floatPreferencesKey("app_bg_scrim")
        val KEY_LIUSHUI_FONT =
            androidx.datastore.preferences.core.floatPreferencesKey("liushui_font_scale")
        val KEY_LIUSHUI_LIGHT = stringPreferencesKey("liushui_tone_light")
        val KEY_LIUSHUI_DARK = stringPreferencesKey("liushui_tone_dark")
        val KEY_APP_BG_VERSION =
            androidx.datastore.preferences.core.intPreferencesKey("app_bg_version")
        val KEY_UPDATE_MUTED = stringPreferencesKey("update_muted_version")
        val KEY_UPDATE_AUTO_CHECK =
            androidx.datastore.preferences.core.booleanPreferencesKey("update_auto_check")
        /** 最近一次成功检查更新的毫秒时间戳；0 / 缺失 = 从没查过 */
        val KEY_UPDATE_LAST_CHECK = androidx.datastore.preferences.core.longPreferencesKey("update_last_check_ms")
        val KEY_TODAY_MODULE_ORDER = stringPreferencesKey("today_module_order")
        val KEY_TODAY_MODULES_HIDDEN = stringPreferencesKey("today_modules_hidden")

        /** 任务设置（只影响展示与新建默认值，不改任务数据） */
        val KEY_TODO_DATE_FORMAT = stringPreferencesKey("todo_date_format")
        val KEY_TODO_NOW_LIMIT = intPreferencesKey("todo_now_limit")
        val KEY_TODO_DEFAULT_REMIND = booleanPreferencesKey("todo_default_remind")
        val KEY_TODO_DEFAULT_REPEAT = stringPreferencesKey("todo_default_repeat")

        /** 流水消费额度（分），0 = 未设 */
        val KEY_LIUSHUI_DAILY_LIMIT = androidx.datastore.preferences.core.longPreferencesKey("liushui_daily_limit_cents")
        val KEY_LIUSHUI_WEEKLY_LIMIT = androidx.datastore.preferences.core.longPreferencesKey("liushui_weekly_limit_cents")
        val KEY_LIUSHUI_MONTHLY_LIMIT = androidx.datastore.preferences.core.longPreferencesKey("liushui_monthly_limit_cents")
        val KEY_CLASS_NAV_POINTS = stringPreferencesKey("class_nav_points")

        /** 旧版（0.31.6 及以前）研究生周次锚点：只保留键名用于一次性清理 */
        val KEY_GMS_WEEK_ONE = androidx.datastore.preferences.core.longPreferencesKey("gms_week_one_epoch_day")
        val KEY_GMS_ANCHOR_TERM = stringPreferencesKey("gms_anchor_term")

        /** 一次性迁移标记：老锚点已清理（见 [UiPrefsStore.migrateLegacyWeekAnchor]） */
        val KEY_WEEK_SETTINGS_MIGRATED = booleanPreferencesKey("week_settings_migrated_v1")

        // 教学周参数按学期分开存：键名里带学期 id
        fun weekOneKey(semesterId: Int) = androidx.datastore.preferences.core.longPreferencesKey("week_one_$semesterId")
        fun weekStartDayKey(semesterId: Int) = stringPreferencesKey("week_start_day_$semesterId")
        fun weekTotalKey(semesterId: Int) = intPreferencesKey("week_total_$semesterId")
        fun weekConfirmedKey(semesterId: Int) = booleanPreferencesKey("week_confirmed_$semesterId")
        fun weekSourceKey(semesterId: Int) = stringPreferencesKey("week_source_$semesterId")
    }
}

/**
 * 三主题迁移解析（纯函数，单测覆盖）：
 *  - 新键 `app_theme` 有效（DUI_1_0 / AUI_1_0 / AUI_2_0，或兼容别名）→ 原值；
 *  - 无新键：旧 `theme_style = LAMP` → AUI_2_0；旧 DEFAULT / 无值 / 非法 → AUI_1_0（默认）；
 *  - 新键为非法字符串且无旧键 → AUI_1_0。
 */
internal fun resolveStoredTheme(stored: String?, legacyThemeStyle: String?): AppTheme {
    stored?.let { raw -> AppTheme.fromKey(raw)?.let { return it } }
    return when (legacyThemeStyle) {
        "LAMP" -> AppTheme.AUI_2_0
        else -> AppTheme.AUI_1_0
    }
}

/**
 * 底栏第三格的偏好解析（纯函数，单测直接覆盖）。
 *
 * 旧版本只有一个布尔键 `show_focus_in_dock`：
 * - `false` → 用户明确关掉了记录格 → 映射为 [DockThirdSlot.NONE]；
 * - `true` 或键不存在 → 老用户的默认形态 → 映射为 [DockThirdSlot.FOCUS]。
 *
 * 只在新键缺失时读旧键，从不主动删除或改写它：用户装回旧版本时行为不变。
 */
internal fun resolveDockThirdSlot(stored: String?, legacyShowFocusInDock: Boolean?): DockThirdSlot {
    stored?.let { raw ->
        runCatching { DockThirdSlot.valueOf(raw) }.getOrNull()?.let { return it }
    }
    return if (legacyShowFocusInDock == false) DockThirdSlot.NONE else DockThirdSlot.FOCUS
}

// ── 模型转发（本体在 domain/UiPrefs.kt）────────────────────────────────
// 这些 enum/data class 是 ui 与 data 共享的配置契约，已移到 domain。
// data 侧保留**同名** typealias，既有调用点与单测零改动；
// 新增代码应直接 import com.palmzzu.app.domain.*。
typealias UiPrefs = com.palmzzu.app.domain.UiPrefs
typealias AppTheme = com.palmzzu.app.domain.AppTheme
typealias DockThirdSlot = com.palmzzu.app.domain.DockThirdSlot
typealias CourseTextMode = com.palmzzu.app.domain.CourseTextMode
typealias GridDensity = com.palmzzu.app.domain.GridDensity
typealias CourseColorMode = com.palmzzu.app.domain.CourseColorMode
typealias BlockBorder = com.palmzzu.app.domain.BlockBorder
typealias DarkMode = com.palmzzu.app.domain.DarkMode
typealias DarkContrast = com.palmzzu.app.domain.DarkContrast
typealias ThemePreset = com.palmzzu.app.domain.ThemePreset
