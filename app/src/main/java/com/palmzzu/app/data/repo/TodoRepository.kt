package com.palmzzu.app.data.repo

import androidx.room.withTransaction
import com.palmzzu.app.data.db.AppDatabase
import com.palmzzu.app.data.db.TodoItemEntity
import com.palmzzu.app.data.db.toDomain
import com.palmzzu.app.data.db.toEntity
import com.palmzzu.app.domain.todo.TodoBackupCodec
import com.palmzzu.app.domain.todo.TodoCompleteResult
import com.palmzzu.app.domain.todo.TodoImportMode
import com.palmzzu.app.domain.todo.TodoKind
import com.palmzzu.app.domain.todo.TodoRepeat
import com.palmzzu.app.domain.todo.TodoRules
import com.palmzzu.app.domain.todo.TodoTask
import com.palmzzu.app.domain.todo.TodoValidationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/**
 * 任务的唯一数据入口。
 *
 * 所有会改动任务状态的操作都在事务里完成，保证「完成重复任务 = 旧记录收进已完成 + 生成下一次」
 * 与「恢复 = 撤掉旧记录并清掉自动生成的空下一次」不会只写一半。
 */
class TodoRepository(
    private val db: AppDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {

    private val dao = db.todoDao()
    /** 排序操作串行化：连续点上下箭头时避免并发读同一旧顺序互相覆盖。 */
    private val orderMutex = kotlinx.coroutines.sync.Mutex()

    fun observeAll(): Flow<List<TodoTask>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun all(): List<TodoTask> = dao.all().map { it.toDomain() }

    suspend fun byId(id: String): TodoTask? = dao.byId(id)?.toDomain()

    suspend fun count(): Int = dao.count()

    /** 生活随手记：只收一句标题，时间 / 提醒以后点开再补。 */
    suspend fun addQuickLife(title: String): TodoTask {
        val clean = title.trim()
        if (clean.isBlank()) throw TodoValidationException("请先写一件要做的小事")
        val now = clock()
        val id = newId()
        val task = TodoTask(
            id = id,
            kind = TodoKind.LIFE.dbValue,
            title = clean,
            note = "",
            isGoal = false,
            parentGoalId = null,
            stepOrder = 0,
            dueAt = null,
            hasTime = false,
            remindAt = null,
            repeatRule = TodoRepeat.NONE.dbValue,
            seriesId = id,
            doneAt = null,
            nextOccurrenceId = null,
            generatedFromId = null,
            createdAt = now,
            updatedAt = now,
        )
        dao.upsert(task.toEntity())
        return task
    }

    /**
     * 新增或编辑单条任务（含学习目标的某一步）。
     *
     * 步骤的所属目标 / 顺序 / 学习分类由外层结构决定，这里不会被编辑表单无权改掉；
     * 步骤不允许重复。
     */
    suspend fun saveStandalone(
        existing: TodoTask?,
        kind: TodoKind,
        title: String,
        note: String,
        dueAt: Long?,
        hasTime: Boolean,
        remindEnabled: Boolean,
        repeat: TodoRepeat,
    ): TodoTask {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) throw TodoValidationException("请先填写任务内容")
        if (existing?.isGoal == true) throw TodoValidationException("学习目标请在目标编辑页修改")
        if (existing?.doneAt != null) throw TodoValidationException("已完成的任务请先恢复再修改")
        val cleanDue = dueAt?.takeIf { it > 0L }
        val isStep = existing?.isStep == true
        val effectiveKind = if (isStep) TodoKind.STUDY else kind
        val effectiveHasTime = cleanDue != null && hasTime
        if (!isStep && repeat != TodoRepeat.NONE && cleanDue == null) {
            throw TodoValidationException("重复任务需要先设置截止日期")
        }
        val effectiveRepeat = if (isStep || cleanDue == null) TodoRepeat.NONE else repeat
        val now = clock()
        val id = existing?.id ?: newId()
        val remindAt = if (cleanDue != null && remindEnabled) {
            TodoRules.defaultReminderAt(cleanDue, effectiveHasTime)
        } else {
            null
        }
        val task = if (existing == null) {
            TodoTask(
                id = id,
                kind = effectiveKind.dbValue,
                title = cleanTitle,
                note = note.trim(),
                isGoal = false,
                parentGoalId = null,
                stepOrder = 0,
                dueAt = cleanDue,
                hasTime = effectiveHasTime,
                remindAt = remindAt,
                repeatRule = effectiveRepeat.dbValue,
                seriesId = id,
                doneAt = null,
                nextOccurrenceId = null,
                generatedFromId = null,
                createdAt = now,
                updatedAt = now,
            )
        } else {
            // 如果原本是重复任务、现在改成不重复：保留已有 seriesId（历史完成记录仍可追溯），
            // 下一次完成也不会再生成新记录，因为 repeatRule 已经是 NONE。
            existing.copy(
                kind = effectiveKind.dbValue,
                title = cleanTitle,
                note = note.trim(),
                dueAt = cleanDue,
                hasTime = effectiveHasTime,
                remindAt = remindAt,
                repeatRule = effectiveRepeat.dbValue,
                updatedAt = now,
            )
        }
        dao.upsert(task.toEntity())
        return task
    }

    /**
     * 新增或编辑学习目标及其全部步骤。
     *
     * 目标只是容器，不存截止时间；每个步骤保留自己的时间 / 提醒 / 完成状态。
     * 保存时按传入顺序重排 `stepOrder`，删掉已经不在列表里的旧步骤。
     */
    suspend fun saveGoal(
        goalId: String?,
        title: String,
        note: String,
        steps: List<TodoTask>,
    ): String {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) throw TodoValidationException("请先填写学习目标")
        val cleanSteps = steps.map { it.copy(title = it.title.trim()) }
        if (cleanSteps.isEmpty()) throw TodoValidationException("至少添加一个步骤")
        if (cleanSteps.any { it.title.isBlank() }) {
            throw TodoValidationException("有步骤还没填内容，请补全或删掉它")
        }
        val now = clock()
        val existing = goalId?.let { dao.byId(it)?.takeIf { row -> row.isGoal }?.toDomain() }
        val targetId = existing?.id ?: newId()
        val goal = (existing ?: TodoTask(
            id = targetId,
            kind = TodoKind.STUDY.dbValue,
            title = cleanTitle,
            note = note.trim(),
            isGoal = true,
            parentGoalId = null,
            stepOrder = 0,
            dueAt = null,
            hasTime = false,
            remindAt = null,
            repeatRule = TodoRepeat.NONE.dbValue,
            seriesId = targetId,
            doneAt = null,
            nextOccurrenceId = null,
            generatedFromId = null,
            createdAt = now,
            updatedAt = now,
        )).copy(
            kind = TodoKind.STUDY.dbValue,
            title = cleanTitle,
            note = note.trim(),
            isGoal = true,
            parentGoalId = null,
            stepOrder = 0,
            dueAt = null,
            hasTime = false,
            remindAt = null,
            repeatRule = TodoRepeat.NONE.dbValue,
            updatedAt = now,
        )

        val usedStepIds = mutableSetOf<String>()
        val prepared = cleanSteps.mapIndexed { index, raw ->
            val rawId = raw.id.trim()
            // 只复用「确实属于这个目标」的步骤；若 id 撞上别的任务（例如旧备份/手改数据），
            // 重新生成 id，避免把别的目标或普通任务误覆盖成这一步。
            val existingRow = rawId.takeIf { it.isNotEmpty() }?.let { dao.byId(it)?.toDomain() }
            val existingStep = existingRow?.takeIf { it.isStep && it.parentGoalId == targetId }
            var id = when {
                existingStep != null -> existingStep.id
                rawId.isEmpty() || existingRow != null -> newId()
                else -> rawId
            }
            if (!usedStepIds.add(id)) {
                id = newId()
                usedStepIds.add(id)
            }
            val cleanDue = raw.dueAt?.takeIf { it > 0L }
            val hasTime = cleanDue != null && raw.hasTime
            val remindAt = if (cleanDue != null && raw.remindAt != null) {
                TodoRules.defaultReminderAt(cleanDue, hasTime)
            } else {
                null
            }
            raw.copy(
                id = id,
                kind = TodoKind.STUDY.dbValue,
                title = raw.title,
                note = raw.note.trim(),
                isGoal = false,
                parentGoalId = targetId,
                stepOrder = index + 1,
                dueAt = cleanDue,
                hasTime = hasTime,
                remindAt = remindAt,
                repeatRule = TodoRepeat.NONE.dbValue,
                seriesId = raw.seriesId.ifBlank { existingStep?.seriesId ?: id },
                doneAt = raw.doneAt ?: existingStep?.doneAt,
                nextOccurrenceId = null,
                generatedFromId = null,
                createdAt = existingStep?.createdAt ?: raw.createdAt.coerceAtLeast(0L).takeIf { it > 0L } ?: now,
                updatedAt = now,
            )
        }

        db.withTransaction {
            dao.upsert(goal.toEntity())
            dao.deleteSteps(targetId)
            dao.upsertAll(prepared.map { it.toEntity() })
        }
        return targetId
    }

    /**
     * 勾选完成：
     * - 普通任务：`doneAt = now`；
     * - 重复任务：旧记录收进已完成，同时按原日期生成下一次（下一次出现在未完成里）；
     * - 步骤：只完成这一步，后面的步骤由 [TodoRules.availableTasks] 自动解锁。
     */
    suspend fun completeTask(id: String, now: Long = clock()): TodoCompleteResult? = db.withTransaction {
        val row = dao.byId(id) ?: return@withTransaction null
        if (row.isGoal || row.doneAt != null) return@withTransaction null
        val current = row.toDomain()
        var updated = current.copy(doneAt = now, updatedAt = now)
        var generated: TodoTask? = null
        if (current.isRepeatable) {
            val due = current.dueAt
            val repeat = current.repeat
            if (due != null && repeat != TodoRepeat.NONE) {
                val nextDue = TodoRules.nextDueAt(due, current.hasTime, repeat, now)
                val nextRemind = TodoRules.nextRemindAt(current, nextDue, current.hasTime)
                val nextId = newId()
                val next = current.copy(
                    id = nextId,
                    dueAt = nextDue,
                    remindAt = nextRemind,
                    seriesId = current.seriesId.ifBlank { current.id },
                    doneAt = null,
                    nextOccurrenceId = null,
                    generatedFromId = current.id,
                    createdAt = now,
                    updatedAt = now,
                )
                updated = updated.copy(nextOccurrenceId = nextId)
                generated = next
            }
        }
        dao.upsert(updated.toEntity())
        generated?.let { dao.upsert(it.toEntity()) }
        TodoCompleteResult(completed = updated, generatedNextId = generated?.id)
    }

    /**
     * 从「已完成」恢复或完成后的立即撤销。
     *
     * 重复任务恢复时：如果自动生成的下一次还在、没完成、也没被改过，
     * 直接删掉它，只恢复原记录 —— 所以无论撤销多少次都不会多生成下一次。
     */
    suspend fun restoreTask(id: String, now: Long = clock()): TodoTask? = db.withTransaction {
        val row = dao.byId(id) ?: return@withTransaction null
        if (row.isGoal || row.doneAt == null) return@withTransaction null
        val current = row.toDomain()
        current.nextOccurrenceId?.let { nextId ->
            val next = dao.byId(nextId)
            if (next != null &&
                next.doneAt == null &&
                next.generatedFromId == current.id &&
                next.updatedAt == next.createdAt
            ) {
                dao.deleteById(nextId)
            }
        }
        val restored = current.copy(
            doneAt = null,
            nextOccurrenceId = null,
            updatedAt = now,
        )
        dao.upsert(restored.toEntity())
        restored
    }

    /** 删除单条任务；删目标会连同它的全部步骤一起删。 */
    suspend fun deleteTask(id: String) {
        db.withTransaction {
            val row = dao.byId(id) ?: return@withTransaction
            if (row.isGoal) dao.deleteSteps(id)
            dao.deleteById(id)
        }
    }

    /**
     * 拖动排序落点：把任务插入目标分区 [toNow] 的第 [targetIndex] 个位置。
     * 跨分区时自动切换显式「现在先做 / 接下来」标记；空/同位置也安全幂等。
     */
    suspend fun reorderTask(
        id: String,
        toNow: Boolean,
        targetIndex: Int,
        nowLimit: Int,
    ): Boolean = orderMutex.withLock {
        val existing = dao.all().map { it.toDomain() }
        val updated = TodoRules.moveTaskToSection(existing, id, toNow, targetIndex, nowLimit)
            ?: return@withLock false
        persistOrderChanges(existing, updated)
        true
    }

    /** 把「接下来」里的一条任务标为「现在先做」（移到最前面）。 */
    suspend fun markTaskNow(id: String, nowLimit: Int): Boolean = orderMutex.withLock {
        val existing = dao.all().map { it.toDomain() }
        val updated = TodoRules.markTaskNow(existing, id, nowLimit) ?: return@withLock false
        persistOrderChanges(existing, updated)
        true
    }

    /** 把「现在先做」里的一条任务标为「接下来」（移到接下来最前面）。 */
    suspend fun markTaskNext(id: String, nowLimit: Int): Boolean = orderMutex.withLock {
        val existing = dao.all().map { it.toDomain() }
        val updated = TodoRules.markTaskNext(existing, id, nowLimit) ?: return@withLock false
        persistOrderChanges(existing, updated)
        true
    }

    /** 设置某条任务是否在首页「现在先做」卡片展示。 */
    suspend fun setShowOnHome(id: String, visible: Boolean): Boolean {
        val row = dao.byId(id) ?: return false
        if (row.showOnHome == visible) return true
        val now = clock()
        dao.upsert(row.copy(showOnHome = visible, updatedAt = now))
        return true
    }

    private suspend fun persistOrderChanges(before: List<TodoTask>, after: List<TodoTask>) {
        val oldById = before.associateBy { it.id }
        val now = clock()
        val changed = after.mapNotNull { task ->
            val old = oldById[task.id]
            if (old != null && (old.sortOrder != task.sortOrder || old.pinnedNext != task.pinnedNext)) {
                task.copy(updatedAt = now)
            } else {
                null
            }
        }
        if (changed.isEmpty()) return
        db.withTransaction { dao.upsertAll(changed.map { it.toEntity() }) }
    }

    /** 通知上的「延后 10 分钟」：只改提醒时刻，不动截止时间与其它字段。 */
    suspend fun snoozeReminder(
        id: String,
        minutes: Int = 10,
        now: Long = clock(),
    ): Boolean {
        val row = dao.byId(id) ?: return false
        if (row.isGoal || row.doneAt != null) return false
        val updated = row.toDomain().copy(
            remindAt = now + minutes.coerceAtLeast(1) * 60_000L,
            updatedAt = now,
        )
        dao.upsert(updated.toEntity())
        return true
    }

    suspend fun exportBackup(now: Long = clock()): String = TodoBackupCodec.encode(all(), now)

    /**
     * 导入备份：
     * - [TodoImportMode.MERGE]：按任务编号合并，同编号用导入内容覆盖，本机其余任务保留；
     * - [TodoImportMode.REPLACE]：清空现有任务后整包写入。
     * 解析与校验在事务外先完成，格式不对不会动到已有数据。
     */
    suspend fun importBackup(raw: String, mode: TodoImportMode, now: Long = clock()): Int {
        val parsed = TodoBackupCodec.decode(raw)
        val prepared = parsed.map { task ->
            task.copy(
                createdAt = task.createdAt.takeIf { it > 0L } ?: now,
                updatedAt = task.updatedAt.takeIf { it > 0L } ?: now,
                seriesId = task.seriesId.ifBlank { task.id },
            )
        }
        db.withTransaction {
            if (mode == TodoImportMode.REPLACE) dao.clear()
            if (prepared.isNotEmpty()) dao.upsertAll(prepared.map { it.toEntity() })
        }
        return prepared.size
    }
}