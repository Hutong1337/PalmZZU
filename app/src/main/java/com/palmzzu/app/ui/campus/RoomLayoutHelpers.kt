package com.palmzzu.app.ui.campus

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.palmzzu.app.domain.Period
import com.palmzzu.app.domain.ROOM_SNAPSHOT_COMPLETE_MIN_ROOMS
import com.palmzzu.app.domain.RoomSnapshotSummary
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter

internal val ROOM_DATE_FMT = DateTimeFormatter.ofPattern("M月d日")

/** 只显示房间号（101 这种），所以列很窄，省下的宽度留给格子 */
internal const val CODE_COL_WIDTH = 58

/** 两节连排分界分隔带的宽度，内嵌一道竖向虚线 */
internal val UNIT_PAIR_GAP = 6.dp

/** 上/下午/晚上分界分隔带的宽度，内嵌一道竖向实线（比连排虚线高一级） */
internal val UNIT_SESSION_GAP = 10.dp

/**
 * 节次分界的两种强度：PAIR = 两节连排（1-2 | 3-4 | …），SESSION = 上/下午/晚上。
 */
internal enum class UnitDivider { PAIR, SESSION }

/** "800 表示 08:00" 存的是 HHmm，先换算成分钟再算时间差 */
internal fun minutesOf(hhmm: Int) = hhmm / 100 * 60 + hhmm % 100

/**
 * 节次列分界从数据推导，不写死"上午 4 + 下午 4 + 晚上 2"：
 * dayPart（MORNING/AFTERNOON/EVENING，来自 /room/system/course-units）相邻变了
 * 就是会话分界；dayPart 缺失（接口没给）时兜底看时间差——课间撑死半小时，
 * 午休/晚饭 ≥ 1 小时。时段分界会重置两两配对的计数，保证 1-2 | 3-4 不会
 * 跨过时段边界（比如上午只有 3 节时，第 3 节独自贴着时段线，而不是被配进
 * 下午）。
 */
internal fun unitDividers(periods: List<Period>): List<UnitDivider?> {
    val marks = MutableList<UnitDivider?>(periods.size) { null }
    var sessionStart = 0
    for (i in 1 until periods.size) {
        val prev = periods[i - 1]
        val curr = periods[i]
        val newSession =
            (prev.dayPart.isNotBlank() && curr.dayPart.isNotBlank() && prev.dayPart != curr.dayPart) ||
                minutesOf(curr.startTime) - minutesOf(prev.endTime) >= 60
        if (newSession) {
            marks[i] = UnitDivider.SESSION
            sessionStart = i
        } else if ((i - sessionStart) % 2 == 0) {
            marks[i] = UnitDivider.PAIR
        }
    }
    return marks
}

/** 时段标签；dayPart 缺失时返回空串，标签行留空即可 */
internal fun dayPartLabel(dayPart: String) = when (dayPart) {
    "MORNING" -> "上午"
    "AFTERNOON" -> "下午"
    "EVENING" -> "晚上"
    else -> ""
}

/** 会话分组（标签, 列数）：相邻节次之间没有 SESSION 分界即归同组 */
internal fun sessionGroups(periods: List<Period>, marks: List<UnitDivider?>): List<Pair<String, Int>> {
    val groups = mutableListOf<Pair<String, Int>>()
    periods.forEachIndexed { index, period ->
        if (index == 0 || marks[index] == UnitDivider.SESSION) {
            groups += dayPartLabel(period.dayPart) to 1
        } else {
            val (label, count) = groups.last()
            groups[groups.lastIndex] = label to count + 1
        }
    }
    return groups
}

/**
 * 该日期的面板展示口径：多校区时取间数最多的一组（单校区场景即唯一一组）。
 * （纯函数，单测见 RoomSnapshotPlanTest。）
 */
internal fun snapshotSummaryFor(
    snapshots: List<RoomSnapshotSummary>,
    date: java.time.LocalDate,
): RoomSnapshotSummary? =
    snapshots.filter { runCatching { java.time.LocalDate.parse(it.date) }.getOrNull() == date }
        .maxByOrNull { it.rooms }

/** "已保存"行的状态文案（纯函数）：完整标抓取日期，残缺标间数，让"部分保存"自己说话 */
internal fun snapshotSavedLabel(rooms: Int, fetchedAt: Long): String {
    // fetchedAt<=0（无行/异常）不带日期，别显示 1970
    val day = if (fetchedAt > 0) {
        runCatching {
            java.time.Instant.ofEpochMilli(fetchedAt)
                .atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                .format(java.time.format.DateTimeFormatter.ofPattern("M-d"))
        }.getOrDefault("")
    } else {
        ""
    }
    val atDay = if (day.isBlank()) "" else " · $day 抓"
    return if (rooms >= ROOM_SNAPSHOT_COMPLETE_MIN_ROOMS) {
        "已保存$atDay"
    } else {
        "已保存部分 · ${rooms}间$atDay"
    }
}

/** 连续相同状态（空闲 / 有课）节次合并成的时间段，供点行明细弹窗展示 */
internal data class RoomSegment(
    val firstUnit: Int,
    val lastUnit: Int,
    val startTime: String,
    val endTime: String,
    val free: Boolean,
    val lastIndex: Int,
) {
    val unitLabel: String
        get() = if (firstUnit == lastUnit) "第${firstUnit}节" else "第${firstUnit}-${lastUnit}节"
}

/** 把逐格 occupied 合并为连续时间段（按 periods 顺序，相邻同状态合并） */
internal fun roomSegments(occupied: List<Boolean>, periods: List<Period>): List<RoomSegment> {
    val out = ArrayList<RoomSegment>()
    periods.forEachIndexed { i, p ->
        val free = occupied.getOrNull(i) == false
        val prev = out.lastOrNull()
        if (prev != null && prev.free == free && prev.lastIndex + 1 == i) {
            out[out.lastIndex] = prev.copy(lastUnit = p.indexNo, endTime = p.endText, lastIndex = i)
        } else {
            out += RoomSegment(p.indexNo, p.indexNo, p.startText, p.endText, free, i)
        }
    }
    return out
}

/** 一行说清今天什么时候能用（弹窗顶部结论） */
internal fun roomFreeSummary(occupied: List<Boolean>, periods: List<Period>): String {
    if (periods.isEmpty()) return "暂无节次时间数据"
    val slots = periods.size
    val relevant = occupied.take(slots) + List(maxOf(0, slots - occupied.size)) { false }
    if (relevant.all { !it }) return "全天无课，所有节次均可用"
    val freeSegs = roomSegments(occupied, periods).filter { it.free }
    if (freeSegs.isEmpty()) return "今日所有节次均有课"
    val text = freeSegs.joinToString("；") { "${it.unitLabel} ${it.startTime}–${it.endTime}" }
    return "空闲时段：$text"
}

/** 滑到接近底部就请求下一页 */
internal fun derivedLoadMore(state: LazyListState) = derivedStateOf {
    val last = state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
    val total = state.layoutInfo.totalItemsCount
    total > 0 && last >= total - 3
}
