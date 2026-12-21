package com.palmzzu.app.ui.schedule

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Tune
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import com.palmzzu.app.ui.components.GlassCard
import com.palmzzu.app.ui.theme.rememberEffectiveDark
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import com.palmzzu.app.ui.components.AuiCoursePalette
import com.palmzzu.app.ui.components.AuiExamPalette
import com.palmzzu.app.ui.components.AuiTopBar
import com.palmzzu.app.ui.components.AuiTopBarAction
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.nav.DOCK_CLEARANCE
import com.palmzzu.app.ui.theme.AuiSize
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.palmzzu.app.AppGraph
import com.palmzzu.app.core.ScheduleText
import com.palmzzu.app.core.WeekMath
import com.palmzzu.app.domain.BlockBorder
import com.palmzzu.app.domain.CourseColorMode
import com.palmzzu.app.domain.CourseTextMode
import com.palmzzu.app.domain.GridDensity
import com.palmzzu.app.domain.UiPrefs
import com.palmzzu.app.domain.Course
import com.palmzzu.app.domain.ConflictDisplayChoice
import com.palmzzu.app.domain.DefaultPeriods
import com.palmzzu.app.domain.ExamItem
import com.palmzzu.app.domain.SOURCE_EXAM
import com.palmzzu.app.domain.SOURCE_GMS
import com.palmzzu.app.domain.SOURCE_PLAN
import com.palmzzu.app.domain.examHhmmText
import com.palmzzu.app.domain.toScheduleSessions
import com.palmzzu.app.domain.NestedDisplayMode
import com.palmzzu.app.domain.NextClassRing
import com.palmzzu.app.domain.ScheduleBlock
import com.palmzzu.app.domain.scheduleBlocks
import com.palmzzu.app.domain.FocusRecord
import com.palmzzu.app.domain.FocusStats
import com.palmzzu.app.domain.Period
import com.palmzzu.app.domain.Phase
import com.palmzzu.app.domain.Semester
import com.palmzzu.app.domain.Session
import com.palmzzu.app.domain.toSlotLines
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

private val CELL_HEIGHT = 54.dp
private val UNIT_COL_WIDTH = 40.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleScreen(
    onOpenLogin: () -> Unit,
    onOpenOverview: (Int) -> Unit,
    onOpenDisplaySettings: () -> Unit,
    /**
     * 显示偏好由外壳（[com.palmzzu.app.ui.nav.AppNav]）统一收集后传进来。
     *
     * 以前这里自己 `collectAsStateWithLifecycle(initialValue = UiPrefs())`：每次切进课表都先
     * 拿一份**默认值**组合一遍，DataStore 的真实值到达后再整页重组一次 —— 课表网格因此每次
     * 进场都要白算一整遍（切 tab 卡顿的一半来自这里）。外壳那份从开屏就在收集，进场时已是真值。
     */
    prefs: UiPrefs,
    vm: ScheduleViewModel = viewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    // 1.1.6：已经绑过教室导航点的课程，在格子顶部画一枚小箭头（键与长按小窗同一套）
    // `.keys` 每次调用都会新建一个视图对象；不缓存的话，外壳每重组一次课表网格就被判成
    // "参数变了"再整张重组一遍（实测多出 12ms/次）。
    val navBoundKeys = remember(prefs) { prefs.classNavPoints.keys }
    var showSemesters by remember { mutableStateOf(false) }
    var showWeekPicker by remember { mutableStateOf(false) }
    // 长按课程块 → 教室导航小窗（1.0.9）。存整块是因为要看 displaySession 的教室/课名。
    var navTarget by remember { mutableStateOf<ScheduleBlock?>(null) }

    // 每个教学周的课只按周分组一次。
    //
    // 以前是 `state::sessionsOf`（内部对整学期做 filter）：每调一次都生成一个新 list，
    // 下游 `remember(sessions, ...)` / `DayColumn` 的课块计算跟着全部失效 —— 切 tab 时
    // bootstrap 会连发 5～6 次状态（loading / 缓存上屏 / 同步结果 / 提示），
    // 每次都把 7 列课块重算重排一遍（真机每遍 20～50ms，累计就是明显的切页卡顿）。
    // 按周分组一次后，同一周拿到的是同一个 list 实例，重复状态刷新只重组必要的部分。
    val weekSessions = remember(state.allSessions) {
        state.allSessions.groupBy { it.weekIndex }
    }
    val gmsWeekSessions = remember(state.gmsSessions) {
        state.gmsSessions.groupBy { it.weekIndex }
    }
    val sessionsOfWeek = remember(weekSessions) {
        { week: Int -> weekSessions[week].orEmpty() }
    }
    val gmsSessionsOfWeek = remember(gmsWeekSessions) {
        { week: Int -> gmsWeekSessions[week].orEmpty() }
    }
    // 考试块（只读、仅开关开启时）：映射成 SOURCE_EXAM 网格条目，不写课程表
    val examSessions = remember(
        state.exams,
        state.selectedSemester?.id,
        state.selectedSemester?.startDate,
        state.weekStart,
        state.weekStartDay,
        state.periods,
        prefs.examSyncEnabled,
    ) {
        if (!prefs.examSyncEnabled || state.exams.isEmpty()) {
            emptyList()
        } else {
            state.exams.toScheduleSessions(
                weekOneStart = state.weekStart,
                startDay = state.weekStartDay,
                semesterStart = state.selectedSemester?.startDate,
                periods = state.periods.ifEmpty { DefaultPeriods.all() },
            )
        }
    }
    val examSessionsByWeek = remember(examSessions) { examSessions.groupBy { it.weekIndex } }
    val sessionsWithExamsOfWeek = remember(sessionsOfWeek, examSessionsByWeek) {
        { week: Int -> sessionsOfWeek(week) + examSessionsByWeek[week].orEmpty() }
    }
    // 事件回调也固定下来：内联 lambda / 方法引用每次重组都是新实例，
    // 会让整张课表被判成"参数变了"而全量重组。
    val onBlockClick: (ScheduleBlock) -> Unit = remember(vm) {
        { block -> vm.onBlockClick(block) }
    }
    val onNestedBadgeClick: (ScheduleBlock) -> Unit = remember(vm) {
        { block -> vm.openNestedSheet(block) }
    }
    val onBlockLongClick: (ScheduleBlock) -> Unit = remember {
        { block -> navTarget = block }
    }
    // 每周周一的日期同理：纯日期计算，按"周次基准"缓存，避免每帧重算。
    val weekStart = state.weekStart
    val weekStartDay = state.weekStartDay
    val semesterStart = state.selectedSemester?.startDate
    val gmsSemesterStart = state.gmsSemester?.startDate
    val weekMondayOf = remember(weekStart, weekStartDay, semesterStart) {
        { week: Int ->
            weekStart?.let { WeekMath.dateOf(it, week, 1, weekStartDay) }
                ?: ScheduleText.mondayOf(semesterStart, week)
        }
    }
    val gmsWeekMondayOf = remember(weekStart, weekStartDay, gmsSemesterStart) {
        { week: Int ->
            weekStart?.let { WeekMath.dateOf(it, week, 1, weekStartDay) }
                ?: ScheduleText.mondayOf(gmsSemesterStart, week)
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.onResume() }

    Scaffold(
        // 壁纸画在外壳层，这里必须透明，否则页面自己的底色会把壁纸盖掉
        containerColor = Color.Transparent,
        topBar = {
            AuiTopBar(
                // 左上角不显示"课表"二字，直接放学期切换；研究生视图显示研究生学期名
                titleContent = {
                    if (state.gradMode) {
                        Text(
                            text = state.gmsSemester?.displayName ?: "研究生课表",
                            style = AuiType.PageTitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        SemesterButton(state.selectedSemester) { showSemesters = true }
                    }
                },
                actions = {
                    if (!state.gradMode) {
                        // 未登录时课表不渲染，补录日程也就没有落点 —— 直接带去登录，
                        // 免得打开一个保存后也看不见的编辑框。
                        AuiTopBarAction(
                            icon = Icons.Filled.Add,
                            contentDescription = "添加日程",
                            onClick = {
                                if (state.loggedIn) vm.openPlanEditor() else onOpenLogin()
                            },
                        )
                    } else {
                        // 研究生视图的出口：本科生误点「我是研究生」入口后要靠它回到自己的课表。
                        AuiTopBarAction(
                            icon = Icons.Filled.School,
                            contentDescription = "切回本科生课表",
                            onClick = vm::useUndergradSchedule,
                        )
                    }
                    AuiTopBarAction(
                        icon = Icons.Filled.Refresh,
                        contentDescription = "刷新课表",
                        onClick = {
                            when {
                                // 研究生课表走独立会话：未登录统一认证也能刷新
                                state.gradMode -> vm.loadGmsWeek(force = true)
                                !state.loggedIn -> onOpenLogin()
                                else -> vm.refresh()
                            }
                        },
                    )
                    // 顶栏只留一个设置入口：教学周、显示、背景、入学年、课程总览都在里面
                    AuiTopBarAction(
                        icon = Icons.Filled.Tune,
                        contentDescription = "课程表设置",
                        onClick = onOpenDisplaySettings,
                    )
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            // 研究生账号在本科教务里本来就没有角色：那条 401/403 说明对他是噪音，
            // 而且与下面的「研究生课表」区块自相矛盾（一边说没权限、一边请他登录研究生系统）。
            // 切到研究生视图后不再显示这条错误；研究生链路的错误由 grad 区块自己的 gmsError 负责。
            state.error?.takeIf { !state.gradMode }?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            // 缓存提示：一行小灰字，点了重试。刻意不用红色 —— 红色错误会让人以为账号出问题
            // （历史 issue #2 反复重登就是这么来的）。刷新成功且内容没变时这里是 null，什么都不显示。
            // 后台同步进行中优先给"正在同步…"：缓存先行后没有整页转圈，
            // 不给轻反馈的话内容没变化时用户会以为"点刷新没反应"（2026-11-16 实测）。
            if (state.syncing) {
                Text(
                    text = "正在同步课表…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
                )
            }
            state.cacheNotice?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            // 登录过期 → 点它去重新登录（重试是没用的，只会再失败一次）；
                            // 其他失败（网络/教务挂了）→ 重试
                            if (state.cacheNoticeNeedsLogin) {
                                vm.openGmsLogin()
                            } else if (state.gradMode) {
                                vm.loadGmsWeek(force = true)
                            } else {
                                vm.refresh()
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                )
            }

            state.notice?.let { msg ->
                Text(
                    text = "$msg（点一下收起）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { vm.dismissNotice() }
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            // 补录保存/删除成功的一次性确认：与错误不同色（primary），桌面小组件在中途已无感刷新。
            state.planNotice?.let { msg ->
                Text(
                    text = "$msg（点一下收起）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { vm.clearPlanNotice() }
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            when {
                // 研究生：整学期数据已经映射成本科的 Session/Course，直接复用同一套周网格。
                // 没有数据时才退回下面的登录/空态区块。
                state.gradMode && state.gmsSessions.isNotEmpty() -> {
                    // pager 状态提升：表头在滑动过程中实时跟随 currentPage，
                    // 落定后才写回 ViewModel（ WeekPager 内部仍只听 settledPage，防打架逻辑不变）。
                    // 修复「滑动时网格已到下一周、表头还停着旧周次」的慢一拍（2026-11-11 用户反馈）。
                    val gmsPager = rememberPagerState(
                        initialPage = state.gmsWeeks.indexOf(state.gmsWeekIndex).coerceAtLeast(0),
                        pageCount = { state.gmsWeeks.size },
                    )
                    WeekHeader(
                        week = if (gmsPager.isScrollInProgress) {
                            state.gmsWeeks.getOrNull(gmsPager.currentPage) ?: state.gmsWeekIndex
                        } else {
                            state.gmsWeekIndex
                        },
                        total = state.gmsWeekCount,
                        onPick = { showWeekPicker = true },
                        onWallpaper = prefs.backgroundPath != null,
                        confirmed = state.weekConfirmed,
                        onOpenSettings = onOpenDisplaySettings,
                    )
                    WeekPager(
                        pagerState = gmsPager,
                        weeks = state.gmsWeeks,
                        weekIndex = state.gmsWeekIndex,
                        sessionsOf = gmsSessionsOfWeek,
                        periods = state.gmsPeriods,
                        weekMondayOf = gmsWeekMondayOf,
                        onWeekSelected = vm::goToGmsWeek,
                        prefs = prefs,
                        navBoundKeys = navBoundKeys,
                        conflictChoices = state.conflictChoices,
                        nestedMode = prefs.nestedDisplayModeDefault,
                        scopeKey = state.gmsTermValue,
                        onBlockClick = onBlockClick,
                        onNestedBadgeClick = onNestedBadgeClick,
                        onBlockLongClick = onBlockLongClick,
                    )
                }

                // gradMode 优先：从 0.31.0 覆盖升级的账号可能已有学期缓存，weeks 非空；
                // 只看 weeks 会让研究生区块和底部兜底入口都被本科周表格挡住。
                // 未登录同样走这里：即使本地还留着上次的学期/课表缓存，也不渲染课表内容，
                // 只显示登录提示（NoSemesterBlock 内 !loggedIn 分支排在 loading 之前）。
                state.gradMode || state.weeks.isEmpty() || !state.loggedIn -> NoSemesterBlock(
                    loggedIn = state.loggedIn,
                    loading = state.loading,
                    gradMode = state.gradMode,
                    gmsLessons = state.gmsLessons,
                    gmsBusy = state.gmsBusy,
                    gmsError = state.gmsError,
                    gmsDialogOpen = state.gmsDialogOpen,
                    onLogin = onOpenLogin,
                    onRefresh = vm::refresh,
                    onGmsLogin = vm::openGmsLogin,
                    onGmsRefresh = { vm.loadGmsWeek(force = true) },
                    onGmsDialogDismiss = vm::closeGmsLogin,
                    onGmsAdopt = vm::adoptGmsSession,
                    onGradFallback = vm::useGradSchedule,
                    onGradBack = vm::useUndergradSchedule,
                )

                else -> {
                    // 周次还没解析出来之前**不要挂翻页器**：它的初始页取自 state.weekIndex，
                    // 而 bootstrap 会先给 weeks（19 周）、后给真实周次，中间那一小段
                    // weekIndex 还是默认的 1 —— 于是翻页器从第 1 周挂载、再一路动画滚到本周，
                    // 动画每经过一页都会被写回 ViewModel（详见 WeekPager 的注释）。
                    // 等解析完再挂，初始页直接就是本周，没有"从第 1 周滚过来"这一出。
                    // 等本地库真正读出来（loadedOnce）再挂翻页器：
                    // 否则会先按第 1 周空算一整张网格、数据到位后再按本周重算一遍。
                    // 换学期时 loading 会重新置位，这里跟着回到占位态，避免拿旧学期的课配新学期的周。
                    val weekReady = state.loadedOnce && !state.loading
                    // pager 状态提升：表头在滑动过程中实时跟随 currentPage，落定后才写回
                    // ViewModel（WeekPager 内部仍只听 settledPage，防打架逻辑不变）。
                    // 修复「滑动时网格已到下一周、表头还停着旧周次」的慢一拍（2026-11-11 用户反馈）。
                    val pagerState = if (weekReady) rememberPagerState(
                        initialPage = state.weeks.indexOf(state.weekIndex).coerceAtLeast(0),
                        pageCount = { state.weeks.size },
                    ) else null
                    WeekHeader(
                        week = if (pagerState != null && pagerState.isScrollInProgress) {
                            state.weeks.getOrNull(pagerState.currentPage) ?: state.weekIndex
                        } else {
                            state.weekIndex
                        },
                        total = state.weekCount,
                        onPick = { showWeekPicker = true },
                        onWallpaper = prefs.backgroundPath != null,
                        confirmed = state.weekConfirmed,
                        onOpenSettings = onOpenDisplaySettings,
                    )
                    if (pagerState != null) {
                        WeekPager(
                            pagerState = pagerState,
                            weeks = state.weeks,
                            weekIndex = state.weekIndex,
                            sessionsOf = sessionsWithExamsOfWeek,
                            periods = state.periods,
                            weekMondayOf = weekMondayOf,
                            onWeekSelected = vm::goToWeek,
                            prefs = prefs,
                            navBoundKeys = navBoundKeys,
                            // 点课程块 → 教务课开详情，自定义日程开编辑框
                            conflictChoices = state.conflictChoices,
                            nestedMode = prefs.nestedDisplayModeDefault,
                            onBlockClick = onBlockClick,
                            // 点课内安排章 = 看这节课的全部安排（issue #26）
                            onNestedBadgeClick = onNestedBadgeClick,
                            onBlockLongClick = onBlockLongClick,
                        )
                    } else {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                }
            }
        }
    }

    if (showSemesters) {
        SemesterSheet(
            semesters = state.semesters,
            selectedId = state.selectedSemester?.id,
            onPick = { vm.selectSemester(it); showSemesters = false },
            onDismiss = { showSemesters = false },
        )
    }

    navTarget?.let { block ->
        val s = block.displaySession
        val key = com.palmzzu.app.domain.AmapNav.classKey(s.courseCode, s.courseName, s.roomText)
        val point = prefs.classNavPoints[key]
        ClassNavDialog(
            session = s,
            point = point,
            onDismiss = { navTarget = null },
            onSave = { p ->
                vm.setClassNavPoint(s.courseCode, s.courseName, s.roomText, p)
                navTarget = null
            },
            onClear = {
                vm.setClassNavPoint(s.courseCode, s.courseName, s.roomText, null)
            },
        )
    }

    if (showWeekPicker) {
        WeekPickerDialog(
            weeks = if (state.gradMode) state.gmsWeeks else state.weeks,
            current = if (state.gradMode) state.gmsWeekIndex else state.weekIndex,
            onPick = {
                if (state.gradMode) vm.goToGmsWeek(it) else vm.goToWeek(it)
                showWeekPicker = false
            },
            onDismiss = { showWeekPicker = false },
        )
    }

    state.detailCourse?.let { course ->
        CourseDetailSheet(
            course = course,
            onDismiss = vm::closeDetail,
            overrides = state.detailOverrides,
            onApplyEdits = vm::applyDisplayEdits,
            onResetOverrides = vm::resetDisplayOverrides,
            nestedPlans = state.detailNestedPlans,
            onAddNestedPlan = vm::openNestedPlanEditor,
            onNestedPlanClick = vm::onNestedPlanClick,
            beforeDetails = {
                state.detailConflict?.let { conflict ->
                    ConflictDisplaySection(
                        detail = conflict,
                        saving = state.conflictSaving,
                        error = state.conflictError,
                        notice = state.conflictNotice,
                        onCourseClick = vm::selectConflictCourse,
                        onSave = vm::saveConflictDisplay,
                        onEditPlan = vm::editPlanFromSession,
                    )
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                }
            },
        )
    }

    state.detailExam?.let { exam ->
        ExamDetailDialog(exam = exam, onDismiss = vm::closeExamDetail)
    }

    if (state.planEditorOpen) {
        PlanEditDialog(
            initial = state.editingPlan,
            prefill = state.planPrefill,
            compact = state.editingNestedPlan,
            compactContext = state.nestedEditContext,
            semesterId = state.selectedSemester?.id ?: 0,
            availableWeeks = state.weeks.ifEmpty { (1..18).toList() },
            maxUnit = state.periods.size.coerceAtLeast(10),
            canStartFocus = true,
            currentWeek = state.weekIndex,
            onDismiss = vm::closePlanEditor,
            onSave = vm::savePlan,
            onDelete = { plan -> vm.deletePlan(plan.code) },
            onStartFocus = { plan ->
                vm.closePlanEditor()
                startFocusFor(name = plan.name, contextRef = "plan:${plan.code}")
            },
        )
    }

    if (state.pendingPlan != null) {
        PlanConflictDialog(
            conflicts = state.pendingConflicts,
            onConfirm = vm::confirmPendingPlan,
            onDismiss = vm::dismissPendingPlan,
        )
    }

    state.nestedSheetBlock?.let { block ->
        NestedPlansSheet(
            block = block,
            onOpenPlan = { plan ->
                vm.closeNestedSheet()
                vm.onNestedPlanClick(plan)
            },
            onAddPlan = {
                vm.closeNestedSheet()
                vm.openNestedPlanEditor(block.displaySession.toCourseForNested())
            },
            onDismiss = vm::closeNestedSheet,
        )
    }
}

/**
 * 「这节课的 N 条安排」浮层（issue #26）。
 *
 * 为什么需要它：格子宽只有 `(屏宽 − 56dp) / 天列数`（360dp 屏 × 7 列 = 43.4dp），
 * 塞不下安排名；但如果点一下只打开**第一条**，那"显示 N 条"就是撒谎 ——
 * 多条时用户根本看不到剩下的是什么。
 * 这里做成底部浮层，一次列全，逐条可编辑，也提供"再加一条"。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NestedPlansSheet(
    block: ScheduleBlock,
    onOpenPlan: (Session) -> Unit,
    onAddPlan: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    // 按钮触发的关闭也先播退场：hide() 完成后再改父状态（不连点、不瞬消）。
    val closeThen: (() -> Unit) -> Unit = { action ->
        if (!closing) {
            closing = true
            scope.launch {
                sheetState.hide()
                action()
            }
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = block.displaySession.courseName,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "${ScheduleText.weekdayName(block.weekday)} · 第 ${block.startUnit}–${block.endUnit} 节 · " +
                    ScheduleText.compressWeeks(listOf(block.weekIndex)) +
                    " · 这节排了 ${block.nested.size} 条",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider(Modifier.padding(vertical = 2.dp))
            block.nested.forEach { plan ->
                Row(
                    Modifier.fillMaxWidth().clickable { closeThen { onOpenPlan(plan) } }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("▌", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.width(6.dp))
                    Column(Modifier.weight(1f)) {
                        Text(plan.courseName, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = ScheduleText.compressWeeks(listOf(plan.weekIndex)) +
                                (ScheduleText.tidyPlace(plan.roomText)?.let { " · $it" } ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text("编辑", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { closeThen(onAddPlan) }, modifier = Modifier.weight(1f)) { Text("＋ 再加一条") }
                TextButton(onClick = { closeThen(onDismiss) }) { Text("关闭") }
            }
        }
    }
}

/** 从课程块取出一门「课」，用于「再加一条」时预填位置。 */
private fun Session.toCourseForNested(): Course = Course(
    key = "$semesterId:$courseCode",
    semesterId = semesterId,
    code = courseCode,
    nameZh = courseName,
    credits = 0.0,
    openDepartment = null,
    teachers = listOfNotNull(teacherName),
    sessions = listOf(this),
)

/**
 * 从课表跳到番茄钟：标签自动用课名/日程名，并记下关联对象。
 * 这样统计里能算出"这门课实际专注了多久"。
 */
private fun startFocusFor(
    name: String,
    contextRef: String,
    placeKind: String = "",
    placeDetail: String = "",
) {
    AppGraph.pomodoroEngine.start(
        // A1b：start() 不再有 phase 参数（新段恒为 FOCUS）
        tagId = null,
        tagName = name,
        contextRef = contextRef,
        placeKind = placeKind,
        placeDetail = placeDetail,
    )
}

/** 考试只读详情：不改任何课表数据，位置/时间以教务为准 */
@Composable
private fun ExamDetailDialog(exam: ExamItem, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = exam.courseName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DetailRow("日期", exam.date)
                DetailRow("时间", "${examHhmmText(exam.startTime)}–${examHhmmText(exam.endTime)}")
                exam.place?.takeIf { it.isNotBlank() }?.let { DetailRow("地点", ScheduleText.tidyPlace(it) ?: it) }
                exam.examType?.takeIf { it.isNotBlank() }?.let { DetailRow("类型", it) }
                Text(
                    text = "来源：本科教务 · 以教务系统为准",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("知道了") }
        },
    )
}

@Composable
private fun SemesterButton(semester: Semester?, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clickable(onClick = onClick).padding(vertical = 4.dp),
    ) {
        Text(
            text = semester?.displayName ?: "选择学期",
            style = AuiType.PageTitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Icon(
            Icons.Filled.ArrowDropDown,
            contentDescription = "切换学期",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(AuiSize.IconAction),
        )
    }
}

@Composable
private fun WeekHeader(
    week: Int,
    total: Int,
    onPick: () -> Unit,
    onWallpaper: Boolean = false,
    /** 周次参数是否已确认；false 时表头下面给一行小灰字提醒（不抢眼，但看得见） */
    confirmed: Boolean = true,
    onOpenSettings: (() -> Unit)? = null,
) {
    val shadow = wallpaperShadow(onWallpaper, MaterialTheme.colorScheme.surface)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.clickable(onClick = onPick),
            ) {
                // 只留周次。原来下面还有一行「9/21 - 9/27」的日期区间，用户要求删掉 ——
                // "这是哪几天"改由星期表头下面那行日期回答（每一列都有，翻到哪一周都看得出来）。
                // 也刻意不再显示「9/7 起」：用户觉得表头上挂基准日太啰嗦，基准改到设置页里看。
                Text(
                    text = "第 $week 周 / 共 $total 周",
                    style = AuiType.RowTitle.copy(shadow = shadow),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        if (!confirmed && onOpenSettings != null) {
            // 只在"周次是自动猜的、还没确认"时出现，确认后永久消失。
            // 用一行小灰字而不是按钮：它是个提醒，不该抢周次的视觉重量。
            Text(
                text = "周次为自动推断，可在课程表设置里确认",
                style = MaterialTheme.typography.labelSmall.copy(shadow = shadow),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clickable(onClick = onOpenSettings)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

/** 壁纸开着时给直接压在照片上的字加一层极轻投影 —— 比给文字垫实色块自然得多 */
private fun wallpaperShadow(enabled: Boolean, surface: Color): Shadow? = if (enabled) {
    Shadow(
        color = surface.copy(alpha = 0.7f),
        offset = Offset(0f, 1.5f),
        blurRadius = 4f,
    )
} else {
    null
}

/** 星期表头行的高度：周几（约 16dp）+ 日期小字（约 12dp）+ 一点余量 */
private val WEEKDAY_HEADER_HEIGHT = 38.dp

@Composable
private fun WeekPager(
    pagerState: PagerState,
    weeks: List<Int>,
    weekIndex: Int,
    sessionsOf: (Int) -> List<Session>,
    periods: List<Period>,
    weekMondayOf: (Int) -> LocalDate?,
    onWeekSelected: (Int) -> Unit,
    prefs: UiPrefs,
    /** 已绑定教室导航点的课程键；格子顶部画小箭头用 */
    navBoundKeys: Set<String> = emptySet(),
    conflictChoices: List<ConflictDisplayChoice>,
    /** 课内安排的全局开关（设置页那项） */
    nestedMode: NestedDisplayMode? = null,
    scopeKey: String? = null,
    onBlockClick: (ScheduleBlock) -> Unit,
    /** 点格子上的课内安排章 → 看这节课的全部安排 */
    onNestedBadgeClick: (ScheduleBlock) -> Unit = {},
    /** 长按课程块 → 打开「教室导航」小窗（1.0.9） */
    onBlockLongClick: (ScheduleBlock) -> Unit = {},
) {

    // ① 用户滑动 → 通知 ViewModel。
    //
    // ⚠️ 两个要点，都是真机上踩出来的（课表页停在上一周）：
    //  · 只听 **settledPage**（松手落定后的页），不听 currentPage：后者在动画过程中
    //    会逐页变化，等于把动画的中间态写回 ViewModel；
    //  · **程序化滚动期间（isScrollInProgress）一律不写**：否则"滚到本周"的动画
    //    每经过一页就改一次 weekIndex，而 weekIndex 一变又会取消正在跑的动画
    //    （下面 ② 重新执行）—— 两个 effect 互相驱动，最后稳定停在中途某一周。
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage to pagerState.isScrollInProgress }
            .collect { (page, scrolling) ->
                if (scrolling) return@collect
                weeks.getOrNull(page)?.let { if (it != weekIndex) onWeekSelected(it) }
            }
    }
    // ② ViewModel 变化（点周次选择、隔天自动回到本周）→ 滚过去。
    //    这是单向的：①不会回写中间态，所以不会再打架。
    //    相邻周保留滑动动画；跨多周直接落页，避免逐页组合完整课表网格、起停每页 ticker。
    LaunchedEffect(weekIndex, weeks) {
        val idx = weeks.indexOf(weekIndex)
        if (idx >= 0 && idx != pagerState.currentPage) {
            if (abs(idx - pagerState.currentPage) <= 1) {
                pagerState.animateScrollToPage(idx)
            } else {
                pagerState.scrollToPage(idx)
            }
        }
    }

    HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
        val week = weeks.getOrNull(page)
        if (week != null) {
            ScheduleGrid(
                sessions = sessionsOf(week),
                periods = periods,
                prefs = prefs,
                navBoundKeys = navBoundKeys,
                // 星期表头下面那行日期要用它：算不出来（没学期/没起始日）就不显示日期
                weekMonday = weekMondayOf(week),
                conflictChoices = conflictChoices,
                nestedMode = nestedMode,
                scopeKey = scopeKey,
                onBlockClick = onBlockClick,
                onNestedBadgeClick = onNestedBadgeClick,
                onBlockLongClick = onBlockLongClick,
            )
        }
    }
}

/**
 * 「今天」这个日期本身要能变。
 *
 * 以前 `ScheduleGrid` 每次重组直接 `LocalDate.now()`：只要页面不重组（回到前台但状态没变、
 * 应用在前台放了一夜），日期就还是进场那天 —— 当天高亮会停在昨天，跨天后残留前一天。
 *
 * 刷新只走两条低成本路子，不做高频轮询：
 * ① 回到前台（[Lifecycle.Event.ON_RESUME]）立刻对一次表；
 * ② 前台一直开着也会跨天：睡到「下一个零点 + 1 秒」再对一次，一天只醒一次。
 */
@Composable
private fun rememberToday(): LocalDate {
    var today by remember { mutableStateOf(LocalDate.now()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { today = LocalDate.now() }
    LaunchedEffect(Unit) {
        while (true) {
            val now = LocalDateTime.now()
            val nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay()
            val waitMs = Duration.between(now, nextMidnight).toMillis() + 1_000L
            delay(waitMs.coerceAtLeast(1_000L))
            today = LocalDate.now()
        }
    }
    return today
}

@Composable
internal fun ScheduleGrid(
    sessions: List<Session>,
    periods: List<Period>,
    prefs: UiPrefs,
    /** 已绑定教室导航点的课程键；格子顶部画小箭头用 */
    navBoundKeys: Set<String> = emptySet(),
    /** 这一周周一的日期；null = 算不出来（没选学期/没同步），表头就只显示周几 */
    weekMonday: java.time.LocalDate?,
    conflictChoices: List<ConflictDisplayChoice>,
    /** 课内安排的全局开关（设置页那项） */
    nestedMode: NestedDisplayMode? = null,
    scopeKey: String? = null,
    onBlockClick: (ScheduleBlock) -> Unit,
    /** 点格子上的课内安排章 → 看这节课的全部安排 */
    onNestedBadgeClick: (ScheduleBlock) -> Unit = {},
    /** 长按课程块 → 打开「教室导航」小窗（1.0.9） */
    onBlockLongClick: (ScheduleBlock) -> Unit = {},
) {
    val days = 1..prefs.dayCount
    val cellH = prefs.cellHeightDp.dp
    val gap = if (prefs.blockBorder == BlockBorder.NONE) 0.75.dp else 1.dp
    // 课程块明度必须跟「生效深浅」同口径（外观页可以强制深/浅，与系统分叉）；
    // 用系统档会把块底和块上文字带成两套配色，互相不可读。
    val dark = rememberEffectiveDark(prefs.darkMode)
    // "今天"必须是会变的：以前每次重组直接取 LocalDate.now()，只要页面不重组
    // （回到前台但状态没变、应用在前台过夜）就一直是进场那天的日期 —— 高亮会停在昨天。
    val today = rememberToday()
    val todayIso = remember(today) { today.toString() }
    // 时刻要"自己走"：live 描边与次节课光圈都按分钟切换，若只在重组时取一次，
    // 用户盯着课表不动，圈就不会在 T-30 分钟准点出现、下课也不会自动收。
    // 30 秒推一次足够（误差 < 1 分钟），代价只是一次轻量重组。
    var now by remember { mutableStateOf(LocalTime.now()) }
    // 只在"画面真的会变"的时刻写回 now。
    //
    // 以前是每 30 秒无条件赋值一次：整张课表（7 列 × 10 节 + 所有课块）跟着重组一次，
    // 低端机上每半分钟就能看到一下顿。上课/下课/次节课光圈的出现才是真正需要重画的时间点，
    // 用它们算一个签名，签名没变就不写状态。
    fun liveSignature(t: LocalTime): String {
        val live = if (prefs.liveOutlineEnabled) {
            sessions.filter { isLiveNow(it, periods, todayIso, t) }
                .joinToString(",") { it.id }
        } else {
            ""
        }
        val ring = if (prefs.nextClassRingEnabled) {
            NextClassRing.upcoming(
                sessions = sessions,
                periods = periods,
                todayIso = todayIso,
                now = t,
                leadMinutes = prefs.nextClassRingLeadMinutes,
            )?.id.orEmpty()
        } else {
            ""
        }
        return "$live|$ring"
    }
    LaunchedEffect(prefs.liveOutlineEnabled, prefs.nextClassRingEnabled, sessions, periods, todayIso) {
        if (!prefs.liveOutlineEnabled && !prefs.nextClassRingEnabled) return@LaunchedEffect
        while (true) {
            val t = LocalTime.now()
            if (liveSignature(t) != liveSignature(now)) now = t
            kotlinx.coroutines.delay(20_000)
        }
    }
    // 有壁纸时，星期表头和节次时间这些直接压在照片上的小字加一层轻投影
    val labelShadow = wallpaperShadow(
        prefs.backgroundPath != null,
        MaterialTheme.colorScheme.surface,
    )
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    // 「今天那一列」的标记：三种底色场景各用一套画法，**任何一种都要能一眼看出今天在哪**。
    //
    // ① 有自定义背景（照片压在下面）时不能铺整列色块 —— 那会变成一块脏色；
    //    改用表头那格的实心胶囊（primary 高不透明度 + onPrimary 文字），照片上也能读。
    // ② 单色模式课程块本身就是 secondaryContainer，整列再叠一层会把格子糊成一片；
    //    只在表头那格染色，网格区不铺。
    // ③ 普通/深色：表头 + 整列轻染色连成一根"立柱"（深色改用亮 primary 做"提亮"，
    //    用 primaryContainer 在深底上几乎看不出来 —— 用户实机反馈过）。
    val onWallpaper = prefs.backgroundPath != null
    val singleColor = prefs.colorMode == CourseColorMode.SINGLE
    val todayTint: Color? = when {
        onWallpaper -> null
        singleColor -> MaterialTheme.colorScheme.primary
        dark -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val todayHeaderAlpha = if (singleColor) 0.22f else if (dark) 0.18f else 0.30f
    val todayBodyAlpha = if (dark) 0.10f else 0.15f
    // 网格区（课块之间的缝隙）不铺色的场景：照片底、单色模式
    val todayBodyTint: Color? = if (onWallpaper || singleColor) {
        null
    } else {
        todayTint?.copy(alpha = todayBodyAlpha)
    }

    // 「次节课光圈」：只认今天还没开始、且落在提前窗口内的最早一节。
    // 它到点后会自己退出（见 NextClassRing.upcoming），再由 live 描边接管。
    val nextRingSession = remember(
        sessions,
        periods,
        todayIso,
        now,
        prefs.nextClassRingEnabled,
        prefs.nextClassRingLeadMinutes,
    ) {
        if (!prefs.nextClassRingEnabled) {
            null
        } else {
            NextClassRing.upcoming(
                sessions = sessions,
                periods = periods,
                todayIso = todayIso,
                now = now,
                leadMinutes = prefs.nextClassRingLeadMinutes,
            )
        }
    }
    val nextRingColor = Color(prefs.nextClassRingColor.argb)

    // ⚠️ 表头**不放在可滚动区里**：往下翻课表时"周几 + 日期"要一直看得见
    // （用户要求固定住；它只是一行普通 Row，不吃横向拖动，所以左右翻周的手感不受影响）。
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(WEEKDAY_HEADER_HEIGHT)) {
            Spacer(Modifier.width(UNIT_COL_WIDTH))
            for (d in days) {
                val date = weekMonday?.plusDays((d - 1).toLong())
                val isToday = date != null && date == today
                // 照片背景：实心胶囊（唯一能在任意照片上读出来的画法）
                val todayChip = isToday && onWallpaper
                Column(
                    modifier = Modifier.weight(1f).then(
                        when {
                            todayChip -> Modifier
                                .padding(horizontal = 2.dp, vertical = 2.dp)
                                .background(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                                    RoundedCornerShape(9.dp),
                                )
                            // 纯色/深色：今天那一列加一层轻底色；上缘圆角、下缘接住课表网格，
                            // 与网格部分的淡底色连成一根"立柱"标出"今天在哪"
                            isToday && todayTint != null -> Modifier.background(
                                todayTint.copy(alpha = todayHeaderAlpha),
                                RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp),
                            )
                            else -> Modifier
                        },
                    ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = ScheduleText.weekdayName(d).removePrefix("周"),
                        style = MaterialTheme.typography.labelMedium.copy(shadow = labelShadow),
                        color = if (todayChip) MaterialTheme.colorScheme.onPrimary else labelColor,
                        fontWeight = if (todayChip) FontWeight.Bold else FontWeight.Normal,
                    )
                    // 日期：10-01 这种写法（带月份、补零）。今天那一列用主色 + 加粗标出来
                    if (date != null) {
                        Text(
                            text = ScheduleText.dayLabel(date),
                            fontSize = 9.sp,
                            lineHeight = 11.sp,
                            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                            color = when {
                                todayChip -> MaterialTheme.colorScheme.onPrimary
                                isToday -> MaterialTheme.colorScheme.primary
                                else -> labelColor
                            },
                            style = LocalTextStyle.current.copy(shadow = labelShadow),
                        )
                    }
                }
            }
        }

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = DOCK_CLEARANCE),
        ) {
            val gridLine = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            Row(
                modifier = Modifier.fillMaxWidth().drawBehind {
                    val unitW = UNIT_COL_WIDTH.toPx()
                    val rowH = cellH.toPx()
                    val gapPx = gap.toPx()
                    val stroke = 0.7.dp.toPx()
                    val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                    // 横向虚线：每节课的上边界 + 最后一节的下边界
                    for (i in 0 until 10) {
                        val y = (rowH + gapPx) * i
                        drawLine(gridLine, Offset(0f, y), Offset(size.width, y), stroke, pathEffect = dash)
                    }
                    drawLine(
                        gridLine,
                        Offset(0f, size.height),
                        Offset(size.width, size.height),
                        stroke,
                        pathEffect = dash,
                    )
                    // 纵向虚线：时间列与各天之间
                    val dayCount = days.count()
                    val dayW = (size.width - unitW) / dayCount
                    for (i in 0..dayCount) {
                        val x = unitW + dayW * i
                        drawLine(gridLine, Offset(x, 0f), Offset(x, size.height), stroke, pathEffect = dash)
                    }
                },
            ) {
                // 左侧节次列：固定 10 格，与右侧各天严格对齐
                Column(
                    modifier = Modifier.width(UNIT_COL_WIDTH),
                    verticalArrangement = Arrangement.spacedBy(gap),
                ) {
                    for (unit in 1..10) {
                        Column(
                            modifier = Modifier.fillMaxWidth().height(cellH),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = "$unit",
                                style = MaterialTheme.typography.labelMedium.copy(shadow = labelShadow),
                            )
                            periods.firstOrNull { it.indexNo == unit }?.let {
                                // 起止放在同一行，避免行高不够时和时间数字叠在一起
                                Text(
                                    text = "${it.startText}-${it.endText}",
                                    fontSize = 7.sp,
                                    lineHeight = 9.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    color = labelColor,
                                    style = LocalTextStyle.current.copy(shadow = labelShadow),
                                )
                            }
                        }
                    }
                }

                // 每天一列 —— 只有按列排布才可能把跨节次的课画成一个连续的整块
                for (day in days) {
                    val isTodayColumn = weekMonday?.plusDays((day - 1).toLong()) == today
                    DayColumn(
                        modifier = Modifier.weight(1f).then(
                            // 今天整列铺一层淡底色，和表头的强调连成一根"立柱"；
                            // 网格部分比表头更淡，不抢课程块本身的颜色。
                            // 照片底/单色模式下不铺（见 todayBodyTint 的说明）
                            if (isTodayColumn && todayBodyTint != null) {
                                Modifier.background(todayBodyTint)
                            } else {
                                Modifier
                            },
                        ),
                        day = day,
                        sessions = sessions,
                        periods = periods,
                        prefs = prefs,
                        navBoundKeys = navBoundKeys,
                        cellH = cellH,
                        gap = gap,
                        dark = dark,
                        todayIso = todayIso,
                        now = now,
                        conflictChoices = conflictChoices,
                        nestedMode = nestedMode,
                        scopeKey = scopeKey,
                        nextRingId = nextRingSession?.id,
                        nextRingColor = nextRingColor,
                        onBlockClick = onBlockClick,
                        onNestedBadgeClick = onNestedBadgeClick,
                        onBlockLongClick = onBlockLongClick,
                    )
                }
            }
        Spacer(Modifier.height(16.dp))
        } // 关闭可滚动区（表头在上面，不跟着滚）
    } // 关闭外层 Column
} // 关闭 ScheduleGrid

/**
 * 一天的列。
 *
 * 按实际占用集合切段；普通课程仍合并成整块，重叠部分显示冲突占位或本地选择。
 * 块高仍为节数 × 行高 + 内部间隙，各天与左侧节次列严格对齐。
 */
@Composable
private fun DayColumn(
    modifier: Modifier,
    day: Int,
    sessions: List<Session>,
    periods: List<Period>,
    prefs: UiPrefs,
    /** 已绑定教室导航点的课程键；格子顶部画小箭头用 */
    navBoundKeys: Set<String> = emptySet(),
    cellH: Dp,
    gap: Dp,
    dark: Boolean,
    todayIso: String,
    now: LocalTime,
    conflictChoices: List<ConflictDisplayChoice>,
    /** 课内安排的全局开关（设置页那项） */
    nestedMode: NestedDisplayMode? = null,
    scopeKey: String? = null,
    onBlockClick: (ScheduleBlock) -> Unit,
    /** 点格子上的课内安排章 → 看这节课的全部安排 */
    onNestedBadgeClick: (ScheduleBlock) -> Unit = {},
    /** 长按课程块 → 打开「教室导航」小窗（1.0.9） */
    onBlockLongClick: (ScheduleBlock) -> Unit = {},
    /** 「次节课光圈」要落在哪一节（session id）；null = 没有临近的课 */
    nextRingId: String? = null,
    /** 次节课光圈颜色（用户挑的显式色，不跟主题/强调色漂移） */
    nextRingColor: Color = Color.Unspecified,
) {
    val corner = RoundedCornerShape(9.dp)
    val blocks = remember(sessions, day, conflictChoices, nestedMode, scopeKey) {
        scheduleBlocks(
            sessions.filter { it.weekday == day },
            conflictChoices,
            scopeKey = scopeKey,
            nestedMode = nestedMode,
        ).associateBy { it.startUnit }
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        var unit = 1
        while (unit <= 10) {
            val block = blocks[unit]
            if (block == null) {
                Box(Modifier.fillMaxWidth().height(cellH))
                unit += 1
                continue
            }
            val session = block.displaySession
            val span = block.endUnit - block.startUnit + 1
            CourseBlock(
                session = session,
                span = span,
                height = cellH * span + gap * (span - 1),
                prefs = prefs,
                corner = corner,
                periods = periods,
                dark = dark,
                live = prefs.liveOutlineEnabled &&
                    (if (block.showPlaceholder) block.sessions else listOf(session)).any {
                        isLiveNow(it.copy(startUnit = block.startUnit, endUnit = block.endUnit), periods, todayIso, now)
                    },
                conflict = block.takeIf { it.isConflict },
                nestedBlock = block.takeIf { it.hasNested },
                // 次节课光圈：冲突占位块里可能同时排着「下一节」，所以按整个块包含的课判断
                nextUp = nextRingId != null &&
                    (if (block.showPlaceholder) block.sessions else listOf(session)).any { it.id == nextRingId },
                nextUpColor = nextRingColor,
                hasNavPoint = navBoundKeys.contains(
                    com.palmzzu.app.domain.AmapNav.classKey(
                        session.courseCode,
                        session.courseName,
                        session.roomText,
                    ),
                ),
                onClick = { onBlockClick(block) },
                onNestedBadgeClick = { onNestedBadgeClick(block) },
                onLongClick = { onBlockLongClick(block) },
            )
            unit += span
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CourseBlock(
    session: Session,
    span: Int,
    height: Dp,
    prefs: UiPrefs,
    corner: Shape,
    periods: List<Period>,
    dark: Boolean,
    live: Boolean,
    conflict: ScheduleBlock? = null,
    /** 非空 = 这节课里排了课内安排（issue #26），右下角画同色系计数章 */
    nestedBlock: ScheduleBlock? = null,
    /** 这节课已绑定教室导航点 → 顶部居中画一枚小箭头（1.1.6） */
    hasNavPoint: Boolean = false,
    /** 这节课是「下一节」且已进入提前窗口 → 套一圈彩色描边（样式与「正在上的课」一致） */
    nextUp: Boolean = false,
    /** 次节课光圈颜色；未指定 = 画不出来（视为关闭） */
    nextUpColor: Color = Color.Unspecified,
    onClick: (Session) -> Unit,
    /** 点课内安排章 → 打开「这节课的 N 条安排」浮层 */
    onNestedBadgeClick: () -> Unit = {},
    /** 长按整块 → 教室导航小窗（1.0.9；默认空实现，桌面小组件等复用方不受影响） */
    onLongClick: () -> Unit = {},
) {
    val placeholder = conflict?.showPlaceholder == true
    val isExam = session.source == SOURCE_EXAM
    val examColors = if (isExam) {
        AuiExamPalette.colors(session.color?.toIntOrNull() ?: 0, dark)
    } else {
        null
    }
    val courseColors = if (placeholder || isExam || session.source == SOURCE_PLAN ||
        prefs.colorMode == CourseColorMode.SINGLE
    ) {
        null
    } else {
        AuiCoursePalette.colors(session.courseCode, dark)
    }
    val bg = when {
        // 冲突是状态，独立于课程代码与单色偏好；只在未选择显示课程时突出。
        placeholder -> MaterialTheme.colorScheme.errorContainer
        // 考试用独立多色盘，不受“课程配色=单色”影响（保证多场考试可区分）
        isExam -> examColors?.background ?: MaterialTheme.colorScheme.surface
        // 普通自定义日程用用户自己挑的颜色，不受"课程配色"设置影响 ——
        // 挑完就得一直是他挑的那个色，不能被"单色模式"改掉
        session.source == SOURCE_PLAN ->
            planBlockColor(session.color, dark)
        prefs.colorMode == CourseColorMode.SINGLE -> MaterialTheme.colorScheme.secondaryContainer
        else -> courseColors?.background ?: MaterialTheme.colorScheme.surface
    }
    val contentColor = when {
        placeholder -> MaterialTheme.colorScheme.onErrorContainer
        isExam -> examColors?.content ?: MaterialTheme.colorScheme.onSurface
        session.source == SOURCE_PLAN -> MaterialTheme.colorScheme.onSurface
        prefs.colorMode == CourseColorMode.SINGLE -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> courseColors?.content ?: MaterialTheme.colorScheme.onSurface
    }
    // 「正在上的课」描边（借鉴 Sked 的 liveCourseOutline）；否则按设置画实线/虚线/不画。
    // 「次节课光圈」复用同一套描边样式（同圆角、同宽度），只是换成用户挑的颜色；
    // 优先级排在 live 之后：课一开始，live 就把这一圈接管过去（需求：到点收掉次节光圈）。
    val decoration = when {
        placeholder -> Modifier.border(
            (if (live) maxOf(2, prefs.liveOutlineWidth) else 2).dp,
            MaterialTheme.colorScheme.error,
            corner,
        )
        live -> Modifier.border(prefs.liveOutlineWidth.dp, MaterialTheme.colorScheme.primary, corner)
        nextUp && nextUpColor != Color.Unspecified ->
            Modifier.border(prefs.liveOutlineWidth.dp, nextUpColor, corner)
        prefs.blockBorder == BlockBorder.SOLID ->
            Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, corner)
        prefs.blockBorder == BlockBorder.DASHED ->
            Modifier.dashedBorder(MaterialTheme.colorScheme.outline)
        else -> Modifier
    }
    val visibleNested = nestedBlock?.visibleNested.orEmpty()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .background(bg, corner)
            .then(
                if (live) {
                    Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.09f), corner)
                } else {
                    Modifier
                },
            )
            // 裁剪到圆角：块内子元素（右上角「实·冲」角标、右下角课内安排章）都贴着边，
            // 不裁会在圆角处露出方角
            .clip(corner)
            .then(decoration)
            .then(if (conflict != null) Modifier.semantics(mergeDescendants = true) {
                contentDescription = if (isExam) {
                    "考试与其他安排时间重叠：" + session.courseName + "，点击查看考试详情"
                } else {
                    "课程冲突：" + conflict.sessions.joinToString("、") { it.courseName } +
                        if (placeholder) "，点击查看冲突详情" else "，当前显示${session.courseName}，点击更改显示"
                }
            } else if (nestedBlock != null) Modifier.semantics(mergeDescendants = true) {
                contentDescription = session.courseName + "，另有 " + visibleNested.size + " 条课内安排"
            } else Modifier)
            .combinedClickable(
                onClick = { onClick(session) },
                onLongClick = onLongClick,
            ),
    ) {
        // 实验/见习/考试标记：右上角小角标。以前用文字后缀「（实验）」，窄格里会把课名
        // 挤到截断（issue #6 的「微机原理及接口技术（实…」），角标不占文字区。
        if (!placeholder && (session.experiment || isExam || conflict != null)) {
            Text(
                text = listOfNotNull(
                    if (isExam) "考" else null,
                    if (session.experiment) "实" else null,
                    if (conflict != null) "冲" else null,
                ).joinToString("·"),
                fontSize = 7.sp,
                lineHeight = 8.sp,
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 1.dp, end = 1.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(3.dp))
                    .padding(horizontal = 2.dp),
            )
        }
        // 顶部导航点小箭头：只占块内上沿一条窄带，顶到文字之前，
        // 不压字、不出块（1.1.6）
        if (!placeholder && hasNavPoint) {
            // 1.1.6 修订：箭头外面套一枚 12dp 细圆环，位置不变、仍然只占块内上沿
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 1.dp)
                    .size(12.dp)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.ArrowUpward,
                    contentDescription = "已绑定教室导航点",
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                    modifier = Modifier.size(7.dp),
                )
            }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .padding(horizontal = 2.dp)
                .then(if (hasNavPoint) Modifier.padding(top = 13.dp) else Modifier)
                .align(Alignment.Center),
        ) {
                // 长课名（研究生常是班级名）自动小一号：行数不变、每行装得更多，
                // 比"放开行数撑爆格子"稳（issue #6）
                val nameFont = (prefs.courseFontSp + ScheduleText.fontAdjust(session.courseName))
                    .coerceAtLeast(prefs.courseFontSp - 2)
                if (placeholder) {
                    ConflictPlaceholderTitle(prefs)
                    ConflictCourseNames(conflict!!.sessions, prefs, span)
                } else Text(
                    text = session.courseName,
                    fontSize = nameFont.sp,
                    lineHeight = (nameFont + 2).sp,
                    // 合并后的块更高可以多放几行；单节块 3 行也放得下
                    // （紧凑 34.5dp + 副行 ≈ 44dp < 48dp；标准 39 + 10.5 < 54）
                    maxLines = if (span >= 2) 4 else 3,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    color = contentColor,
                    fontWeight = FontWeight.SemiBold,
                )
                val secondary = buildList {
                    if (isExam) {
                        // 考试：精确起止时间永远显示（网格节次只是近似位置）；
                        // 地点按“课名+地点”模式且块跨多节时再占一行，单节块只留时间。
                        val time = session.startTime?.takeIf { it.isNotBlank() }?.let { st ->
                            val et = session.endTime?.takeIf { it.isNotBlank() }
                            when {
                                // 跨多节的块：在破折号处换行，避免窄格里把 “11:00” 从中间折断
                                et != null && span >= 2 -> "$st–\n$et"
                                et != null -> "$st–$et"
                                else -> st
                            }
                        }
                        time?.let { add(SlotText.Kind.TIME to it) }
                        if (prefs.courseTextMode != CourseTextMode.NAME && span >= 2) {
                            add(SlotText.Kind.ROOM to ScheduleText.tidyPlace(session.roomText))
                        }
                    } else {
                        // 本科格子按作者的设计只放地点（教师名长、格子小，详情页能看到）。
                        // 研究生课表用户要求看到主讲老师；单节课的块太矮，只在跨节次（span >= 2）时加，
                        // 避免把课名挤掉。
                        if (session.source == SOURCE_GMS && span >= 2) {
                            session.teacherName?.takeIf { it.isNotBlank() }
                                ?.let { add(SlotText.Kind.TEACHER to it) }
                        }
                        if (prefs.courseTextMode != CourseTextMode.NAME) {
                            add(SlotText.Kind.ROOM to ScheduleText.tidyPlace(session.roomText))
                        }
                    }
                }
                if (!placeholder) secondary.forEachIndexed { index, (kind, line) ->
                    if (line == null) return@forEachIndexed
                    // 地点自适应（issue #6）：超长先缩一号、再「保头保尾」缩写（楼名…房号），
                    // 行数按块高给（跨节 3 行、单节 1 行）；教师名维持单行。
                    val text = when (kind) {
                        SlotText.Kind.ROOM -> ScheduleText.abbreviatePlace(
                            line,
                            maxWeighted = if (span >= 2) 26 else 12,
                        ) ?: line
                        else -> line
                    }
                    val roomFont = when (kind) {
                        SlotText.Kind.ROOM -> {
                            (prefs.roomFontSp + ScheduleText.fontAdjust(text))
                                .coerceAtLeast(prefs.roomFontSp - 1)
                        }
                        // 准确时段要在窄格里尽量完整显示，字号略小一号
                        SlotText.Kind.TIME -> (prefs.roomFontSp - 1f).coerceIn(7f, 8f)
                        else -> prefs.roomFontSp
                    }
                    val maxLines = when (kind) {
                        SlotText.Kind.ROOM -> if (span >= 2) 3 else 1
                        SlotText.Kind.TIME -> if (span >= 2) 2 else 1
                        else -> 1
                    }
                    Text(
                        text = text,
                        fontSize = roomFont.sp,
                        lineHeight = (roomFont + 1.5f).sp,
                        maxLines = maxLines,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        color = contentColor.copy(alpha = 0.72f),
                    )
                }
            }
            // 课内安排标记（issue #26 第 7 版）：右下角「同色系章」，点开看这节课的全部安排。
            if (!placeholder) {
                NestedPlanBadge(
                    plans = visibleNested,
                    courseCode = session.courseCode,
                    dark = dark,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 2.dp, bottom = 4.dp),
                    onClick = onNestedBadgeClick,
                )
            }
        }
    }

    /**
     * 课内安排在格子右下角的**可点标记**（issue #26，第 7 版「同色系章」）。
     *
     * 形态：`N == 1` 是一枚 9dp 实心圆点（不写数字，一个点比 "1" 更省地方、
     * 也更能被扫到）；`N >= 2` 是 12dp 高的小章，写条数（`>= 10` 记作 `9+`）。
     * 点击打开 [NestedPlansSheet] 列全，逐条可编辑。
     *
     * 为什么去掉 `+`：这是**计数**（这节排了几条），不是 Google Calendar 那种
     * "还有 N 条没显示、点开看更多"的溢出提示；写了 `+` 会让人以为格子里
     * 藏了别的课没画出来。
     *
     * 位置放**右下角**：左下角贴节次列、右上角被「实·冲」角标占着。
     *
     * 配色：徽标取课程色板的内容色，文字用 surface，保持与课块同族且对比稳定。
     */
    @Composable
    private fun NestedPlanBadge(
        plans: List<Session>,
        /** 宿主课程代码：徽标取它的色相，才和所在课块同族 */
        courseCode: String,
        /** 与宿主课块同一个深浅口径（CourseBlock 已经算好），避免章与块一深一浅 */
        dark: Boolean,
        modifier: Modifier = Modifier,
        onClick: () -> Unit,
    ) {
        if (plans.isEmpty()) return
        val count = plans.size
        val description = "查看这节的 $count 条课内安排"
        val badgeColor = AuiCoursePalette.colors(courseCode, dark).content
        val textColor = MaterialTheme.colorScheme.surface
        val badge = Modifier
            .clip(if (count == 1) CircleShape else RoundedCornerShape(4.dp))
            .background(badgeColor)
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = description
                role = Role.Button
            }
        if (count == 1) {
            // 一个点：9dp 实心圆，不写数字（"1" 在 43dp 的格里几乎读不出来）
            Box(modifier.then(badge).size(9.dp))
        } else {
            Box(
                modifier = modifier.then(badge).height(12.dp).padding(horizontal = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (count > 9) "9+" else "$count",
                    fontSize = 9.sp,
                    lineHeight = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = textColor,
                    softWrap = false,
                )
            }
        }
    }

/** 副行的种类：教师 / 地点（地点才享受换行与缩写待遇） */
private object SlotText {
    enum class Kind { TEACHER, ROOM, TIME }
}

/**
 * 编辑框里的一个教室字段：同一时段里**教室相同**的教学周合成一组；
 * 单双周换教室（单周 302、双周 405）会拆成多组、各自带周次，
 * 覆盖键随之带上周次，互不串扰。[wholeSlot] = 该时段只有一种教室 → 一条覆盖管全部周。
 */
internal data class RoomEditSlot(
    val weekday: Int,
    val startUnit: Int,
    val endUnit: Int,
    val room: String?,
    val weeks: List<Int>,
    val wholeSlot: Boolean,
) {
    /** 与 [DisplayOverridesView.rooms] / [ScheduleViewModel.applyDisplayEdits] 约定的键 */
    val editKey: String
        get() = "$weekday|$startUnit" +
            (if (wholeSlot) "" else "|" + weeks.joinToString(","))

    /** 初始值：精确周的覆盖 → 全部周的覆盖 → 教务原值 */
    fun initialValue(rooms: Map<String, String>): String =
        rooms[editKey] ?: rooms["$weekday|$startUnit"] ?: room.orEmpty()
}

/** 按「时段 → 教室」两级归并出可编辑字段（与详情页分时段明细同一套思路） */
internal fun roomEditSlots(sessions: List<Session>): List<RoomEditSlot> =
    sessions.groupBy { it.weekday to it.startUnit }
        .flatMap { (slot, sameSlot) ->
            val byRoom = sameSlot.groupBy { it.roomText ?: "" }
            val groups = (if (byRoom.size == 1) listOf(sameSlot) else byRoom.values.toList())
                .map { g ->
                    val head = g.first()
                    RoomEditSlot(
                        weekday = slot.first,
                        startUnit = slot.second,
                        endUnit = head.endUnit,
                        room = head.roomText,
                        weeks = g.map { it.weekIndex }.distinct().sorted(),
                        wholeSlot = byRoom.size == 1,
                    )
                }
            groups
        }
        .sortedWith(compareBy({ it.weekday }, { it.startUnit }, { it.weeks.firstOrNull() ?: 0 }))

/**
 * 编辑一门课的**本地显示**（issue #6 保底）：课程名 + 各时段教室。
 * 只改本机显示，教务刷新不会覆盖；留空 = 恢复教务原值。
 * 同一时段不同周教室不同时按教室拆成多个字段（键带周次），不会互相覆盖。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditDisplayDialog(
    course: Course,
    overrides: DisplayOverridesView?,
    onDismiss: () -> Unit,
    onSave: (String, Map<String, String>) -> Unit,
) {
    var name by remember(course) { mutableStateOf(overrides?.name ?: course.nameZh) }
    val slots = remember(course) { roomEditSlots(course.sessions) }
    val rooms = remember(course) {
        val initial = slots.associate { it.editKey to it.initialValue(overrides?.rooms ?: emptyMap()) }
        mutableStateMapOf(*initial.toList().toTypedArray())
    }
    // 多教室的时段（单双周换教室这类）要提示一次，用户才知道为什么拆成了几个字段
    val multiSlots = remember(course) {
        slots.groupBy { it.weekday to it.startUnit }
            .filterValues { it.size > 1 }
            .map { it.key }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑显示（仅本机）") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "改的是显示，不改教务数据；刷新课表不会被覆盖。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(24) },
                    label = { Text("课程名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                slots.forEachIndexed { i, s ->
                    val key = s.editKey
                    if ((s.weekday to s.startUnit) in multiSlots &&
                        slots.getOrNull(i - 1)?.let { it.weekday to it.startUnit } != (s.weekday to s.startUnit)
                    ) {
                        Text(
                            text = "该时段不同周教室不同，已按周拆分：",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Text(
                        text = if (s.wholeSlot) {
                            "${ScheduleText.weekdayName(s.weekday)} ${s.startUnit}-${s.endUnit} 节"
                        } else {
                            "${ScheduleText.weekdayName(s.weekday)} ${s.startUnit}-${s.endUnit} 节 · " +
                                ScheduleText.compressWeeks(s.weeks)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    OutlinedTextField(
                        value = rooms[key].orEmpty(),
                        onValueChange = { rooms[key] = it.take(20) },
                        label = { Text("教室（清空恢复默认）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name.trim(), rooms.toMap()) }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** 这节课此刻正在上 —— 供「正在上的课」描边使用。按真实日期判断，调休也正确。 */
private fun isLiveNow(
    s: Session,
    periods: List<Period>,
    todayIso: String,
    now: LocalTime,
): Boolean {
    if (s.date != todayIso) return false
    val startText = periods.firstOrNull { it.indexNo == s.startUnit }?.startText ?: s.startTime ?: return false
    val endText = periods.firstOrNull { it.indexNo == s.endUnit }?.endText ?: s.endTime ?: return false
    val start = runCatching { LocalTime.parse(startText) }.getOrNull() ?: return false
    val end = runCatching { LocalTime.parse(endText) }.getOrNull() ?: return false
    return !now.isBefore(start) && !now.isAfter(end)
}

/**
 * 圆角虚线描边。
 *
 * Compose 没有内置虚线组件，用 drawBehind + dashPathEffect 自己画。
 * 虚线用来把相邻、颜色接近的课程块分开，避免连成一片看不出边界。
 */
private fun Modifier.dashedBorder(
    color: Color,
    dash: Dp = 4.dp,
    gap: Dp = 3.dp,
    strokeWidth: Dp = 1.dp,
    radius: Dp = 6.dp,
): Modifier = drawBehind {
    drawRoundRect(
        color = color,
        cornerRadius = CornerRadius(radius.toPx(), radius.toPx()),
        style = Stroke(
            width = strokeWidth.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash.toPx(), gap.toPx())),
        ),
    )
}

@Composable
private fun NoSemesterBlock(
    loggedIn: Boolean,
    loading: Boolean,
    gradMode: Boolean,
    gmsLessons: List<com.palmzzu.app.domain.GradLesson>,
    gmsBusy: Boolean,
    gmsError: String?,
    gmsDialogOpen: Boolean,
    onLogin: () -> Unit,
    onRefresh: () -> Unit,
    onGmsLogin: () -> Unit,
    onGmsRefresh: () -> Unit,
    onGmsDialogDismiss: () -> Unit,
    onGmsAdopt: () -> Unit,
    onGradFallback: () -> Unit,
    onGradBack: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when {
            // 研究生：本科教务对这个账号没有角色，课表在研究生院那套系统里。
            // 这里显示的是「本周课表」—— 那个接口由服务端按当前周返回，所以不需要日期。
            gradMode -> {
                Text("研究生课表", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "你的账号在本科教务里没有课表权限 —— 研究生课表在研究生院系统里。" +
                        "登录用的是学校统一身份认证，密码输在学校自己的页面上。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                when {
                    gmsBusy -> CircularProgressIndicator(modifier = Modifier.size(26.dp))
                    gmsLessons.isEmpty() -> Button(onClick = onGmsLogin) { Text("登录研究生系统") }
                    else -> {
                        gmsLessons
                            .sortedWith(compareBy({ it.weekday }, { it.period }))
                            .forEach { l ->
                                Text(
                                    "周${weekdayZh(l.weekday)} · 第${l.period}节 · ${l.courseName}",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = onGmsRefresh) { Text("刷新本周课表") }
                    }
                }
                if (gmsError != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        gmsError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (gmsDialogOpen) {
                    com.palmzzu.app.ui.diag.GmsProbeDialog(
                        onDismiss = onGmsDialogDismiss,
                        onReport = { onGmsAdopt() },
                        loginMode = true,
                    )
                }
                Spacer(Modifier.height(18.dp))
                TextButton(onClick = onGradBack) { Text("返回本科生课表") }
            }

            // 未登录必须排在 loading 之前：否则「未登录 + 本地无缓存」会一直停在转圈态，
            // 登录入口永远出不来（2026-12-08 用户反馈：未登录进课表页只看到"正在获取课表…"）。
            !loggedIn -> {
                Text("未登录", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "登录后可以查看课表、今日课程与教学周。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                Button(onClick = onLogin) {
                    Icon(Icons.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("登录")
                }
            }

            loading -> {
                CircularProgressIndicator(modifier = Modifier.size(28.dp))
                Spacer(Modifier.height(12.dp))
                Text("正在获取课表…", style = MaterialTheme.typography.bodyMedium)
            }

            else -> {
                Text("暂时没有课表数据", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(12.dp))
                Button(onClick = onRefresh) { Text("重新获取") }
            }
        }

        // 兜底入口：学籍探测判不出来（校外网络、接口异常等）时，这里是他唯一的出路。
        // 做成次要的文字按钮放在最下面：本科生课表正常时压根到不了这个页面，不会被打扰。
        if (!gradMode) {
            Spacer(Modifier.height(22.dp))
            TextButton(onClick = onGradFallback) {
                Text("我是研究生，课表在研究生院系统")
            }
        }
    }
}

/** 1..7 → 一..日 */
private fun weekdayZh(d: Int): String = when (d) {
    1 -> "一"
    2 -> "二"
    3 -> "三"
    4 -> "四"
    5 -> "五"
    6 -> "六"
    else -> "日"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CourseDetailSheet(
    course: Course,
    onDismiss: () -> Unit,
    /** 该课的显示覆盖（issue #6 保底）；有则显示「已自定义」与编辑/恢复入口 */
    overrides: DisplayOverridesView? = null,
    onApplyEdits: ((Course, String, Map<String, String>) -> Unit)? = null,
    onResetOverrides: ((Course) -> Unit)? = null,
    beforeDetails: @Composable () -> Unit = {},
    /** 这节课里已经排了哪些安排（issue #26）；空 = 没有 */
    nestedPlans: List<Session> = emptyList(),
    /** 点「＋ 添加课内安排」：把这节课的时段预填进新建框；null = 不显示入口 */
    onAddNestedPlan: ((Course) -> Unit)? = null,
    onNestedPlanClick: ((Session) -> Unit)? = null,
) {
    var editOpen by remember(course) { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var closing by remember(course) { mutableStateOf(false) }
    // 详情里跳到别处（开始记录 / 加课内安排 / 编辑安排）前，先播完弹层退场再改父状态。
    val closeThen: (() -> Unit) -> Unit = { action ->
        if (!closing) {
            closing = true
            scope.launch {
                sheetState.hide()
                action()
            }
        }
    }
    if (editOpen && onApplyEdits != null) {
        EditDisplayDialog(
            course = course,
            overrides = overrides,
            onDismiss = { editOpen = false },
            onSave = { name, rooms ->
                onApplyEdits(course, name, rooms)
                editOpen = false
            },
        )
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            beforeDetails()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    course.nameZh,
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (overrides?.any == true) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "已自定义",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                                RoundedCornerShape(4.dp),
                            )
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
            // 显示编辑（issue #6 保底）：楼名重复、地点太长这类显示问题，用户可自己改成顺眼的
            if (onApplyEdits != null) {
                Row {
                    TextButton(onClick = { editOpen = true }) {
                        Icon(Icons.Filled.Edit, contentDescription = null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (overrides?.any == true) "改显示" else "编辑显示")
                    }
                    if (overrides?.any == true && onResetOverrides != null) {
                        TextButton(onClick = { onResetOverrides(course) }) { Text("恢复默认") }
                    }
                }
            }
            if (course.teachers.isNotEmpty()) {
                DetailRow("教师", course.teachers.joinToString("、"))
            }
            val rooms = course.roomTexts.mapNotNull { ScheduleText.tidyPlace(it) }.distinct()
            if (rooms.isNotEmpty()) DetailRow("地点", rooms.joinToString("、"))
            val clock = course.sessions.firstOrNull()?.let { s ->
                listOfNotNull(s.startTime, s.endTime).takeIf { it.size == 2 }?.joinToString("–")
            }
            DetailRow("时间", listOfNotNull(ScheduleText.timeSlots(course.slots), clock).joinToString(" · "))
            DetailRow("周次", ScheduleText.compressWeeks(course.weeks))
            // 研究生课程没有课程号时，mapper 会用课程名当 key；别把课程名再显示成"课程代码"
            if (course.code.isNotBlank() && course.code != course.nameZh) {
                DetailRow("课程代码", course.code)
            }
            course.openDepartment?.takeIf { it.isNotBlank() }?.let { DetailRow("开课院系", it) }

            // 计划 vs 实际：计划 = 每周课表时长，实际 = 这门课累计的番茄钟时长
            CourseFocusSection(course = course, onStartFocus = { closeThen(onDismiss) })

            // 课内安排（issue #26）：在这节课里排的事（写作业/自习），和课程一起显示在同一个格子
            if (onAddNestedPlan != null || nestedPlans.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("这节课的安排", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    if (onAddNestedPlan != null) {
                        TextButton(onClick = { closeThen { onAddNestedPlan(course) } }) {
                            Icon(Icons.Filled.Add, contentDescription = null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("添加课内安排")
                        }
                    }
                }
                Text(
                    text = "排在这节课里的日程会和课程显示在同一个格子（课名在上、安排在下），不再算课程冲突。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (nestedPlans.isEmpty()) {
                    Text(
                        text = "还没有安排。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                nestedPlans.forEach { plan ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(plan.courseName, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "${plan.startUnit}–${plan.endUnit} 节 · ${ScheduleText.compressWeeks(listOf(plan.weekIndex))}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (onNestedPlanClick != null) {
                            TextButton(onClick = { closeThen { onNestedPlanClick(plan) } }) { Text("编辑") }
                        }
                    }
                }
            }

            // 按「时段 → (地点, 教师)」归并：整学期都一样就只列一行，真的不同才拆开。
            // 只有一行时没必要显示（上面的汇总已经说清楚了）。
            val slotLines = course.sessions.toSlotLines()
            if (slotLines.size > 1) {
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Text("分时段明细", style = MaterialTheme.typography.titleSmall)
                slotLines.forEach { line ->
                    val unitText =
                        if (line.startUnit == line.endUnit) "${line.startUnit}节"
                        else "${line.startUnit}-${line.endUnit}节"
                    val detail = listOfNotNull(
                        line.room,
                        line.teacher,
                        ScheduleText.compressWeeks(line.weeks),
                    ).joinToString(" · ")
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Text(
                            text = "${ScheduleText.weekdayName(line.weekday)} $unitText",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.width(104.dp),
                        )
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 课程详情里的「计划 vs 实际」。
 *
 * 计划 = 每周课表上这门课的时长；实际 = 这门课累计的番茄钟专注时长。
 * 关联靠 [Session] 的 contextRef（`course:<key>`）—— 从课表点"开始专注"时写进去的。
 */
@Composable
private fun CourseFocusSection(course: Course, onStartFocus: () -> Unit) {
    val records by AppGraph.focusRepository
        .observeRecords(0L)
        .collectAsStateWithLifecycle(initialValue = emptyList<FocusRecord>())

    val ref = "course:${course.key}"
    val focusedSeconds = records
        .filter { it.contextRef == ref && it.phase == Phase.FOCUS }
        .sumOf { it.actualSeconds }
    val plannedMinutes = course.sessions
        .distinctBy { Triple(it.weekday, it.startUnit, it.endUnit) }
        .sumOf { minutesBetween(it.startTime, it.endTime) }

    HorizontalDivider(Modifier.padding(vertical = 4.dp))
    Text("计划 vs 实际", style = MaterialTheme.typography.titleSmall)
    if (plannedMinutes > 0) {
        DetailRow("每周课时", FocusStats.humanDuration(plannedMinutes * 60))
    }
    DetailRow(
        // 「番茄钟累计」→「学习时长」：番茄钟那套配置已经删了，这里统计的是
        // 这门课累计记下的学习时长（含课内和课后），叫番茄钟已经不准确
        "学习时长",
        if (focusedSeconds > 0) FocusStats.humanDuration(focusedSeconds) else "还没有记录",
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = {
            // D10：从课表开始 → 地点自动带教室（第一个上课教室）；带不出则沿用上次
            val room = course.roomTexts.mapNotNull { ScheduleText.tidyPlace(it) }.firstOrNull()
            startFocusFor(
                name = course.nameZh,
                contextRef = ref,
                placeKind = if (room != null) "教室" else "",
                placeDetail = room ?: "",
            )
            onStartFocus()
        }) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("开始记录（科目：${course.nameZh}）")
        }
    }
}

/** "08:00" + "09:40" → 100 分钟；拿不到时间就返回 0 */
private fun minutesBetween(start: String?, end: String?): Int {
    val a = parseHhmm(start) ?: return 0
    val b = parseHhmm(end) ?: return 0
    return (b - a).coerceAtLeast(0)
}

private fun parseHhmm(text: String?): Int? {
    val raw = text?.trim().orEmpty()
    val parts = raw.split(":")
    if (parts.size != 2) return null
    val h = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    return h * 60 + m
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(72.dp),
        )
        Text(text = value, style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SemesterSheet(
    semesters: List<Semester>,
    selectedId: Int?,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    // 选学期后先播退场，再写回选择并移除弹层；手势/返回由 M3 自己 hide 后回调。
    val closeThen: (() -> Unit) -> Unit = { action ->
        if (!closing) {
            closing = true
            scope.launch {
                sheetState.hide()
                action()
            }
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
            Text(
                "选择学期",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            semesters.groupBy { it.schoolYear }.forEach { (year, list) ->
                Text(
                    text = year.ifBlank { "其他" },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
                list.forEach { s ->
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clickable { closeThen { onPick(s.id) } },
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = s.displayName,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            if (s.isCurrent) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "本学期",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            if (s.id == selectedId) {
                                Text(
                                    "当前",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekPickerDialog(
    weeks: List<Int>,
    current: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("跳转到教学周") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                weeks.chunked(6).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { w ->
                            val selected = w == current
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .background(
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                    )
                                    .clickable { onPick(w) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("$w", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}


