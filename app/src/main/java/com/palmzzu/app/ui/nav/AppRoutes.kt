package com.palmzzu.app.ui.nav

/**
 * 导航路由的**唯一来源**。
 *
 * 为什么要单独立一个：桌面小组件点进来时要指定"落到哪一页"（点电量去电费页、点余额去校园卡页），
 * 而那些路由字符串原本是 `AppNav.kt` 里的 private 常量。如果组件那边自己写一遍字面量，
 * 两边迟早会写歪（改名时只改一处、另一处静默失效）。所以放在这里，两边都引它。
 */
object AppRoutes {

    /** 底部导航的 tab（前两格与最后一格固定） */
    const val TODAY = "today"
    const val SCHEDULE = "schedule"
    const val CAMPUS = "campus"

    /**
     * 「流水」分区（底栏第 4 格，在「更多」之前）。
     *
     * 刻意排在可配置的「第三格」**之后**：底栏第三格那套偏好（记录 / 资讯雷达 / 隐藏）
     * 和「更多 → 界面 → 底栏第三格」的文案都是按“第 3 格”写的，流水插在它前面会把位置
     * 整体挤歪、文案也得跟着改；放第 4 格则那套设置原样成立，流水只是多出来的一格。
     *
     * 页面本体暂为占位（本轮只落图标、导航骨架与「校园卡消费」入口迁移），
     * 收支读取、汇总、明细待方案确认后再开发，入口见 LiuShuiScreen。
     */
    const val LIUSHUI = "liushui"

    /**
     * 底栏第三格的两个候选 tab（「更多 → 界面 → 底栏第三格」三选一）。
     *
     * 默认 [FOCUS]；选 [NEWS] 时资讯雷达进底栏；选「隐藏」时两个都不在底栏。
     * 不在底栏时仍可从「更多」进入（见下面的 *_FROM_MORE 路由）。
     */
    const val FOCUS = "focus"
    const val NEWS = "news_radar"

    /**
     * 「更多」里的固定入口：与上面的 tab **共用页面**，但作为普通子页压栈。
     *
     * 为什么不用 tab 路由本身：底栏选中态是按当前路由算的，push 同名 tab 路由会让
     * 底栏亮起第三格（或凭空出现）；用独立路由则底栏保持隐藏，返回直接回到「更多」。
     */
    const val FOCUS_FROM_MORE = "focus_from_more"
    const val NEWS_FROM_MORE = "news_radar_from_more"

    /** 「更多」里的子页（不是 tab，进去之后底部导航栏会隐藏） */
    const val ELECTRICITY = "electricity"
    const val CARD = "campus_card"

    /** 学习通通知页（非 tab 子页；更多 → 校园服务入口 / 新通知通知深链都落这里） */
    const val XUEXITONG = "xuexitong_notices"

    /** 学习通定位签到页（非 tab 子页；入口仅「更多 → 校园服务 → 学习通签到」一处） */
    const val XUEXITONG_SIGN = "xuexitong_sign"

    /**
     * 从通知条目打开学习通任务页：复用作业系统 WebView（`HomeworkScreen(startUrl = …)`），
     * 不新增 Activity。`url` 是 URL 编码后的目标地址；`kind` 是通知附件的 `examOrWork`
     * （`exam` / `work` / 空串），让作业/考试共用网关地址也能在考试任务上停用 AI 辅助。
     */
    const val XUEXITONG_TASK = "xuexitong_task/{url}?kind={kind}"

    /**
     * 调试页（测试数据种子 / 快照还原 / 状态看板）。
     * 入口在「登录状态」页；debug 包默认可见，release 包默认隐藏（该页标题连点 7 次解锁）。
     */
    const val DEBUG = "debug"

    /** 快递取件（非 tab 子页；首页组件卡片与「更多 → 校园服务」入口，通知深链也落这里） */
    const val PICKUP = "pickup"

    /** 快递取件 → 地址本 */
    const val PICKUP_ADDRESSES = "pickup_addresses"

    /** 快递取件 → 平台账号 / 本地提取权限 */
    const val PICKUP_ACCOUNTS = "pickup_accounts"

    /** 快递取件 → 单号查询 */
    const val PICKUP_SEARCH = "pickup_search"

    /**
     * 任务 / 学习目标页（非 tab 子页；首页「现在先做」卡片与「更多 → 学习空间 → 任务」入口）。
     * 通知点「打开看看」会带 `openId` 参数直接定位到对应任务/目标。
     */
    const val TODO = "todo_tasks"
    const val TODO_PATTERN = "todo_tasks?openId={openId}"

    fun todoRoute(taskId: String? = null): String =
        if (taskId.isNullOrBlank()) TODO else "$TODO?openId=$taskId"

    /** 新到包裹通知点击后要定位并高亮的包裹 id（读完即删） */
    const val EXTRA_PICKUP_HIGHLIGHT = "com.palmzzu.app.extra.PICKUP_HIGHLIGHT"

    /**
     * 小组件带过来的路由 extra。
     *
     * MainActivity 读到它之后会**把它从 Intent 里删掉**：不删的话，转屏、切深色模式
     * 这类 Activity 重建会再次执行跳转，用户正看着明细时会被莫名弹回去。
     */
    const val EXTRA_ROUTE = "com.palmzzu.app.extra.ROUTE"
}
