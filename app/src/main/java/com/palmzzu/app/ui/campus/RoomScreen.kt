package com.palmzzu.app.ui.campus

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.palmzzu.app.ui.components.AuiChip
import com.palmzzu.app.ui.components.AuiFilterChip
import com.palmzzu.app.ui.components.AuiTopBar
import com.palmzzu.app.ui.components.AuiTopBarAction
import com.palmzzu.app.ui.components.AuiType
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.palmzzu.app.domain.Building
import com.palmzzu.app.domain.Campus
import com.palmzzu.app.domain.Period
import com.palmzzu.app.domain.ROOM_SNAPSHOT_COMPLETE_MIN_ROOMS
import com.palmzzu.app.domain.RoomRow
import com.palmzzu.app.domain.RoomSnapshotSummary
import com.palmzzu.app.ui.components.DescriptionText
import com.palmzzu.app.ui.components.HintText
import com.palmzzu.app.ui.components.RelativeTime
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter


/**
 * 教室占用表。
 *
 * 一行一间教室，一排格子对应各节次：**填色 = 那节有课，空白 = 可以用**。
 * 列之间有两级分界线：两节之间（1-2 | 3-4 | …）一道窄虚线同一节次的判断把
 * "同一次课"圈在一起；上/下午/晚上之间一道更宽的竖向实线切段落（表头顶上
 * 也按组标出时段）。分界从节次表的 dayPart/时间差推导，不写死 4+4+2。
 * 按楼分组、楼内按教室号升序（低楼层自然在前）、不显示楼层标题。
 *
 * 工具栏刻意压到两行：日期（可点开日历）+ 筛选按钮 / 节次筛选 chips。
 * 校区不常换，收进筛选面板了。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RoomScreen(
    onBack: () -> Unit,
    /** 网关认证提示的"去补录密码"入口（已登录老用户没有登出功能，靠它才能到登录表单） */
    onOpenLogin: () -> Unit = {},
    vm: RoomViewModel = viewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var detailRoom by remember { mutableStateOf<RoomRow?>(null) }
    val currentUnit = vm.currentUnitNo()
    // 节次分界（两节连排/时段）从 periods 推导：表头和数据行共用一份，行列不错位
    val unitMarks = remember(state.periods) { unitDividers(state.periods) }

    val shouldLoadMore by remember { derivedLoadMore(listState) }
    LaunchedEffect(shouldLoadMore) { if (shouldLoadMore) vm.loadMore() }

    Scaffold(
        topBar = {
            AuiTopBar(
                title = "教室占用",
                onBack = onBack,
                actions = {
                    if (state.loading) {
                        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        }
                    } else {
                        AuiTopBarAction(
                            icon = Icons.Filled.Refresh,
                            contentDescription = "刷新",
                            onClick = vm::refresh,
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            // ── 第一行：日期（点开日历）+ 筛选 ──────────────────────────
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 顶部紧凑化：翻日键 48→40、图标 24→20（触摸面积保持 40+，省 ~16dp 高度）
                IconButton(onClick = { vm.shiftDate(-1) }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Filled.ChevronLeft, contentDescription = "前一天", Modifier.size(20.dp))
                }
                Row(
                    // weight(fill=false)：空间富余时只占内容宽；紧张时**先收缩这一项**，
                    // 保住后面的「筛选」按钮不被挤成竖排（#11②，大字体机型实测）
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { vm.openDatePicker() }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.CalendarMonth,
                        contentDescription = "选择日期",
                        Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = state.date.format(ROOM_DATE_FMT) +
                            if (state.date == LocalDate.now()) "（今天）" else "",
                        style = AuiType.RowTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { vm.shiftDate(1) }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Filled.ChevronRight, contentDescription = "后一天", Modifier.size(20.dp))
                }
                AuiChip(
                    text = if (state.selectedBuildings.isEmpty()) {
                        "筛选"
                    } else {
                        "筛选·${state.selectedBuildings.size}"
                    },
                    selected = state.selectedBuildings.isNotEmpty(),
                    onClick = vm::openFilter,
                    leading = {
                        Icon(
                            Icons.Filled.FilterList,
                            contentDescription = null,
                            tint = if (state.selectedBuildings.isNotEmpty()) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )
            }

            // ── 第二行：节次筛选（横向可滚）+ 汇总 ──────────────────────
            LazyRow(
                Modifier.fillMaxWidth().padding(start = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                item {
                    AuiFilterChip(
                        text = "全部",
                        selected = state.selectedUnits.isEmpty(),
                        onClick = vm::clearUnits,
                    )
                }
                items(state.periods.map { it.indexNo }) { no ->
                    AuiFilterChip(
                        text = "$no",
                        selected = no in state.selectedUnits,
                        onClick = { vm.toggleUnit(no) },
                    )
                }
                item {
                    TextButton(onClick = vm::selectAllUnits) { Text("整天空") }
                }
            }

            // 顶部紧凑化：汇总与「来自本地快照」提示合并成一行（提示出现时整行可点刷新）。
            // 空教室是"此刻是否有课"的数据，得让人知道这是什么时候抓的，但不值得为它
            // 单开一行（原两行 ~32dp）——提示合进来，时间信息一条不少。
            Text(
                text = buildString {
                    state.notice?.let { append(it).append(" · ") }
                    append("${state.campusName} · ${state.buildingSummary} · ${state.unitSummary} · ")
                    append("显示 ${state.visibleCount} 间")
                    state.lastFetchedAt?.let { append(" · 数据截至 ").append(RelativeTime.timeOfDay(it)) }
                    if (state.notice != null) append(" · 点此刷新")
                },
                style = AuiType.Micro,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (state.notice == null) Modifier else Modifier.clickable { vm.refresh() })
                    .padding(horizontal = 12.dp),
            )

            state.error?.let { message ->
                Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    // 网关认证类错误：给"去补录密码"直达按钮——已登录老用户没有登出功能，
                    // 这是他们走到登录表单、让自动认证拿到密码的唯一路径
                    if (state.errorNeedsRelogin) {
                        TextButton(onClick = onOpenLogin, contentPadding = PaddingValues(horizontal = 4.dp)) {
                            Text("去补录密码（登录一次即可，之后自动恢复）")
                        }
                    }
                }
            }

            // 常驻图例与当前结论：放在表格上方、滚动区之外，进页面第一眼就能看到
            RoomLegendCard(
                selectedUnits = state.selectedUnits,
                unitSummary = state.unitSummary,
                visibleCount = state.visibleCount,
                groups = state.groups,
                periods = state.periods,
                currentUnit = currentUnit,
                isToday = state.date == LocalDate.now(),
            )

            UnitHeaderRow(state.periods, unitMarks, currentUnit)

            LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
                state.groups.forEach { (buildingName, rooms) ->
                    item(key = "b-$buildingName") { BuildingHeader(buildingName, rooms.size) }
                    items(rooms, key = { "r-${it.id}" }) { room ->
                        RoomRowView(
                            room = room,
                            unitMarks = unitMarks,
                            currentUnit = currentUnit,
                            onClick = { detailRoom = room },
                            onLongPress = { vm.openRaw(room) },
                        )
                    }
                }
                if (state.loading || state.loadingMore) {
                    item { LoadingRow() }
                }
                if (state.visibleCount == 0 && !state.loading) {
                    item {
                        Text(
                            text = if (state.selectedUnits.isEmpty()) {
                                "没有数据。可能是所选楼栋/日期没有排课信息。"
                            } else {
                                "${state.unitSummary} 全都空着的教室暂时没找到（试试少选几节，或换一天）。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
                item {
                    Column(Modifier.padding(16.dp)) {
                        HintText("教室借用请走学校流程")
                        DescriptionText(
                            "宽实线 = 上/下午/晚上分界，窄虚线 = 两节连排分界；长按教室号可看接口原始字段" +
                                (if (state.hiddenVirtual > 0) "；虚拟教室（${state.hiddenVirtual}）未显示" else "")
                        )
                    }
                }
            }
        }
    }

    if (state.showFilter) {
        FilterSheet(
            campuses = state.campuses,
            campusId = state.campusId,
            buildings = state.buildings,
            selected = state.selectedBuildings,
            localSnapshots = state.localSnapshots,
            savingDay = state.savingDay,
            saveResult = state.saveResult,
            onSaveDay = vm::saveDay,
            onCampus = vm::setCampus,
            // 只提交楼栋选择；关闭交给弹层按钮先播退场，再通过 onDismiss 清状态。
            onApply = vm::setBuildings,
            onDismiss = vm::closeFilter,
        )
    }

    if (state.showDatePicker) {
        RoomDatePickerDialog(
            initial = state.date,
            range = state.semesterRange,
            onPick = vm::setDate,
            onDismiss = vm::closeDatePicker,
        )
    }

    detailRoom?.let { room ->
        RoomDayDetailDialog(
            room = room,
            dateText = state.date.format(ROOM_DATE_FMT) + if (state.date == LocalDate.now()) "（今天）" else "",
            periods = state.periods,
            onDismiss = { detailRoom = null },
        )
    }

    state.rawRoom?.let { room ->
        RawRoomDialog(room = room, onDismiss = vm::closeRaw)
    }
}

/** 表格上方的常驻图例 + 一句话结论（不随列表滚动，进来第一眼能读懂颜色与下一步操作）。 */
@Composable
private fun RoomLegendCard(
    selectedUnits: Set<Int>,
    unitSummary: String,
    visibleCount: Int,
    groups: List<Pair<String, List<RoomRow>>>,
    periods: List<Period>,
    currentUnit: Int,
    isToday: Boolean,
) {
    val nowIndex = periods.indexOfFirst { it.indexNo == currentUnit }
    val loadedRooms = remember(groups) { groups.flatMap { it.second } }
    val freeNowCount = remember(loadedRooms, nowIndex) {
        if (nowIndex < 0) 0 else loadedRooms.count { it.occupied.getOrNull(nowIndex) == false }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LegendSwatch(text = "空", bg = androidx.compose.ui.graphics.Color(0xFF237A43),
                fg = androidx.compose.ui.graphics.Color.White)
            Spacer(Modifier.width(4.dp))
            Text("空闲可用", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.width(12.dp))
            LegendSwatch(
                text = "课",
                bg = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                fg = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(4.dp))
            Text("有课占用", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.weight(1f))
            Text("紫框列=当前节", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            text = when {
                selectedUnits.isNotEmpty() ->
                    "${unitSummary}全空：以下 $visibleCount 间教室在这些节次全部空闲"
                isToday && nowIndex >= 0 ->
                    "当前第${currentUnit}节空闲 ${freeNowCount}/${loadedRooms.size} 间（已加载部分）· 点上方数字可按节筛选"
                else ->
                    "点上方数字可筛选「某节空闲」· 点教室行查看全天可用时段"
            },
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun LegendSwatch(text: String, bg: androidx.compose.ui.graphics.Color, fg: androidx.compose.ui.graphics.Color) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(width = 20.dp, height = 16.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(bg),
    ) {
        Text(text, fontSize = 9.sp, lineHeight = 10.sp, fontWeight = FontWeight.Bold, color = fg)
    }
}

/** 点教室行弹出的全天明细：顶部一句话可用时段结论 + 逐段「空闲/有课 + 时间」。 */
@Composable
private fun RoomDayDetailDialog(
    room: RoomRow,
    dateText: String,
    periods: List<Period>,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
        title = { Text("${room.buildingName} · ${room.code}") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = dateText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = roomFreeSummary(room.occupied, periods),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                HorizontalDivider()
                roomSegments(room.occupied, periods).forEach { seg ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(width = 42.dp, height = 22.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (seg.free) {
                                        androidx.compose.ui.graphics.Color(0xFF237A43)
                                    } else {
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                                    },
                                ),
                        ) {
                            Text(
                                text = if (seg.free) "空闲" else "有课",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (seg.free) {
                                    androidx.compose.ui.graphics.Color.White
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(seg.unitLabel, style = AuiType.RowTitle, color = MaterialTheme.colorScheme.onSurface)
                            Text(
                                "${seg.startTime} – ${seg.endTime}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
    )
}
