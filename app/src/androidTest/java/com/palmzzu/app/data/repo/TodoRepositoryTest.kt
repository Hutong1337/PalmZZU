package com.palmzzu.app.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.palmzzu.app.data.db.AppDatabase
import com.palmzzu.app.domain.todo.TodoImportMode
import com.palmzzu.app.domain.todo.TodoKind
import com.palmzzu.app.domain.todo.TodoRepeat
import com.palmzzu.app.domain.todo.TodoRules
import com.palmzzu.app.domain.todo.TodoTask
import com.palmzzu.app.domain.todo.TodoValidationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** 用真实 Room 库验证任务仓库的事务、步骤解锁、重复任务撤销与备份导入导出。 */
@RunWith(AndroidJUnit4::class)
class TodoRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: TodoRepository
    private val databaseName = "todo-repo-test-${UUID.randomUUID()}.db"
    private var now = 1_000_000L
    private var idSeq = 0

    @Before
    fun open() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.databaseBuilder(context, AppDatabase::class.java, databaseName).build()
        repo = TodoRepository(
            db = db,
            clock = { now },
            newId = { "id-${++idSeq}" },
        )
    }

    @After
    fun close() {
        db.close()
        context.deleteDatabase(databaseName)
    }

    @Test
    fun customOrder_moveWithinSection_markNowAndNext_andHomeVisibility() = runBlocking {
        val saved = listOf("A", "B", "C", "D", "E").map { title ->
            now += 1_000
            repo.addQuickLife(title)
        }
        val ids = saved.associate { it.title to it.id }
        suspend fun order() = TodoRules.orderedAvailable(repo.all()).map { it.title }

        assertEquals(listOf("A", "B", "C", "D", "E"), order())

        // 现在先做区内：C 拖到最前
        assertTrue(repo.reorderTask(ids.getValue("C"), toNow = true, targetIndex = 0, nowLimit = 3))
        assertEquals(listOf("C", "A", "B"), TodoRules.nowActions(repo.all(), 3).map { it.title })
        assertEquals(listOf("D", "E"), TodoRules.restActions(repo.all(), 3).map { it.title })

        // 跨区：A 拖进接下来首位，D 自动补进现在先做
        assertTrue(repo.reorderTask(ids.getValue("A"), toNow = false, targetIndex = 0, nowLimit = 3))
        assertEquals(listOf("C", "B", "D"), TodoRules.nowActions(repo.all(), 3).map { it.title })
        assertEquals(listOf("A", "E"), TodoRules.restActions(repo.all(), 3).map { it.title })
        assertTrue(repo.byId(ids.getValue("A"))!!.pinnedNext)

        assertTrue(repo.markTaskNow(ids.getValue("E"), nowLimit = 3))
        assertEquals(listOf("E", "C", "B"), TodoRules.nowActions(repo.all(), 3).map { it.title })
        assertEquals(listOf("D", "A"), TodoRules.restActions(repo.all(), 3).map { it.title })

        assertTrue(repo.markTaskNext(ids.getValue("B"), nowLimit = 3))
        assertEquals(listOf("E", "C", "D"), TodoRules.nowActions(repo.all(), 3).map { it.title })
        assertEquals(listOf("B", "A"), TodoRules.restActions(repo.all(), 3).map { it.title })
        assertTrue(repo.byId(ids.getValue("B"))!!.pinnedNext)

        assertTrue(repo.setShowOnHome(ids.getValue("C"), false))
        assertFalse(repo.byId(ids.getValue("C"))!!.showOnHome)
        assertEquals(listOf("E", "D"), TodoRules.homeNowActions(repo.all(), 3).map { it.title })
    }

    @Test
    fun quickAddLife_trimsTitleAndRejectsBlank() = runBlocking {
        val saved = repo.addQuickLife("  倒垃圾  ")
        assertEquals("倒垃圾", saved.title)
        assertEquals(TodoKind.LIFE, saved.todoKind)
        assertNull(saved.dueAt)
        assertNull(saved.remindAt)
        assertEquals(1, repo.count())

        try {
            repo.addQuickLife("   ")
            throw AssertionError("空标题应当被拒绝")
        } catch (e: TodoValidationException) {
            assertTrue(e.message!!.contains("小事"))
        }
    }

    @Test
    fun saveGoal_preservesCompletedStepsAndReorders() = runBlocking {
        val goalId = repo.saveGoal(
            goalId = null,
            title = "期末复习",
            note = "高数",
            steps = listOf(
                TodoTask(id = "", title = "看第一章", kind = TodoKind.STUDY.dbValue),
                TodoTask(id = "", title = "做习题", kind = TodoKind.STUDY.dbValue),
            ),
        )
        var all = repo.all()
        val goal = all.first { it.id == goalId }
        assertTrue(goal.isGoal)
        val steps = TodoRules.stepsOf(goalId, all)
        assertEquals(listOf("看第一章", "做习题"), steps.map { it.title })

        // 只允许第一个未完成步骤出现在可做列表
        assertEquals(listOf("看第一章"), TodoRules.availableTasks(all).map { it.title })

        // 完成第一步
        val first = steps.first()
        val result = repo.completeTask(first.id)
        assertNotNull(result?.completed?.doneAt)
        all = repo.all()
        assertEquals(listOf("做习题"), TodoRules.availableTasks(all).map { it.title })

        // 编辑目标：调换顺序 + 新增一步，已完成步骤的 doneAt 应保留
        val currentSteps = TodoRules.stepsOf(goalId, all)
        val second = currentSteps.first { it.title == "做习题" }
        val doneFirst = currentSteps.first { it.title == "看第一章" }
        repo.saveGoal(
            goalId = goalId,
            title = "期末复习（改）",
            note = "",
            steps = listOf(
                doneFirst.copy(title = "看第一章（已看）"),
                second.copy(title = "做习题"),
                TodoTask(id = "", title = "模拟卷", kind = TodoKind.STUDY.dbValue),
            ),
        )
        all = repo.all()
        val updated = TodoRules.stepsOf(goalId, all)
        assertEquals(listOf(1, 2, 3), updated.map { it.stepOrder })
        assertEquals("看第一章（已看）", updated[0].title)
        assertNotNull("已完成步骤不应因为编辑目标被重置", updated[0].doneAt)
        assertNull(updated[1].doneAt)
        assertEquals("期末复习（改）", all.first { it.id == goalId }.title)
    }

    @Test
    fun saveGoal_rejectsBlankOrEmptySteps() = runBlocking {
        try {
            repo.saveGoal(null, "  ", "", listOf(TodoTask(id = "s", title = "a")))
            throw AssertionError("空目标应被拒绝")
        } catch (e: TodoValidationException) {
            assertTrue(e.message!!.contains("学习目标"))
        }
        try {
            repo.saveGoal(null, "目标", "", emptyList())
            throw AssertionError("没有步骤应被拒绝")
        } catch (e: TodoValidationException) {
            assertTrue(e.message!!.contains("步骤"))
        }
    }

    @Test
    fun saveStandalone_repeatRequiresDueDate_andStepKeepsStudyKind() = runBlocking {
        try {
            repo.saveStandalone(
                existing = null,
                kind = TodoKind.LIFE,
                title = "倒垃圾",
                note = "",
                dueAt = null,
                hasTime = false,
                remindEnabled = false,
                repeat = TodoRepeat.DAILY,
            )
            throw AssertionError("重复任务没有截止日期应被拒绝")
        } catch (e: TodoValidationException) {
            assertTrue(e.message!!.contains("截止日期"))
        }

        val goalId = repo.saveGoal(
            null,
            "目标",
            "",
            listOf(TodoTask(id = "", title = "步骤")),
        )
        val step = repo.all().first { it.parentGoalId == goalId }
        val updated = repo.saveStandalone(
            existing = step,
            kind = TodoKind.LIFE,
            title = "步骤改名",
            note = "",
            dueAt = null,
            hasTime = false,
            remindEnabled = false,
            repeat = TodoRepeat.WEEKLY,
        )
        assertEquals(TodoKind.STUDY, updated.todoKind)
        assertEquals(step.parentGoalId, updated.parentGoalId)
        assertEquals(TodoRepeat.NONE, updated.repeat)
    }

    @Test
    fun repeatTask_completeGeneratesNext_andRestoreDoesNotDuplicate() = runBlocking {
        val base = 1_000_000_000_000L
        now = base
        val saved = repo.saveStandalone(
            existing = null,
            kind = TodoKind.LIFE,
            title = "倒垃圾",
            note = "",
            dueAt = base + 60_000,
            hasTime = true,
            remindEnabled = true,
            repeat = TodoRepeat.DAILY,
        )
        now = base + 120_000
        val result = repo.completeTask(saved.id)
        assertNotNull(result)
        val nextId = result!!.generatedNextId
        assertNotNull(nextId)
        var all = repo.all()
        assertFalse(all.first { it.id == saved.id }.isOpen)
        val next = all.first { it.id == nextId }
        assertTrue(next.isOpen)
        assertEquals(TodoRepeat.DAILY, next.repeat)
        assertEquals(saved.id, next.generatedFromId)
        assertNotNull(next.remindAt)

        // 立即恢复：自动生成且没动过的下一次应被清掉
        val restored = repo.restoreTask(saved.id)
        assertNotNull(restored)
        all = repo.all()
        assertEquals(1, all.size)
        assertTrue(all.single().isOpen)
        assertNull(all.single().nextOccurrenceId)

        // 再完成一次仍只生成一条下一次，不会多出来
        val secondResult = repo.completeTask(saved.id)!!
        val secondNext = secondResult.generatedNextId!!
        all = repo.all()
        assertEquals(2, all.size)
        assertEquals(1, all.count { it.isOpen })

        // 下一次已经被编辑过：恢复旧的完成记录时保留新的下一次
        now += 5_000L
        repo.saveStandalone(
            existing = all.first { it.id == secondNext },
            kind = TodoKind.LIFE,
            title = "倒垃圾（已改）",
            note = "",
            dueAt = null,
            hasTime = false,
            remindEnabled = false,
            repeat = TodoRepeat.NONE,
        )
        repo.restoreTask(saved.id)
        all = repo.all()
        assertEquals(2, all.size)
        assertTrue(all.first { it.id == saved.id }.isOpen)
        assertEquals("倒垃圾（已改）", all.first { it.id == secondNext }.title)
    }

    @Test
    fun snoozeReminder_movesRemindAtByTenMinutes() = runBlocking {
        now = 50_000L
        val saved = repo.saveStandalone(
            existing = null,
            kind = TodoKind.LIFE,
            title = "交作业",
            note = "",
            dueAt = 100_000L,
            hasTime = true,
            remindEnabled = true,
            repeat = TodoRepeat.NONE,
        )
        now = 95_000L
        assertTrue(repo.snoozeReminder(saved.id, minutes = 10, now = now))
        val after = repo.byId(saved.id)!!
        assertEquals(now + 10 * 60_000L, after.remindAt)
        assertEquals(saved.dueAt, after.dueAt)
        assertFalse(repo.snoozeReminder("missing", now = now))
    }

    @Test
    fun importBackup_mergesOrReplaces_andRejectsBadFileWithoutTouchingData() = runBlocking {
        val local = repo.addQuickLife("本机任务")
        val webGoalId = "g-web"
        val backup = TodoTask(
            id = webGoalId,
            kind = TodoKind.STUDY.dbValue,
            title = "备份目标",
            isGoal = true,
            createdAt = 10,
            updatedAt = 10,
        )
        val backupStep = TodoTask(
            id = "s-web",
            kind = TodoKind.STUDY.dbValue,
            title = "备份步骤",
            parentGoalId = webGoalId,
            stepOrder = 1,
            dueAt = 20_000,
            hasTime = true,
            remindAt = 19_400,
            createdAt = 10,
            updatedAt = 10,
        )
        val raw = repo.exportBackup().let { _ ->
            com.palmzzu.app.domain.todo.TodoBackupCodec.encode(listOf(backup, backupStep), 99)
        }

        try {
            repo.importBackup("not a backup", TodoImportMode.REPLACE)
            throw AssertionError("非法备份应被拒绝")
        } catch (e: com.palmzzu.app.domain.todo.TodoBackupException) {
            // 解析失败发生在事务/清空之前，本机数据不受影响
        }
        assertEquals(1, repo.count())
        assertNotNull(repo.byId(local.id))

        assertEquals(2, repo.importBackup(raw, TodoImportMode.MERGE))
        assertEquals(3, repo.count())
        assertNotNull(repo.byId(local.id))
        assertNotNull(repo.byId(webGoalId))

        assertEquals(2, repo.importBackup(raw, TodoImportMode.REPLACE))
        val all = repo.all()
        assertEquals(2, all.size)
        assertNull(repo.byId(local.id))
        assertEquals(TodoRules.stepsOf(webGoalId, all).map { it.id }, listOf("s-web"))
    }
}