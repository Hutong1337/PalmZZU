package com.palmzzu.app.ui.homework

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.palmzzu.app.AppGraph
import com.palmzzu.app.domain.homework.CaptureOrigin
import com.palmzzu.app.domain.homework.CaptureShot
import com.palmzzu.app.domain.homework.CheckFailure
import com.palmzzu.app.domain.homework.CheckFailureKind
import com.palmzzu.app.domain.homework.CheckInput
import com.palmzzu.app.domain.homework.CheckMode
import com.palmzzu.app.domain.homework.CheckProgress
import com.palmzzu.app.domain.homework.CheckStage
import com.palmzzu.app.domain.homework.CheckVerdict
import com.palmzzu.app.domain.homework.HomeworkCheckException
import com.palmzzu.app.domain.homework.HomeworkChecker
import com.palmzzu.app.domain.homework.HomeworkPrompts
import com.palmzzu.app.domain.homework.MAX_ANSWER_PAGES
import com.palmzzu.app.domain.homework.RecognizedProblem
import com.palmzzu.app.domain.homework.Verdict
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 相机/相册这一次要填哪个槽位（SavedStateHandle 也要存）。 */
enum class CaptureSlot { QUESTION, ANSWER }

sealed interface CheckPhase {
    data object Idle : CheckPhase
    data class Recognizing(val requestId: Long) : CheckPhase
    data object AwaitingAnswer : CheckPhase
    data class Checking(
        val requestId: Long,
        val mode: CheckMode,
        val previous: CheckVerdict?,
        val progress: CheckProgress = CheckProgress(),
    ) : CheckPhase
    data class Done(val mode: CheckMode) : CheckPhase
    data class Failed(
        val stage: CheckStage,
        val failure: CheckFailure,
        val previous: CheckVerdict? = null,
        val interrupted: Boolean = false,
    ) : CheckPhase
}

data class HomeworkCheckUiState(
    val question: CaptureShot? = null,
    val questionOrigin: CaptureOrigin = CaptureOrigin.AUTO_QUESTION,
    val answers: List<CaptureShot> = emptyList(),
    val phase: CheckPhase = CheckPhase.Idle,
    val problem: RecognizedProblem? = null,
    val manuallyEdited: Boolean = false,
    val activeMode: CheckMode = CheckMode.CONCISE,
    val verdicts: Map<CheckMode, CheckVerdict> = emptyMap(),
    val pendingAutoCheck: Boolean = false,
    val editingProblem: Boolean = false,
    val pendingCaptureSlot: CaptureSlot? = null,
    val pendingCaptureFromCamera: Boolean = false,
    val capturesBusy: Boolean = false,
) {
    /** 兼容原有单页调用方的只读视图；多页操作请使用 [answers]。 */
    val answer: CaptureShot? get() = answers.firstOrNull()

    val canAddAnswerPage: Boolean get() = answers.size < MAX_ANSWER_PAGES
}

val HomeworkCheckUiState.isBusy: Boolean
    get() = phase is CheckPhase.Recognizing || phase is CheckPhase.Checking

/** 当前正在生成/展示的旧结论（生成中变暗显示用）。 */
val HomeworkCheckUiState.previousVerdict: CheckVerdict?
    get() = when (val p = phase) {
        is CheckPhase.Checking -> p.previous
        is CheckPhase.Failed -> p.previous ?: verdicts[activeMode]
        else -> verdicts[activeMode]
    }

/**
 * 检查工作台状态机：自动截题 → 自动读题 → 手稿上传即判 → 简评/详解双缓存。
 *
 * 硬规则：
 *  - 同一时刻只有一个请求 Job，所有异步写回前校验 requestId，过期结果直接丢弃；
 *  - 换题图/换手稿/改题面会取消在途请求并清空旧结果；
 *  - 模式结果按 CheckMode 分开缓存，同输入下互不覆盖；
 *  - 进程重建只恢复草稿，不自动重发请求，而是显示“上次请求被中断，点此重试”。
 */
class HomeworkCheckViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val checker: HomeworkChecker,
    private val deleteAutoQuestion: suspend (CaptureShot) -> Unit = {},
    private val shotExists: (CaptureShot) -> Boolean = { true },
) : ViewModel() {

    private val _state = MutableStateFlow(restore())
    val state: StateFlow<HomeworkCheckUiState> = _state.asStateFlow()

    private var job: Job? = null
    private var requestSeq: Long = 0L

    // ---- 对外动作 ----

    /** 悬浮球截题成功后开启全新会话：删旧自动题图、重置所有状态并立刻读题。 */
    fun startFromAutoQuestion(shot: CaptureShot, initialMode: CheckMode = CheckMode.CONCISE) {
        val old = _state.value
        val oldAuto = old.question?.takeIf {
            old.questionOrigin == CaptureOrigin.AUTO_QUESTION && it.id != shot.id
        }
        cancelJob()
        oldAuto?.let(::deleteAutoAsync)
        val seq = ++requestSeq
        val current = _state.value
        update {
            HomeworkCheckUiState(
                question = shot,
                questionOrigin = CaptureOrigin.AUTO_QUESTION,
                phase = CheckPhase.Recognizing(seq),
                activeMode = initialMode,
                pendingCaptureSlot = current.pendingCaptureSlot,
                pendingCaptureFromCamera = current.pendingCaptureFromCamera,
                capturesBusy = current.capturesBusy,
            )
        }
        launchRecognize(shot, seq, autoCheck = false)
    }

    /**
     * 「题目自动截取」关闭时，默认模式点悬浮球直接进空白检查页，由用户自己重拍/选图。
     *
     * 会取消在途请求并清掉上一轮的自动题图和结论，避免把上一题的答案误当成新题结果；
     * [initialMode] 来自「搜题与检查」设置里的解析强度。
     */
    fun startBlankSession(initialMode: CheckMode = CheckMode.CONCISE) {
        val old = _state.value
        val oldAuto = old.question?.takeIf { old.questionOrigin == CaptureOrigin.AUTO_QUESTION }
        cancelJob()
        oldAuto?.let(::deleteAutoAsync)
        val current = _state.value
        update {
            HomeworkCheckUiState(
                activeMode = initialMode,
                pendingCaptureSlot = current.pendingCaptureSlot,
                pendingCaptureFromCamera = current.pendingCaptureFromCamera,
                capturesBusy = current.capturesBusy,
            )
        }
    }

    /**
     * 手稿落盘完成：把这张图追加为手稿页（1–3 页），随后按当前全部页自动重查。
     *
     * 停点设计：读题进行中就挂着等读完；有题面立即判；没题面从读题开始并自动续判。
     * 多页在短延迟窗口内合并，避免用户连续加页时白跑一次旧请求。
     */
    fun onAnswerSaved(shot: CaptureShot) {
        val before = _state.value
        if (before.answers.size >= MAX_ANSWER_PAGES) return
        if (before.answers.any { it.id == shot.id }) return
        val nextAnswers = before.answers + shot
        val question = before.question
        val problem = before.problem
        // 读题请求还在路上：不要取消重发（白花一次读题请求），只挂上手稿，读完自动判。
        if (question != null && problem == null && before.phase is CheckPhase.Recognizing) {
            update {
                it.copy(
                    answers = nextAnswers,
                    verdicts = emptyMap(),
                    pendingAutoCheck = true,
                )
            }
            return
        }
        cancelJob()
        update {
            it.copy(
                answers = nextAnswers,
                verdicts = emptyMap(),
                pendingAutoCheck = false,
                phase = if (question == null) CheckPhase.Idle else it.phase,
            )
        }
        if (question == null) return
        if (problem != null) {
            startCheckInternal(
                before.activeMode,
                delayMs = if (nextAnswers.size > 1) ANSWER_ADD_DEBOUNCE_MS else 0L,
            )
            return
        }
        val seq = ++requestSeq
        update { it.copy(phase = CheckPhase.Recognizing(seq), pendingAutoCheck = true) }
        launchRecognize(question, seq, autoCheck = true)
    }

    /** 删除一页手稿；还有剩余页且题目已识别时自动按剩余页重查。 */
    fun removeAnswer(index: Int) {
        val current = _state.value
        if (index !in current.answers.indices) return
        val remaining = current.answers.toMutableList().apply { removeAt(index) }
        // 读题还在路上（或读题失败待重试）：只更新手稿页，不打断读题/不丢失败态。
        if (current.question != null && current.problem == null) {
            if (current.phase is CheckPhase.Recognizing) {
                update {
                    it.copy(
                        answers = remaining,
                        verdicts = emptyMap(),
                        pendingAutoCheck = remaining.isNotEmpty(),
                    )
                }
            } else {
                cancelJob()
                update {
                    it.copy(
                        answers = remaining,
                        verdicts = emptyMap(),
                        pendingAutoCheck = false,
                    )
                }
            }
            return
        }
        cancelJob()
        val canCheck = remaining.isNotEmpty() && current.question != null && current.problem != null
        update {
            it.copy(
                answers = remaining,
                verdicts = emptyMap(),
                pendingAutoCheck = false,
                phase = when {
                    canCheck -> it.phase
                    current.question == null -> CheckPhase.Idle
                    current.problem == null -> CheckPhase.Idle
                    remaining.isEmpty() -> CheckPhase.AwaitingAnswer
                    else -> it.phase
                },
            )
        }
        if (canCheck) startCheckInternal(current.activeMode)
    }

    /** 检查页内重拍/选图替换题目；旧自动题图删除，保留手稿并自动重读重查。 */
    fun replaceQuestion(shot: CaptureShot) {
        val before = _state.value
        val oldAuto = before.question?.takeIf {
            before.questionOrigin == CaptureOrigin.AUTO_QUESTION && it.id != shot.id
        }
        cancelJob()
        oldAuto?.let(::deleteAutoAsync)
        val seq = ++requestSeq
        val hasAnswer = before.answer != null
        update {
            it.copy(
                question = shot,
                questionOrigin = shot.origin,
                problem = null,
                manuallyEdited = false,
                verdicts = emptyMap(),
                editingProblem = false,
                pendingAutoCheck = hasAnswer,
                phase = CheckPhase.Recognizing(seq),
            )
        }
        launchRecognize(shot, seq, autoCheck = hasAnswer)
    }

    /** 仅改当前模式选择；判题请求进行中忽略。 */
    fun selectMode(mode: CheckMode) {
        val current = _state.value
        if (current.phase is CheckPhase.Checking) return
        if (current.activeMode == mode && current.verdicts[mode] != null &&
            current.phase !is CheckPhase.Failed
        ) {
            return
        }
        when (current.phase) {
            CheckPhase.Idle, CheckPhase.AwaitingAnswer, is CheckPhase.Recognizing -> {
                update { it.copy(activeMode = mode) }
            }
            is CheckPhase.Done, is CheckPhase.Failed -> {
                if (current.verdicts[mode] != null) {
                    update { it.copy(activeMode = mode, phase = CheckPhase.Done(mode)) }
                } else if (current.question != null && current.problem != null && current.answer != null) {
                    update { it.copy(activeMode = mode) }
                    startCheckInternal(mode)
                } else {
                    update { it.copy(activeMode = mode) }
                }
            }
            is CheckPhase.Checking -> Unit
        }
    }

    fun openProblemEditor() {
        if (_state.value.problem == null || _state.value.isBusy) return
        update { it.copy(editingProblem = true) }
    }

    fun dismissProblemEditor() {
        update { it.copy(editingProblem = false) }
    }

    /** 用户校正题面后：以校正文字为准，清空旧结果；有手稿自动重查。 */
    fun editProblem(newStem: String) {
        val text = newStem.trim().take(HomeworkPrompts.AiPromptLimits.MAX_STEM_CHARS)
        if (text.isBlank()) return
        val current = _state.value
        val problem = current.problem ?: return
        val updated = problem.copy(stem = text)
        cancelJob()
        update {
            it.copy(
                problem = updated,
                manuallyEdited = true,
                verdicts = emptyMap(),
                editingProblem = false,
                pendingAutoCheck = false,
                phase = CheckPhase.AwaitingAnswer,
            )
        }
        if (_state.value.question != null && _state.value.answer != null) {
            startCheckInternal(_state.value.activeMode)
        }
    }

    fun beginCapture(slot: CaptureSlot, fromCamera: Boolean) {
        update {
            it.copy(
                pendingCaptureSlot = slot,
                pendingCaptureFromCamera = fromCamera,
            )
        }
    }

    fun clearPendingCapture() {
        if (_state.value.pendingCaptureSlot == null && !_state.value.pendingCaptureFromCamera) return
        update { it.copy(pendingCaptureSlot = null, pendingCaptureFromCamera = false) }
    }

    fun setCapturesBusy(busy: Boolean) {
        if (_state.value.capturesBusy == busy) return
        update { it.copy(capturesBusy = busy) }
    }

    /** 当前模式重新跑判题（不重新读题）。 */
    fun recheck() {
        val current = _state.value
        if (current.isBusy || current.question == null || current.problem == null || current.answer == null) return
        startCheckInternal(current.activeMode)
    }

    /** 详解缺失或被打断时单独重跑详解模式。 */
    fun regenerateDetailed() {
        val current = _state.value
        if (current.isBusy || current.question == null || current.problem == null || current.answer == null) return
        startCheckInternal(CheckMode.DETAILED)
    }

    fun retry() {
        val current = _state.value
        if (current.isBusy) return
        when (val phase = current.phase) {
            is CheckPhase.Failed -> {
                val shouldRecognize = phase.stage == CheckStage.RECOGNIZE || current.problem == null
                if (shouldRecognize) {
                    val question = current.question ?: return
                    val seq = ++requestSeq
                    val auto = current.answer != null
                    update {
                        it.copy(
                            pendingAutoCheck = auto,
                            phase = CheckPhase.Recognizing(seq),
                        )
                    }
                    launchRecognize(question, seq, autoCheck = auto)
                } else if (current.question != null && current.answer != null) {
                    startCheckInternal(current.activeMode)
                }
            }
            CheckPhase.Idle -> {
                when {
                    current.question == null -> Unit
                    current.problem != null && current.answer != null -> startCheckInternal(current.activeMode)
                    current.problem == null -> {
                        val seq = ++requestSeq
                        val auto = current.answer != null
                        update {
                            it.copy(
                                pendingAutoCheck = auto,
                                phase = CheckPhase.Recognizing(seq),
                            )
                        }
                        launchRecognize(current.question, seq, autoCheck = auto)
                    }
                    else -> update { it.copy(phase = CheckPhase.AwaitingAnswer) }
                }
            }
            else -> Unit
        }
    }

    /** 取消在途请求：保留题目/手稿/已识别题面与旧结果。 */
    fun cancel() {
        cancelJob()
        update {
            it.copy(
                phase = CheckPhase.Idle,
                pendingAutoCheck = false,
            )
        }
    }

    /** 离开检查覆盖层：取消在途请求防继续计费，但不删自动题图草稿。 */
    fun onScreenLeft() {
        cancelJob()
        val current = _state.value
        if (current.phase is CheckPhase.Recognizing || current.phase is CheckPhase.Checking) {
            update { it.copy(phase = CheckPhase.Idle, pendingAutoCheck = false) }
        } else if (current.pendingAutoCheck) {
            update { it.copy(pendingAutoCheck = false) }
        }
    }

    // ---- 内部实现 ----

    private fun launchRecognize(question: CaptureShot, seq: Long, autoCheck: Boolean) {
        update {
            it.copy(
                pendingAutoCheck = autoCheck && it.answer != null,
                phase = CheckPhase.Recognizing(seq),
            )
        }
        job = viewModelScope.launch {
            try {
                val problem = checker.recognize(question)
                if (seq != requestSeq) return@launch
                val latest = _state.value
                val shouldCheck = latest.answer != null && (autoCheck || latest.pendingAutoCheck)
                update {
                    it.copy(
                        problem = problem,
                        manuallyEdited = false,
                        pendingAutoCheck = false,
                        phase = CheckPhase.AwaitingAnswer,
                    )
                }
                if (shouldCheck && _state.value.answer != null) {
                    // 不取消当前协程（它正在收尾），只递增 seq 并启动新的判题 Job。
                    startCheckInternal(_state.value.activeMode, cancelCurrent = false)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                if (seq != requestSeq) return@launch
                update {
                    it.copy(
                        pendingAutoCheck = false,
                        phase = CheckPhase.Failed(
                            stage = CheckStage.RECOGNIZE,
                            failure = failureOf(error, CheckStage.RECOGNIZE),
                            previous = it.previousDisplay(),
                        ),
                    )
                }
            } finally {
                if (seq == requestSeq) job = null
            }
        }
    }

    private fun startCheckInternal(mode: CheckMode, cancelCurrent: Boolean = true, delayMs: Long = 0L) {
        val current = _state.value
        val problem = current.problem ?: return
        val question = current.question ?: return
        val answers = current.answers
        if (answers.isEmpty()) return
        if (cancelCurrent) cancelJob()
        val seq = ++requestSeq
        val previous = current.verdicts[mode]
            ?: current.verdicts[current.activeMode]
            ?: current.verdicts.values.lastOrNull()
        val input = CheckInput(
            problem = problem,
            question = question,
            answers = answers,
            manuallyEdited = current.manuallyEdited,
            mode = mode,
            onProgress = { progress ->
                // 流式回调在工作线程：切回主线程并校验 seq，避免旧请求的进度写回。
                viewModelScope.launch {
                    if (seq != requestSeq) return@launch
                    val state = _state.value
                    val phase = state.phase
                    if (phase is CheckPhase.Checking && phase.requestId == seq) {
                        update { it.copy(phase = phase.copy(progress = progress)) }
                    }
                }
            },
        )
        if (delayMs <= 0L) {
            update {
                it.copy(
                    activeMode = mode,
                    pendingAutoCheck = false,
                    phase = CheckPhase.Checking(seq, mode, previous),
                )
            }
        } else {
            // 多页合并窗口：先不进入 Checking，手稿槽仍可继续加页；
            // 窗口结束仍是最新请求才真正开始检查（见下方 coroutine）。
            update {
                it.copy(
                    activeMode = mode,
                    pendingAutoCheck = true,
                )
            }
        }
        job = viewModelScope.launch {
            try {
                if (delayMs > 0L) {
                    delay(delayMs)
                    if (seq != requestSeq) return@launch
                    val latestPrevious = _state.value.verdicts[mode]
                        ?: _state.value.verdicts[_state.value.activeMode]
                        ?: _state.value.verdicts.values.lastOrNull()
                    update {
                        it.copy(
                            pendingAutoCheck = false,
                            phase = CheckPhase.Checking(seq, mode, latestPrevious),
                        )
                    }
                }
                val verdict = checker.check(input)
                if (seq != requestSeq) return@launch
                update {
                    it.copy(
                        verdicts = it.verdicts + (mode to verdict),
                        activeMode = mode,
                        phase = CheckPhase.Done(mode),
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                if (seq != requestSeq) return@launch
                update {
                    it.copy(
                        phase = CheckPhase.Failed(
                            stage = CheckStage.CHECK,
                            failure = failureOf(error, CheckStage.CHECK),
                            previous = it.verdicts[mode] ?: previous,
                        ),
                    )
                }
            } finally {
                if (seq == requestSeq) job = null
            }
        }
    }

    private fun cancelJob() {
        requestSeq++
        job?.cancel()
        job = null
    }

    private fun deleteAutoAsync(shot: CaptureShot) {
        viewModelScope.launch { runCatching { deleteAutoQuestion(shot) } }
    }

    private fun failureOf(error: Throwable, stage: CheckStage): CheckFailure {
        if (error is HomeworkCheckException) return error.failure
        val fallback = if (stage == CheckStage.RECOGNIZE) "读题失败，请重试" else "检查失败，请重试"
        return CheckFailure(
            message = error.message?.takeIf { it.isNotBlank() } ?: fallback,
            kind = CheckFailureKind.UNKNOWN,
            retryable = true,
        )
    }

    private fun HomeworkCheckUiState.previousDisplay(): CheckVerdict? =
        verdicts[activeMode] ?: verdicts.values.lastOrNull()

    private fun update(transform: (HomeworkCheckUiState) -> HomeworkCheckUiState) {
        val next = transform(_state.value)
        _state.value = next
        persist(next)
    }

    // ---- SavedStateHandle：草稿与缓存恢复；绝不自动重发请求 ----

    private fun persist(state: HomeworkCheckUiState) {
        writeShot(KEY_QUESTION, state.question)
        savedStateHandle[KEY_ANSWER_COUNT] = state.answers.size
        state.answers.forEachIndexed { index, shot ->
            writeShot("$KEY_ANSWER_PREFIX$index", shot)
        }
        savedStateHandle[KEY_QUESTION_ORIGIN] = state.questionOrigin.name
        val problem = state.problem
        savedStateHandle[KEY_HAS_PROBLEM] = problem != null
        if (problem != null) {
            savedStateHandle[KEY_PROBLEM_NUMBER] = problem.number
            savedStateHandle[KEY_PROBLEM_STEM] = problem.stem
            savedStateHandle[KEY_PROBLEM_TYPE] = problem.type
            savedStateHandle[KEY_PROBLEM_CONFIDENCE] = problem.confidence
        }
        savedStateHandle[KEY_MANUALLY_EDITED] = state.manuallyEdited
        savedStateHandle[KEY_ACTIVE_MODE] = state.activeMode.name
        for (mode in CheckMode.entries) {
            writeVerdict(mode, state.verdicts[mode])
        }
        savedStateHandle[KEY_PENDING_SLOT] = state.pendingCaptureSlot?.name ?: ""
        savedStateHandle[KEY_PENDING_FROM_CAMERA] = state.pendingCaptureFromCamera
        val busyStage = when (state.phase) {
            is CheckPhase.Recognizing -> CheckStage.RECOGNIZE.name
            is CheckPhase.Checking -> CheckStage.CHECK.name
            else -> ""
        }
        savedStateHandle[KEY_BUSY_STAGE] = busyStage
    }

    private fun restore(): HomeworkCheckUiState {
        var question = readShot(KEY_QUESTION)
        var answers = readAnswers()
        val origin = runCatching {
            CaptureOrigin.valueOf(savedStateHandle.get<String>(KEY_QUESTION_ORIGIN).orEmpty())
        }.getOrDefault(CaptureOrigin.AUTO_QUESTION)
        var problem = if (savedStateHandle.get<Boolean>(KEY_HAS_PROBLEM) == true) {
            RecognizedProblem(
                number = savedStateHandle.get<String>(KEY_PROBLEM_NUMBER).orEmpty(),
                stem = savedStateHandle.get<String>(KEY_PROBLEM_STEM).orEmpty(),
                type = savedStateHandle.get<String>(KEY_PROBLEM_TYPE).orEmpty(),
                confidence = savedStateHandle.get<Double>(KEY_PROBLEM_CONFIDENCE) ?: 0.0,
            ).takeIf { it.stem.isNotBlank() }
        } else {
            null
        }
        var verdicts = buildMap {
            for (mode in CheckMode.entries) {
                readVerdict(mode)?.let { put(mode, it) }
            }
        }
        val manuallyEdited = savedStateHandle.get<Boolean>(KEY_MANUALLY_EDITED) == true
        val activeMode = runCatching {
            CheckMode.valueOf(savedStateHandle.get<String>(KEY_ACTIVE_MODE).orEmpty())
        }.getOrDefault(CheckMode.CONCISE)
        val pendingSlot = savedStateHandle.get<String>(KEY_PENDING_SLOT).orEmpty()
            .let { raw -> CaptureSlot.entries.firstOrNull { it.name == raw } }
        val pendingFromCamera = savedStateHandle.get<Boolean>(KEY_PENDING_FROM_CAMERA) == true
        val busyStage = savedStateHandle.get<String>(KEY_BUSY_STAGE).orEmpty()
            .let { raw -> CheckStage.entries.firstOrNull { it.name == raw } }

        // 自动题图被 24h 清理或手动删掉：清空题目与结论，保留手稿，提示重拍题目。
        if (question != null && !shotExists(question)) {
            question = null
            problem = null
            verdicts = emptyMap()
        }
        val existingAnswers = answers.filter { shotExists(it) }
        if (existingAnswers.size != answers.size) {
            answers = existingAnswers
            verdicts = emptyMap()
        }
        if (question == null) {
            problem = null
            verdicts = emptyMap()
        }

        val previous = verdicts[activeMode] ?: verdicts.values.lastOrNull()
        val phase = when {
            busyStage != null && question != null -> CheckPhase.Failed(
                stage = busyStage,
                failure = CheckFailure(
                    message = "上次请求被中断，点此重试",
                    kind = CheckFailureKind.INTERRUPTED,
                    retryable = true,
                ),
                previous = previous,
                interrupted = true,
            )
            verdicts[activeMode] != null -> CheckPhase.Done(activeMode)
            problem != null && answers.isEmpty() -> CheckPhase.AwaitingAnswer
            else -> CheckPhase.Idle
        }
        return HomeworkCheckUiState(
            question = question,
            questionOrigin = origin,
            answers = answers,
            phase = phase,
            problem = problem,
            manuallyEdited = manuallyEdited,
            activeMode = activeMode,
            verdicts = verdicts,
            pendingCaptureSlot = pendingSlot,
            pendingCaptureFromCamera = pendingFromCamera,
        )
    }

    /** 读取多页手稿；兼容旧版本只存了单页 `KEY_ANSWER` 的草稿。 */
    private fun readAnswers(): List<CaptureShot> {
        val count = savedStateHandle.get<Int>(KEY_ANSWER_COUNT)
        if (count == null) {
            return listOfNotNull(readShot(KEY_ANSWER))
        }
        return (0 until count.coerceIn(0, MAX_ANSWER_PAGES))
            .mapNotNull { index -> readShot("$KEY_ANSWER_PREFIX$index") }
    }

    private fun writeShot(prefix: String, shot: CaptureShot?) {
        savedStateHandle["$prefix.id"] = shot?.id ?: ""
        savedStateHandle["$prefix.createdAt"] = shot?.createdAtMs ?: 0L
        savedStateHandle["$prefix.size"] = shot?.byteSize ?: 0L
        savedStateHandle["$prefix.origin"] = shot?.origin?.name ?: ""
    }

    private fun readShot(prefix: String): CaptureShot? {
        val id = savedStateHandle.get<String>("$prefix.id").orEmpty()
        if (id.isBlank()) return null
        val origin = runCatching {
            CaptureOrigin.valueOf(savedStateHandle.get<String>("$prefix.origin").orEmpty())
        }.getOrDefault(CaptureOrigin.CAPTURE)
        return CaptureShot(
            id = id,
            createdAtMs = savedStateHandle.get<Long>("$prefix.createdAt") ?: 0L,
            byteSize = savedStateHandle.get<Long>("$prefix.size") ?: 0L,
            origin = origin,
        )
    }

    private fun writeVerdict(mode: CheckMode, verdict: CheckVerdict?) {
        val prefix = "verdict.${mode.name.lowercase()}."
        savedStateHandle["${prefix}has"] = verdict != null
        if (verdict == null) return
        savedStateHandle["${prefix}verdict"] = verdict.verdict.name
        savedStateHandle["${prefix}error"] = verdict.errorLocation
        savedStateHandle["${prefix}hint"] = verdict.hint
        savedStateHandle["${prefix}corrected"] = verdict.corrected
        savedStateHandle["${prefix}solution"] = verdict.solution
        savedStateHandle["${prefix}student"] = verdict.studentFinal
        savedStateHandle["${prefix}mine"] = verdict.myFinal
        savedStateHandle["${prefix}confidence"] = verdict.confidence
        savedStateHandle["${prefix}detailed"] = verdict.detailedExplanation
        savedStateHandle["${prefix}mode"] = verdict.mode.name
    }

    private fun readVerdict(mode: CheckMode): CheckVerdict? {
        val prefix = "verdict.${mode.name.lowercase()}."
        if (savedStateHandle.get<Boolean>("${prefix}has") != true) return null
        val rawVerdict = savedStateHandle.get<String>("${prefix}verdict").orEmpty()
        val verdict = Verdict.entries.firstOrNull { it.name == rawVerdict } ?: return null
        val storedMode = savedStateHandle.get<String>("${prefix}mode").orEmpty()
            .let { raw -> CheckMode.entries.firstOrNull { it.name == raw } } ?: mode
        return CheckVerdict(
            verdict = verdict,
            errorLocation = savedStateHandle.get<String>("${prefix}error").orEmpty(),
            hint = savedStateHandle.get<String>("${prefix}hint").orEmpty(),
            corrected = savedStateHandle.get<String>("${prefix}corrected").orEmpty(),
            solution = savedStateHandle.get<String>("${prefix}solution").orEmpty(),
            studentFinal = savedStateHandle.get<String>("${prefix}student").orEmpty(),
            myFinal = savedStateHandle.get<String>("${prefix}mine").orEmpty(),
            confidence = savedStateHandle.get<Double>("${prefix}confidence") ?: 0.0,
            detailedExplanation = savedStateHandle.get<String>("${prefix}detailed").orEmpty(),
            mode = storedMode,
        )
    }

    companion object {
        private const val KEY_QUESTION = "q"
        private const val KEY_ANSWER = "a"
        private const val KEY_ANSWER_COUNT = "a.count"
        private const val KEY_ANSWER_PREFIX = "ans."
        private const val ANSWER_ADD_DEBOUNCE_MS = 600L
        private const val KEY_QUESTION_ORIGIN = "q.origin"
        private const val KEY_HAS_PROBLEM = "problem.has"
        private const val KEY_PROBLEM_NUMBER = "problem.number"
        private const val KEY_PROBLEM_STEM = "problem.stem"
        private const val KEY_PROBLEM_TYPE = "problem.type"
        private const val KEY_PROBLEM_CONFIDENCE = "problem.confidence"
        private const val KEY_MANUALLY_EDITED = "problem.edited"
        private const val KEY_ACTIVE_MODE = "mode"
        private const val KEY_PENDING_SLOT = "capture.slot"
        private const val KEY_PENDING_FROM_CAMERA = "capture.camera"
        private const val KEY_BUSY_STAGE = "busy.stage"

        fun factory(): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                HomeworkCheckViewModel(
                    savedStateHandle = createSavedStateHandle(),
                    checker = AppGraph.homeworkAiRepository,
                    deleteAutoQuestion = { AppGraph.captureStore.deleteAutoQuestion(it) },
                    shotExists = { AppGraph.captureStore.file(it).exists() },
                )
            }
        }
    }
}