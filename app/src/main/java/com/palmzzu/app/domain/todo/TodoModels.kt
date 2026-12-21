package com.palmzzu.app.domain.todo

import kotlinx.serialization.Serializable

/** 任务分类：生活随手记 / 学习任务（含学习目标与步骤）。 */
enum class TodoKind(val dbValue: String, val label: String) {
    LIFE("LIFE", "生活"),
    STUDY("STUDY", "学习"),
    ;

    companion object {
        fun fromDb(raw: String): TodoKind = entries.firstOrNull { it.dbValue == raw } ?: LIFE
    }
}

/** 重复规则：只用于生活随手记与不拆步骤的单条任务。 */
enum class TodoRepeat(val dbValue: String, val label: String) {
    NONE("NONE", "不重复"),
    DAILY("DAILY", "每天"),
    WEEKLY("WEEKLY", "每周"),
    MONTHLY("MONTHLY", "每月"),
    ;

    companion object {
        fun fromDb(raw: String): TodoRepeat = entries.firstOrNull { it.dbValue == raw } ?: NONE
    }
}

/**
 * 一条任务 / 一个学习目标 / 一个学习步骤，统一存放在 `todo_items`。
 *
 * - 普通任务：`isGoal = false`、`parentGoalId = null`；
 * - 学习目标：`isGoal = true`（只做容器，不直接勾选完成）；
 * - 目标步骤：`isGoal = false`、`parentGoalId = 目标 id`，按 [stepOrder] 顺序解锁。
 */
@Serializable
data class TodoTask(
    val id: String,
    val kind: String = TodoKind.LIFE.dbValue,
    val title: String = "",
    val note: String = "",
    val isGoal: Boolean = false,
    val parentGoalId: String? = null,
    val stepOrder: Int = 0,
    /** 用户自定义排序（>0 时优先于默认截止时间排序；0 = 未手动排序） */
    val sortOrder: Int = 0,
    /** 是否在首页「现在先做」卡片展示（默认展示） */
    val showOnHome: Boolean = true,
    /** 是否被用户显式标为「接下来」（从「现在先做」移出时置 true；默认 false） */
    val pinnedNext: Boolean = false,
    val dueAt: Long? = null,
    val hasTime: Boolean = false,
    val remindAt: Long? = null,
    val repeatRule: String = TodoRepeat.NONE.dbValue,
    val seriesId: String = "",
    val doneAt: Long? = null,
    val nextOccurrenceId: String? = null,
    val generatedFromId: String? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
) {
    val todoKind: TodoKind get() = TodoKind.fromDb(kind)
    val repeat: TodoRepeat get() = TodoRepeat.fromDb(repeatRule)
    val isOpen: Boolean get() = doneAt == null
    val isStep: Boolean get() = !isGoal && !parentGoalId.isNullOrBlank()
    val isRepeatable: Boolean get() = !isGoal && !isStep && repeat != TodoRepeat.NONE
}

/** 完成一条任务后的结果；重复任务会自动生成下一次，并带出它的编号。 */
data class TodoCompleteResult(
    val completed: TodoTask,
    val generatedNextId: String?,
)

/** 备份导入方式：合并（按编号覆盖同名任务、其余保留）或全部替换。 */
enum class TodoImportMode { MERGE, REPLACE }

class TodoValidationException(message: String) : Exception(message)

/** 备份文件的顶层结构；格式名 + 版本号用于拒绝不相干的 JSON。 */
@Serializable
data class TodoBackup(
    val format: String = TodoBackupCodec.FORMAT,
    val version: Int = TodoBackupCodec.VERSION,
    val exportedAt: Long = 0L,
    val tasks: List<TodoTask> = emptyList(),
)