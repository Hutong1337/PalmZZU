package com.palmzzu.app.ui.homework

import androidx.lifecycle.SavedStateHandle
import com.palmzzu.app.domain.homework.CaptureOrigin
import com.palmzzu.app.domain.homework.CaptureShot
import com.palmzzu.app.domain.homework.CheckFailure
import com.palmzzu.app.domain.homework.CheckFailureKind
import com.palmzzu.app.domain.homework.CheckInput
import com.palmzzu.app.domain.homework.CheckMode
import com.palmzzu.app.domain.homework.CheckStage
import com.palmzzu.app.domain.homework.CheckVerdict
import com.palmzzu.app.domain.homework.HomeworkCheckException
import com.palmzzu.app.domain.homework.HomeworkChecker
import com.palmzzu.app.domain.homework.RecognizedProblem
import com.palmzzu.app.domain.homework.Verdict
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeworkCheckViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val question = CaptureShot(
        id = "chk_1799000000000_aaaaaaaa.jpg",
        createdAtMs = 1_799_000_000_000L,
        byteSize = 2048,
        origin = CaptureOrigin.AUTO_QUESTION,
    )
    private val answer = CaptureShot(
        id = "cap_1799000001000_bbbbbbbb.jpg",
        createdAtMs = 1_799_000_001_000L,
        byteSize = 2048,
        origin = CaptureOrigin.CAPTURE,
    )
    private val answer2 = CaptureShot(
        id = "cap_1799000001000_cccccccc.jpg",
        createdAtMs = 1_799_000_001_100L,
        byteSize = 2048,
        origin = CaptureOrigin.CAPTURE,
    )
    private val answer3 = CaptureShot(
        id = "cap_1799000001000_dddddddd.jpg",
        createdAtMs = 1_799_000_001_200L,
        byteSize = 2048,
        origin = CaptureOrigin.CAPTURE,
    )
    private val answer4 = CaptureShot(
        id = "cap_1799000001000_eeeeeeee.jpg",
        createdAtMs = 1_799_000_001_300L,
        byteSize = 2048,
        origin = CaptureOrigin.CAPTURE,
    )
    private val problem = RecognizedProblem(
        number = "3.(17)",
        stem = "计算积分",
        type = "计算题",
        confidence = 0.92,
    )

    private class FakeChecker : HomeworkChecker {
        val recognizeCalls = mutableListOf<CaptureShot>()
        val checkInputs = mutableListOf<CheckInput>()
        var nextProblem: RecognizedProblem? = null
        var recognizeGate: CompletableDeferred<RecognizedProblem>? = null
        var checkGate: CompletableDeferred<CheckVerdict>? = null
        var recognizeError: Throwable? = null
        var checkError: Throwable? = null
        var refuseDetailed = false

        override suspend fun recognize(question: CaptureShot): RecognizedProblem {
            recognizeCalls += question
            recognizeError?.let { throw it }
            recognizeGate?.let { return it.await() }
            return nextProblem ?: RecognizedProblem("3.(17)", "计算积分", "计算题", 0.92)
        }

        override suspend fun check(input: CheckInput): CheckVerdict {
            checkInputs += input
            checkError?.let { throw it }
            checkGate?.let { return it.await() }
            val detailed = if (input.mode == CheckMode.DETAILED && !refuseDetailed) {
                "### 一句话思路\n先看整体。\n\n### 一步一步想\n1. **换元**：令 t=1-x²。\n\n### 你的手稿哪里要注意\n第一步符号。\n\n### 下次怎么想\n先检查符号。"
            } else {
                ""
            }
            return CheckVerdict(
                verdict = Verdict.RIGHT,
                errorLocation = "",
                hint = "",
                corrected = "",
                solution = "换元后积分。",
                studentFinal = "x",
                myFinal = "x",
                confidence = 0.9,
                detailedExplanation = detailed,
                mode = input.mode,
            )
        }
    }

    private fun newVm(
        checker: FakeChecker = FakeChecker(),
        handle: SavedStateHandle = SavedStateHandle(),
        deleted: MutableList<CaptureShot> = mutableListOf(),
        exists: (CaptureShot) -> Boolean = { true },
    ) = HomeworkCheckViewModel(
        savedStateHandle = handle,
        checker = checker,
        deleteAutoQuestion = { deleted += it },
        shotExists = exists,
    )

    private fun HomeworkCheckViewModel.phase() = state.value.phase

    @Test
    fun `截题后自动读题 读题完成停在等手稿`() {
        val checker = FakeChecker()
        val vm = newVm(checker)
        vm.startFromAutoQuestion(question)

        assertEquals(listOf(question), checker.recognizeCalls)
        assertEquals(CheckPhase.AwaitingAnswer, vm.phase())
        assertEquals("3.(17)", vm.state.value.problem?.number)
        assertFalse(vm.state.value.pendingAutoCheck)
        assertTrue(vm.state.value.verdicts.isEmpty())
    }

    @Test
    fun `读题中点手稿不取消读题 读完后自动判题一次`() {
        val checker = FakeChecker().apply {
            recognizeGate = CompletableDeferred()
        }
        val vm = newVm(checker)
        vm.startFromAutoQuestion(question)
        assertTrue(vm.phase() is CheckPhase.Recognizing)

        vm.onAnswerSaved(answer)
        assertTrue(vm.phase() is CheckPhase.Recognizing)
        assertTrue(vm.state.value.pendingAutoCheck)
        assertEquals(1, checker.recognizeCalls.size)
        assertTrue(checker.checkInputs.isEmpty())

        checker.recognizeGate?.complete(problem)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(CheckPhase.Done(CheckMode.CONCISE), vm.phase())
        assertEquals(1, checker.recognizeCalls.size)
        assertEquals(1, checker.checkInputs.size)
        val input = checker.checkInputs.single()
        assertEquals(question, input.question)
        assertEquals(answer, input.answer)
        assertEquals(CheckMode.CONCISE, input.mode)
        assertFalse(input.manuallyEdited)
        assertEquals(Verdict.RIGHT, vm.state.value.verdicts[CheckMode.CONCISE]?.verdict)
    }

    @Test
    fun `已有题面时保存手稿直接判题 不重读题`() {
        val checker = FakeChecker()
        val vm = newVm(checker)
        vm.startFromAutoQuestion(question)
        vm.onAnswerSaved(answer)

        assertEquals(1, checker.recognizeCalls.size)
        assertEquals(1, checker.checkInputs.size)
        assertEquals(CheckPhase.Done(CheckMode.CONCISE), vm.phase())
        assertEquals(answer, checker.checkInputs.single().answer)
    }

    @Test
    fun `简评与详解分开缓存 切回简评不重复请求`() {
        val checker = FakeChecker()
        val vm = newVm(checker)
        vm.startFromAutoQuestion(question)
        vm.onAnswerSaved(answer)
        assertEquals(1, checker.checkInputs.size)

        vm.selectMode(CheckMode.DETAILED)
        assertEquals(CheckPhase.Done(CheckMode.DETAILED), vm.phase())
        assertEquals(2, checker.checkInputs.size)
        assertEquals(CheckMode.DETAILED, checker.checkInputs.last().mode)
        assertTrue(vm.state.value.verdicts[CheckMode.DETAILED]?.hasDetailedExplanation == true)
        assertTrue(vm.state.value.verdicts[CheckMode.CONCISE]?.hasDetailedExplanation == false)

        vm.selectMode(CheckMode.CONCISE)
        assertEquals(CheckPhase.Done(CheckMode.CONCISE), vm.phase())
        assertEquals(2, checker.checkInputs.size)
        assertNotNull(vm.state.value.verdicts[CheckMode.CONCISE])

        vm.selectMode(CheckMode.DETAILED)
        assertEquals(CheckPhase.Done(CheckMode.DETAILED), vm.phase())
        assertEquals(2, checker.checkInputs.size)
        assertNotNull(vm.state.value.verdicts[CheckMode.DETAILED])
    }

    @Test
    fun `详解生成中保留简评旧结论 期间不能切模式`() {
        val checker = FakeChecker()
        val vm = newVm(checker)
        vm.startFromAutoQuestion(question)
        vm.onAnswerSaved(answer)
        val concise = vm.state.value.verdicts[CheckMode.CONCISE]

        val gate = CompletableDeferred<CheckVerdict>()
        checker.checkGate = gate
        vm.selectMode(CheckMode.DETAILED)
        val checking = vm.phase() as CheckPhase.Checking
        assertEquals(CheckMode.DETAILED, checking.mode)
        assertEquals(concise, checking.previous)
        assertEquals(concise, vm.state.value.previousVerdict)
        assertTrue(vm.state.value.isBusy)

        vm.selectMode(CheckMode.CONCISE) // 生成中忽略切换
        assertEquals(CheckMode.DETAILED, vm.state.value.activeMode)
        assertEquals(checking, vm.phase())

        gate.complete(
            CheckVerdict(
                verdict = Verdict.RIGHT,
                errorLocation = "",
                hint = "",
                corrected = "",
                solution = "换元",
                confidence = 0.9,
                detailedExplanation = "### 一句话思路\n详解正文",
                mode = CheckMode.DETAILED,
            ),
        )
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(CheckPhase.Done(CheckMode.DETAILED), vm.phase())
        assertEquals("### 一句话思路\n详解正文", vm.state.value.verdicts[CheckMode.DETAILED]?.detailedExplanation)
        assertEquals(concise, vm.state.value.verdicts[CheckMode.CONCISE])
    }

    @Test
    fun `详解缺失时保留结果 可单独重试详解`() {
        val checker = FakeChecker().apply { refuseDetailed = true }
        val vm = newVm(checker)
        vm.startFromAutoQuestion(question)
        vm.onAnswerSaved(answer)
        vm.selectMode(CheckMode.DETAILED)
        assertEquals(CheckPhase.Done(CheckMode.DETAILED), vm.phase())
        assertFalse(vm.state.value.verdicts[CheckMode.DETAILED]!!.hasDetailedExplanation)

        checker.refuseDetailed = false
        vm.regenerateDetailed()
        assertEquals(3, checker.checkInputs.size)
        assertEquals(CheckMode.DETAILED, checker.checkInputs.last().mode)
        assertTrue(vm.state.value.verdicts[CheckMode.DETAILED]?.hasDetailedExplanation == true)
    }

    @Test
    fun `修改题面后标记手动校正 清旧结果并自动重查`() {
        val checker = FakeChecker()
        val vm = newVm(checker)
        vm.startFromAutoQuestion(question)
        vm.onAnswerSaved(answer)
        assertEquals(1, checker.checkInputs.size)

        vm.openProblemEditor()
        assertTrue(vm.state.value.editingProblem)
        vm.editProblem("校正后的题面")
        assertFalse(vm.state.value.editingProblem)
        assertTrue(vm.state.value.manuallyEdited)
        assertEquals("校正后的题面", vm.state.value.problem?.stem)
        assertEquals(2, checker.checkInputs.size)
        val input = checker.checkInputs.last()
        assertTrue(input.manuallyEdited)
        assertEquals("校正后的题面", input.problem.stem)
        assertEquals(CheckPhase.Done(CheckMode.CONCISE), vm.phase())
    }

    @Test
    fun `取消保留草稿并忽略迟到结果`() {
        val checker = FakeChecker()
        val vm = newVm(checker)
        vm.startFromAutoQuestion(question)
        val gate = CompletableDeferred<CheckVerdict>()
        checker.checkGate = gate
        vm.onAnswerSaved(answer)
        assertTrue(vm.phase() is CheckPhase.Checking)

        vm.cancel()
        assertEquals(CheckPhase.Idle, vm.phase())
        assertEquals(question, vm.state.value.question)
        assertEquals(answer, vm.state.value.answer)
        assertNotNull(vm.state.value.problem)

        gate.complete(
            CheckVerdict(Verdict.WRONG, "错", "改", "", confidence = 0.9),
        )
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(CheckPhase.Idle, vm.phase())
        assertTrue(vm.state.value.verdicts.isEmpty())

        checker.checkGate = null
        vm.retry()
        assertEquals(CheckPhase.Done(CheckMode.CONCISE), vm.phase())
    }

    @Test
    fun `新截题删除旧自动题图并重置模式`() {
        val checker = FakeChecker()
        val deleted = mutableListOf<CaptureShot>()
        val vm = newVm(checker, deleted = deleted)
        vm.startFromAutoQuestion(question)
        vm.onAnswerSaved(answer)
        vm.selectMode(CheckMode.DETAILED)
        assertEquals(CheckMode.DETAILED, vm.state.value.activeMode)

        val nextQuestion = CaptureShot(
            id = "chk_1799000002000_cccccccc.jpg",
            createdAtMs = 1_799_000_002_000L,
            byteSize = 2048,
            origin = CaptureOrigin.AUTO_QUESTION,
        )
        vm.startFromAutoQuestion(nextQuestion)
        assertEquals(listOf(question), deleted)
        assertEquals(nextQuestion, vm.state.value.question)
        assertEquals(CheckPhase.AwaitingAnswer, vm.phase())
        assertEquals(CheckMode.CONCISE, vm.state.value.activeMode)
        assertNull(vm.state.value.answer)
        assertTrue(vm.state.value.verdicts.isEmpty())
    }

    @Test
    fun `换题保留手稿 自动重读并重查`() {
        val checker = FakeChecker()
        val deleted = mutableListOf<CaptureShot>()
        val vm = newVm(checker, deleted = deleted)
        vm.startFromAutoQuestion(question)
        vm.onAnswerSaved(answer)
        assertEquals(1, checker.checkInputs.size)

        val retaken = CaptureShot(
            id = "cap_1799000003000_dddddddd.jpg",
            createdAtMs = 1_799_000_003_000L,
            byteSize = 2048,
            origin = CaptureOrigin.CAPTURE,
        )
        vm.replaceQuestion(retaken)
        assertEquals(listOf(question), deleted)
        assertEquals(retaken, vm.state.value.question)
        assertEquals(CaptureOrigin.CAPTURE, vm.state.value.questionOrigin)
        assertEquals(answer, vm.state.value.answer)
        assertEquals(2, checker.recognizeCalls.size)
        assertEquals(2, checker.checkInputs.size)
        assertEquals(CheckPhase.Done(CheckMode.CONCISE), vm.phase())
        assertTrue(vm.state.value.verdicts.isEmpty().not())
    }

    @Test
    fun `进程重建 进行中请求恢复为中断失败且不自动重发`() {
        val handle = SavedStateHandle()
        val gate = CompletableDeferred<RecognizedProblem>()
        val firstChecker = FakeChecker().apply { recognizeGate = gate }
        val first = newVm(firstChecker, handle)
        first.startFromAutoQuestion(question)
        assertTrue(first.phase() is CheckPhase.Recognizing)

        val secondChecker = FakeChecker()
        val restored = newVm(secondChecker, handle)
        val phase = restored.phase()
        assertTrue(phase is CheckPhase.Failed)
        val failed = phase as CheckPhase.Failed
        assertEquals(CheckStage.RECOGNIZE, failed.stage)
        assertTrue(failed.interrupted)
        assertEquals(CheckFailureKind.INTERRUPTED, failed.failure.kind)
        assertTrue(secondChecker.recognizeCalls.isEmpty())
        assertEquals(question, restored.state.value.question)

        restored.retry()
        assertEquals(1, secondChecker.recognizeCalls.size)
        assertEquals(CheckPhase.AwaitingAnswer, restored.phase())
        first.onScreenLeft()
    }

    @Test
    fun `进程重建 已完成结果从缓存恢复且不重发请求`() {
        val handle = SavedStateHandle()
        val checker = FakeChecker()
        val first = newVm(checker, handle)
        first.startFromAutoQuestion(question)
        first.onAnswerSaved(answer)
        assertEquals(CheckPhase.Done(CheckMode.CONCISE), first.phase())

        val secondChecker = FakeChecker()
        val restored = newVm(secondChecker, handle)
        assertEquals(CheckPhase.Done(CheckMode.CONCISE), restored.phase())
        assertEquals(answer, restored.state.value.answer)
        assertEquals(answer, restored.state.value.answer)
        assertNotNull(restored.state.value.problem)
        assertEquals(Verdict.RIGHT, restored.state.value.verdicts[CheckMode.CONCISE]?.verdict)
        assertTrue(secondChecker.recognizeCalls.isEmpty())
        assertTrue(secondChecker.checkInputs.isEmpty())
    }

    @Test
    fun `自动题图文件丢失时恢复清空题目与结果但保留手稿`() {
        val handle = SavedStateHandle()
        val checker = FakeChecker()
        val first = newVm(checker, handle)
        first.startFromAutoQuestion(question)
        first.onAnswerSaved(answer)

        val secondChecker = FakeChecker()
        val restored = newVm(
            checker = secondChecker,
            handle = handle,
            exists = { it.id != question.id },
        )
        assertNull(restored.state.value.question)
        assertNull(restored.state.value.problem)
        assertTrue(restored.state.value.verdicts.isEmpty())
        assertEquals(answer, restored.state.value.answer)
        assertEquals(CheckPhase.Idle, restored.phase())
        assertTrue(secondChecker.recognizeCalls.isEmpty())
    }

    @Test
    fun `判题失败保留阶段与信息 重试成功`() {
        val checker = FakeChecker()
        val vm = newVm(checker)
        vm.startFromAutoQuestion(question)
        checker.checkError = HomeworkCheckException(
            CheckFailure("网络超时，请重试", CheckFailureKind.TIMEOUT, retryable = true),
        )
        vm.onAnswerSaved(answer)
        val failed = vm.phase() as CheckPhase.Failed
        assertEquals(CheckStage.CHECK, failed.stage)
        assertEquals("网络超时，请重试", failed.failure.message)
        assertEquals(CheckFailureKind.TIMEOUT, failed.failure.kind)
        assertFalse(failed.interrupted)

        checker.checkError = null
        vm.retry()
        assertEquals(CheckPhase.Done(CheckMode.CONCISE), vm.phase())
        assertEquals(2, checker.checkInputs.size)
    }

    @Test
    fun `读题失败重试会重读题`() {
        val checker = FakeChecker()
        val vm = newVm(checker)
        checker.recognizeError = IllegalStateException("读题超时")
        vm.startFromAutoQuestion(question)
        val failed = vm.phase() as CheckPhase.Failed
        assertEquals(CheckStage.RECOGNIZE, failed.stage)
        assertEquals("读题超时", failed.failure.message)

        checker.recognizeError = null
        vm.retry()
        assertEquals(CheckPhase.AwaitingAnswer, vm.phase())
        assertEquals(2, checker.recognizeCalls.size)
    }

    @Test
    fun `多页手稿按顺序合并重查 防抖窗口内连续加页只发一次请求`() {
        val checker = FakeChecker()
        val vm = newVm(checker)
        vm.startFromAutoQuestion(question)
        vm.onAnswerSaved(answer)
        assertEquals(1, checker.checkInputs.size)

        vm.onAnswerSaved(answer2)
        assertEquals(listOf(answer, answer2), vm.state.value.answers)
        assertTrue(vm.state.value.pendingAutoCheck)
        assertFalse(vm.state.value.isBusy)
        // 600ms 合并窗口内还能继续加第 3 页：上一轮延迟请求取消，只按最终 3 页发一次。
        vm.onAnswerSaved(answer3)
        assertEquals(listOf(answer, answer2, answer3), vm.state.value.answers)
        assertTrue(vm.state.value.pendingAutoCheck)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(2, checker.checkInputs.size)
        assertEquals(listOf(answer, answer2, answer3), checker.checkInputs.last().answers)
        assertEquals(CheckPhase.Done(CheckMode.CONCISE), vm.phase())
        assertTrue(vm.state.value.verdicts[CheckMode.CONCISE] != null)
    }

    @Test
    fun `读题中删除手稿不取消读题 读完停在等待手稿`() {
        val checker = FakeChecker().apply { recognizeGate = CompletableDeferred() }
        val vm = newVm(checker)
        vm.startFromAutoQuestion(question)
        vm.onAnswerSaved(answer)
        vm.removeAnswer(0)
        assertTrue(vm.phase() is CheckPhase.Recognizing)
        assertTrue(vm.state.value.answers.isEmpty())

        checker.recognizeGate?.complete(problem)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(CheckPhase.AwaitingAnswer, vm.phase())
        assertTrue(checker.checkInputs.isEmpty())
        assertEquals(1, checker.recognizeCalls.size)
    }

    @Test
    fun `删除手稿页后按剩余页重查 删完回到等待手稿`() {
        val checker = FakeChecker()
        val vm = newVm(checker)
        vm.startFromAutoQuestion(question)
        vm.onAnswerSaved(answer)
        vm.onAnswerSaved(answer2)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(2, checker.checkInputs.size)

        vm.removeAnswer(1)
        assertEquals(listOf(answer), vm.state.value.answers)
        assertEquals(3, checker.checkInputs.size)
        assertEquals(listOf(answer), checker.checkInputs.last().answers)
        assertEquals(CheckPhase.Done(CheckMode.CONCISE), vm.phase())

        vm.removeAnswer(0)
        assertTrue(vm.state.value.answers.isEmpty())
        assertNull(vm.state.value.answer)
        assertTrue(vm.state.value.verdicts.isEmpty())
        assertEquals(CheckPhase.AwaitingAnswer, vm.phase())
        assertEquals(3, checker.checkInputs.size)
    }

    @Test
    fun `最多三页 多出的手稿页被忽略`() {
        val checker = FakeChecker()
        val vm = newVm(checker)
        vm.startFromAutoQuestion(question)
        vm.onAnswerSaved(answer)
        vm.onAnswerSaved(answer2)
        vm.onAnswerSaved(answer3)
        dispatcher.scheduler.advanceUntilIdle()
        val requestsBefore = checker.checkInputs.size

        vm.onAnswerSaved(answer4)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(listOf(answer, answer2, answer3), vm.state.value.answers)
        assertFalse(vm.state.value.canAddAnswerPage)
        assertEquals(requestsBefore, checker.checkInputs.size)
    }

    @Test
    fun `多页手稿随进程重建一起恢复`() {
        val handle = SavedStateHandle()
        val first = newVm(FakeChecker(), handle)
        first.startFromAutoQuestion(question)
        first.onAnswerSaved(answer)
        first.onAnswerSaved(answer2)
        dispatcher.scheduler.advanceUntilIdle()

        val restored = newVm(handle = handle)
        assertEquals(listOf(answer, answer2), restored.state.value.answers)
        assertEquals(CheckPhase.Done(CheckMode.CONCISE), restored.phase())
        assertNotNull(restored.state.value.verdicts[CheckMode.CONCISE])
    }

    @Test
    fun `待填槽位与来源随 SavedStateHandle 恢复`() {
        val handle = SavedStateHandle()
        val first = newVm(handle = handle)
        first.beginCapture(CaptureSlot.ANSWER, fromCamera = true)
        assertEquals(CaptureSlot.ANSWER, first.state.value.pendingCaptureSlot)
        assertTrue(first.state.value.pendingCaptureFromCamera)

        val restored = newVm(handle = handle)
        assertEquals(CaptureSlot.ANSWER, restored.state.value.pendingCaptureSlot)
        assertTrue(restored.state.value.pendingCaptureFromCamera)
        restored.clearPendingCapture()
        assertNull(restored.state.value.pendingCaptureSlot)
        assertFalse(restored.state.value.pendingCaptureFromCamera)
    }
}