package com.palmzzu.app.domain

import com.palmzzu.app.core.WidgetStyleDefaults
import com.palmzzu.app.domain.todo.TodoRepeat

/*
 * 界面偏好的**数据模型**（纯数据，无 Android 依赖）。
 *
 * 从 data/prefs/UiPrefsStore.kt 里搬出来：这些 enum/data class 是 ui 与 data 共享的
 * 配置契约，ui 要为它 import data.prefs 说明边界没划清。真正碰 DataStore 的
 * UiPrefsStore 仍留在 data 层。
 *
 * data 侧用 typealias 转发，既有调用点（含单测）零改动。
 */
enum class CourseTextMode {
    NAME,
    NAME_ROOM,

    /** 已废弃：早期版本允许在格子里显示老师，现在统一按「课名+地点」处理（读偏好时会自动降级） */
    @Deprecated("课表格子不再显示老师")
    NAME_TEACHER_ROOM,
}

/** 格子密度：影响行高与字号（9sp 太小，标准档提到 11sp） */
enum class GridDensity { COMPACT, STANDARD, COMFORTABLE }

/** 课程配色：多彩（按课程代码取色）/ 单色（统一用主题色） */
enum class CourseColorMode { COLORFUL, SINGLE }

/**
 * 课程块描边。
 *
 * 虚线用于把相邻、颜色接近的课程块分开，避免"连成一片"看不出边界。
 * 这里刻意把原来的「显示网格线」开关合并进来 —— 它本质就是同一种东西的实线形式。
 */
enum class BlockBorder { NONE, SOLID, DASHED }

/** 深浅色：跟随系统 / 始终浅色 / 始终深色 */
enum class DarkMode { SYSTEM, LIGHT, DARK }

/**
 * 深色对比度：标准 / 中 / 高。
 *
 * 对 Material 3 `contrastLevel` 三档的封装（对标 Android 系统设置里的「对比度」）：
 * 同一套深色 scheme 在 0.0 / 0.5 / 1.0 下重算各角色值——高档把文字、容器、边线
 * 整体推亮，专治「深色下整体发灰、糊在一块」。只在深色下生效，浅色不受影响。
 */
enum class DarkContrast { STANDARD, MEDIUM, HIGH }

/** 任务行保存日期的显示格式：默认「年后两位/月/日」，可改为「月/日」。 */
enum class TodoDateFormat { YEAR_MONTH_DAY, MONTH_DAY }

/**
 * 底栏第三格放什么。
 *
 * 记录与资讯雷达都是完整功能，但不必都占底栏：默认保留记录（和 0.36.x 一致），
 * 想看资讯的可以换成资讯雷达，或者都不要（底栏收成三格）。两者不被选中时仍然能
 * 从「更多」进入，所以 [NONE] 不会把任何功能藏死。
 */
enum class DockThirdSlot {
    FOCUS,
    NEWS,
    NONE,
}

/**
 * App 主题（DUI-1.0 / AUI-1.0 / AUI-2.0）。
 *
 * AUI-1.0 是免费默认；DUI-1.0 是可选的棱镜釉光新视觉；AUI-2.0 是旧「掌灯」全量视觉，
 * 仍为赞助者专属（生效处用 [effectiveTheme] 兜底）。
 * 存进 DataStore 用 [storageKey]（枚举名），旧键 `theme_style` 只读兼容。
 */
enum class AppTheme(val storageKey: String) {
    /** 棱镜釉光：可选新 UI，免费 */
    DUI_1_0("DUI_1_0"),
    /** 原版视觉：免费默认 */
    AUI_1_0("AUI_1_0"),
    /** 旧「掌灯」AUI 全量视觉（赞助者专属） */
    AUI_2_0("AUI_2_0");

    companion object {
        /** 兼容旧存储值：旧 DEFAULT → AUI_1_0（仅用于迁移映射），旧 LAMP → AUI_2_0 */
        fun fromLegacy(raw: String?): AppTheme? = when (raw) {
            "DEFAULT" -> AUI_1_0
            "LAMP" -> AUI_2_0
            else -> null
        }

        /** 新键值优先；非法值返回 null，由调用方决定回退规则 */
        fun fromKey(raw: String?): AppTheme? =
            entries.firstOrNull { it.storageKey == raw } ?: fromLegacy(raw)
    }
}

/**
 * 主题生效值：AUI-2.0 仅赞助者可用，其余情况回落免费默认 AUI-1.0。
 * 全 App 统一走这里，避免各页面自己手写赞助判断。
 */
fun effectiveTheme(theme: AppTheme, sponsorActive: Boolean): AppTheme =
    if (theme == AppTheme.AUI_2_0 && !sponsorActive) AppTheme.AUI_1_0 else theme

enum class ThemePreset(val seedArgb: Int?) {
    DYNAMIC(null),
    PURPLE(0xFF6750A4.toInt()),
    BLUE(0xFF1A73E8.toInt()),
    TEAL(0xFF00838F.toInt()),
    GREEN(0xFF2E7D32.toInt()),
    AMBER(0xFFE8710A.toInt()),
    PINK(0xFFD81B60.toInt()),
    GRAPHITE(0xFF546E7A.toInt()),

    /** 赞助者专属「掌灯」：非赞助者不展示入口，到期自动回落到 [DYNAMIC] */
    LAMP(0xFF00696E.toInt()),
}

data class UiPrefs(
    /** 是否显示周六周日（关掉就是只显示工作日 5 列，列宽更宽、字更大） */
    val showWeekend: Boolean = true,
    /**
     * 考试信息同步到课表（默认关）。
     *
     * 开启后复用现有教务登录拉取当前学期考试（无需二次登录），同步节奏与课表一致；
     * 关闭时停同步、隐藏并清除本地考试缓存。研究生暂不支持。
     */
    val examSyncEnabled: Boolean = false,
    val blockBorder: BlockBorder = BlockBorder.DASHED,
    val courseTextMode: CourseTextMode = CourseTextMode.NAME_ROOM,
    val density: GridDensity = GridDensity.STANDARD,
    /** "正在上的课"描边高亮 —— 借鉴 Sked 的 liveCourseOutline */
    val liveOutlineEnabled: Boolean = true,
    val liveOutlineWidth: Int = 2,
    /**
     * 「次节课光圈」：下一节课开始前 N 分钟给它套一圈同款描边，到点后收掉、
     * 改由「正在上的课」描边接管。默认开、提前 30 分钟、浅绿。
     */
    val nextClassRingEnabled: Boolean = true,
    val nextClassRingLeadMinutes: Int = 30,
    val nextClassRingColor: NextClassRingColor = NextClassRingColor.GREEN,
    val colorMode: CourseColorMode = CourseColorMode.COLORFUL,
    /** 手动指定入学年；为空则不过滤（早期版本会从学号推断，已经改掉了） */
    val enrollmentYearOverride: Int? = null,
    /** 自定义课表背景图的文件路径；null = 用默认背景 */
    val backgroundPath: String? = null,
    /** 壁纸浓淡：图片自身的不透明度 */
    val backgroundOpacity: Float = 0.7f,
    /** 壁纸模糊半径（dp），0 = 完全清晰 */
    val backgroundBlur: Float = 6f,
    /**
     * 底色浓度：图片上那层主题底色的强度，越大字越清楚。
     * 和 [backgroundOpacity] 是乘法关系 —— 70% × 40% 大约让照片保留四成强度，
     * 壁纸看得出来、正文也读得清。
     */
    val backgroundScrim: Float = 0.4f,
    /** 课表页的底部导航栏也一起透明（只有课表 tab 生效） */
    val wallpaperNavBar: Boolean = true,
    /**
     * 电价（元/度）。服务端的配置里虽然有个 "Electricity rate" 字段，
     * 但实测值是空的（show=false, value=null），所以只能手填。
     * 默认 0.568 是河南居民合表电价，和学校宿舍电费口径一致。
     */
    val energyPricePerKwh: Float = 0.568f,
    /** 每次换图 +1，用来让内存里的位图缓存失效 */
    val backgroundVersion: Int = 0,
    /** 全应用配色预设（默认跟随系统壁纸动态取色） */
    val themePreset: ThemePreset = ThemePreset.DYNAMIC,
    /** App 主题：默认 AUI-1.0（免费）；DUI-1.0 可选；AUI-2.0 旧掌灯（赞助者专属） */
    val appTheme: AppTheme = AppTheme.AUI_1_0,
    /** 深浅色（默认跟随系统） */
    val darkMode: DarkMode = DarkMode.SYSTEM,
    /** 深色对比度（只在深色下生效，默认标准 = 系统原生观感） */
    val darkContrast: DarkContrast = DarkContrast.STANDARD,
    /**
     * 深色保留颜色（Material 3 Expressive 的 2025 spec）：深色表面带主色色相、
     * 明度整体上抬，不再走近灰的默认深色底。只在深色下生效。
     */
    val darkTinted: Boolean = false,
    /**
     * 「显示描述」（默认开）。关掉后界面只留一行短提示，隐藏原理、例外、错误原因
     * 这类补充信息。空态、错误、数值、状态不属于描述，任何情况下都不受它影响。
     */
    val showDescriptions: Boolean = true,
    /** 底栏第三格：记录 / 资讯雷达 / 不显示（见 [DockThirdSlot]） */
    val dockThirdSlot: DockThirdSlot = DockThirdSlot.FOCUS,
    /** 底部导航栏是否在「流水」与「更多」之间显示「快递」tab（默认关） */
    val dockPickupEnabled: Boolean = false,
    /**
     * 课程提醒：是否在上课前推送通知（默认关 —— 主动开启时才申请通知权限，不打扰新用户）。
     * 只弹普通通知，不响铃/不振屏之外的额外打扰；走系统闹钟做按需唤醒，无常驻服务。
     */
    val classReminderEnabled: Boolean = false,
    /** 课程提醒提前分钟数（默认 15） */
    val classReminderLeadMinutes: Int = 15,
    /** 迟到超过这个分钟数才丢弃（默认 5，0..60）；0 = 课一开始就丢 */
    val classReminderLateMinutes: Int = 5,
    /** 学习通新通知提醒开关（默认开；只影响是否弹系统通知，不影响只读同步与通知页列表） */
    val xuexitongNotifyEnabled: Boolean = true,
    /** 小组件时间显示为节次（「第3-4节」）；false（默认）= 时刻（10:10-11:50） */
    val widgetTimeAsPeriod: Boolean = false,
    /**
     * 课内安排（issue #26）的**全局默认**显示方式。
     *
     * 设置页统一改这里，所有格子默认按它显示；某一格想单独改，长按那块即可
     * （单格选择存在 `display_overrides` 里，优先级高于本项）。null = 用
     * [com.palmzzu.app.domain.NestedDisplayMode.DEFAULT]（课程 + 安排）。
     */
    val nestedDisplayModeDefault: com.palmzzu.app.domain.NestedDisplayMode? = null,
    /**
     * 「2×2 下一节课」行样式偏好：WidgetStyleDefaults.ROW_MODE_*（auto / compact / mini）。
     * auto = 按画布高度走「永不蒸发阶梯」；compact = 强制紧凑三行（放不下自动回退阶梯）；
     * mini = 强制单行。
     */
    val widgetRowMode: String = "auto",
    /** 小组件行内显示地点（2×2 / 4×2 / 周课表通用）；默认开 */
    val widgetShowPlace: Boolean = true,
    /** 小组件行内显示时间段；默认开。关掉后只看得到课名（+地点） */
    val widgetShowTime: Boolean = true,
    /** 周课表（4×5）格子内显示地点；默认开。关掉只影响周课表 */
    val widgetWeekShowPlace: Boolean = true,
    /** 周课表格子内显示开始时刻；默认开 */
    val widgetWeekShowTime: Boolean = true,
    /** 周课表底部的周末明细条（周六/日有课时出现）；默认开 */
    val widgetWeekendStrip: Boolean = true,
    /**
     * 4×2 今明课表行样式：WidgetStyleDefaults.ROW_MODE_*（auto / stacked / mini）。
     * auto = 「地点｜时间」同行（紧凑两行式）；stacked = 课名/地点/时间竖排三行；
     * mini = 课名 + 时间单行。4×2 列宽是 2×2 的一倍多，紧凑三行（小字号）与
     * auto 同形，不单设。
     */
    /**
     * 2×2 下一节的字号档：WidgetStyleDefaults.COMPACT_TIER_AUTO 或档位 label
     * （NEXT_CLASS_COMPACT_TIERS 里的 label：大字14/13/11 / 中字13/12/11 /
     * 标准13/11/11 / 矮盒12/10/10）。auto = 按组件高度从大字档逐级回退；
     * 手动指定 = 强制该档（贴边也给，与行样式强制同哲学）。
     */
    val widgetFontTier: String = WidgetStyleDefaults.COMPACT_TIER_AUTO,
    /** 2×2 表头样式：HEADER_CLASSIC（「今天 · 第 4 周」）或 HEADER_COMPACT（带右侧周几）。 */
    val widgetHeaderStyle: String = WidgetStyleDefaults.HEADER_CLASSIC,
    val widgetTwoDayStyle: String = "auto",
    /**
     * 两个槽位**各自**的房间可读名（如"柳园20号楼 101"）。
     *
     * ⚠️ 为什么要分开存：照明与空调是两套独立表计，**可以是两个不同的房间** ——
     * 换校区试查、或者学校只回了"绑定房间"那一路时就会这样。
     * 以前只有一个 `roomLabel` 给两张卡共用，谁最后保存就覆盖谁：
     * 点一次「从学校账户读取」（只填照明那一路）就会把空调卡下面的房间名也写成照明那间，
     * 看起来像"怎么查都显示我自己寝室"。
     *
     * 留空表示没有可读名，界面会退回用内置房间表按房间 ID 反查，再退回直接显示 ID。
     */
    val lightRoomLabel: String? = null,
    val acRoomLabel: String? = null,
    /**
     * 四个主页面（首页 / 流水 / 作业系统 / 更多）是否显示背景。
     *
     * 背景是**统一**的：只在这里开/关，不给单页单独设置 —— 四个页面共用一张图，
     * 才是"一套皮肤"。课表独立（见 [backgroundPath]）。
     */
    val appBackgroundEnabled: Boolean = true,
    /**
     * 内置背景用浅色版还是深色版：`"AUTO"`（跟随深浅色）/ `"LIGHT"` / `"DARK"`。
     *
     * 深色模式的人也可能更喜欢浅色那张壁纸（反过来也一样），所以给手动开关，
     * 不强制跟主题。**默认浅色版**：两套主题都用同一张，视觉上更统一。
     */
    val appBackgroundTone: String = "LIGHT",
    /**
     * 全局卡片底色不透明度（0.35–1）。
     *
     * 背景图铺上去之后，卡片太实会把图挡得只剩边角；调低能透出纹理，
     * 代价是卡片里文字的对比度会跟着降，所以下限留 0.35。
     */
    val cardAlpha: Float = 0.88f,
    /** 统一背景的壁纸浓淡（图片自身不透明度） */
    val appBgOpacity: Float = 0.7f,
    /** 统一背景的模糊半径（dp，0 = 清晰） */
    val appBgBlur: Float = 0f,
    /** 统一背景上那层主题底色的浓度 */
    val appBgScrim: Float = 0.35f,
    /** 流水明细的字号缩放（1 = 默认） */
    val liushuiFontScale: Float = 1f,
    /** 流水明细在**浅色模式**下的字色：AUTO / STRONG / SOFT */
    val liushuiLightTone: String = "AUTO",
    /** 流水明细在**深色模式**下的字色：AUTO / STRONG / SOFT */
    val liushuiDarkTone: String = "AUTO",
    /** 自定义背景图路径；null = 用内置织纹壁纸（按深浅色与横竖屏自动选） */
    val appBackgroundPath: String? = null,
    /** 换图后自增，让内存里的解码缓存失效 */
    val appBackgroundVersion: Int = 0,
    /**
     * 作业系统上次使用的平台（[com.palmzzu.app.domain.homework.HomeworkPlatform.name]）。
     *
     * 必须记住：默认作业页是**按平台**存的，重启后若回到学习通，
     * 雨课堂的默认页就永远不会被触发。
     */
    val homeworkPlatform: String = "CHAOXING",
    /** 检测更新里被用户「不再提醒」的版本号（如 "0.33.0"）；null = 没屏蔽过任何版本 */
    val updateMutedVersion: String? = null,
    /**
     * 启动时是否自动检测更新（默认开）。
     *
     * 关掉只影响「开屏自动查 + 自动弹提示」；「更多 → 检测更新」里的手动检查不受影响 ——
     * 否则关了开关的人就再也拿不到新版本了。
     */
    val autoUpdateCheck: Boolean = true,
    /**
     * 上一次**成功**检查更新（拿到远端结果）的时间戳（毫秒，0 = 从未查过）。
     *
     * 用途是节流：开屏静默检查每 24 小时最多一次。GitHub 未登录接口只有
     * 60 次/小时/IP，而用户一天可能开十几次 App；
     * 不节流会把配额耗在重复请求上，真出问题时反而查不到。
     * 只记成功：网络失败不写，下次启动会立刻重试。
     */
    val updateLastCheckMs: Long = 0L,
    /**
     * 首页模块的**显示顺序**（模块 id CSV，见 [com.palmzzu.app.ui.today.TodayModules]）。
     * 空 = 默认顺序（用户没自定义过）。用户保存过自定义后写入全量顺序；
     * 将来新增的模块不在表里 → 追加到末尾（默认可见，见 [com.palmzzu.app.ui.today.TodayModules.resolved]）。
     */
    val todayModuleOrder: List<String> = emptyList(),
    /**
     * 首页被**隐藏**的模块 id 集合（issue #19：有同学用不到校园卡）。
     * 时间轴是首页的核心，不在可隐藏之列。
     */
    val todayModulesHidden: Set<String> = emptySet(),
    /**
     * 流水页的消费额度（分）。0 = 没设，不参与红色警示与周期评估。
     *
     * 存在偏好里而不是数据库：它是「界面警示阈值」，不参与账目本身；
     * 换设备、清数据时可以跟着界面设置一起丢，不影响已导入的账单。
     */
    val liushuiDailyLimitCents: Long = 0,
    val liushuiWeeklyLimitCents: Long = 0,
    val liushuiMonthlyLimitCents: Long = 0,
    /**
     * 课程教室的导航点：键 = [com.palmzzu.app.domain.AmapNav.classKey]（课程代码|教室），
     * 值 = 高德坐标。课表长按课程 →「设置教室导航点」写入，导航时读它。
     */
    val classNavPoints: Map<String, com.palmzzu.app.domain.NavPoint> = emptyMap(),
    /** 任务设置：任务行保存日期格式（仅影响保存日期，不影响截止/完成时间） */
    val todoDateFormat: TodoDateFormat = TodoDateFormat.YEAR_MONTH_DAY,
    /** 任务设置：首页与任务页顶部「现在先做」最多显示几件（1..6，默认 3） */
    val todoNowLimit: Int = 3,
    /** 任务设置：新建单条任务时是否预开「到点提醒我」（设了截止时间后生效） */
    val todoDefaultRemind: Boolean = false,
    /** 任务设置：新建单条任务时的默认重复规则 */
    val todoDefaultRepeat: TodoRepeat = TodoRepeat.NONE,
) {
    val dayCount: Int get() = if (showWeekend) 7 else 5

    val cellHeightDp: Int
        get() = when (density) {
            GridDensity.COMPACT -> 48
            GridDensity.STANDARD -> 54
            GridDensity.COMFORTABLE -> 64
        }

    val courseFontSp: Float
        get() = when (density) {
            GridDensity.COMPACT -> 9.5f
            GridDensity.STANDARD -> 11f
            GridDensity.COMFORTABLE -> 12.5f
        }

    val roomFontSp: Float
        get() = when (density) {
            GridDensity.COMPACT -> 8f
            GridDensity.STANDARD -> 9f
            GridDensity.COMFORTABLE -> 10f
        }
}
