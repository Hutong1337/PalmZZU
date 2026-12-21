package com.palmzzu.app.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.palmzzu.app.domain.todo.TodoTask
import kotlinx.coroutines.flow.Flow

/**
 * 任务 / 学习目标 / 学习步骤的单表存储（v15 新增）。
 *
 * 用同一张表而不是「任务表 + 步骤表」：步骤本身就是可勾选、可设时间/提醒、可进已完成的一条任务，
 * 只是额外带 `parentGoalId + stepOrder`；目标用 `isGoal = 1` 做容器。
 */
@Entity(
    tableName = "todo_items",
    indices = [
        Index("parentGoalId"),
        Index("doneAt"),
        Index("remindAt"),
    ],
)
data class TodoItemEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val title: String,
    val note: String,
    val isGoal: Boolean,
    val parentGoalId: String?,
    val stepOrder: Int,
    val sortOrder: Int,
    val showOnHome: Boolean,
    val pinnedNext: Boolean,
    val dueAt: Long?,
    val hasTime: Boolean,
    val remindAt: Long?,
    val repeatRule: String,
    val seriesId: String,
    val doneAt: Long?,
    val nextOccurrenceId: String?,
    val generatedFromId: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

@Dao
interface TodoDao {

    @Query("SELECT * FROM todo_items")
    fun observeAll(): Flow<List<TodoItemEntity>>

    @Query("SELECT * FROM todo_items")
    suspend fun all(): List<TodoItemEntity>

    @Query("SELECT * FROM todo_items WHERE id = :id")
    suspend fun byId(id: String): TodoItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: TodoItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<TodoItemEntity>)

    @Query("DELETE FROM todo_items WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM todo_items WHERE parentGoalId = :goalId")
    suspend fun deleteSteps(goalId: String)

    @Query("DELETE FROM todo_items")
    suspend fun clear()

    @Query("SELECT COUNT(*) FROM todo_items")
    suspend fun count(): Int
}

internal fun TodoItemEntity.toDomain(): TodoTask = TodoTask(
    id = id,
    kind = kind,
    title = title,
    note = note,
    isGoal = isGoal,
    parentGoalId = parentGoalId,
    stepOrder = stepOrder,
    sortOrder = sortOrder,
    showOnHome = showOnHome,
    pinnedNext = pinnedNext,
    dueAt = dueAt,
    hasTime = hasTime,
    remindAt = remindAt,
    repeatRule = repeatRule,
    seriesId = seriesId,
    doneAt = doneAt,
    nextOccurrenceId = nextOccurrenceId,
    generatedFromId = generatedFromId,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

internal fun TodoTask.toEntity(): TodoItemEntity = TodoItemEntity(
    id = id,
    kind = kind,
    title = title,
    note = note,
    isGoal = isGoal,
    parentGoalId = parentGoalId,
    stepOrder = stepOrder,
    sortOrder = sortOrder,
    showOnHome = showOnHome,
    pinnedNext = pinnedNext,
    dueAt = dueAt,
    hasTime = hasTime,
    remindAt = remindAt,
    repeatRule = repeatRule,
    seriesId = seriesId,
    doneAt = doneAt,
    nextOccurrenceId = nextOccurrenceId,
    generatedFromId = generatedFromId,
    createdAt = createdAt,
    updatedAt = updatedAt,
)