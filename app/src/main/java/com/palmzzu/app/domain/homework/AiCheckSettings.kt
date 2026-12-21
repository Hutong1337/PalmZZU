package com.palmzzu.app.domain.homework

/**
 * AI 检查的三种工作模式。
 *
 * 三者在悬浮球点击后走不同链路，但共用同一个悬浮球与同一套视觉：
 *  - [DEFAULT]：现有「检查一下」——自动截题后进入检查页，再由用户上传手稿；
 *  - [SEARCH]：搜题——自动截题后直接在浮层里给解析，不需要手稿；
 *  - [CHOICE]：选择题——自动截题后直接解屏幕上的选择题，只在悬浮球上显示选项字母。
 */
enum class AiCheckMode(
    val label: String,
    val caption: String,
    val description: String,
) {
    DEFAULT(
        label = "默认",
        caption = "检查手稿",
        description = "点悬浮球截取当前题目并打开检查页，你只需要上传手稿，自动给简评或详解。",
    ),
    SEARCH(
        label = "搜题",
        caption = "直接看解析",
        description = "点悬浮球截取当前题目，在下拉浮窗里直接给 AI 解析，不需要上传手稿；关闭自动截取可改为手动框选单题。",
    ),
    CHOICE(
        label = "选择题",
        caption = "框选再答",
        description = "点悬浮球框出一道选择题：自动模式先预框供核对，手动模式自行框选；确认后答案只显示在悬浮球上，不弹窗、不进检查页。",
    );

    companion object {
        val DEFAULT_MODE: AiCheckMode = DEFAULT

        fun fromStored(raw: String?): AiCheckMode =
            entries.firstOrNull { it.name == raw } ?: DEFAULT_MODE
    }
}

/**
 * 搜题浮层「解析完成」后，四角星表层流光的方向样式。
 *
 * 两种光效只有行进方向相反，时长（2.4s 一趟）、亮度（白 50%）、带宽与循环节奏完全一致：
 *  - [FLOW_1]：光效 1 —— 原版观感，从右下角扫向左上角；
 *  - [FLOW_2]：光效 2 —— 镜像方向，从左上角扫向右下角。
 * 流光总开关在 [AiCheckSettings.starSheenEnabled]，关闭后星标静止无流光。
 */
enum class StarSheenStyle(
    val label: String,
    val caption: String,
) {
    FLOW_1(label = "光效 1", caption = "右下 → 左上"),
    FLOW_2(label = "光效 2", caption = "左上 → 右下");

    companion object {
        val DEFAULT_STYLE: StarSheenStyle = FLOW_1

        fun fromStored(raw: String?): StarSheenStyle =
            entries.firstOrNull { it.name == raw } ?: DEFAULT_STYLE
    }
}

/**
 * 「搜题与检查」设置页的持久化内容。
 *
 * [autoCapture] 控制点悬浮球后是否自动截取，对三种模式都生效：
 *  - 开启：默认/搜题自动截题；选择题自动截题并预框供用户核对；
 *  - 关闭：搜题/选择题先打开框选层由用户手动框出单题再解答/解析；默认进入空白检查页自行上传。
 */
data class AiCheckSettings(
    val mode: AiCheckMode = AiCheckMode.DEFAULT,
    val autoCapture: Boolean = true,
    /** 解析强度：默认简评；搜题与默认模式的检查页都以它作为初始值。 */
    val depth: CheckMode = CheckMode.CONCISE,
    /** 解析完成态四角星流光总开关：关闭后星标静止，不播放流光。 */
    val starSheenEnabled: Boolean = true,
    /** 流光方向：光效 1（原版）/ 光效 2（反向）；关闭开关时保留选择，重新开启仍用它。 */
    val starSheenStyle: StarSheenStyle = StarSheenStyle.DEFAULT_STYLE,
) {
    companion object {
        val Default = AiCheckSettings()
    }
}