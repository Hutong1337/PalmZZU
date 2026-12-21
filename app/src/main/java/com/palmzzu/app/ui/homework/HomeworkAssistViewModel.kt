package com.palmzzu.app.ui.homework

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.palmzzu.app.AppGraph
import com.palmzzu.app.domain.homework.CaptureShot
import com.palmzzu.app.domain.homework.CheckFailure
import com.palmzzu.app.domain.homework.CheckFailureKind
import com.palmzzu.app.domain.homework.CheckMode
import com.palmzzu.app.domain.homework.CheckProgress
import com.palmzzu.app.domain.homework.ChoiceSolveResult
import com.palmzzu.app.domain.homework.HomeworkCheckException
import com.palmzzu.app.domain.homework.HomeworkSolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 搜题浮层的四个阶段；[Done] 与 [Failed] 都对应一个已确定的解析强度。 */
sealed interface SearchPhase {
    data object Idle : SearchPhase
    data class Processing(
        val requestId: Long,
        val mode: CheckMode,
        val progress: CheckProgress? = null,
    ) : SearchPhase

    data class Done(val mode: CheckMode, val text: String) : SearchPhase
    data class Failed(val mode: CheckMode, val failure: CheckFailure) : SearchPhase
}

/**
 * 选择题模式：只有答案态会长期停留在悬浮球上；
 * [Alert] 是“非选择题/失败”的短暂提示，2.4 秒后自动回默认图标，避免球上一直挂个感叹号。
 */
sealed interface ChoicePhase {
    data object Idle : ChoicePhase
    data class Processing(val requestId: Long) : ChoicePhase
    data class Answer(val letters: String) : ChoicePhase
    data class Alert(val requestId: Long, val message: String) : ChoicePhase
}

data class HomeworkAssistUiState(
    val searchShot: CaptureShot? = null,
    val searchMode: CheckMode = CheckMode.CONCISE,
    val searchPhase: SearchPhase = SearchPhase.Idle,
    val choicePhase: ChoicePhase = ChoicePhase.Idle,
) {
    val searchVisible: Boolean get() = searchPhase !is SearchPhase.Idle
    val choiceAnswer: String? get() = (choicePhase as? ChoicePhase.Answer)?.letters
    val choiceAlert: ChoicePhase.Alert? get() = choicePhase as? ChoicePhase.Alert
    val choiceProcessing: Boolean get() = choicePhase is ChoicePhase.Processing
}

/**
 * 搜题 / 选择题两种自动化模式的控制器。
 *
 * 与检查工作台分开：默认模式仍由 [HomeworkCheckViewModel] 负责读题、判题和多页手稿；
 * 这里只处理“截一张题图 → 搜题解析 / 选择题字母”的短链路，互不覆盖状态。
 * 硬规则：
 *  - 搜题与选择题各只有一个在途 Job，写回前校验 requestId；
 *  - 搜题按 CheckMode 缓存，切回已请求过的强度不重复花钱；
 *  - 关闭浮层/切页/进考试页会取消在途请求并清掉本轮自动题图；
 *  - 选择题失败只短暂提示，绝不在球上猜字母。
 */
class HomeworkAssistViewModel(
    private val solver: HomeworkSolver,
    private val deleteAutoQuestion: suspend (CaptureShot) -> Unit = {},
) : ViewModel() {

    private val _state = MutableStateFlow(HomeworkAssistUiState())
    val state: StateFlow<HomeworkAssistUiState> = _state.asStateFlow()

    private var searchJob: Job? = null
    private var searchSeq: Long = 0L
    private var searchCache: MutableMap<CheckMode, String> = mutableMapOf()
    private var choiceJob: Job? = null
    private var choiceClearJob: Job? = null
    private var choiceSeq: Long = 0L
    private var choiceShot: CaptureShot? = null

    // ---- 搜题 ----

    /** 新一轮搜题：清掉旧缓存与旧题图，立刻按 [mode] 请求解析。 */
    fun startSearch(shot: CaptureShot, mode: CheckMode) {
        cancelSearchJob()
        _state.value.searchShot?.takeIf { it.id != shot.id }?.let(::deleteAutoAsync)
        searchCache = mutableMapOf()
        val seq = ++searchSeq
        _state.update {
            it.copy(
                searchShot = shot,
                searchMode = mode,
                searchPhase = SearchPhase.Processing(seq, mode),
            )
        }
        launchSearch(shot, mode, seq = seq)
    }

    /** 浮层里切换简评/详解：已缓存的直接切，没请求过的复用同一张题图重发。 */
    fun selectSearchMode(mode: CheckMode) {
        val current = _state.value
        val shot = current.searchShot ?: return
        if (current.searchPhase is SearchPhase.Processing) return
        if (current.searchPhase is SearchPhase.Done && current.searchPhase.mode == mode) return
        val cached = searchCache[mode]
        if (cached != null) {
            _state.update {
                it.copy(searchMode = mode, searchPhase = SearchPhase.Done(mode, cached))
            }
            return
        }
        cancelSearchJob()
        val seq = ++searchSeq
        _state.update {
            it.copy(searchMode = mode, searchPhase = SearchPhase.Processing(seq, mode))
        }
        launchSearch(shot, mode, seq = seq)
    }

    /** 失败后按同一张题图重试当前强度。 */
    fun retrySearch() {
        val current = _state.value
        val shot = current.searchShot ?: return
        if (current.searchPhase is SearchPhase.Processing) return
        val mode = current.searchMode
        cancelSearchJob()
        val seq = ++searchSeq
        _state.update {
            it.copy(searchPhase = SearchPhase.Processing(seq, mode))
        }
        launchSearch(shot, mode, seq = seq)
    }

    /** 关闭搜题浮层：取消在途请求，删除本轮自动题图，清空缓存。 */
    fun dismissSearch() {
        cancelSearchJob()
        searchSeq++
        val shot = _state.value.searchShot
        _state.update {
            it.copy(
                searchShot = null,
                searchMode = CheckMode.CONCISE,
                searchPhase = SearchPhase.Idle,
            )
        }
        searchCache = mutableMapOf()
        shot?.let(::deleteAutoAsync)
    }

    private fun launchSearch(shot: CaptureShot, mode: CheckMode, seq: Long) {
        searchJob = viewModelScope.launch {
            try {
                val text = solver.solveQuestion(shot, mode) { progress ->
                    val now = _state.value.searchPhase
                    if (now is SearchPhase.Processing && now.requestId == seq) {
                        _state.update {
                            it.copy(searchPhase = now.copy(progress = progress))
                        }
                    }
                }
                if (seq != searchSeq) return@launch
                searchCache[mode] = text
                _state.update { current ->
                    if ((current.searchPhase as? SearchPhase.Processing)?.requestId != seq) {
                        current
                    } else {
                        current.copy(searchPhase = SearchPhase.Done(mode, text))
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Throwable) {
                if (seq != searchSeq) return@launch
                val failure = error.toFailure("搜题失败，请重试")
                _state.update { current ->
                    if ((current.searchPhase as? SearchPhase.Processing)?.requestId != seq) {
                        current
                    } else {
                        current.copy(searchPhase = SearchPhase.Failed(mode, failure))
                    }
                }
            }
        }
    }

    private fun cancelSearchJob() {
        searchJob?.cancel()
        searchJob = null
    }

    // ---- 选择题 ----

    /** 开始解当前屏幕的选择题；只允许一个在途请求，处理中重复点球直接忽略。 */
    fun startChoice(shot: CaptureShot) {
        val current = _state.value
        if (current.choicePhase is ChoicePhase.Processing) return
        cancelChoiceJob()
        cancelChoiceAlert()
        val seq = ++choiceSeq
        choiceShot?.takeIf { it.id != shot.id }?.let(::deleteAutoAsync)
        choiceShot = shot
        _state.update { it.copy(choicePhase = ChoicePhase.Processing(seq)) }
        choiceJob = viewModelScope.launch {
            try {
                val result = solver.solveChoice(shot)
                if (seq != choiceSeq) return@launch
                when (result) {
                    is ChoiceSolveResult.Answer -> {
                        choiceShot = null
                        deleteAutoAsync(shot)
                        _state.update { state ->
                            if ((state.choicePhase as? ChoicePhase.Processing)?.requestId != seq) {
                                state
                            } else {
                                state.copy(choicePhase = ChoicePhase.Answer(result.letters))
                            }
                        }
                    }
                    is ChoiceSolveResult.NotChoice -> {
                        choiceShot = null
                        deleteAutoAsync(shot)
                        val text = result.message.ifBlank { "这页不是选择题" }
                        val hint = if (text.contains("这页不是选择题")) {
                            "这页不是选择题，切到「搜题」试试"
                        } else {
                            "$text，切到「搜题」试试"
                        }
                        showChoiceAlert(seq, hint)
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Throwable) {
                if (seq != choiceSeq) return@launch
                choiceShot = null
                deleteAutoAsync(shot)
                showChoiceAlert(seq, error.toFailure("选择题解答失败，请重试").message)
            }
        }
    }

    private fun showChoiceAlert(seq: Long, message: String) {
        _state.update { state ->
            if ((state.choicePhase as? ChoicePhase.Processing)?.requestId != seq) {
                state
            } else {
                state.copy(choicePhase = ChoicePhase.Alert(seq, message))
            }
        }
        choiceClearJob?.cancel()
        choiceClearJob = viewModelScope.launch {
            delay(CHOICE_ALERT_MS)
            if (seq == choiceSeq) {
                _state.update { state ->
                    if ((state.choicePhase as? ChoicePhase.Alert)?.requestId == seq) {
                        state.copy(choicePhase = ChoicePhase.Idle)
                    } else {
                        state
                    }
                }
            }
        }
    }

    /** 离开/切页/改模式时清掉答案或提示并取消在途请求；不删除已经清理过的题图。 */
    fun clearChoice() {
        cancelChoiceJob()
        cancelChoiceAlert()
        choiceSeq++
        val shot = choiceShot
        choiceShot = null
        _state.update {
            if (it.choicePhase is ChoicePhase.Idle) it else it.copy(choicePhase = ChoicePhase.Idle)
        }
        shot?.let(::deleteAutoAsync)
    }

    /** 离开作业页或进入考试页：取消两条链路并清掉本轮搜题浮层/题图。 */
    fun cancelAll() {
        dismissSearch()
        clearChoice()
    }

    private fun cancelChoiceJob() {
        choiceJob?.cancel()
        choiceJob = null
    }

    private fun cancelChoiceAlert() {
        choiceClearJob?.cancel()
        choiceClearJob = null
    }

    private fun deleteAutoAsync(shot: CaptureShot) {
        viewModelScope.launch { runCatching { deleteAutoQuestion(shot) } }
    }

    private fun Throwable.toFailure(fallback: String): CheckFailure =
        if (this is HomeworkCheckException) {
            failure
        } else {
            CheckFailure(
                message = message?.takeIf { it.isNotBlank() } ?: fallback,
                kind = CheckFailureKind.UNKNOWN,
                retryable = true,
            )
        }

    companion object {
        private const val CHOICE_ALERT_MS = 2_400L

        fun factory(): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                HomeworkAssistViewModel(
                    solver = AppGraph.homeworkAiRepository,
                    deleteAutoQuestion = { AppGraph.captureStore.deleteAutoQuestion(it) },
                )
            }
        }
    }
}