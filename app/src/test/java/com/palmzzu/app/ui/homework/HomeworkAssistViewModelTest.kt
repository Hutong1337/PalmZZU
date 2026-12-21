package com.palmzzu.app.ui.homework

import com.palmzzu.app.domain.homework.CaptureOrigin
import com.palmzzu.app.domain.homework.CaptureShot
import com.palmzzu.app.domain.homework.CheckFailure
import com.palmzzu.app.domain.homework.CheckFailureKind
import com.palmzzu.app.domain.homework.CheckMode
import com.palmzzu.app.domain.homework.CheckProgress
import com.palmzzu.app.domain.homework.ChoiceSolveResult
import com.palmzzu.app.domain.homework.HomeworkCheckException
import com.palmzzu.app.domain.homework.HomeworkSolver
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeworkAssistViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val shot = CaptureShot(
        id = "chk_1799000000000_aaaaaaaa.jpg",
        createdAtMs = 1_799_000_000_000L,
        byteSize = 2048,
        origin = CaptureOrigin.AUTO_QUESTION,
    )
    private val shot2 = shot.copy(id = "chk_1799000001000_bbbbbbbb.jpg")

    private class FakeSolver : HomeworkSolver {
        val searchCalls = mutableListOf<Pair<CheckMode, CaptureShot>>()
        val choiceCalls = mutableListOf<CaptureShot>()
        var searchGate: CompletableDeferred<String>? = null
        var choiceGate: CompletableDeferred<ChoiceSolveResult>? = null
        var searchError: Throwable? = null
        var choiceError: Throwable? = null
        var progress: CheckProgress? = null

        override suspend fun solveQuestion(
            question: CaptureShot,
            mode: CheckMode,
            onProgress: ((CheckProgress) -> Unit)?,
        ): String {
            searchCalls += mode to question
            progress?.let { onProgress?.invoke(it) }
            searchGate?.let { gate -> searchGate = null; return gate.await() }
            searchError?.let { throw it }
            return if (mode == CheckMode.CONCISE) "### 简评解析" else "### 详解解析"
        }

        override suspend fun solveChoice(question: CaptureShot): ChoiceSolveResult {
            choiceCalls += question
            choiceGate?.let { gate -> choiceGate = null; return gate.await() }
            choiceError?.let { throw it }
            return ChoiceSolveResult.Answer("B", 0.92)
        }
    }

    private fun newVm(
        solver: FakeSolver,
        deleted: MutableList<CaptureShot> = mutableListOf(),
    ) = HomeworkAssistViewModel(
        solver = solver,
        deleteAutoQuestion = { deleted += it },
    )

    @Test
    fun `搜题成功进入完成态 并按强度缓存不重复请求`() {
        val solver = FakeSolver()
        val vm = newVm(solver)

        vm.startSearch(shot, CheckMode.CONCISE)
        val done = vm.state.value.searchPhase as SearchPhase.Done
        assertEquals(CheckMode.CONCISE, done.mode)
        assertEquals("### 简评解析", done.text)
        assertTrue(vm.state.value.searchVisible)

        vm.selectSearchMode(CheckMode.DETAILED)
        val detailed = vm.state.value.searchPhase as SearchPhase.Done
        assertEquals(CheckMode.DETAILED, detailed.mode)
        assertEquals("### 详解解析", detailed.text)
        assertEquals(2, solver.searchCalls.size)

        vm.selectSearchMode(CheckMode.CONCISE)
        val back = vm.state.value.searchPhase as SearchPhase.Done
        assertEquals(CheckMode.CONCISE, back.mode)
        assertEquals("### 简评解析", back.text)
        assertEquals("切回已请求过的强度不应重复请求", 2, solver.searchCalls.size)
    }

    @Test
    fun `搜题进行中回传流式进度 关闭浮层取消请求并清理题图`() {
        val solver = FakeSolver().apply { progress = CheckProgress(true, 42) }
        val deleted = mutableListOf<CaptureShot>()
        val vm = newVm(solver, deleted)

        vm.startSearch(shot, CheckMode.CONCISE)
        val done = vm.state.value.searchPhase as SearchPhase.Done
        assertEquals("### 简评解析", done.text)

        val gate = CompletableDeferred<String>()
        solver.searchGate = gate
        val vm2 = newVm(solver, deleted)
        vm2.startSearch(shot2, CheckMode.CONCISE)
        assertTrue(vm2.state.value.searchPhase is SearchPhase.Processing)
        vm2.dismissSearch()
        assertFalse(vm2.state.value.searchVisible)
        assertEquals(SearchPhase.Idle, vm2.state.value.searchPhase)
        dispatcher.scheduler.advanceUntilIdle()
        assertTrue("关闭浮层要删除本轮自动题图", deleted.contains(shot2))
        assertTrue(gate.isCancelled || !gate.isCompleted)
    }

    @Test
    fun `搜题失败进入失败态 重试复用同一张题图`() {
        val solver = FakeSolver().apply { searchError = RuntimeException("网络超时") }
        val vm = newVm(solver)
        vm.startSearch(shot, CheckMode.CONCISE)
        val failed = vm.state.value.searchPhase as SearchPhase.Failed
        assertEquals("网络超时", failed.failure.message)
        assertEquals(CheckMode.CONCISE, failed.mode)
        assertTrue(failed.failure.retryable)

        solver.searchError = null
        vm.retrySearch()
        assertTrue(vm.state.value.searchPhase is SearchPhase.Done)
        assertEquals(2, solver.searchCalls.size)
        assertEquals(shot, solver.searchCalls.last().second)
    }

    @Test
    fun `选中的模式暂无缓存时切详解会复用同一张题图重发`() {
        val solver = FakeSolver().apply { searchError = RuntimeException("先失败") }
        val vm = newVm(solver)
        vm.startSearch(shot, CheckMode.CONCISE)
        assertTrue(vm.state.value.searchPhase is SearchPhase.Failed)

        solver.searchError = null
        vm.selectSearchMode(CheckMode.DETAILED)
        val done = vm.state.value.searchPhase as SearchPhase.Done
        assertEquals(CheckMode.DETAILED, done.mode)
        assertEquals(CheckMode.DETAILED, solver.searchCalls.last().first)
        assertEquals(shot, solver.searchCalls.last().second)
    }

    @Test
    fun `选择题成功只在球上给答案并清理题图`() {
        val solver = FakeSolver()
        val deleted = mutableListOf<CaptureShot>()
        val vm = newVm(solver, deleted)

        vm.startChoice(shot)
        val state = vm.state.value
        assertEquals("B", state.choiceAnswer)
        assertFalse(state.searchVisible)
        assertEquals(listOf(shot), solver.choiceCalls)
        dispatcher.scheduler.advanceUntilIdle()
        assertTrue(deleted.contains(shot))
    }

    @Test
    fun `选择题处理中重复点击不会重复发请求`() {
        val gate = CompletableDeferred<ChoiceSolveResult>()
        val solver = FakeSolver().apply { choiceGate = gate }
        val vm = newVm(solver)
        vm.startChoice(shot)
        assertTrue(vm.state.value.choiceProcessing)

        vm.startChoice(shot2)
        assertEquals(1, solver.choiceCalls.size)
        assertEquals(shot, solver.choiceCalls.single())

        gate.complete(ChoiceSolveResult.Answer("ACD", 0.8))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals("ACD", vm.state.value.choiceAnswer)
    }

    @Test
    fun `非选择题显示短暂感叹提示 到点自动回默认图标`() {
        val gate = CompletableDeferred<ChoiceSolveResult>()
        val solver = FakeSolver().apply { choiceGate = gate }
        val vm = newVm(solver)
        vm.startChoice(shot)
        gate.complete(ChoiceSolveResult.NotChoice("这是填空题"))
        val alert = vm.state.value.choicePhase as ChoicePhase.Alert
        assertTrue(alert.message.contains("这是填空题"))
        assertTrue(alert.message.contains("搜题"))
        assertEquals(null, vm.state.value.choiceAnswer)

        dispatcher.scheduler.advanceTimeBy(2_500)
        dispatcher.scheduler.runCurrent()
        assertEquals(ChoicePhase.Idle, vm.state.value.choicePhase)
    }

    @Test
    fun `选择题失败也短暂提示并带出失败原因`() {
        val solver = FakeSolver().apply {
            choiceError = HomeworkCheckException(
                CheckFailure(
                    message = "没读出选择题答案",
                    kind = CheckFailureKind.INVALID_OUTPUT,
                    retryable = true,
                ),
            )
        }
        val vm = newVm(solver)
        vm.startChoice(shot)
        val alert = vm.state.value.choicePhase as ChoicePhase.Alert
        assertEquals("没读出选择题答案", alert.message)
        vm.clearChoice()
        assertEquals(ChoicePhase.Idle, vm.state.value.choicePhase)
    }

    @Test
    fun `切走模式或离开页面会清掉答案并取消在途请求`() {
        val gate = CompletableDeferred<ChoiceSolveResult>()
        val solver = FakeSolver().apply { choiceGate = gate }
        val deleted = mutableListOf<CaptureShot>()
        val vm = newVm(solver, deleted)
        vm.startChoice(shot)
        vm.clearChoice()
        assertEquals(ChoicePhase.Idle, vm.state.value.choicePhase)
        dispatcher.scheduler.advanceUntilIdle()
        assertTrue(deleted.contains(shot))
        // 取消后在途结果即使晚到也必须被丢弃，不能飘出答案。
        gate.complete(ChoiceSolveResult.Answer("A", 0.9))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(ChoicePhase.Idle, vm.state.value.choicePhase)

        // 搜题中离开：cancelAll 同时关闭浮层并清理本轮题图。
        val searchGate = CompletableDeferred<String>()
        solver.searchGate = searchGate
        vm.startSearch(shot2, CheckMode.CONCISE)
        vm.cancelAll()
        assertEquals(SearchPhase.Idle, vm.state.value.searchPhase)
        dispatcher.scheduler.advanceUntilIdle()
        assertTrue(deleted.contains(shot2))
        searchGate.complete("### 晚到的解析")
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(SearchPhase.Idle, vm.state.value.searchPhase)
    }
}