package com.palmzzu.app.domain.debug

/**
 * 调试页的测试数据种子目录（纯 Kotlin，无 Android 依赖，可单测）。
 *
 * 场景清单来自 2026-12-18 与用户确认的 4 轮共识：6 个模块共 18 个场景。
 * 真正写存储的逻辑在 `data/repo/DebugRepository.kt`，这里只描述「能点什么」。
 */
enum class DebugModule(val id: String, val title: String, val desc: String) {
    PICKUP("pickup", "快递取件", "写入 pickup_local（包裹列表）"),
    XUEXITONG("xuexitong", "学习通通知", "写入 xuexitong（通知 / 已读 / 归档）"),
    HOME_APPEARANCE("home_appearance", "首页 + 外观", "写入 ui_prefs（深浅色 + 首页模块顺序 / 隐藏）"),
    SCHEDULE("schedule", "课表", "写入独立的「调试学期」，不删真实课表"),
    LIUSHUI("liushui", "流水", "写入 liushui_txns 表"),
    FOCUS("focus", "专注记录", "写入 focus_sessions 表"),
}

/** 一个可注入的调试场景。[id] 与仓库里的 `when` 分支一一对应。 */
data class DebugScenario(
    val id: String,
    val label: String,
    val desc: String,
)

object DebugCatalog {

    const val PICKUP_PENDING_AND_TRANSIT = "pending_transit"
    const val PICKUP_PENDING_ONLY = "pending_only"
    const val PICKUP_EMPTY = "empty"

    const val XXT_UNREAD3 = "unread3"
    const val XXT_ALL_READ = "all_read"
    const val XXT_ARCHIVED1 = "archived1"
    const val XXT_EMPTY = "empty"

    const val HOME_DEFAULT = "default"
    const val HOME_HIDDEN_SOME = "hidden_some"
    const val HOME_DARK = "dark"
    const val HOME_LIGHT = "light"

    const val SCHEDULE_WEEK_WITH_TODAY = "week_with_today"
    const val SCHEDULE_TODAY_FREE = "today_free"
    const val SCHEDULE_EMPTY = "empty"

    const val LIUSHUI_RECENT30 = "recent30"
    const val LIUSHUI_EMPTY = "empty"

    const val FOCUS_HISTORY = "history"
    const val FOCUS_EMPTY = "empty"

    val scenarios: Map<DebugModule, List<DebugScenario>> = mapOf(
        DebugModule.PICKUP to listOf(
            DebugScenario(PICKUP_PENDING_AND_TRANSIT, "待取件 + 在途", "2 件待取件（拼多多 / 淘宝）+ 2 件在途"),
            DebugScenario(PICKUP_PENDING_ONLY, "仅待取件", "2 件待取件，无在途"),
            DebugScenario(PICKUP_EMPTY, "空", "清空包裹列表"),
        ),
        DebugModule.XUEXITONG to listOf(
            DebugScenario(XXT_UNREAD3, "3 条未读", "4 条通知：3 条未读 + 1 条已读（首页图标有红点）"),
            DebugScenario(XXT_ALL_READ, "全部已读", "4 条通知全部已读（无红点）"),
            DebugScenario(XXT_ARCHIVED1, "归档 1 条", "4 条通知：1 条归档，其余已读"),
            DebugScenario(XXT_EMPTY, "空", "清空通知列表"),
        ),
        DebugModule.HOME_APPEARANCE to listOf(
            DebugScenario(HOME_DEFAULT, "默认", "深浅色跟随系统 + 默认模块顺序"),
            DebugScenario(HOME_HIDDEN_SOME, "隐藏若干", "隐藏「今天的日程」并调整模块顺序"),
            DebugScenario(HOME_DARK, "深色", "始终深色 + 默认模块顺序"),
            DebugScenario(HOME_LIGHT, "浅色", "始终浅色 + 默认模块顺序"),
        ),
        DebugModule.SCHEDULE to listOf(
            DebugScenario(SCHEDULE_WEEK_WITH_TODAY, "本周有课（含今日）", "调试学期：本周排课，且今天有课"),
            DebugScenario(SCHEDULE_TODAY_FREE, "今日无课", "调试学期：本周仅周一至周四有课"),
            DebugScenario(SCHEDULE_EMPTY, "空课表", "调试学期：没有任何课"),
        ),
        DebugModule.LIUSHUI to listOf(
            DebugScenario(LIUSHUI_RECENT30, "近 30 天示例", "28 条示例流水（支出 / 收入，多来源）"),
            DebugScenario(LIUSHUI_EMPTY, "空", "清空流水表"),
        ),
        DebugModule.FOCUS to listOf(
            DebugScenario(FOCUS_HISTORY, "有历史", "8 条专注记录（近 7 天）"),
            DebugScenario(FOCUS_EMPTY, "空", "清空专注记录"),
        ),
    )

    fun scenariosOf(module: DebugModule): List<DebugScenario> = scenarios[module].orEmpty()

    fun labelOf(module: DebugModule, scenarioId: String): String =
        scenariosOf(module).firstOrNull { it.id == scenarioId }?.label ?: scenarioId
}

/**
 * 「登录状态」页标题连点 7 次解锁调试入口的纯计数规则。
 *
 * 达到 [REQUIRED_TAPS] 时计数归零并返回 `unlocked = true`；
 * 连点 3 次起给一句剩余次数提示，避免用户不知道点了有没有用。
 */
object DebugTapUnlock {

    const val REQUIRED_TAPS = 7
    const val HINT_AFTER_TAPS = 3

    data class TapResult(val count: Int, val unlocked: Boolean, val hint: String?)

    fun tap(currentCount: Int): TapResult {
        val next = currentCount + 1
        if (next >= REQUIRED_TAPS) return TapResult(count = 0, unlocked = true, hint = null)
        val hint = if (next >= HINT_AFTER_TAPS) "再点 ${REQUIRED_TAPS - next} 次解锁调试入口" else null
        return TapResult(count = next, unlocked = false, hint = hint)
    }
}