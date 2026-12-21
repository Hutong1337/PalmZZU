package com.palmzzu.app.ui.todo

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.palmzzu.app.AppGraph
import com.palmzzu.app.domain.TodoDateFormat
import com.palmzzu.app.domain.todo.TodoImportMode
import com.palmzzu.app.domain.todo.TodoKind
import com.palmzzu.app.domain.todo.TodoRepeat
import com.palmzzu.app.domain.todo.TodoRules
import com.palmzzu.app.domain.todo.TodoTask
import com.palmzzu.app.ui.components.AuiChip
import com.palmzzu.app.ui.components.AuiEmptyState
import com.palmzzu.app.ui.components.AuiListRow
import com.palmzzu.app.ui.components.AuiSectionTitle
import com.palmzzu.app.ui.components.AuiSegmented
import com.palmzzu.app.ui.components.AuiTopBar
import com.palmzzu.app.ui.components.AuiTopBarAction
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.theme.AiType
import com.palmzzu.app.ui.theme.LocalDuiTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAB_ALL = 0
private const val TAB_STUDY = 1
private const val TAB_LIFE = 2
private const val TAB_DONE = 3
private const val MAX_BACKUP_CHARS = 3 * 1024 * 1024

private sealed interface TodoEditorTarget {
    data class Standalone(
        val task: TodoTask?,
        val initialKind: TodoKind,
    ) : TodoEditorTarget

    data class Goal(val goal: TodoTask?) : TodoEditorTarget
}

/**
 * 「任务」页：生活随手记 + 学习任务 + 可拆步骤的学习目标。
 *
 * 当前不做账号 / 共享 / 电脑同步；数据只在本机 Room。页面按主题走两套皮肤：
 * DUI 用 Ai 与 Dui 自适应控件，AUI-1.0 / AUI-2.0 自动落到旧的 Button / OutlinedTextField / GlassCard。
 */
@Composable
fun TodoScreen(
    onBack: () -> Unit,
    onOpenAiSettings: () -> Unit = {},
    openId: String? = null,
    vm: TodoViewModel = viewModel(),
) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val aiState by vm.aiState.collectAsStateWithLifecycle()
    val uiPrefs by AppGraph.uiPrefsStore.flow.collectAsStateWithLifecycle(initialValue = null)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val nowLimit = (uiPrefs?.todoNowLimit ?: 3).coerceIn(1, 6)
    val dateFormat = uiPrefs?.todoDateFormat ?: TodoDateFormat.YEAR_MONTH_DAY
    val defaultRemind = uiPrefs?.todoDefaultRemind ?: false
    val defaultRepeat = uiPrefs?.todoDefaultRepeat ?: TodoRepeat.NONE
    val density = LocalDensity.current

    var tab by rememberSaveable { mutableIntStateOf(TAB_ALL) }
    var quickInput by rememberSaveable { mutableStateOf("") }
    var editor by remember { mutableStateOf<TodoEditorTarget?>(null) }
    val recentDone = rememberTodoRecentDoneState()
    val dragState = rememberTodoDragState()
    var notice by remember { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var showBackupSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var pendingExportText by remember { mutableStateOf<String?>(null) }
    var pendingImportRaw by remember { mutableStateOf<String?>(null) }
    var pendingImportCount by remember { mutableStateOf<Int?>(null) }
    var consumedOpenId by rememberSaveable { mutableStateOf<String?>(null) }

    val taskSections = remember(tasks, nowLimit) { TodoRules.sections(tasks, nowLimit) }
    val top3 = taskSections.now
    val restAvailable = taskSections.rest
    val available = remember(tasks) { TodoRules.orderedAvailable(tasks) }
    val goals = remember(tasks) {
        tasks.filter { it.isGoal }.sortedBy { it.createdAt }
    }
    val studyStandalone = remember(available) {
        available.filter { it.todoKind == TodoKind.STUDY && !it.isStep }
    }
    val lifeTasks = remember(tasks) {
        TodoRules.sortForNow(
            tasks.filter {
                !it.isGoal && !it.isStep && it.todoKind == TodoKind.LIFE && it.doneAt == null
            },
        )
    }
    val doneTasks = remember(tasks) {
        tasks.filter { !it.isGoal && it.doneAt != null }.sortedByDescending { it.doneAt }
    }
    val topRows = mergeTodoRows(top3, recentDone.items, TodoRecentSection.TOP, limit = nowLimit)
    val restRows = mergeTodoRows(restAvailable, recentDone.items, TodoRecentSection.REST)
    val studyRows = mergeTodoRows(studyStandalone, recentDone.items, TodoRecentSection.STUDY)
    val lifeRows = mergeTodoRows(lifeTasks, recentDone.items, TodoRecentSection.LIFE)

    // 任务重新回到未完成列表（恢复成功）后，撤掉临时钉住的那一行。
    LaunchedEffect(tasks) {
        recentDone.pruneRestored(tasks)
    }

    // 通知点「打开看看」带 openId 进来：等任务流加载到这条后打开对应编辑页。
    LaunchedEffect(openId, tasks) {
        if (openId.isNullOrBlank() || consumedOpenId == openId) return@LaunchedEffect
        val target = tasks.firstOrNull { it.id == openId } ?: return@LaunchedEffect
        consumedOpenId = openId
        editor = if (target.isGoal) {
            TodoEditorTarget.Goal(target)
        } else {
            TodoEditorTarget.Standalone(target, target.todoKind)
        }
    }

    // 完成后该项在原位置保留 6 秒（对勾仍可点，点了即恢复），超时后再淡出收起。
    // 每条任务在 TodoRecentDoneState 内独立计时，连续完成多条互不影响。

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val content = pendingExportText
        pendingExportText = null
        when {
            uri == null -> Unit
            content == null -> notice = "没有可导出的任务内容"
            else -> scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(content.toByteArray(Charsets.UTF_8))
                            out.flush()
                        } ?: error("openOutputStream null")
                    }.isSuccess
                }
                notice = if (ok) "任务备份已导出" else "导出失败，请重试"
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                        val sb = StringBuilder()
                        val buffer = CharArray(4_096)
                        var total = 0
                        while (true) {
                            val read = reader.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > MAX_BACKUP_CHARS) error("备份文件太大")
                            sb.append(buffer, 0, read)
                        }
                        sb.toString()
                    } ?: error("openInputStream null")
                }.getOrNull()
            }
            if (raw == null) {
                notice = "读取备份文件失败，请重试"
            } else {
                vm.validateBackup(raw) { count ->
                    pendingImportRaw = raw
                    pendingImportCount = count
                }
            }
        }
    }

    fun openExport() {
        showBackupSheet = false
        vm.exportBackup { json ->
            pendingExportText = json
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            exportLauncher.launch("PalmZZu-todo-$stamp.json")
        }
    }

    fun openImport() {
        showBackupSheet = false
        importLauncher.launch(arrayOf("*/*"))
    }

    fun complete(task: TodoTask, section: TodoRecentSection) {
        val position = when (section) {
            TodoRecentSection.TOP -> top3.indexOfFirst { it.id == task.id }
            TodoRecentSection.REST -> restAvailable.indexOfFirst { it.id == task.id }
            TodoRecentSection.STUDY -> studyStandalone.indexOfFirst { it.id == task.id }
            TodoRecentSection.LIFE -> lifeTasks.indexOfFirst { it.id == task.id }
            else -> 0
        }.coerceAtLeast(0)
        vm.completeTask(task.id) { result ->
            if (result != null) {
                recentDone.record(
                    task = result.completed,
                    section = section,
                    position = position,
                )
            }
        }
    }

    fun undoRecent(task: TodoTask) {
        recentDone.pauseTimer(task.id)
        vm.restoreTask(
            id = task.id,
            onFailed = { recentDone.resumeTimer(task.id) },
        )
    }

    fun finishDrag() {
        val task = dragState.task
        val target = dragState.targetSection
        val targetIndex = dragState.targetIndex
        if (task == null || target == null || targetIndex < 0) {
            dragState.clear()
            return
        }
        if (target == dragState.sourceSection && targetIndex == dragState.sourceIndex) {
            dragState.clear()
            return
        }
        vm.reorderTask(
            id = task.id,
            toNow = target == TodoRecentSection.TOP,
            targetIndex = targetIndex,
            nowLimit = nowLimit,
        ) { dragState.clear() }
    }

    // 拖动中按当前行矩形与 现在先做/接下来 分界计算落点（根坐标；拖动期间行矩形冻结）。
    LaunchedEffect(
        dragState.isDragging,
        dragState.pointerY,
        dragState.session,
        dragState.rowRects.size,
        top3,
        restAvailable,
    ) {
        if (!dragState.isDragging) return@LaunchedEffect
        val nowBottom = top3.mapNotNull { dragState.rowRects[it.id]?.bottom }.maxOrNull()
        val restTop = restAvailable.mapNotNull { dragState.rowRects[it.id]?.top }.minOrNull()
        val gap = with(density) { 24.dp.toPx() }
        val boundaryY = when {
            nowBottom != null && restTop != null -> (nowBottom + restTop) / 2f
            nowBottom != null -> nowBottom + gap
            restTop != null -> restTop - gap
            else -> null
        }
        if (boundaryY != null) dragState.updateTarget(top3, restAvailable, boundaryY)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { dragState.updateOverlayOrigin(it.positionInRoot()) },
    ) {
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            AuiTopBar(
                title = "任务",
                onBack = onBack,
                actions = {
                    Box {
                        AuiTopBarAction(
                            icon = Icons.Filled.MoreVert,
                            contentDescription = "更多",
                            onClick = { menuOpen = true },
                        )
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("任务设置") },
                                leadingIcon = {
                                    Icon(Icons.Filled.Tune, contentDescription = null)
                                },
                                onClick = {
                                    menuOpen = false
                                    showSettingsSheet = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("备份与恢复") },
                                leadingIcon = {
                                    Icon(Icons.Filled.FileDownload, contentDescription = null)
                                },
                                onClick = {
                                    menuOpen = false
                                    showBackupSheet = true
                                },
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 顶部：生活随手记（先记一句就保存，其它以后再补）+ 学习入口
            TodoCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TodoTextField(
                        value = quickInput,
                        onValueChange = { quickInput = it },
                        modifier = Modifier.weight(1f),
                        placeholder = "记一句生活小事…",
                        singleLine = true,
                    )
                    TodoButton(
                        text = "记下",
                        onClick = {
                            val clean = quickInput.trim()
                            if (clean.isNotBlank()) {
                                vm.quickAddLife(clean) { quickInput = "" }
                            }
                        },
                        enabled = quickInput.isNotBlank(),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TodoButton(
                        text = "新建学习任务",
                        onClick = { editor = TodoEditorTarget.Standalone(null, TodoKind.STUDY) },
                        modifier = Modifier.weight(1f),
                        style = TodoButtonStyle.Secondary,
                        compact = true,
                    )
                    TodoButton(
                        text = "新建学习目标",
                        onClick = { editor = TodoEditorTarget.Goal(null) },
                        modifier = Modifier.weight(1f),
                        style = TodoButtonStyle.Secondary,
                        compact = true,
                    )
                }
                Text(
                    text = "生活小事先记一句就保存；时间、提醒和重复，点开那一条以后再补。",
                    style = if (LocalDuiTheme) AiType.Meta else AuiType.Meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            AuiSegmented(
                options = listOf("全部", "学习", "生活", "已完成"),
                selectedIndex = tab,
                onSelect = { tab = it },
                modifier = Modifier.fillMaxWidth(),
            )

            notice?.let { text ->
                TodoInlineBanner(
                    text = text,
                    actionLabel = "知道了",
                    onAction = { notice = null },
                )
            }

            when (tab) {
                TAB_ALL -> {
                    if (topRows.isEmpty() && restRows.isEmpty()) {
                        TodoEmptyCard(
                            title = "现在没有要做的事",
                            description = "上面记一句生活小事，或新建一个学习任务 / 学习目标。",
                        )
                    } else {
                        if (topRows.isNotEmpty()) {
                            AuiSectionTitle(text = "现在先做")
                            TodoTaskListCard(
                                rows = topRows,
                                dateFormat = dateFormat,
                                allTasks = tasks,
                                onComplete = { task -> complete(task, TodoRecentSection.TOP) },
                                onRestoreRecent = ::undoRecent,
                                onOpen = { task ->
                                    editor = TodoEditorTarget.Standalone(task, task.todoKind)
                                },
                                drag = dragState,
                                section = TodoRecentSection.TOP,
                                sectionTasks = top3,
                                onDrop = ::finishDrag,
                            )
                        }
                        if (restRows.isNotEmpty()) {
                            AuiSectionTitle(text = "接下来")
                            TodoTaskListCard(
                                rows = restRows,
                                dateFormat = dateFormat,
                                allTasks = tasks,
                                onComplete = { task -> complete(task, TodoRecentSection.REST) },
                                onRestoreRecent = ::undoRecent,
                                onOpen = { task ->
                                    editor = TodoEditorTarget.Standalone(task, task.todoKind)
                                },
                                drag = dragState,
                                section = TodoRecentSection.REST,
                                sectionTasks = restAvailable,
                                onDrop = ::finishDrag,
                            )
                        }
                    }
                }

                TAB_STUDY -> {
                    if (goals.isEmpty() && studyRows.isEmpty()) {
                        AuiEmptyState(
                            title = "还没有学习任务",
                            description = "可以直接建一条学习任务，也可以把大目标拆成按顺序的小步骤。",
                            icon = Icons.Filled.CheckCircle,
                            actionText = "新建学习目标",
                            onAction = { editor = TodoEditorTarget.Goal(null) },
                        )
                    } else {
                        if (goals.isNotEmpty()) {
                            AuiSectionTitle(text = "学习目标")
                            goals.forEach { goal ->
                                TodoGoalCard(
                                    goal = goal,
                                    tasks = tasks,
                                    dateFormat = dateFormat,
                                    onComplete = { step -> complete(step, TodoRecentSection.GOAL) },
                                    onOpenStep = { step ->
                                        editor = TodoEditorTarget.Standalone(step, TodoKind.STUDY)
                                    },
                                    onEditGoal = { editor = TodoEditorTarget.Goal(goal) },
                                    recentDone = recentDone.items,
                                    onRestoreRecent = ::undoRecent,
                                )
                            }
                        }
                        if (studyRows.isNotEmpty()) {
                            AuiSectionTitle(text = "学习任务")
                            TodoTaskListCard(
                                rows = studyRows,
                                dateFormat = dateFormat,
                                allTasks = tasks,
                                onComplete = { task -> complete(task, TodoRecentSection.STUDY) },
                                onRestoreRecent = ::undoRecent,
                                onOpen = { task ->
                                    editor = TodoEditorTarget.Standalone(task, task.todoKind)
                                },
                            )
                        }
                    }
                }

                TAB_LIFE -> {
                    if (lifeRows.isEmpty()) {
                        AuiEmptyState(
                            title = "还没有生活小事",
                            description = "在上面输入框写一句就保存；时间、提醒以后再补。",
                            icon = Icons.Filled.Add,
                            actionText = "新建生活任务",
                            onAction = { editor = TodoEditorTarget.Standalone(null, TodoKind.LIFE) },
                        )
                    } else {
                        AuiSectionTitle(text = "随手记")
                        TodoTaskListCard(
                            rows = lifeRows,
                            dateFormat = dateFormat,
                            allTasks = tasks,
                            onComplete = { task -> complete(task, TodoRecentSection.LIFE) },
                            onRestoreRecent = ::undoRecent,
                            onOpen = { task ->
                                editor = TodoEditorTarget.Standalone(task, task.todoKind)
                            },
                        )
                    }
                }

                TAB_DONE -> {
                    if (doneTasks.isEmpty()) {
                        AuiEmptyState(
                            title = "还没有已完成的任务",
                            description = "勾选完成任务后会收进这里，可以马上撤销，也可以以后随时恢复。",
                            icon = Icons.Filled.CheckCircle,
                        )
                    } else {
                        AuiSectionTitle(text = "已完成")
                        TodoCard(contentPadding = PaddingValues(4.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                            doneTasks.forEachIndexed { index, task ->
                                val parentTitle = task.parentGoalId
                                    ?.let { id -> tasks.firstOrNull { it.id == id }?.title }
                                val subtitle = buildString {
                                    append("完成于 ")
                                    append(formatDoneAt(task.doneAt))
                                    if (!parentTitle.isNullOrBlank()) {
                                        append(" · 目标：")
                                        append(parentTitle)
                                    }
                                }
                                AuiListRow(
                                    title = task.title,
                                    subtitle = subtitle,
                                    meta = TodoRules.savedDateLabel(task.createdAt, format = dateFormat),
                                    leading = {
                                        TodoCheckButton(
                                            checked = true,
                                            onClick = {},
                                            contentDescription = "已完成",
                                            enabled = false,
                                        )
                                    },
                                    showChevron = false,
                                    alwaysShowSubtitle = true,
                                    trailing = {
                                        TodoButton(
                                            text = "恢复",
                                            onClick = { vm.restoreTask(task.id) },
                                            style = TodoButtonStyle.Ghost,
                                            compact = true,
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

        // 拖动浮层（Lucian #255 抬升卡片）与跨区插入指示线
        dragState.task?.let { dragTask ->
            val rect = dragState.originRect
            if (rect != null && dragState.isDragging) {
                val delta = dragState.pointerY - dragState.startPointerY
                val origin = dragState.overlayOrigin
                val widthDp = with(density) { rect.width.toDp() }
                val heightDp = with(density) { rect.height.toDp() }
                val shape = RoundedCornerShape(if (LocalDuiTheme) 16.dp else 12.dp)
                if (dragState.targetSection != null &&
                    dragState.targetSection != dragState.sourceSection
                ) {
                    val lineY = with(density) {
                        dragState.indicatorY - origin.y - 2.dp.toPx()
                    }
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    (rect.left - origin.x).roundToInt(),
                                    lineY.roundToInt(),
                                )
                            }
                            .width(widthDp)
                            .height(4.dp)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)),
                    )
                }
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (rect.left - origin.x).roundToInt(),
                                (rect.top - origin.y + delta).roundToInt(),
                            )
                        }
                        .width(widthDp)
                        .height(heightDp)
                        .graphicsLayer {
                            scaleX = 1.02f
                            scaleY = 1.02f
                        }
                        .shadow(10.dp, shape, clip = false)
                        .background(MaterialTheme.colorScheme.surface, shape)
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), shape),
                ) {
                    TodoTaskRow(
                        title = dragTask.title,
                        subtitle = taskRowSubtitle(dragTask, tasks),
                        checked = false,
                        onToggle = {},
                        toggleContentDescription = "",
                        onClick = null,
                        savedDate = TodoRules.savedDateLabel(dragTask.createdAt, format = dateFormat),
                        trailing = { TodoDragGrip(active = true) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    if (showBackupSheet) {
        TodoBackupSheet(
            onDismiss = { showBackupSheet = false },
            onExport = { openExport() },
            onImport = { openImport() },
        )
    }

    if (showSettingsSheet) {
        TodoSettingsSheet(
            dateFormat = dateFormat,
            nowLimit = nowLimit,
            defaultRemind = defaultRemind,
            defaultRepeat = defaultRepeat,
            onDateFormatChange = { value ->
                scope.launch { AppGraph.uiPrefsStore.setTodoDateFormat(value) }
            },
            onNowLimitChange = { value ->
                scope.launch { AppGraph.uiPrefsStore.setTodoNowLimit(value) }
            },
            onDefaultRemindChange = { value ->
                scope.launch { AppGraph.uiPrefsStore.setTodoDefaultRemind(value) }
            },
            onDefaultRepeatChange = { value ->
                scope.launch { AppGraph.uiPrefsStore.setTodoDefaultRepeat(value) }
            },
            onDismiss = { showSettingsSheet = false },
        )
    }

    pendingImportCount?.let { count ->
        val raw = pendingImportRaw
        TodoImportChoiceDialog(
            count = count,
            onDismiss = {
                pendingImportRaw = null
                pendingImportCount = null
            },
            onMerge = {
                if (raw != null) {
                    pendingImportRaw = null
                    pendingImportCount = null
                    vm.importBackup(raw, TodoImportMode.MERGE) { n -> notice = "已合并导入 $n 条任务" }
                }
            },
            onReplace = {
                if (raw != null) {
                    pendingImportRaw = null
                    pendingImportCount = null
                    vm.importBackup(raw, TodoImportMode.REPLACE) { n -> notice = "已全部替换为 $n 条任务" }
                }
            },
        )
    }

    when (val target = editor) {
        is TodoEditorTarget.Standalone -> {
            val editingPlacement = target.task == null ||
                (!target.task.isGoal && !target.task.isStep && target.task.doneAt == null)
            val initialInNow = target.task == null || top3.any { it.id == target.task.id }
            TodoStandaloneEditorSheet(
                task = target.task,
                initialKind = target.initialKind,
                defaultRemind = defaultRemind,
                defaultRepeat = defaultRepeat,
                nowLimit = nowLimit,
                initialInNow = initialInNow,
                onDismiss = { editor = null },
                onSave = { kind, title, note, dueAt, hasTime, remind, repeat, inNow, showOnHome ->
                    vm.saveStandalone(
                        existing = target.task,
                        kind = kind,
                        title = title,
                        note = note,
                        dueAt = dueAt,
                        hasTime = hasTime,
                        remindEnabled = remind,
                        repeat = repeat,
                        nowLimit = nowLimit,
                        inNow = if (editingPlacement) inNow else null,
                        showOnHome = if (editingPlacement) showOnHome else null,
                    ) { editor = null }
                },
                onDelete = target.task?.let { task ->
                    {
                        vm.deleteTask(task.id) { editor = null }
                    }
                },
            )
        }

        is TodoEditorTarget.Goal -> TodoGoalEditorSheet(
            goal = target.goal,
            tasks = tasks,
            aiState = aiState,
            onDismiss = {
                vm.clearAiState()
                editor = null
            },
            onRequestAi = { title -> vm.requestAiBreakdown(title) },
            onClearAi = { vm.clearAiState() },
            onOpenAiSettings = {
                vm.clearAiState()
                editor = null
                onOpenAiSettings()
            },
            onSave = { goalId, title, note, steps ->
                vm.saveGoal(goalId, title, note, steps) { editor = null }
            },
            onDelete = { goalId ->
                vm.deleteTask(goalId) { editor = null }
            },
        )

        null -> Unit
    }

    message?.let { text ->
        TodoDialog(
            onDismissRequest = vm::consumeMessage,
            title = "提示",
            message = text,
            confirmLabel = "知道了",
            onConfirm = vm::consumeMessage,
        )
    }
}

@Composable
private fun TodoEmptyCard(
    title: String,
    description: String,
) {
    AuiEmptyState(
        title = title,
        description = description,
        icon = Icons.Filled.CheckCircle,
    )
}

@Composable
private fun TodoTaskListCard(
    rows: List<TodoTaskRowModel>,
    dateFormat: TodoDateFormat,
    allTasks: List<TodoTask>,
    onComplete: (TodoTask) -> Unit,
    onRestoreRecent: (TodoTask) -> Unit,
    onOpen: (TodoTask) -> Unit,
    drag: TodoDragState? = null,
    section: TodoRecentSection? = null,
    sectionTasks: List<TodoTask> = emptyList(),
    onDrop: () -> Unit = {},
) {
    if (rows.isEmpty()) return
    TodoCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(4.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        rows.forEach { row ->
            key(row.task.id) {
                val task = row.task
                val sectionIndex = if (sectionTasks.isEmpty()) -1 else {
                    sectionTasks.indexOfFirst { it.id == task.id }
                }
                val dragging = drag?.draggingId == task.id
                val shiftPx = rememberTodoDragShift(
                    drag = drag,
                    section = section,
                    index = sectionIndex,
                    taskId = task.id,
                )
                val canDrag = drag != null && section != null && sectionIndex >= 0 &&
                    !row.recent && !row.leaving
                TodoTaskRow(
                    title = task.title,
                    subtitle = taskRowSubtitle(task, allTasks),
                    checked = row.recent,
                    leaving = row.leaving,
                    savedDate = TodoRules.savedDateLabel(task.createdAt, format = dateFormat),
                    onToggle = {
                        if (row.recent) onRestoreRecent(task) else onComplete(task)
                    },
                    toggleContentDescription = if (row.recent) {
                        "已完成 ${task.title}，点一下恢复"
                    } else {
                        "完成 ${task.title}"
                    },
                    onClick = if (row.recent) null else ({ onOpen(task) }),
                    trailing = if (!canDrag) {
                        null
                    } else {
                        // canDrag 已保证二者非空；用非空局部绑定供闭包捕获，避免冗余判空告警。
                        val activeDrag = drag!!
                        val activeSection = section!!
                        {
                            TodoDragHandle(
                                task = task,
                                section = activeSection,
                                sectionIndex = sectionIndex,
                                drag = activeDrag,
                                onClick = { onOpen(task) },
                                onDrop = onDrop,
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            if (drag != null && !drag.isDragging) {
                                drag.rowRects[task.id] = coords.boundsInRoot()
                            }
                        }
                        .graphicsLayer {
                            translationY = shiftPx
                            alpha = if (dragging) 0f else 1f
                        },
                )
            }
        }
    }
}

@Composable
private fun TodoGoalCard(
    goal: TodoTask,
    tasks: List<TodoTask>,
    dateFormat: TodoDateFormat,
    onComplete: (TodoTask) -> Unit,
    onOpenStep: (TodoTask) -> Unit,
    onEditGoal: () -> Unit,
    recentDone: List<TodoRecentDone> = emptyList(),
    onRestoreRecent: (TodoTask) -> Unit = {},
) {
    val steps = remember(goal.id, tasks) { TodoRules.stepsOf(goal.id, tasks) }
    val (doneCount, total) = remember(goal.id, tasks) { TodoRules.goalProgress(goal.id, tasks) }
    val nextStep = remember(steps) { steps.firstOrNull { it.doneAt == null } }
    val recentStep = recentDone.lastOrNull {
        it.section == TodoRecentSection.GOAL && it.task.parentGoalId == goal.id
    }
    val shownStep = recentStep?.task ?: nextStep
    val scheme = MaterialTheme.colorScheme

    TodoCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = goal.title,
                    style = if (LocalDuiTheme) AiType.CardTitle else AuiType.CardTitle,
                    color = scheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (goal.note.isNotBlank()) {
                    Text(
                        text = goal.note,
                        style = if (LocalDuiTheme) AiType.Meta else AuiType.Meta,
                        color = scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            AuiChip(text = "$doneCount / $total 步")
        }
        TodoProgressBar(
            progress = if (total == 0) 0f else doneCount.toFloat() / total.toFloat(),
            modifier = Modifier.fillMaxWidth(),
        )
        if (shownStep != null) {
            val isRecent = recentStep != null
            val behindCount = (if (isRecent) total - doneCount else total - doneCount - 1)
                .coerceAtLeast(0)
            key(shownStep.id) {
                TodoTaskRow(
                    title = if (isRecent) "已完成：${shownStep.title}" else "当前：${shownStep.title}",
                    subtitle = "第 ${shownStep.stepOrder} 步 · " +
                        TodoRulesSummary(
                            shownStep.dueAt,
                            shownStep.hasTime,
                            shownStep.remindAt != null,
                        ),
                    checked = isRecent,
                    leaving = recentStep?.leaving == true,
                    onToggle = {
                        if (isRecent) onRestoreRecent(shownStep) else onComplete(shownStep)
                    },
                    toggleContentDescription = if (isRecent) {
                        "已完成 ${shownStep.title}，点一下恢复"
                    } else {
                        "完成当前步骤 ${shownStep.title}"
                    },
                    onClick = if (isRecent) null else ({ onOpenStep(shownStep) }),
                    titleMaxLines = 2,
                    checkedSubtitle = "第 ${shownStep.stepOrder} 步 · 点一下对勾可恢复",
                    savedDate = TodoRules.savedDateLabel(shownStep.createdAt, format = dateFormat),
                    trailing = {
                        TodoButton(
                            text = "编辑目标",
                            onClick = onEditGoal,
                            style = TodoButtonStyle.Ghost,
                            compact = true,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            when {
                nextStep == null -> Text(
                    text = "所有步骤都完成了；已完成步骤可在「已完成」里随时恢复。",
                    style = if (LocalDuiTheme) AiType.Meta else AuiType.Meta,
                    color = scheme.onSurfaceVariant,
                )
                behindCount > 0 -> Text(
                    text = "后面的 $behindCount 步等这一步完成后才会出现。",
                    style = if (LocalDuiTheme) AiType.Caption else AuiType.Micro,
                    color = scheme.onSurfaceVariant,
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (total == 0) "还没有步骤" else "所有步骤都完成了",
                        style = if (LocalDuiTheme) AiType.RowTitle else AuiType.RowTitle,
                        color = scheme.onSurface,
                    )
                    Text(
                        text = if (total == 0) "点「编辑目标」添加步骤" else "已完成步骤可在「已完成」里随时恢复",
                        style = if (LocalDuiTheme) AiType.Meta else AuiType.Meta,
                        color = scheme.onSurfaceVariant,
                    )
                }
                TodoButton(
                    text = "编辑目标",
                    onClick = onEditGoal,
                    style = TodoButtonStyle.Ghost,
                    compact = true,
                )
            }
        }
    }
}

private fun taskRowSubtitle(task: TodoTask, allTasks: List<TodoTask>): String {
    val parts = mutableListOf<String>()
    if (task.isStep) {
        val goalTitle = allTasks.firstOrNull { it.id == task.parentGoalId }?.title
        parts += if (goalTitle.isNullOrBlank()) "第 ${task.stepOrder} 步" else "目标 · $goalTitle · 第 ${task.stepOrder} 步"
    }
    if (task.dueAt != null || task.remindAt != null) {
        parts += TodoRules.scheduleSummary(task.dueAt, task.hasTime, task.remindAt)
    }
    if (task.repeat != TodoRepeat.NONE) {
        parts += task.repeat.label + "重复"
    }
    if (parts.isEmpty()) parts += "还没设时间，点开可以补"
    return parts.joinToString(" · ")
}

private fun formatDoneAt(doneAt: Long?): String {
    if (doneAt == null) return ""
    return SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(doneAt))
}
