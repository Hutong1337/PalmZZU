package com.palmzzu.app.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.palmzzu.app.AppGraph
import com.palmzzu.app.domain.TodoDateFormat
import com.palmzzu.app.domain.todo.TodoRepeat
import com.palmzzu.app.domain.todo.TodoRules
import com.palmzzu.app.domain.todo.TodoTask
import com.palmzzu.app.ui.components.AuiType
import com.palmzzu.app.ui.theme.AiType
import com.palmzzu.app.ui.theme.LocalDuiTheme
import com.palmzzu.app.ui.todo.TodoButton
import com.palmzzu.app.ui.todo.TodoButtonStyle
import com.palmzzu.app.ui.todo.TodoCard
import com.palmzzu.app.ui.todo.TodoRecentDone
import com.palmzzu.app.ui.todo.TodoRecentSection
import com.palmzzu.app.ui.todo.TodoTaskRow
import com.palmzzu.app.ui.todo.mergeTodoRows

/**
 * 首页「现在先做」小卡片：把学习 + 生活里最该做的（最多 3 件）放一起，
 * 可以直接勾选完成；完成后该行原地保留对勾 2 秒，再点对勾即可恢复，
 * 到点后淡出并让出高度，未完成项自然上移补位。
 * 整张卡片的显隐由 TodayScreen 的条件渲染控制；没有可做任务时自动隐藏。
 */
@Composable
internal fun TodayTodoCard(
    tasks: List<TodoTask>,
    onOpenTodo: () -> Unit,
    onOpenTask: (String) -> Unit,
    onComplete: (TodoTask) -> Unit,
    onRestore: (String) -> Unit,
    modifier: Modifier = Modifier,
    recentDone: List<TodoRecentDone> = emptyList(),
) {
    val uiPrefs by AppGraph.uiPrefsStore.flow.collectAsStateWithLifecycle(initialValue = null)
    val nowLimit = (uiPrefs?.todoNowLimit ?: 3).coerceIn(1, 6)
    val dateFormat = uiPrefs?.todoDateFormat ?: TodoDateFormat.YEAR_MONTH_DAY
    val next = remember(tasks, nowLimit) { TodoRules.homeNowActions(tasks, nowLimit) }
    // 直接按当前快照合并，不能 remember(recentDone)：SnapshotStateList 实例不变，
    // 内容从 leaving=true 到移除时不会换 key，行会一直留着不消失。
    val rows = mergeTodoRows(
        base = next,
        recent = recentDone,
        section = TodoRecentSection.HOME,
        limit = nowLimit,
    )
    val hasRecent = rows.any { it.recent }
    val openCount = rows.count { !it.recent }
    val scheme = MaterialTheme.colorScheme
    val cardTitleStyle = if (LocalDuiTheme) AiType.CardTitle else AuiType.CardTitle
    val metaStyle = if (LocalDuiTheme) AiType.Meta else AuiType.Meta

    TodoCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "现在先做",
                    style = cardTitleStyle,
                    color = scheme.onSurface,
                )
                Text(
                    text = when {
                        openCount > 0 -> if (openCount == 1) {
                            "挑最该做的 1 件，点一下勾掉"
                        } else {
                            "挑最该做的 $openCount 件，点一下勾掉"
                        }
                        hasRecent -> "已完成 ${rows.count { it.recent }} 件"
                        else -> "暂时没有要做的事"
                    },
                    style = metaStyle,
                    color = scheme.onSurfaceVariant,
                )
            }
            TodoButton(
                text = "全部任务",
                onClick = onOpenTodo,
                style = TodoButtonStyle.Ghost,
                compact = true,
            )
        }

        rows.forEach { row ->
            key(row.task.id) {
                val task = row.task
                TodoTaskRow(
                    title = task.title,
                    subtitle = cardSubtitle(task, tasks),
                    checked = row.recent,
                    leaving = row.leaving,
                    savedDate = TodoRules.savedDateLabel(task.createdAt, format = dateFormat),
                    onToggle = {
                        if (row.recent) onRestore(task.id) else onComplete(task)
                    },
                    toggleContentDescription = if (row.recent) {
                        "已完成 ${task.title}，点一下恢复"
                    } else {
                        "完成 ${task.title}"
                    },
                    onClick = if (row.recent) null else ({ onOpenTask(task.id) }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private fun cardSubtitle(task: TodoTask, allTasks: List<TodoTask>): String {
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
    if (parts.isEmpty()) parts += "点开可补时间和提醒"
    return parts.joinToString(" · ")
}