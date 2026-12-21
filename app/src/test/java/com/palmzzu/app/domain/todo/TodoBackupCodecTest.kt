package com.palmzzu.app.domain.todo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TodoBackupCodecTest {

    private fun task(
        id: String,
        title: String = id,
        note: String = "",
        kind: TodoKind = TodoKind.LIFE,
        isGoal: Boolean = false,
        parentGoalId: String? = null,
        stepOrder: Int = 0,
        dueAt: Long? = null,
        hasTime: Boolean = false,
        remindAt: Long? = null,
        repeat: TodoRepeat = TodoRepeat.NONE,
        seriesId: String = id,
        doneAt: Long? = null,
        nextOccurrenceId: String? = null,
        generatedFromId: String? = null,
        createdAt: Long = 100,
        updatedAt: Long = 200,
    ) = TodoTask(
        id = id,
        kind = if (isGoal) TodoKind.STUDY.dbValue else kind.dbValue,
        title = title,
        note = note,
        isGoal = isGoal,
        parentGoalId = parentGoalId,
        stepOrder = stepOrder,
        dueAt = dueAt,
        hasTime = hasTime,
        remindAt = remindAt,
        repeatRule = repeat.dbValue,
        seriesId = seriesId,
        doneAt = doneAt,
        nextOccurrenceId = nextOccurrenceId,
        generatedFromId = generatedFromId,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    @Test
    fun roundTrip_keepsTasksStepsRemindersAndDoneRecords() {
        val goal = task("g", title = "期末复习", isGoal = true)
        val step = task(
            id = "s1",
            title = "看第一章",
            kind = TodoKind.STUDY,
            parentGoalId = "g",
            stepOrder = 1,
            dueAt = 5_000,
            hasTime = true,
            remindAt = 4_400,
            doneAt = 5_500,
        )
        val life = task(
            id = "l1",
            title = "倒垃圾",
            dueAt = 9_000,
            hasTime = false,
            remindAt = 8_000,
            repeat = TodoRepeat.WEEKLY,
            nextOccurrenceId = "l2",
        )
        val next = task(
            id = "l2",
            title = "倒垃圾",
            dueAt = 10_000,
            remindAt = 8_000,
            repeat = TodoRepeat.WEEKLY,
            generatedFromId = "l1",
        )
        val original = listOf(goal, step, life, next)

        val decoded = TodoBackupCodec.decode(TodoBackupCodec.encode(original, exportedAt = 1_000))

        assertEquals(original, decoded)
    }

    @Test(expected = TodoBackupException::class)
    fun rejectsBlankFile() {
        TodoBackupCodec.decode("   ")
    }

    @Test(expected = TodoBackupException::class)
    fun rejectsNonJson() {
        TodoBackupCodec.decode("hello")
    }

    @Test(expected = TodoBackupException::class)
    fun rejectsWrongFormatName() {
        TodoBackupCodec.decode("""{"format":"other.app","version":1,"tasks":[]}""")
    }

    @Test(expected = TodoBackupException::class)
    fun rejectsFutureVersion() {
        TodoBackupCodec.decode("""{"format":"${TodoBackupCodec.FORMAT}","version":99,"tasks":[]}""")
    }

    @Test(expected = TodoBackupException::class)
    fun rejectsDuplicateIds() {
        TodoBackupCodec.decode(
            TodoBackupCodec.encode(
                listOf(task("a"), task("a", title = "重复")),
                exportedAt = 1_000,
            ),
        )
    }

    @Test(expected = TodoBackupException::class)
    fun rejectsBlankTitle() {
        TodoBackupCodec.decode(
            TodoBackupCodec.encode(listOf(task("a", title = "  ")), exportedAt = 1_000),
        )
    }

    @Test(expected = TodoBackupException::class)
    fun rejectsOrphanStep() {
        TodoBackupCodec.decode(
            TodoBackupCodec.encode(
                listOf(task("s", parentGoalId = "missing", stepOrder = 1)),
                exportedAt = 1_000,
            ),
        )
    }

    @Test(expected = TodoBackupException::class)
    fun rejectsStepWhoseParentIsNotGoal() {
        TodoBackupCodec.decode(
            TodoBackupCodec.encode(
                listOf(
                    task("parent"),
                    task("s", parentGoalId = "parent", stepOrder = 1),
                ),
                exportedAt = 1_000,
            ),
        )
    }

    @Test(expected = TodoBackupException::class)
    fun rejectsGoalNestedUnderAnotherGoal() {
        TodoBackupCodec.decode(
            TodoBackupCodec.encode(
                listOf(
                    task("g1", isGoal = true),
                    task("g2", isGoal = true, parentGoalId = "g1"),
                ),
                exportedAt = 1_000,
            ),
        )
    }

    @Test
    fun sanitize_normalizesInvalidGoalAndStepFields() {
        val goal = task(
            id = "g",
            isGoal = true,
            dueAt = 5_000,
            hasTime = true,
            remindAt = 4_000,
            repeat = TodoRepeat.DAILY,
        )
        val step = task(
            id = "s",
            kind = TodoKind.LIFE,
            parentGoalId = "g",
            stepOrder = 0,
            dueAt = 8_000,
            hasTime = true,
            remindAt = 100,
            repeat = TodoRepeat.MONTHLY,
        )
        val noDue = task(
            id = "n",
            dueAt = null,
            hasTime = true,
            remindAt = 4_000,
            repeat = TodoRepeat.DAILY,
        )
        val dangling = task(
            id = "d",
            nextOccurrenceId = "missing",
            generatedFromId = "missing",
        )
        val raw = TodoBackupCodec.encode(listOf(goal, step, noDue, dangling), exportedAt = 1L)
        val decoded = TodoBackupCodec.decode(raw).associateBy { it.id }

        val cleanGoal = decoded.getValue("g")
        assertNull(cleanGoal.dueAt)
        org.junit.Assert.assertFalse(cleanGoal.hasTime)
        assertNull(cleanGoal.remindAt)
        assertEquals(TodoRepeat.NONE.dbValue, cleanGoal.repeatRule)

        val cleanStep = decoded.getValue("s")
        assertEquals(TodoKind.STUDY.dbValue, cleanStep.kind)
        assertEquals(1, cleanStep.stepOrder)
        assertEquals(TodoRepeat.NONE.dbValue, cleanStep.repeatRule)
        assertNull("没有截止时间时提醒必须清空", decoded.getValue("n").remindAt)
        assertEquals(TodoRepeat.NONE.dbValue, decoded.getValue("n").repeatRule)

        val cleanDangling = decoded.getValue("d")
        assertNull(cleanDangling.nextOccurrenceId)
        assertNull(cleanDangling.generatedFromId)
    }

    @Test
    fun sanitize_keepsSeriesIdFallbackToId() {
        val raw = TodoBackupCodec.encode(listOf(task("a", seriesId = " ")), exportedAt = 1L)
        val decoded = TodoBackupCodec.decode(raw).single()
        assertEquals("a", decoded.seriesId)
    }
}