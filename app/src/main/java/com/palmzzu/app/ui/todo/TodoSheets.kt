@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.palmzzu.app.ui.todo

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EventNote
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.DatePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.palmzzu.app.domain.todo.TodoKind
import com.palmzzu.app.domain.todo.TodoRepeat
import com.palmzzu.app.domain.todo.TodoRules
import com.palmzzu.app.domain.todo.TodoTask
import com.palmzzu.app.reminder.ClassReminderScheduler
import com.palmzzu.app.ui.components.AuiBottomSheet
import com.palmzzu.app.ui.components.AuiChip
import com.palmzzu.app.ui.components.AuiListRow
import com.palmzzu.app.ui.components.AuiSegmented
import com.palmzzu.app.ui.components.AuiSwitchRow
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.theme.LocalDuiTheme
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 目标编辑草稿里的一步。保存前只停留在内存里，不入库。 */
internal data class TodoStepDraft(
    val id: String = "",
    val title: String = "",
    val dueAt: Long? = null,
    val hasTime: Boolean = false,
    val remind: Boolean = false,
    val doneAt: Long? = null,
) {
    val isEmpty: Boolean get() = title.isBlank()
}

internal fun TodoTask.toStepDraft(): TodoStepDraft = TodoStepDraft(
    id = id,
    title = title,
    dueAt = dueAt,
    hasTime = hasTime,
    remind = remindAt != null,
    doneAt = doneAt,
)

internal fun TodoStepDraft.toTask(goalId: String?, index: Int, createdAt: Long = 0L): TodoTask {
    val cleanDue = dueAt?.takeIf { it > 0L }
    val hasTime = cleanDue != null && hasTime
    return TodoTask(
        id = id,
        kind = TodoKind.STUDY.dbValue,
        title = title.trim(),
        note = "",
        isGoal = false,
        parentGoalId = goalId,
        stepOrder = index + 1,
        dueAt = cleanDue,
        hasTime = hasTime,
        remindAt = if (cleanDue != null && remind) {
            TodoRules.defaultReminderAt(cleanDue, hasTime)
        } else {
            null
        },
        repeatRule = TodoRepeat.NONE.dbValue,
        seriesId = id,
        doneAt = doneAt,
        createdAt = createdAt,
        updatedAt = 0L,
    )
}

internal fun TodoRulesSummary(dueAt: Long?, hasTime: Boolean, remind: Boolean): String {
    if (dueAt == null) return "未设时间"
    val temp = TodoTask(id = "", title = "", dueAt = dueAt, hasTime = hasTime)
    val due = TodoRules.dueLabel(temp).orEmpty()
    if (!remind) return "$due · 不提醒"
    val defaultRemind = TodoRules.defaultReminderAt(dueAt, hasTime) ?: return due
    val zone = ZoneId.systemDefault()
    val dueDate = Instant.ofEpochMilli(dueAt).atZone(zone).toLocalDate()
    val remindZoned = Instant.ofEpochMilli(defaultRemind).atZone(zone)
    val remindDate = remindZoned.toLocalDate()
    val dayPrefix = when (remindDate) {
        dueDate -> ""
        dueDate.minusDays(1) -> "前一天 "
        dueDate.plusDays(1) -> "次日 "
        else -> "${remindDate.monthValue}月${remindDate.dayOfMonth}日 "
    }
    val time = remindZoned.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA))
    return "$due · 提醒 $dayPrefix$time"
}

/** 日期 + 可选时间选择器（放在自适应底部弹层里，不直接用 M3 的 AlertDialog/ModalBottomSheet）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TodoDuePickerSheet(
    initialDate: LocalDate,
    initialTime: LocalTime?,
    title: String,
    allowTime: Boolean = true,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate, LocalTime?) -> Unit,
) {
    var withTime by remember(initialTime, allowTime) { mutableStateOf(initialTime != null) }
    var tab by remember { mutableIntStateOf(0) }
    val dateState = rememberDatePickerState(
        initialSelectedDateMillis = initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
    )
    val timeState = rememberTimePickerState(
        initialHour = initialTime?.hour ?: 9,
        initialMinute = initialTime?.minute ?: 0,
        is24Hour = true,
    )
    val pickerDate: LocalDate = dateState.selectedDateMillis?.let { millis ->
        Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
    } ?: initialDate
    val timeText = if (withTime) {
        "%02d:%02d".format(Locale.CHINA, timeState.hour, timeState.minute)
    } else {
        "不设具体时间"
    }

    AuiBottomSheet(onDismissRequest = onDismiss) { dismiss ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = if (LocalDuiTheme) com.palmzzu.app.ui.theme.AiType.SheetTitle else AuiType.CardTitle,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "${pickerDate.monthValue}月${pickerDate.dayOfMonth}日 · $timeText",
                style = if (LocalDuiTheme) com.palmzzu.app.ui.theme.AiType.Body else AuiType.Body,
                color = MaterialTheme.colorScheme.primary,
            )
            AuiSegmented(
                options = listOf("日期", "具体时间"),
                selectedIndex = tab,
                onSelect = { tab = it },
                modifier = Modifier.fillMaxWidth(),
            )
            if (tab == 0) {
                DatePicker(
                    state = dateState,
                    showModeToggle = false,
                    title = null,
                    headline = null,
                )
            } else {
                AuiSwitchRow(
                    title = "设置具体时间",
                    checked = withTime,
                    onCheckedChange = { withTime = it },
                    subtitle = if (allowTime) {
                        "不设时间 = 只有日期；提醒默认在当天早上 8 点。设了时间 = 提前 10 分钟提醒。"
                    } else {
                        "当前不需要具体时间"
                    },
                    enabled = allowTime,
                )
                if (withTime && allowTime) {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        TimePicker(state = timeState)
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TodoButton(
                    text = "取消",
                    onClick = dismiss,
                    modifier = Modifier.weight(1f),
                    style = TodoButtonStyle.Ghost,
                )
                TodoButton(
                    text = "确定",
                    onClick = {
                        val time = if (allowTime && withTime) {
                            LocalTime.of(timeState.hour, timeState.minute)
                        } else {
                            null
                        }
                        onConfirm(pickerDate, time)
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** 提醒权限提示：只负责提示与跳系统设置，不阻塞用户保存任务。 */
@Composable
private fun TodoReminderPermissionHints(visible: Boolean) {
    val context = LocalContext.current
    var notifGranted by remember { mutableStateOf(ClassReminderScheduler.hasNotificationPermission(context)) }
    var exactOk by remember { mutableStateOf(ClassReminderScheduler.canScheduleExact(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notifGranted = ClassReminderScheduler.hasNotificationPermission(context)
        exactOk = ClassReminderScheduler.canScheduleExact(context)
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> notifGranted = granted }
    if (!visible) return
    if (!notifGranted) {
        TodoInlineBanner(
            text = "通知权限还没开，提醒弹不出来。",
            isError = false,
            actionLabel = "去开启",
            onAction = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                        )
                    }
                }
            },
        )
    }
    if (!exactOk) {
        TodoInlineBanner(
            text = "精确闹钟权限没开，提醒可能会晚几分钟。",
            isError = false,
            actionLabel = "去开启",
            onAction = {
                runCatching { context.startActivity(ClassReminderScheduler.exactAlarmSettingsIntent(context)) }
            },
        )
    }
}

/** 单条任务 / 步骤编辑器。 */
@Composable
internal fun TodoStandaloneEditorSheet(
    task: TodoTask?,
    initialKind: TodoKind,
    defaultRemind: Boolean = false,
    defaultRepeat: TodoRepeat = TodoRepeat.NONE,
    nowLimit: Int = 3,
    initialInNow: Boolean = true,
    onDismiss: () -> Unit,
    onSave: (
        kind: TodoKind,
        title: String,
        note: String,
        dueAt: Long?,
        hasTime: Boolean,
        remind: Boolean,
        repeat: TodoRepeat,
        inNow: Boolean,
        showOnHome: Boolean,
    ) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    val editingStep = task?.isStep == true
    var title by remember(task?.id) { mutableStateOf(task?.title.orEmpty()) }
    var note by remember(task?.id) { mutableStateOf(task?.note.orEmpty()) }
    var kind by remember(task?.id) {
        mutableStateOf(if (editingStep) TodoKind.STUDY else task?.todoKind ?: initialKind)
    }
    var dueAt by remember(task?.id) { mutableStateOf(task?.dueAt) }
    var hasTime by remember(task?.id) { mutableStateOf(task?.hasTime ?: false) }
    // 任务设置里的默认提醒/重复只作用于「新建单条任务」；编辑已有任务与目标步骤仍读自己的值。
    var remind by remember(task?.id, defaultRemind) {
        mutableStateOf(task?.remindAt != null || (task == null && defaultRemind))
    }
    var repeat by remember(task?.id, defaultRepeat) {
        mutableStateOf(task?.repeat ?: defaultRepeat)
    }
    var inNow by remember(task?.id, initialInNow) { mutableStateOf(initialInNow) }
    var showOnHome by remember(task?.id) { mutableStateOf(task?.showOnHome ?: true) }
    var showDuePicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val isDone = task?.doneAt != null

    AuiBottomSheet(onDismissRequest = onDismiss) { dismiss ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = when {
                    editingStep -> "编辑步骤"
                    task != null -> "编辑任务"
                    initialKind == TodoKind.STUDY -> "新建学习任务"
                    else -> "新建生活任务"
                },
                style = if (LocalDuiTheme) com.palmzzu.app.ui.theme.AiType.SheetTitle else AuiType.CardTitle,
                color = MaterialTheme.colorScheme.onSurface,
            )
            TodoTextField(
                value = title,
                onValueChange = {
                    title = it
                    error = null
                },
                label = "要做什么",
                placeholder = if (editingStep) "比如：整理第一章笔记" else "写清楚要做的事",
                isError = error?.contains("内容") == true || error?.contains("目标") == true,
                supportingText = error?.takeIf { it.contains("内容") || it.contains("目标") },
                enabled = !isDone,
            )
            if (!editingStep && !isDone) {
                AuiSegmented(
                    options = listOf("生活", "学习"),
                    selectedIndex = kind.ordinal,
                    onSelect = { kind = if (it == 0) TodoKind.LIFE else TodoKind.STUDY },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            TodoTextField(
                value = note,
                onValueChange = { note = it },
                label = "备注（可选）",
                placeholder = "想补充的细节",
                singleLine = false,
                minLines = 2,
                maxLines = 4,
                enabled = !isDone,
            )

            if (!editingStep && !isDone) {
                Text(
                    text = "显示位置",
                    style = if (LocalDuiTheme) com.palmzzu.app.ui.theme.AiType.SectionTitle else AuiType.CardTitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AuiSegmented(
                    options = listOf("现在先做", "接下来"),
                    selectedIndex = if (inNow) 0 else 1,
                    onSelect = { inNow = it == 0 },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = if (inNow) {
                        "现在先做最多显示 $nowLimit 件（任务设置可调 1–6）；超过上限会进入接下来。"
                    } else {
                        "已标为接下来；现在先做允许少于 $nowLimit 件，其他任务会按顺序保留在前。"
                    },
                    style = if (LocalDuiTheme) com.palmzzu.app.ui.theme.AiType.Meta else AuiType.Meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AuiSwitchRow(
                    title = "在首页展示",
                    subtitle = if (inNow) {
                        "出现在首页「现在先做」卡片"
                    } else {
                        "标为接下来时不会出现在首页；改回现在先做后生效"
                    },
                    checked = showOnHome,
                    onCheckedChange = { showOnHome = it },
                )
            }

            Text(
                text = "时间与提醒",
                style = if (LocalDuiTheme) com.palmzzu.app.ui.theme.AiType.SectionTitle else AuiType.CardTitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AuiListRow(
                title = "截止时间",
                subtitle = TodoRulesSummary(dueAt, hasTime, remind),
                icon = Icons.Filled.EventNote,
                onClick = { if (!isDone) showDuePicker = true },
                showChevron = !isDone,
                alwaysShowSubtitle = true,
            )
            if (dueAt != null && !isDone) {
                AuiChip(
                    text = "清除时间",
                    onClick = {
                        dueAt = null
                        hasTime = false
                        remind = false
                        repeat = TodoRepeat.NONE
                    },
                )
            }
            AuiSwitchRow(
                title = "到点提醒我",
                subtitle = when {
                    dueAt == null -> "先设截止时间，才能按默认时间提醒"
                    hasTime -> "默认：截止前 10 分钟提醒"
                    else -> "默认：当天早上 8 点提醒"
                },
                checked = dueAt != null && remind,
                onCheckedChange = { remind = it },
                enabled = dueAt != null && !isDone,
            )
            TodoReminderPermissionHints(visible = remind && dueAt != null && !isDone)

            if (!editingStep && !isDone) {
                Text(
                    text = "重复",
                    style = if (LocalDuiTheme) com.palmzzu.app.ui.theme.AiType.SectionTitle else AuiType.CardTitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AuiSegmented(
                    options = TodoRepeat.entries.map { it.label },
                    selectedIndex = repeat.ordinal,
                    onSelect = { repeat = TodoRepeat.entries[it] },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (repeat != TodoRepeat.NONE) {
                    Text(
                        text = "按原来的日子往后推（如每周三的事，这周三做完下次还是下周三）。带步骤的学习目标暂不支持整组重复。",
                        style = if (LocalDuiTheme) com.palmzzu.app.ui.theme.AiType.Meta else AuiType.Meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (dueAt == null) {
                        TodoInlineBanner(
                            text = "重复任务要先设一个截止日期，才能按原来的日子往后推。",
                            isError = true,
                        )
                    }
                }
            }

            error?.let { message ->
                if (!message.contains("内容") && !message.contains("目标")) {
                    TodoInlineBanner(text = message, isError = true)
                }
            }

            Spacer(Modifier.height(2.dp))
            TodoButton(
                text = if (isDone) "已完成的条目不能修改" else "保存",
                onClick = {
                    val clean = title.trim()
                    val nextError = when {
                        clean.isBlank() -> "请先填写任务内容"
                        repeat != TodoRepeat.NONE && dueAt == null -> "重复任务需要先设置截止日期"
                        else -> null
                    }
                    if (nextError != null) {
                        error = nextError
                    } else {
                        onSave(
                            kind,
                            clean,
                            note,
                            dueAt,
                            hasTime,
                            remind && dueAt != null,
                            if (editingStep) TodoRepeat.NONE else repeat,
                            inNow,
                            showOnHome,
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !isDone,
            )
            if (task != null && onDelete != null) {
                TodoButton(
                    text = if (editingStep) "删除这个步骤" else "删除这条任务",
                    onClick = { showDeleteConfirm = true },
                    modifier = Modifier.fillMaxWidth(),
                    style = TodoButtonStyle.Danger,
                )
            }
            TodoButton(
                text = "取消",
                onClick = dismiss,
                modifier = Modifier.fillMaxWidth(),
                style = TodoButtonStyle.Ghost,
            )
        }
    }

    if (showDuePicker) {
        TodoDuePickerSheet(
            initialDate = dueAt?.let { TodoRules.localDateOf(it) } ?: LocalDate.now(),
            initialTime = dueAt?.takeIf { hasTime }?.let {
                val (hour, minute) = TodoRules.localTimeOf(it)
                LocalTime.of(hour, minute)
            },
            title = "选择截止时间",
            allowTime = true,
            onDismiss = { showDuePicker = false },
            onConfirm = { date, time ->
                dueAt = TodoRules.combineDateTime(date, time?.hour, time?.minute)
                hasTime = time != null
                if (remind && dueAt == null) remind = false
                showDuePicker = false
            },
        )
    }
    if (showDeleteConfirm && onDelete != null) {
        TodoDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = "确定删除？",
            message = "删除后不能恢复。",
            confirmLabel = "删除",
            onConfirm = {
                showDeleteConfirm = false
                onDelete()
            },
            dismissLabel = "不删",
            onDismiss = { showDeleteConfirm = false },
            confirmStyle = TodoButtonStyle.Danger,
        )
    }
}

/** 目标编辑里单独编辑某个步骤（标题 / 时间 / 提醒）。 */
@Composable
private fun TodoStepEditorSheet(
    step: TodoStepDraft,
    index: Int,
    onDismiss: () -> Unit,
    onSave: (TodoStepDraft) -> Unit,
) {
    var title by remember(step.id, index, step.title) { mutableStateOf(step.title) }
    var dueAt by remember(step.id, index, step.dueAt) { mutableStateOf(step.dueAt) }
    var hasTime by remember(step.id, index, step.hasTime) { mutableStateOf(step.hasTime) }
    var remind by remember(step.id, index, step.remind) { mutableStateOf(step.remind) }
    var showDuePicker by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AuiBottomSheet(onDismissRequest = onDismiss) { dismiss ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "第 ${index + 1} 步",
                style = if (LocalDuiTheme) com.palmzzu.app.ui.theme.AiType.SheetTitle else AuiType.CardTitle,
                color = MaterialTheme.colorScheme.onSurface,
            )
            TodoTextField(
                value = title,
                onValueChange = {
                    title = it
                    error = null
                },
                label = "这一步做什么",
                placeholder = "比如：整理第一章笔记",
                isError = error != null,
                supportingText = error,
            )
            AuiListRow(
                title = "这一步的时间",
                subtitle = TodoRulesSummary(dueAt, hasTime, remind),
                icon = Icons.Filled.EventNote,
                onClick = { showDuePicker = true },
                showChevron = true,
                alwaysShowSubtitle = true,
            )
            if (dueAt != null) {
                AuiChip(
                    text = "清除时间",
                    onClick = {
                        dueAt = null
                        hasTime = false
                        remind = false
                    },
                )
            }
            AuiSwitchRow(
                title = "这一步到点提醒我",
                subtitle = when {
                    dueAt == null -> "先设时间，才能按默认时间提醒"
                    hasTime -> "默认：截止前 10 分钟提醒"
                    else -> "默认：当天早上 8 点提醒"
                },
                checked = dueAt != null && remind,
                onCheckedChange = { remind = it },
                enabled = dueAt != null,
            )
            TodoReminderPermissionHints(visible = remind && dueAt != null)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TodoButton(
                    text = "取消",
                    onClick = dismiss,
                    modifier = Modifier.weight(1f),
                    style = TodoButtonStyle.Ghost,
                )
                TodoButton(
                    text = "保存这一步",
                    onClick = {
                        val clean = title.trim()
                        if (clean.isBlank()) {
                            error = "先写这一步要做什么"
                        } else {
                            onSave(
                                step.copy(
                                    title = clean,
                                    dueAt = dueAt,
                                    hasTime = hasTime && dueAt != null,
                                    remind = remind && dueAt != null,
                                ),
                            )
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    if (showDuePicker) {
        TodoDuePickerSheet(
            initialDate = dueAt?.let { TodoRules.localDateOf(it) } ?: LocalDate.now(),
            initialTime = dueAt?.takeIf { hasTime }?.let {
                val (hour, minute) = TodoRules.localTimeOf(it)
                LocalTime.of(hour, minute)
            },
            title = "选择这一步的时间",
            allowTime = true,
            onDismiss = { showDuePicker = false },
            onConfirm = { date, time ->
                dueAt = TodoRules.combineDateTime(date, time?.hour, time?.minute)
                hasTime = time != null
                showDuePicker = false
            },
        )
    }
}

/** 学习目标编辑器：手动加步骤，或点「AI 帮我拆」预览确认后再加入草稿。 */
@Composable
internal fun TodoGoalEditorSheet(
    goal: TodoTask?,
    tasks: List<TodoTask>,
    aiState: TodoAiUiState,
    onDismiss: () -> Unit,
    onRequestAi: (String) -> Unit,
    onClearAi: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onSave: (goalId: String?, title: String, note: String, steps: List<TodoTask>) -> Unit,
    onDelete: ((String) -> Unit)? = null,
) {
    val existingSteps = remember(goal?.id) {
        if (goal != null) TodoRules.stepsOf(goal.id, tasks) else emptyList()
    }
    var title by remember(goal?.id) { mutableStateOf(goal?.title.orEmpty()) }
    var note by remember(goal?.id) { mutableStateOf(goal?.note.orEmpty()) }
    val steps: SnapshotStateList<TodoStepDraft> = remember(goal?.id) {
        existingSteps.map { it.toStepDraft() }.toMutableStateList()
    }
    var newStepTitle by remember { mutableStateOf("") }
    var editingStepIndex by remember { mutableStateOf<Int?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val aiLoading = aiState is TodoAiUiState.Loading

    AuiBottomSheet(onDismissRequest = onDismiss) { dismiss ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (goal == null) "新建学习目标" else "编辑学习目标",
                style = if (LocalDuiTheme) com.palmzzu.app.ui.theme.AiType.SheetTitle else AuiType.CardTitle,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "把大目标拆成按顺序做的小步骤：前面没做完，后面的先不打扰你。",
                style = if (LocalDuiTheme) com.palmzzu.app.ui.theme.AiType.Meta else AuiType.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TodoTextField(
                value = title,
                onValueChange = {
                    title = it
                    error = null
                },
                label = "学习目标",
                placeholder = "比如：期末高数复习",
                isError = error?.contains("目标") == true,
                supportingText = error?.takeIf { it.contains("目标") },
            )
            TodoTextField(
                value = note,
                onValueChange = { note = it },
                label = "备注（可选）",
                placeholder = "为什么做 / 想达到什么程度",
                singleLine = false,
                minLines = 2,
                maxLines = 3,
            )

            // AI 帮拆：只发送当前目标标题；先给预览，用户确认后只加入草稿，仍需点保存才入库。
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TodoButton(
                    text = "AI 帮我拆",
                    onClick = { onRequestAi(title) },
                    modifier = Modifier.weight(1f),
                    style = TodoButtonStyle.Secondary,
                    enabled = title.isNotBlank() && !aiLoading,
                    loading = aiLoading,
                )
            }
            Text(
                text = "平时任务只存在本机；只有点「AI 帮我拆」时，才把上面这一条目标发给已配置的 AI 服务。",
                style = if (LocalDuiTheme) com.palmzzu.app.ui.theme.AiType.Caption else AuiType.Micro,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when (aiState) {
                is TodoAiUiState.Error -> TodoInlineBanner(
                    text = aiState.message,
                    isError = true,
                    actionLabel = if (aiState.needsConfig) "去设置" else null,
                    onAction = if (aiState.needsConfig) onOpenAiSettings else null,
                )
                else -> Unit
            }

            Text(
                text = "步骤（${steps.size} 步）",
                style = if (LocalDuiTheme) com.palmzzu.app.ui.theme.AiType.SectionTitle else AuiType.CardTitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (steps.isEmpty()) {
                Text(
                    text = "还没有步骤。可以手动添加，也可以写好目标后点上面的「AI 帮我拆」。",
                    style = if (LocalDuiTheme) com.palmzzu.app.ui.theme.AiType.Meta else AuiType.Meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                steps.forEachIndexed { index, step ->
                    val done = step.doneAt != null
                    val locked = !done && index > 0 && steps.take(index).any { it.doneAt == null }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(if (LocalDuiTheme) 16.dp else 12.dp)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(start = 4.dp)
                                .width(30.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (locked) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = "完成前一步后解锁",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier.width(16.dp).height(16.dp),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .width(24.dp)
                                        .height(24.dp)
                                        .clip(CircleShape)
                                        .then(
                                            if (done) {
                                                Modifier.clickable(enabled = false) {}
                                            } else {
                                                Modifier
                                            },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = (index + 1).toString(),
                                        style = AuiType.Meta,
                                        color = if (done) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            AuiListRow(
                                title = step.title.ifBlank { "（未填步骤）" },
                                subtitle = if (done) {
                                    "已完成，已保留"
                                } else {
                                    TodoRulesSummary(step.dueAt, step.hasTime, step.remind)
                                },
                                onClick = if (done) null else ({ editingStepIndex = index }),
                                showChevron = !done,
                                alwaysShowSubtitle = true,
                                trailing = if (done) {
                                    null
                                } else {
                                    {
                                        TodoIconButton(
                                            icon = Icons.Filled.Delete,
                                            contentDescription = "删除第 ${index + 1} 步",
                                            onClick = { steps.removeAt(index) },
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TodoTextField(
                    value = newStepTitle,
                    onValueChange = { newStepTitle = it },
                    placeholder = "手动添加一个步骤",
                    modifier = Modifier.weight(1f),
                )
                TodoIconButton(
                    icon = Icons.Filled.Add,
                    contentDescription = "添加步骤",
                    onClick = {
                        val clean = newStepTitle.trim()
                        if (clean.isNotBlank()) {
                            steps.add(TodoStepDraft(title = clean))
                            newStepTitle = ""
                            error = null
                        }
                    },
                    enabled = newStepTitle.isNotBlank(),
                )
            }

            error?.let { message ->
                if (!message.contains("目标")) {
                    TodoInlineBanner(text = message, isError = true)
                }
            }

            Spacer(Modifier.height(2.dp))
            TodoButton(
                text = "保存目标",
                onClick = {
                    val cleanTitle = title.trim()
                    val nextError = when {
                        cleanTitle.isBlank() -> "请先填写学习目标"
                        steps.isEmpty() -> "至少添加一个步骤"
                        steps.any { it.title.isBlank() } -> "有步骤还没填内容，请补全或删掉它"
                        else -> null
                    }
                    if (nextError != null) {
                        error = nextError
                    } else {
                        onSave(
                            goal?.id,
                            cleanTitle,
                            note,
                            steps.mapIndexed { index, step -> step.toTask(goal?.id, index) },
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            if (goal != null && onDelete != null) {
                TodoButton(
                    text = "删除整个目标（含步骤）",
                    onClick = { showDeleteConfirm = true },
                    modifier = Modifier.fillMaxWidth(),
                    style = TodoButtonStyle.Danger,
                )
            }
            TodoButton(
                text = "取消",
                onClick = dismiss,
                modifier = Modifier.fillMaxWidth(),
                style = TodoButtonStyle.Ghost,
            )
        }
    }

    val editingStep = editingStepIndex?.let { index -> steps.getOrNull(index)?.takeIf { it.doneAt == null } }
    if (editingStep != null && editingStepIndex != null) {
        val index = editingStepIndex!!
        TodoStepEditorSheet(
            step = editingStep,
            index = index,
            onDismiss = { editingStepIndex = null },
            onSave = { updated ->
                if (index in steps.indices) steps[index] = updated
                editingStepIndex = null
            },
        )
    }

    val aiSuccess = aiState as? TodoAiUiState.Success
    if (aiSuccess != null) {
        TodoAiPreviewSheet(
            steps = aiSuccess.steps,
            onDismiss = onClearAi,
            onAdd = { selected ->
                var added = 0
                selected.forEach { text ->
                    if (steps.none { it.title.trim() == text.trim() }) {
                        steps.add(TodoStepDraft(title = text.trim()))
                        added++
                    }
                }
                error = null
                onClearAi()
                if (added == 0) error = "这些步骤已经在列表里了"
            },
        )
    }

    if (showDeleteConfirm && onDelete != null && goal != null) {
        TodoDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = "删除整个目标？",
            message = "目标和它的全部步骤都会删掉，不能恢复。",
            confirmLabel = "删除",
            onConfirm = {
                showDeleteConfirm = false
                onDelete(goal.id)
            },
            dismissLabel = "不删",
            onDismiss = { showDeleteConfirm = false },
            confirmStyle = TodoButtonStyle.Danger,
        )
    }
}

/** AI 步骤预览：默认全选，用户确认后才把选中的步骤加入编辑草稿。 */
@Composable
internal fun TodoAiPreviewSheet(
    steps: List<String>,
    onDismiss: () -> Unit,
    onAdd: (List<String>) -> Unit,
) {
    val selected = remember(steps) { steps.map { true }.toMutableStateList() }
    val selectedCount = selected.count { it }
    AuiBottomSheet(onDismissRequest = onDismiss) { dismiss ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "AI 拆好的步骤",
                style = if (LocalDuiTheme) com.palmzzu.app.ui.theme.AiType.SheetTitle else AuiType.CardTitle,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "先看看合不合适。确认后只加入编辑草稿，还没保存到手机；点「保存目标」才真正入库。",
                style = if (LocalDuiTheme) com.palmzzu.app.ui.theme.AiType.Meta else AuiType.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TodoCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp)) {
                steps.forEachIndexed { index, step ->
                    AuiListRow(
                        title = "${index + 1}. $step",
                        leading = {
                            TodoCheckButton(
                                checked = selected[index],
                                onClick = { selected[index] = !selected[index] },
                                contentDescription = if (selected[index]) "取消选择第 ${index + 1} 步" else "选择第 ${index + 1} 步",
                            )
                        },
                        onClick = { selected[index] = !selected[index] },
                        showChevron = false,
                        alwaysShowSubtitle = true,
                    )
                }
            }
            TodoButton(
                text = "加入步骤（已选 $selectedCount 条）",
                onClick = {
                    onAdd(steps.filterIndexed { index, _ -> selected[index] })
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = selectedCount > 0,
            )
            TodoButton(
                text = "不要了",
                onClick = dismiss,
                modifier = Modifier.fillMaxWidth(),
                style = TodoButtonStyle.Ghost,
            )
        }
    }
}

/** 备份与恢复入口弹层：只导出/导入任务数据。 */
@Composable
internal fun TodoBackupSheet(
    onDismiss: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
) {
    AuiBottomSheet(onDismissRequest = onDismiss) { dismiss ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "备份与恢复",
                style = if (LocalDuiTheme) com.palmzzu.app.ui.theme.AiType.SheetTitle else AuiType.CardTitle,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "导出成一个文件，任务、步骤、提醒和完成记录都会带上，之后可以再导入回来。只包含任务，不含账号、课表、AI Key。",
                style = if (LocalDuiTheme) com.palmzzu.app.ui.theme.AiType.Body else AuiType.Body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TodoButton(
                text = "导出备份文件",
                onClick = onExport,
                modifier = Modifier.fillMaxWidth(),
            )
            TodoButton(
                text = "导入备份文件",
                onClick = onImport,
                modifier = Modifier.fillMaxWidth(),
                style = TodoButtonStyle.Secondary,
            )
            TodoButton(
                text = "关闭",
                onClick = dismiss,
                modifier = Modifier.fillMaxWidth(),
                style = TodoButtonStyle.Ghost,
            )
        }
    }
}

/** 导入前必须让用户选：合并（保留手机已有任务）还是全部替换。 */
@Composable
internal fun TodoImportChoiceDialog(
    count: Int,
    onDismiss: () -> Unit,
    onMerge: () -> Unit,
    onReplace: () -> Unit,
) {
    TodoDialog(
        onDismissRequest = onDismiss,
        title = "导入任务备份",
        message = "备份里有 $count 条任务，手机现在已有任务。请选择怎么导入：",
        confirmLabel = "合并导入",
        onConfirm = onMerge,
        dismissLabel = "取消",
        onDismiss = onDismiss,
        content = {
            TodoButton(
                text = "全部替换（先清空手机任务）",
                onClick = onReplace,
                modifier = Modifier.fillMaxWidth(),
                style = TodoButtonStyle.Danger,
            )
            Text(
                text = "合并：保留手机已有任务，同编号的用备份覆盖。\n全部替换：手机里现有任务先全部清空，再写入备份。",
                style = if (LocalDuiTheme) com.palmzzu.app.ui.theme.AiType.Caption else AuiType.Micro,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
}
