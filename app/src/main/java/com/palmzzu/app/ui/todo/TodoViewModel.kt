package com.palmzzu.app.ui.todo

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.palmzzu.app.AppGraph
import com.palmzzu.app.data.ai.AiSummaryClient
import com.palmzzu.app.domain.todo.TodoCompleteResult
import com.palmzzu.app.domain.todo.TodoImportMode
import com.palmzzu.app.domain.todo.TodoAiParser
import com.palmzzu.app.domain.todo.TodoBackupCodec
import com.palmzzu.app.domain.todo.TodoKind
import com.palmzzu.app.domain.todo.TodoRepeat
import com.palmzzu.app.domain.todo.TodoRules
import com.palmzzu.app.domain.todo.TodoTask
import com.palmzzu.app.reminder.TodoReminderScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface TodoAiUiState {
    data object Idle : TodoAiUiState
    data object Loading : TodoAiUiState
    data class Success(val steps: List<String>) : TodoAiUiState
    data class Error(val message: String, val needsConfig: Boolean) : TodoAiUiState
}

/**
 * 任务页状态：任务流直接来自本地 Room，所有写操作经 [AppGraph.todoRepository]；
 * 每次写入后重排任务提醒（纯本地，不联网）。
 */
class TodoViewModel : ViewModel() {

    private val repo = AppGraph.todoRepository
    private val aiClient = AiSummaryClient()

    val tasks: StateFlow<List<TodoTask>> = repo.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _aiState = MutableStateFlow<TodoAiUiState>(TodoAiUiState.Idle)
    val aiState: StateFlow<TodoAiUiState> = _aiState.asStateFlow()

    fun consumeMessage() {
        _message.value = null
    }

    private fun rescheduleReminders() {
        AppGraph.appContextOrNull()?.let { TodoReminderScheduler.rescheduleAsync(it) }
    }

    private fun showError(t: Throwable, fallback: String) {
        _message.value = t.message?.takeIf { it.isNotBlank() } ?: fallback
    }

    fun quickAddLife(title: String, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                repo.addQuickLife(title)
                rescheduleReminders()
                onSaved()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showError(t, "保存失败，请重试")
            }
        }
    }

    fun saveStandalone(
        existing: TodoTask?,
        kind: TodoKind,
        title: String,
        note: String,
        dueAt: Long?,
        hasTime: Boolean,
        remindEnabled: Boolean,
        repeat: TodoRepeat,
        nowLimit: Int = 3,
        inNow: Boolean? = null,
        showOnHome: Boolean? = null,
        onSaved: () -> Unit,
    ) {
        viewModelScope.launch {
            try {
                val saved = repo.saveStandalone(
                    existing = existing,
                    kind = kind,
                    title = title,
                    note = note,
                    dueAt = dueAt,
                    hasTime = hasTime,
                    remindEnabled = remindEnabled,
                    repeat = repeat,
                )
                if (showOnHome != null) repo.setShowOnHome(saved.id, showOnHome)
                if (inNow != null) {
                    val current = TodoRules.sections(repo.all(), nowLimit.coerceIn(1, 6))
                    val isNow = current.now.any { it.id == saved.id }
                    if (inNow && !isNow) {
                        repo.markTaskNow(saved.id, nowLimit)
                    } else if (!inNow && isNow) {
                        repo.markTaskNext(saved.id, nowLimit)
                    }
                }
                rescheduleReminders()
                onSaved()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showError(t, "保存失败，请重试")
            }
        }
    }

    fun saveGoal(
        goalId: String?,
        title: String,
        note: String,
        steps: List<TodoTask>,
        onSaved: (String) -> Unit,
    ) {
        viewModelScope.launch {
            try {
                val id = repo.saveGoal(goalId = goalId, title = title, note = note, steps = steps)
                rescheduleReminders()
                onSaved(id)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showError(t, "保存失败，请重试")
            }
        }
    }

    fun completeTask(id: String, onCompleted: (TodoCompleteResult?) -> Unit = {}) {
        viewModelScope.launch {
            try {
                val result = repo.completeTask(id)
                if (result != null) rescheduleReminders()
                onCompleted(result)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showError(t, "勾选失败，请重试")
            }
        }
    }

    fun restoreTask(
        id: String,
        onRestored: () -> Unit = {},
        onFailed: () -> Unit = {},
    ) {
        viewModelScope.launch {
            try {
                val restored = repo.restoreTask(id)
                if (restored != null) {
                    rescheduleReminders()
                    onRestored()
                } else {
                    onFailed()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showError(t, "恢复失败，请重试")
                onFailed()
            }
        }
    }

    fun deleteTask(id: String, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                repo.deleteTask(id)
                rescheduleReminders()
                onDeleted()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showError(t, "删除失败，请重试")
            }
        }
    }

    /** 任务被拖动后按落点重排；[onDone] 无论成功都回调（用于收起拖动浮层）。 */
    fun reorderTask(
        id: String,
        toNow: Boolean,
        targetIndex: Int,
        nowLimit: Int,
        onDone: () -> Unit = {},
    ) {
        viewModelScope.launch {
            runCatching { repo.reorderTask(id, toNow, targetIndex, nowLimit) }
            onDone()
        }
    }

    fun exportBackup(onReady: (String) -> Unit) {
        viewModelScope.launch {
            try {
                onReady(repo.exportBackup())
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showError(t, "导出失败，请重试")
            }
        }
    }

    /** 先只解析校验并告诉界面条数，等用户选完「合并 / 全部替换」再真正写库。 */
    fun validateBackup(raw: String, onValid: (Int) -> Unit) {
        viewModelScope.launch {
            try {
                val parsed = TodoBackupCodec.decode(raw)
                onValid(parsed.size)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showError(t, "备份文件读不出来，请确认选的是 PalmZZU 导出的任务备份")
            }
        }
    }

    fun importBackup(raw: String, mode: TodoImportMode, onDone: (Int) -> Unit) {
        viewModelScope.launch {
            try {
                val count = repo.importBackup(raw, mode)
                rescheduleReminders()
                onDone(count)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showError(t, "导入失败，请重试")
            }
        }
    }

    /**
     * 「AI 帮我拆」：只把当前目标标题发给用户自己配置的 AI 服务；
     * 返回步骤先放进预览，用户确认后才写进编辑草稿，再点保存才真正入库。
     */
    fun requestAiBreakdown(goalTitle: String) {
        val clean = goalTitle.trim()
        if (clean.isBlank()) {
            _aiState.value = TodoAiUiState.Error("先写好学习目标，再让 AI 帮你拆", needsConfig = false)
            return
        }
        val config = AppGraph.aiProviderStore.config.value
        if (!config.configured) {
            _aiState.value = TodoAiUiState.Error(
                "还没配置 AI 服务。请先到「更多 → AI 服务设置」里填好 Key，再来拆。",
                needsConfig = true,
            )
            return
        }
        _aiState.value = TodoAiUiState.Loading
        viewModelScope.launch {
            try {
                val raw = aiClient.completeTodoSteps(config, clean)
                val steps = TodoAiParser.parseSteps(raw)
                _aiState.value = TodoAiUiState.Success(steps)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _aiState.value = TodoAiUiState.Error(
                    t.message?.takeIf { it.isNotBlank() } ?: "AI 拆解失败，请稍后重试",
                    needsConfig = false,
                )
            }
        }
    }

    fun clearAiState() {
        _aiState.value = TodoAiUiState.Idle
    }
}
