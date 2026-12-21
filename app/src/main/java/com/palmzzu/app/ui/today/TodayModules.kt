package com.palmzzu.app.ui.today

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.EditCalendar
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.components.GlassCard
import com.palmzzu.app.ui.theme.AuiSize
import com.palmzzu.app.ui.theme.AuiSpacing
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * 首页模块的定义与解析（issue #19：模块可隐藏、可调序）。
 *
 * 时间轴（[TODAY_MODULE_TIMELINE]）是首页的核心，**不可隐藏**但可以调序。
 *
 * 图书馆 / 空教室 / 宿舍电量同样固定显示：这几项原先在「更多」里还有一份入口，
 * 那份已经删掉（2026-12-12 精简「更多」），再允许隐藏就等于让用户把功能彻底藏没。
 * 只有「今天的日程」可隐藏 —— 它本来就是空的时候自动不显示的一张卡。
 *
 * 「校园卡消费」不再是首页模块：入口已迁到「流水」分区（余额/今日消费/明细都在那边）。
 */
object TodayModules {

    const val TODAY_MODULE_TIMELINE = "timeline"
    const val TODAY_MODULE_TODO = "todo"
    const val TODAY_MODULE_PICKUP = "pickup"
    const val TODAY_MODULE_SCHEDULE = "customSchedule"
    const val TODAY_MODULE_LIBRARY = "library"
    const val TODAY_MODULE_ROOMS = "rooms"
    const val TODAY_MODULE_ELECTRICITY = "electricity"

    /** 默认顺序（快递取件卡片紧跟时间轴，作为取件码的主入口） */
    val DEFAULT_ORDER = listOf(
        TODAY_MODULE_TIMELINE,
        TODAY_MODULE_TODO,
        TODAY_MODULE_PICKUP,
        TODAY_MODULE_SCHEDULE,
        TODAY_MODULE_LIBRARY,
        TODAY_MODULE_ROOMS,
        TODAY_MODULE_ELECTRICITY,
    )

    /** 展示名（自定义编辑器里用） */
    val LABELS = mapOf(
        TODAY_MODULE_TIMELINE to "今天的时间轴",
        TODAY_MODULE_TODO to "现在先做（没有任务时自动隐藏）",
        TODAY_MODULE_PICKUP to "快递取件",
        TODAY_MODULE_SCHEDULE to "今天的日程（空时自动隐藏）",
        TODAY_MODULE_LIBRARY to "图书馆 · 座位预约",
        TODAY_MODULE_ROOMS to "空教室查询",
        TODAY_MODULE_ELECTRICITY to "宿舍电量",
    )

    /**
     * 可隐藏的模块 —— 只剩「今天的日程」。
     *
     * 其余三项（图书馆 / 空教室 / 电量）锁死可见：它们的第二个入口（「更多」）已移除，
     * 这里再放开隐藏，用户一勾就把功能从 App 里抹掉了。
     */
    val HIDEABLE = setOf(TODAY_MODULE_SCHEDULE, TODAY_MODULE_TODO)

    /**
     * 把用户的自定义（顺序 CSV + 隐藏集合）解析成实际渲染顺序。
     * 规则：① 时间轴恒在最前不可隐藏；② 用户顺序里的未知 id 丢弃；
     * ③ 将来新版本新增的模块（不在用户顺序里）**追加到末尾**——升级不能把新功能藏没。
     */
    fun resolved(userOrder: List<String>, hidden: Set<String>): List<Pair<String, Boolean>> {
        val known = DEFAULT_ORDER.toSet()
        val ordered = (userOrder.filter { it in known } + DEFAULT_ORDER.filter { it !in userOrder })
            .distinct()
            .toMutableList()
        // 时间轴钉在最前：调序时它必须排第一（编辑器里不给它下移按钮）
        ordered.remove(TODAY_MODULE_TIMELINE)
        ordered.add(0, TODAY_MODULE_TIMELINE)
        // 不可隐藏的模块一律强制可见。老用户的隐藏集合里可能还留着 library / rooms /
        // electricity（它们以前能关），只判 `id !in hidden` 会让卡片直接消失、而编辑器里
        // 又没有开关能救回来 —— 所以这里以 HIDEABLE 为准。
        return ordered.map { id -> id to (id !in HIDEABLE || id !in hidden) }
    }
}

/**
 * 「今天的日程」——只列**自己在课表里加的日程**（自定义日程），
 * 不和教务课程混在一起：教务课是学校排的，自定义日程是自己安排的，看的时候心理预期不一样。
 *
 * 点击跳到课表（在那里可以改时间或删掉）。
 */
@Composable
fun TodayCustomScheduleCard(
    entries: List<TimelineEntry>,
    onOpenSchedule: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (entries.isEmpty()) return
    GlassCard(modifier = modifier.fillMaxWidth().clickable(onClick = onOpenSchedule)) {
        Column(
            Modifier.padding(AuiSpacing.Card),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.EditCalendar,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(AuiSize.IconAction),
                )
                Spacer(Modifier.width(8.dp))
                Text("今天的日程", style = AuiType.CardTitle)
                Spacer(Modifier.weight(1f))
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(AuiSize.IconChevron),
                )
            }
            entries.forEach { entry ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Text(
                        text = TodayTimeline.clock(entry.startMin),
                        style = AuiType.Meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(40.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = entry.title,
                            style = AuiType.RowTitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val detail = listOfNotNull(
                            TodayTimeline.clock(entry.endMin).let { "至 $it" },
                            entry.subtitle.takeIf { it.isNotBlank() },
                        ).joinToString(" · ")
                        Text(
                            text = detail,
                            style = AuiType.Meta,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Text(
                text = "这些是你自己在课表里加的日程，点进去可以改时间或删掉。",
                style = AuiType.Micro,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
