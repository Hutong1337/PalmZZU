package com.palmzzu.app.domain

import java.time.LocalTime

/**
 * 「次节课光圈」的颜色档（产品要求四档：浅绿 / 浅红 / 浅蓝 / 明黄）。
 *
 * 值用 ARGB 常量而不是主题色角色：这是用户挑选的**显式颜色**，不该随强调色/动态取色漂移；
 * 四档都取了中等饱和、明暗两套课表块上都能看清的色值（浅色块是粉彩、深色块是低明度）。
 */
enum class NextClassRingColor(val label: String, val argb: Long) {
    GREEN("浅绿", 0xFF3FBF6A),
    RED("浅红", 0xFFE2564C),
    BLUE("浅蓝", 0xFF3E9BE6),
    YELLOW("明黄", 0xFFE9B300),
}

/**
 * 次节课光圈的偏好：开关 / 提前几分钟开始提示 / 颜色。
 *
 * 默认开着、提前 30 分钟、浅绿：装上就有用，又不至于把整张课表点得花花绿绿。
 */
data class NextClassRingPrefs(
    val enabled: Boolean = true,
    val leadMinutes: Int = 30,
    val color: NextClassRingColor = NextClassRingColor.GREEN,
) {
    companion object {
        /** 设置页的三档；不允许自由输入，避免「提前 300 分钟」把整天都点亮 */
        val LEAD_OPTIONS = listOf(60, 30, 10)
    }
}

/**
 * 次节课判定（纯函数，便于单测）。
 *
 * 语义：
 * - 只看**今天**的课（[Session.date] == 今天），调休/跨周也正确；
 * - 只取「还没开始」的课 —— 已经开始的课由「正在上的课」描边接管，
 *   所以这里用 `start.isAfter(now)`，到点那一分钟就把光圈让给当前课；
 * - 在 `now ~ now + leadMinutes` 窗口内，取**最早开始**的那一节。
 *
 * 起止时刻优先取节次表（教务给的真实作息），拿不到再退回 [Session.startTime] 文本；
 * 两者都没有就跳过这节（宁可少画一个圈，也不猜时间）。
 */
object NextClassRing {

    fun startTimeOf(session: Session, periods: List<Period>): LocalTime? {
        val text = periods.firstOrNull { it.indexNo == session.startUnit }?.startText
            ?: session.startTime
        return text?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
    }

    fun upcoming(
        sessions: List<Session>,
        periods: List<Period>,
        todayIso: String,
        now: LocalTime,
        leadMinutes: Int,
    ): Session? {
        if (leadMinutes <= 0) return null
        val deadline = now.plusMinutes(leadMinutes.toLong())
        return sessions.asSequence()
            .filter { it.date == todayIso }
            .mapNotNull { s -> startTimeOf(s, periods)?.let { s to it } }
            .filter { (_, start) -> start.isAfter(now) && !start.isAfter(deadline) }
            .minByOrNull { (_, start) -> start }
            ?.first
    }
}
