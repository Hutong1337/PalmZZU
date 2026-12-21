package com.palmzzu.app.ui.today

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.LocalLibrary
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.MeetingRoom
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import com.palmzzu.app.ui.components.AuiListRow
import com.palmzzu.app.ui.components.AuiNumber
import com.palmzzu.app.ui.components.AuiTopBar
import com.palmzzu.app.ui.components.AuiTopBarAction
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.components.AuiGlassPanel
import com.palmzzu.app.ui.components.GlassCard
import com.palmzzu.app.ui.components.LocalLampTheme
import com.palmzzu.app.ui.components.LocalMotionScale
import com.palmzzu.app.ui.components.motionTween
import com.palmzzu.app.ui.pickup.TodayPickupCard
import com.palmzzu.app.ui.components.StatusPill
import com.palmzzu.app.ui.components.numberStyle
import com.palmzzu.app.ui.theme.AuiRadius
import com.palmzzu.app.ui.theme.AuiSize
import com.palmzzu.app.ui.theme.AuiSpacing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.palmzzu.app.AppGraph
import com.palmzzu.app.domain.EnergyStats
import com.palmzzu.app.domain.todo.TodoRules
import com.palmzzu.app.domain.todo.TodoTask
import com.palmzzu.app.ui.todo.TodoRecentSection
import com.palmzzu.app.ui.todo.rememberTodoRecentDoneState
import com.palmzzu.app.domain.xuexitong.XuexitongRules
import com.palmzzu.app.reminder.TodoReminderScheduler
import com.palmzzu.app.ui.nav.DOCK_CLEARANCE
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

private val TIME_FMT = SimpleDateFormat("HH:mm", Locale.getDefault())

/**
 * 「首页」页（原「今天」）。
 *
 * 结构：**今天的时间轴**（上课 / 已完成的专注）+ 今天的日程 + 几张现成数据的卡片（电费、图书馆、空教室）。
 * 校园卡消费卡已于 2026-12-08 迁到「流水」分区，首页不再出现。
 * 时间轴只做"我这一天长什么样"，不做成就/打卡那套通用番茄钟的东西，
 * 也不画课间空档、不提示"够不够一个番茄"—— 那些是替用户做安排，属于噪音。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    onOpenLogin: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenSchedule: () -> Unit,
    onOpenElectricity: () -> Unit,
    onOpenLibrary: () -> Unit = {},
    onOpenRooms: () -> Unit = {},
    onOpenFocus: () -> Unit = {},
    /** 快递取件（首页组件卡片主入口） */
    onOpenPickup: () -> Unit = {},
    /** 学习通通知（首页顶栏常驻入口；「更多 → 学习通通知」保留不变） */
    onOpenXuexitong: () -> Unit = {},
    /** 任务页（首页「现在先做」卡片的完整入口） */
    onOpenTodo: () -> Unit = {},
    /** 从首页卡片直接打开某一条任务的编辑页 */
    onOpenTodoTask: (String) -> Unit = { onOpenTodo() },
    vm: TodayViewModel = viewModel(),
    timelineVm: TodayTimelineViewModel = viewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val timeline by timelineVm.state.collectAsStateWithLifecycle()
    val todoTasks by AppGraph.todoRepository.observeAll().collectAsStateWithLifecycle(emptyList())
    val todoScope = rememberCoroutineScope()
    val todoContext = LocalContext.current
    val recentTodos = rememberTodoRecentDoneState()
    val motion = LocalMotionScale.current

    LaunchedEffect(todoTasks) {
        recentTodos.pruneRestored(todoTasks)
    }

    // 首页模块自定义（issue #19）：顺序 + 隐藏，从 UiPrefs 读
    val uiPrefs by AppGraph.uiPrefsStore.flow.collectAsStateWithLifecycle(initialValue = null)
    val moduleLayout = remember(uiPrefs) {
        TodayModules.resolved(uiPrefs?.todayModuleOrder.orEmpty(), uiPrefs?.todayModulesHidden.orEmpty())
    }
    // 学习通未读 → 顶栏入口右上角小红点。读的是仓库快照（DataStore 落盘的 readIds / archivedIds），
    // 通知页里点开 / 全部标为已读后快照一变，这里回来自动灭灯；已读是持久的，刷新 / 重进不反弹。
    val xuexitongSnapshot by AppGraph.xuexitongRepository.snapshot.collectAsStateWithLifecycle()
    val hasUnreadXuexitong = remember(xuexitongSnapshot) {
        XuexitongRules.unreadCount(
            xuexitongSnapshot.notices,
            xuexitongSnapshot.readIds,
            xuexitongSnapshot.archivedIds,
        ) > 0
    }

    // 从登录页返回、或从后台切回来时重新确认登录态并补一次刷新。
    // 少了这一步，登录成功回到「今天」仍会显示"未登录"——因为 ViewModel 不会重建。
    // 时间轴也要重算：刚在专注页记完一笔，回到这里就该看到。
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.onResume()
        timelineVm.reload()
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            AuiTopBar(
                title = "首页",
                actions = {
                    // 任务：常驻首页顶栏（标题右侧、学习通通知左侧）。
                    // 「更多 → 学习空间 → 任务」入口保留，两处进的是同一页。
                    AuiTopBarAction(
                        icon = Icons.Filled.CheckCircle,
                        contentDescription = "任务",
                        onClick = onOpenTodo,
                    )
                    // 学习通通知：常驻首页顶栏（学习记录左侧）；有未读时图标右上角小红点。
                    // 「更多 → 学习通通知」入口保留，两处进的是同一页。
                    AuiTopBarAction(
                        icon = Icons.Filled.School,
                        contentDescription = "学习通通知",
                        onClick = onOpenXuexitong,
                        badge = hasUnreadXuexitong,
                    )
                    // 学习记录从底栏挪到这里：底栏正中那一格让给了「作业系统」，
                    // 记录本身还是高频入口，放首页右上角一步可达。
                    AuiTopBarAction(
                        icon = Icons.Filled.Timer,
                        contentDescription = "学习记录",
                        onClick = onOpenFocus,
                    )
                    // 「自定义首页模块」(原 Tune 图标) 已迁进「登录状态」页（… 入口），
                    // 顶栏这一格留给「更多」：三个图标回到「通知 / 记录 / 更多」的清爽排布。
                    AuiTopBarAction(
                        icon = Icons.Filled.MoreHoriz,
                        contentDescription = "登录状态",
                        onClick = onOpenDiagnostics,
                    )
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = AuiSpacing.Page)
                .verticalScroll(rememberScrollState())
                // 悬浮 dock 是覆盖层：内容从胶囊底下穿过，这里垫出尾部余量，
                // 让"校园卡"那最后一个卡能完整滚出胶囊（见 DOCK_CLEARANCE）。
                .padding(bottom = DOCK_CLEARANCE),
            verticalArrangement = Arrangement.spacedBy(AuiSpacing.Section),
        ) {
            Spacer(Modifier.height(4.dp))

            if (!state.loggedIn && state.light.kwh == null && state.ac.kwh == null) {
                LoginPromptCard(onOpenLogin)
            }

            // 模块按用户自定义的顺序渲染（issue #19）；隐藏的模块直接不出现。
            // 每个模块的加载/数据逻辑不变，这里只管"排不排、排哪"。
            moduleLayout.forEach { (moduleId, visible) ->
                if (!visible) return@forEach
                when (moduleId) {
                    TodayModules.TODAY_MODULE_TIMELINE ->
                        // ① 今天的时间轴：上课 / 已完成的专注（课间空档不画，见 TodayTimelineCard 的注释）
                        TodayTimelineCard(state = timeline, onOpenSchedule = onOpenSchedule)

                    TodayModules.TODAY_MODULE_TODO -> {
                        // ①.5 现在先做：学习 + 生活最该做的 3 件，可直接勾选；
                        // 完成后原地保留对勾 2 秒可恢复，到点淡出收起；没任务时整张卡片隐藏。
                        val homeLimit = (uiPrefs?.todoNowLimit ?: 3).coerceIn(1, 6)
                        val homeNow = TodoRules.homeNowActions(todoTasks, homeLimit)
                        val hasHomeTodo = homeNow.isNotEmpty() ||
                            recentTodos.items.any { it.section == TodoRecentSection.HOME }
                        // 不用 AnimatedVisibility/尺寸动画包裹：它们会生成矩形裁剪图层，
                        // 把 GlassCard 向外扩散的 auiSoftShadow 柔影裁成四角平色暗块、
                        // 直边外阴影全部失效（用户实测尖锐阴影的根因）。直接条件渲染，
                        // 行内完成/收起仍由 TodoTaskRow 自己的动画负责，卡片随内容自然收缩。
                        if (hasHomeTodo) {
                            TodayTodoCard(
                                tasks = todoTasks,
                                onOpenTodo = onOpenTodo,
                                onOpenTask = onOpenTodoTask,
                                onComplete = { task ->
                                    val position = homeNow
                                        .indexOfFirst { it.id == task.id }
                                        .coerceAtLeast(0)
                                    todoScope.launch {
                                        val result = runCatching {
                                            AppGraph.todoRepository.completeTask(task.id)
                                        }.onFailure {
                                            android.widget.Toast.makeText(
                                                todoContext,
                                                "勾选失败，请重试",
                                                android.widget.Toast.LENGTH_SHORT,
                                            ).show()
                                        }.getOrNull()
                                        if (result != null) {
                                            recentTodos.record(
                                                task = result.completed,
                                                section = TodoRecentSection.HOME,
                                                position = position,
                                            )
                                            AppGraph.appContextOrNull()?.let { TodoReminderScheduler.rescheduleAsync(it) }
                                        }
                                    }
                                },
                                onRestore = { id ->
                                    recentTodos.pauseTimer(id)
                                    todoScope.launch {
                                        val restored = runCatching {
                                            AppGraph.todoRepository.restoreTask(id)
                                        }.onFailure {
                                            android.widget.Toast.makeText(
                                                todoContext,
                                                "恢复失败，请重试",
                                                android.widget.Toast.LENGTH_SHORT,
                                            ).show()
                                        }.getOrNull()
                                        if (restored != null) {
                                            AppGraph.appContextOrNull()?.let { TodoReminderScheduler.rescheduleAsync(it) }
                                        } else {
                                            recentTodos.resumeTimer(id)
                                        }
                                    }
                                },
                                recentDone = recentTodos.items,
                            )
                        }
                    }

                    TodayModules.TODAY_MODULE_PICKUP ->
                        // 快递取件组件卡片（待取件计数 + 最近 1–2 条；主入口）
                        TodayPickupCard(onOpen = onOpenPickup)

                    TodayModules.TODAY_MODULE_SCHEDULE ->
                        // ② 今天的日程：自己在课表里加的（没有就不显示这张卡）
                        TodayCustomScheduleCard(
                            entries = timeline.customEntries,
                            onOpenSchedule = onOpenSchedule,
                        )

                    TodayModules.TODAY_MODULE_LIBRARY ->
                        // ②.5 快速入口（和非学习页同款的一行式）：
                        LibraryEntryCard(
                            icon = Icons.Filled.LocalLibrary,
                            title = "图书馆 · 座位预约",
                            subtitle = "学校原版网页",
                            onOpen = onOpenLibrary,
                        )

                    TodayModules.TODAY_MODULE_ROOMS ->
                        LibraryEntryCard(
                            icon = Icons.Filled.MeetingRoom,
                            title = "空教室查询",
                            subtitle = "按楼看每间教室哪节有课",
                            onOpen = onOpenRooms,
                        )

                    TodayModules.TODAY_MODULE_ELECTRICITY ->
                        // ③ 宿舍电量（底部带"近 7 天"摘要行，完整的趋势图在电费页）
                        ElectricityCard(
                            state = state,
                            onRefresh = vm::refresh,
                            onOpenLogin = onOpenLogin,
                            onOpen = onOpenElectricity,
                        )

                }
            }

            Spacer(Modifier.height(4.dp))
        }
    }
}

/**
 * 首页模块自定义编辑器（issue #19）：每行一个模块——可见开关 + 上/下移按钮。
 *
 * 只有「今天的日程」带开关；时间轴与图书馆 / 空教室 / 电量锁死可见，只能调序
 * （后三者的第二个入口已从「更多」删掉，藏起来就再也进不去了）。
 *
 * 入口在「登录状态」页（原首页顶栏 Tune 图标迁入），本文件不再有入口。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TodayModuleEditorSheet(
    layout: List<Pair<String, Boolean>>,
    onDismiss: () -> Unit,
    onSave: (order: List<String>, hidden: Set<String>) -> Unit,
) {
    // 本地编辑态：确认时才落盘
    val items = remember(layout) { mutableStateListOf<Pair<String, Boolean>>().apply { addAll(layout) } }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sheetScope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    // 保存按钮：先播退场再提交并关层（父级 onSave 会清 showModuleEditor）。
    val closeThen: (() -> Unit) -> Unit = { action ->
        if (!closing) {
            closing = true
            sheetScope.launch {
                sheetState.hide()
                action()
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("自定义首页模块", style = MaterialTheme.typography.titleLarge)
            Text(
                "「今天的时间轴」与图书馆 / 空教室 / 电量始终显示（只能调序）；「今天的日程」「现在先做」可隐藏。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
            )
            items.forEachIndexed { index, (id, visible) ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 可见开关（时间轴没有）
                    if (id in TodayModules.HIDEABLE) {
                        Checkbox(
                            checked = visible,
                            onCheckedChange = { v ->
                                items[index] = id to v
                            },
                        )
                    } else {
                        Spacer(Modifier.width(48.dp))
                    }
                    Text(
                        TodayModules.LABELS[id].orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (visible) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.weight(1f),
                    )
                    // 上移/下移（时间轴恒在第一，不给它按钮）
                    if (index > 1) {
                        IconButton(onClick = {
                            if (index > 1) items.move(index, index - 1)
                        }) {
                            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "上移")
                        }
                    } else {
                        Spacer(Modifier.width(48.dp))
                    }
                    if (index > 0 && index < items.size - 1) {
                        IconButton(onClick = { items.move(index, index + 1) }) {
                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "下移")
                        }
                    }
                }
            }
            Button(
                onClick = {
                    val order = items.map { it.first }
                    val hidden = items.filter { !it.second }.map { it.first }.toSet()
                    closeThen { onSave(order, hidden) }
                },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) { Text("保存") }
        }
    }
}

/** Compose 的 StateList 没有现成的 move：摘出再插回去 */
private fun SnapshotStateList<Pair<String, Boolean>>.move(from: Int, to: Int) {
    if (from == to || from !in indices || to !in indices) return
    val item = removeAt(from)
    add(to, item)
}

@Composable
private fun LoginPromptCard(onOpenLogin: () -> Unit) {
    AuiGlassPanel(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "未登录",
                style = AuiType.CardTitle,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "登录后可以查看电费、校园卡、课表与图书馆。",
                style = AuiType.Body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onOpenLogin,
                shape = RoundedCornerShape(AuiRadius.Button),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier.defaultMinSize(minHeight = AuiSize.Touch),
            ) {
                Icon(Icons.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text("登录", style = AuiType.Button)
            }
        }
    }
}

@Composable
private fun ElectricityCard(
    state: TodayUiState,
    onRefresh: () -> Unit,
    onOpenLogin: () -> Unit,
    onOpen: () -> Unit,
) {
    if (!LocalLampTheme.current) {
        LegacyElectricityCard(state, onRefresh, onOpenLogin, onOpen)
        return
    }
    val allEmpty = state.light.kwh == null && state.ac.kwh == null

    GlassCard(modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Column(
            Modifier.padding(AuiSpacing.Card),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "宿舍电量",
                    style = AuiType.CardTitle,
                    modifier = Modifier.weight(1f),
                )
                if (state.loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.size(AuiSize.Touch),
                    ) {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = "刷新",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(AuiSize.IconAction),
                        )
                    }
                }
            }

            if (allEmpty && state.light.error == null && state.ac.error == null) {
                Text(
                    if (state.loggedIn) "还没有读数，点右上角刷新试试" else "登录后查看",
                    style = AuiType.Body,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!state.loggedIn) {
                    OutlinedButton(
                        onClick = onOpenLogin,
                        shape = RoundedCornerShape(AuiRadius.Button),
                        modifier = Modifier.defaultMinSize(minHeight = AuiSize.Touch),
                    ) {
                        Text("去登录", style = AuiType.Button)
                    }
                }
                return@Column
            }

            // 只有一路表计的楼（亿达学生公寓、洛阳校区、留学生公寓）就显示一行「电量」，
            // 别摆一个空的空调行；两套表计时才分开显示（独立账户，余额不能互抵，不做合计）
            val single = (state.light.roomId.isNotBlank() && state.ac.roomId.isBlank()) ||
                (state.light.roomId.isBlank() && state.ac.roomId.isNotBlank())
            if (single) {
                val meter = state.light.takeIf { it.roomId.isNotBlank() } ?: state.ac
                ElectricityHeadline(label = "电量", meter = meter)
            } else if (LocalDensity.current.fontScale >= 1.3f) {
                // 两套表独立计费，不能相加；大字号下半列放不下 28sp 大数，改为纵向。
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ElectricityHeadline(label = "照明", meter = state.light)
                    ElectricityHeadline(label = "空调", meter = state.ac)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    ElectricityHeadline(
                        label = "照明",
                        meter = state.light,
                        modifier = Modifier.weight(1f),
                    )
                    ElectricityHeadline(
                        label = "空调",
                        meter = state.ac,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (state.roomHint.isNotEmpty()) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = state.roomHint,
                        style = AuiType.Meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    val newest = listOfNotNull(state.light.fetchedAt, state.ac.fetchedAt).maxOrNull()
                    val oldest = listOfNotNull(state.light.fetchedAt, state.ac.fetchedAt).minOrNull()
                    val label = when {
                        newest == null -> "尚无数据"
                        oldest == null || newest == oldest -> "数据截至 ${TIME_FMT.format(Date(newest))}"
                        else -> "数据截至 ${TIME_FMT.format(Date(oldest))} ~ ${TIME_FMT.format(Date(newest))}"
                    }
                    Text(
                        text = label,
                        style = numberStyle(AuiType.Meta),
                        color = if (state.stale) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }

            // 近 7 天迷你趋势 + 摘要行：数字给在门口，完整柱状图去电费页看（整卡可点）
            if (state.trendTotalKwh > 0.0) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )
                MiniTrend(state.trend)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "近 7 天合计 ${formatKwh(state.trendTotalKwh)} 度 · 约 ¥${formatKwh(state.trendCost)}",
                        style = numberStyle(AuiType.Meta),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(AuiSize.IconChevron),
                    )
                }
            }

            listOfNotNull(state.light.error, state.ac.error).distinct().forEach {
                Text(
                    it,
                    style = AuiType.Meta,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun ElectricityHeadline(
    label: String,
    meter: MeterUi,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = label,
                style = AuiType.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val kwh = meter.kwh
            if (kwh != null && kwh < EnergyStats.LOW_KWH) {
                StatusPill(
                    text = if (kwh < 0) "已欠费" else "偏低",
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
        // 只对数字/状态文本本身做 Crossfade：内容 lambda 只读自己的目标值，
        // 不读外层 meter.kwh，避免过渡期间旧分支拿到新状态而错位。
        val numberTarget: Pair<String, Boolean> = meter.kwh
            ?.let { formatKwh(it) to true }
            ?: ((if (meter.error != null) "查询失败" else "—") to false)
        val motionScale = LocalMotionScale.current
        Crossfade(
            targetState = numberTarget,
            animationSpec = motionTween(150, motionScale),
            label = "electricityNumber",
        ) { target ->
            if (target.second) {
                AuiNumber(
                    value = target.first,
                    suffix = "kWh",
                    style = AuiType.Amount,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                Text(
                    text = target.first,
                    style = AuiType.Amount,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun LegacyElectricityCard(
    state: TodayUiState,
    onRefresh: () -> Unit,
    onOpenLogin: () -> Unit,
    onOpen: () -> Unit,
) {
    val allEmpty = state.light.kwh == null && state.ac.kwh == null
    GlassCard(modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.size(8.dp))
                Text("宿舍电量", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.weight(1f))
                if (state.loading) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp))
                } else {
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Filled.Refresh, contentDescription = "刷新")
                    }
                }
            }

            if (allEmpty && state.light.error == null && state.ac.error == null) {
                Text(
                    if (state.loggedIn) "还没有读数，点右上角刷新试试" else "登录后查看",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!state.loggedIn) {
                    OutlinedButton(onClick = onOpenLogin) { Text("去登录") }
                }
            } else {
                val single = (state.light.roomId.isNotBlank() && state.ac.roomId.isBlank()) ||
                    (state.light.roomId.isBlank() && state.ac.roomId.isNotBlank())
                if (single) {
                    val meter = state.light.takeIf { it.roomId.isNotBlank() } ?: state.ac
                    LegacyMeterRow(icon = Icons.Filled.Bolt, label = "电量", meter = meter)
                } else {
                    LegacyMeterRow(icon = Icons.Filled.Lightbulb, label = "照明", meter = state.light)
                    LegacyMeterRow(icon = Icons.Filled.AcUnit, label = "空调", meter = state.ac)
                }

                if (state.roomHint.isNotEmpty()) {
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = state.roomHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.weight(1f))
                        val newest = listOfNotNull(state.light.fetchedAt, state.ac.fetchedAt).maxOrNull()
                        val oldest = listOfNotNull(state.light.fetchedAt, state.ac.fetchedAt).minOrNull()
                        val label = when {
                            newest == null -> "尚无数据"
                            oldest == null || newest == oldest -> "数据截至 ${TIME_FMT.format(Date(newest))}"
                            else -> "数据截至 ${TIME_FMT.format(Date(oldest))} ~ ${TIME_FMT.format(Date(newest))}"
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.stale) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (state.trendTotalKwh > 0.0) {
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    MiniTrend(state.trend)
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "近 7 天合计 ${formatKwh(state.trendTotalKwh)} 度 · 约 ¥${formatKwh(state.trendCost)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                listOfNotNull(state.light.error, state.ac.error).distinct().forEach {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun LegacyMeterRow(icon: ImageVector, label: String, meter: MeterUi) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.width(48.dp))
        if (meter.kwh == null) {
            Text(
                text = if (meter.error != null) "查询失败" else "—",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(text = "${formatKwh(meter.kwh)} 度", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.width(8.dp))
            if (meter.kwh < 0) {
                Text("已欠费", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            } else if (meter.kwh < EnergyStats.LOW_KWH) {
                Text("电量偏低", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

private fun formatKwh(v: Double): String =
    if (v == v.toLong().toDouble()) v.toLong().toString() else String.format(Locale.US, "%.2f", v)

/**
 * 快速入口卡（今天页）：一行紧凑卡，「更多」页 Entry 的首页变体。不做多余装饰。
 */
@Composable
private fun LibraryEntryCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onOpen: () -> Unit,
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        AuiListRow(
            title = title,
            subtitle = subtitle,
            icon = icon,
            onClick = onOpen,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp),
        )
    }
}

/**
 * 7 天用电迷你柱：照明（主色）在上、空调（第三色）在下，双色堆叠、无轴无标签。
 * 高度按 7 天里"照明+空调"最大的那天归一化 —— 只求一眼看出哪天用得多。
 */
@Composable
private fun MiniTrend(bars: List<UsageTrendBar>) {
    val maxTotal = bars.maxOf { it.light + it.ac }.coerceAtLeast(0.1)
    Row(
        modifier = Modifier.fillMaxWidth().height(34.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        bars.forEachIndexed { index, bar ->
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.Bottom,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val totalDp = 34.0 * (bar.light + bar.ac) / maxTotal
                if (totalDp > 0.5) {
                    val isToday = index == bars.lastIndex
                    val lightDp = 34.0 * bar.light / maxTotal
                    if (lightDp >= 1.0) {
                        Box(
                            Modifier
                                .fillMaxWidth(0.62f)
                                .height(lightDp.dp)
                                .clip(
                                    RoundedCornerShape(
                                        topStart = 4.dp,
                                        topEnd = 4.dp,
                                    ),
                                )
                                .background(
                                    MaterialTheme.colorScheme.primary.copy(
                                        alpha = if (isToday) 0.62f else 0.22f,
                                    ),
                                ),
                        )
                    }
                    Box(
                        Modifier
                            .fillMaxWidth(0.62f)
                            .height((34.0 * bar.ac / maxTotal).dp)
                            .clip(
                                RoundedCornerShape(
                                    bottomStart = 2.dp,
                                    bottomEnd = 2.dp,
                                ),
                            )
                            .background(
                                MaterialTheme.colorScheme.tertiary.copy(
                                    alpha = if (isToday) 0.90f else 0.55f,
                                ),
                            ),
                    )
                } else {
                    Spacer(Modifier.height(2.dp))
                }
            }
        }
    }
}
