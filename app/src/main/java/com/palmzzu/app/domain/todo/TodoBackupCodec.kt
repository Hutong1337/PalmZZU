package com.palmzzu.app.domain.todo

import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class TodoBackupException(message: String) : Exception(message)

/**
 * 任务备份的编码与校验。
 *
 * 只包含任务、步骤、提醒、完成记录（全部在 `todo_items` 一张表里），
 * 不包含账号、课表、AI Key 或任何其它模块的数据。
 */
object TodoBackupCodec {

    const val FORMAT = "palmzzu.todo.backup"
    const val VERSION = 1
    const val MAX_TASKS = 5_000

    private val json = Json {
        encodeDefaults = true
        prettyPrint = true
        ignoreUnknownKeys = true
        isLenient = false
    }

    private val compactJson = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
        isLenient = false
    }
    fun encode(tasks: List<TodoTask>, exportedAt: Long): String =
        json.encodeToString(TodoBackup(exportedAt = exportedAt, tasks = tasks))

    /**
     * 解析并做一致性校验。任何结构问题都抛 [TodoBackupException]，
     * 调用方把 message 原样展示给用户即可。
     */
    fun decode(raw: String): List<TodoTask> {
        if (raw.isBlank()) throw TodoBackupException("备份文件是空的")
        val backup = try {
            compactJson.decodeFromString<TodoBackup>(raw)
        } catch (_: SerializationException) {
            throw TodoBackupException("这不是有效的 PalmZZU 任务备份文件")
        } catch (_: IllegalArgumentException) {
            throw TodoBackupException("这不是有效的 PalmZZU 任务备份文件")
        }
        if (backup.format != FORMAT) {
            throw TodoBackupException("这不是 PalmZZU 的任务备份文件")
        }
        if (backup.version <= 0 || backup.version > VERSION) {
            throw TodoBackupException("备份文件版本太新，请先升级 PalmZZU")
        }
        if (backup.tasks.size > MAX_TASKS) {
            throw TodoBackupException("备份文件里的任务太多（最多 $MAX_TASKS 条）")
        }
        return sanitize(backup.tasks)
    }

    /**
     * 字段归一化 + 引用校验：
     * - id 非空且唯一、标题非空；
     * - 步骤必须挂在真实存在的目标下；目标不能再挂目标；
     * - 目标和步骤不允许重复；没有截止时间就没有提醒，也不能重复；
     * - 目标自身不保存截止时间（步骤各自设时间）。
     */
    private fun sanitize(input: List<TodoTask>): List<TodoTask> {
        val seen = mutableSetOf<String>()
        val cleaned = input.map { raw ->
            val id = raw.id.trim()
            if (id.isBlank()) throw TodoBackupException("备份文件里有缺少编号的任务")
            if (!seen.add(id)) throw TodoBackupException("备份文件里有重复的任务编号：$id")
            val title = raw.title.trim()
            if (title.isBlank()) throw TodoBackupException("备份文件里有标题为空的任务")
            val parent = raw.parentGoalId?.trim()?.takeIf { it.isNotEmpty() }
            val isGoal = raw.isGoal
            if (isGoal && parent != null) {
                throw TodoBackupException("备份文件里的学习目标「$title」不能作为其它目标的步骤")
            }
            val kind = if (isGoal || parent != null) TodoKind.STUDY.dbValue else raw.todoKind.dbValue
            val repeat = when {
                isGoal || parent != null || raw.dueAt == null -> TodoRepeat.NONE
                else -> raw.repeat
            }
            val dueAt = if (isGoal) null else raw.dueAt?.takeIf { it > 0L }
            val hasTime = dueAt != null && raw.hasTime && !isGoal
            val remindAt = if (dueAt == null) null else raw.remindAt?.takeIf { it > 0L }
            raw.copy(
                id = id,
                kind = kind,
                title = title,
                note = raw.note.trim(),
                isGoal = isGoal,
                parentGoalId = parent,
                stepOrder = if (parent != null) raw.stepOrder.coerceAtLeast(1) else 0,
                sortOrder = if (isGoal || parent != null) 0 else raw.sortOrder.coerceAtLeast(0),
                showOnHome = raw.showOnHome,
                pinnedNext = if (isGoal || parent != null) false else raw.pinnedNext,
                dueAt = dueAt,
                hasTime = hasTime,
                remindAt = remindAt,
                repeatRule = repeat.dbValue,
                seriesId = raw.seriesId.trim().ifBlank { id },
                doneAt = raw.doneAt?.takeIf { it > 0L },
                createdAt = raw.createdAt.coerceAtLeast(0L),
                updatedAt = raw.updatedAt.coerceAtLeast(0L),
            )
        }
        val byId = cleaned.associateBy { it.id }
        cleaned.forEach { task ->
            val parentId = task.parentGoalId ?: return@forEach
            val parent = byId[parentId]
                ?: throw TodoBackupException("备份文件里的步骤「${task.title}」找不到所属目标")
            if (!parent.isGoal) {
                throw TodoBackupException("备份文件里的步骤「${task.title}」所属的不是学习目标")
            }
        }
        val ids = cleaned.mapTo(mutableSetOf()) { it.id }
        return cleaned.map { task ->
            task.copy(
                nextOccurrenceId = task.nextOccurrenceId?.takeIf { it in ids },
                generatedFromId = task.generatedFromId?.takeIf { it in ids },
            )
        }
    }
}