package com.palmzzu.app.domain.todo

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.palmzzu.app.domain.TodoDateFormat

/**
 * 任务的核心纯规则：派生「现在能做」、步骤顺序解锁、默认提醒时间、
 * 重复任务按原日期往后推。全部不依赖 Android / Room，便于单测。
 */
object TodoRules {

    /** 有具体时间：提前 10 分钟提醒。 */
    const val REMIND_LEAD_MINUTES = 10

    /** 只有日期：当天早上 8 点提醒。 */
    const val DATE_ONLY_REMIND_HOUR = 8

    private const val MAX_REPEAT_STEPS = 1_000
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)
    private val dateFormatter = DateTimeFormatter.ofPattern("M月d日", Locale.CHINA)
    private val savedDateFormatter = DateTimeFormatter.ofPattern("yy/MM/dd", Locale.US)
    private val savedMonthDayFormatter = DateTimeFormatter.ofPattern("MM/dd", Locale.US)

    /**
     * 任务行下方展示的保存日期：
     * - [TodoDateFormat.YEAR_MONTH_DAY]：两位年份，如 `26/12/20`（默认）；
     * - [TodoDateFormat.MONTH_DAY]：月/日补零，如 `12/20`、`01/05`。
     * 读取任务的 `createdAt`（首次保存时间）；缺失（<= 0）时返回 null，不展示假日期。
     */
    fun savedDateLabel(
        createdAt: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        format: TodoDateFormat = TodoDateFormat.YEAR_MONTH_DAY,
    ): String? {
        if (createdAt <= 0L) return null
        val formatter = when (format) {
            TodoDateFormat.YEAR_MONTH_DAY -> savedDateFormatter
            TodoDateFormat.MONTH_DAY -> savedMonthDayFormatter
        }
        return runCatching {
            Instant.ofEpochMilli(createdAt).atZone(zone).format(formatter)
        }.getOrNull()
    }

    /**
     * 默认提醒时刻：
     * - 有具体时间 → 截止前 10 分钟；
     * - 只有日期 → 当天早上 8 点。
     * 没有截止时间就不存在默认提醒。
     */
    fun defaultReminderAt(
        dueAt: Long?,
        hasTime: Boolean,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long? {
        if (dueAt == null) return null
        if (hasTime) return dueAt - REMIND_LEAD_MINUTES * 60_000L
        val date = Instant.ofEpochMilli(dueAt).atZone(zone).toLocalDate()
        return date.atTime(DATE_ONLY_REMIND_HOUR, 0).atZone(zone).toInstant().toEpochMilli()
    }

    /**
     * 当前可做的任务：
     * - 普通未完成任务全部可做；
     * - 学习步骤只有「该目标里第一个未完成步骤」可做，后面的步骤被前面没做完的步骤挡住；
     * - 学习目标自身不进入可做列表。
     */
    fun availableTasks(tasks: List<TodoTask>): List<TodoTask> {
        val stepsByGoal = tasks
            .asSequence()
            .filter { !it.isGoal && !it.parentGoalId.isNullOrBlank() }
            .groupBy { it.parentGoalId.orEmpty() }
        val unlockedStepIds = mutableSetOf<String>()
        tasks.forEach { goal ->
            if (!goal.isGoal) return@forEach
            stepsByGoal[goal.id]
                .orEmpty()
                .sortedWith(stepComparator)
                .firstOrNull { it.doneAt == null }
                ?.let { unlockedStepIds += it.id }
        }
        return tasks.filter { task ->
            when {
                task.isGoal -> false
                task.doneAt != null -> false
                task.isStep -> task.id in unlockedStepIds
                else -> true
            }
        }
    }

    /**
     * 「现在先做 / 接下来」统一排序：
     * 1. 用户手动排过序的（sortOrder > 0）按 sortOrder 升序在前；
     * 2. 其余（sortOrder = 0）沿用旧规则：有截止时间的在前、越早越靠前，再按创建时间。
     */
    fun sortForNow(tasks: List<TodoTask>): List<TodoTask> = tasks.sortedWith(
        compareBy<TodoTask>(
            { if (it.sortOrder > 0) 0 else 1 },
            { if (it.sortOrder > 0) it.sortOrder else 0 },
            { it.dueAt == null },
            { it.dueAt ?: Long.MAX_VALUE },
            { it.createdAt },
            { it.id },
        ),
    )

    /** 任务页的两个分区快照。 */
    data class TodoSections(
        val now: List<TodoTask>,
        val rest: List<TodoTask>,
    )

    /** 可做任务按「现在先做 / 接下来」统一顺序排列。 */
    fun orderedAvailable(tasks: List<TodoTask>): List<TodoTask> =
        sortForNow(availableTasks(tasks))

    /**
     * 分区规则：
     * - 未显式标为「接下来」的任务按顺序取前 [limit] 条进入「现在先做」；
     * - 显式 `pinnedNext` 的任务（以及超出的任务）进入「接下来」，保持原有相对顺序；
     * - 当可做任务不超过 [limit] 时也允许显式标为「接下来」，此时「现在先做」少于上限。
     */
    fun sections(tasks: List<TodoTask>, limit: Int): TodoSections {
        val ordered = orderedAvailable(tasks)
        val now = ordered.asSequence()
            .filter { !it.pinnedNext }
            .take(limit.coerceAtLeast(0))
            .toList()
        val nowIds = now.mapTo(HashSet()) { it.id }
        return TodoSections(
            now = now,
            rest = ordered.filter { it.id !in nowIds },
        )
    }

    /** 兼容旧调用：按默认顺序取最靠前的 [limit] 条。 */
    fun nextActions(tasks: List<TodoTask>, limit: Int = 3): List<TodoTask> =
        orderedAvailable(tasks).take(limit.coerceAtLeast(0))

    /** 任务页「现在先做」区。 */
    fun nowActions(tasks: List<TodoTask>, limit: Int = 3): List<TodoTask> =
        sections(tasks, limit).now

    /** 任务页「接下来」区。 */
    fun restActions(tasks: List<TodoTask>, limit: Int = 3): List<TodoTask> =
        sections(tasks, limit).rest

    /** 首页「现在先做」卡片：排除显式「接下来」与关闭首页展示的任务，最多 [limit] 条。 */
    fun homeNowActions(tasks: List<TodoTask>, limit: Int = 3): List<TodoTask> =
        orderedAvailable(tasks).asSequence()
            .filter { !it.pinnedNext && it.showOnHome }
            .take(limit.coerceAtLeast(0))
            .toList()

    /**
     * 把「接下来」里的一条任务标为「现在先做」：移到「现在先做」最前面；
     * 若「现在先做」超过数量上限，最后一条顺延到「接下来」最前面。
     */
    fun markTaskNow(
        tasks: List<TodoTask>,
        taskId: String,
        limit: Int,
    ): List<TodoTask>? {
        val safeLimit = limit.coerceAtLeast(1)
        val sec = sections(tasks, safeLimit)
        if (sec.now.any { it.id == taskId }) return null
        val moved = sec.rest.firstOrNull { it.id == taskId } ?: return null
        val newNow = (listOf(moved) + sec.now).toMutableList()
        val newRest = ArrayList<TodoTask>()
        val pinned = mutableMapOf(taskId to false)
        if (newNow.size > safeLimit) {
            val overflow = newNow.removeAt(safeLimit)
            newRest.add(overflow)
            pinned[overflow.id] = false
        }
        newRest.addAll(sec.rest.filterNot { it.id == taskId })
        return applyPlacement(tasks, newNow + newRest, pinned)
    }

    /**
     * 把「现在先做」里的一条任务标为「接下来」：移到「接下来」最前面；
     * 从「接下来」里按顺序补足未显式标记的任务，补不满时允许「现在先做」少于上限。
     */
    fun markTaskNext(
        tasks: List<TodoTask>,
        taskId: String,
        limit: Int,
    ): List<TodoTask>? {
        val safeLimit = limit.coerceAtLeast(1)
        val sec = sections(tasks, safeLimit)
        val moved = sec.now.firstOrNull { it.id == taskId } ?: return null
        val newNow = sec.now.filterNot { it.id == taskId }.toMutableList()
        val restRemaining = sec.rest.toMutableList()
        val pinned = mutableMapOf(taskId to true)
        val need = safeLimit - newNow.size
        if (need > 0) {
            val promoted = restRemaining.filter { !it.pinnedNext }.take(need)
            if (promoted.isNotEmpty()) {
                promoted.forEach { pinned[it.id] = false }
                newNow.addAll(promoted)
                val promotedIds = promoted.mapTo(HashSet()) { it.id }
                restRemaining.removeAll { it.id in promotedIds }
            }
        }
        val newRest = ArrayList<TodoTask>()
        newRest.add(moved)
        newRest.addAll(restRemaining)
        return applyPlacement(tasks, newNow + newRest, pinned)
    }

    /**
     * 拖动排序落点：
     * - [toNow] = true：插入「现在先做」的第 [targetIndex] 个位置（0 为最前）；
     *   超过上限时把溢出任务顺延到「接下来」最前；
     * - [toNow] = false：插入「接下来」的第 [targetIndex] 个位置，并显式标记为「接下来」。
     * 任务不在可做列表时返回 null。
     */
    fun moveTaskToSection(
        tasks: List<TodoTask>,
        taskId: String,
        toNow: Boolean,
        targetIndex: Int,
        limit: Int,
    ): List<TodoTask>? {
        val ordered = orderedAvailable(tasks)
        val moved = ordered.firstOrNull { it.id == taskId } ?: return null
        val safeLimit = limit.coerceAtLeast(1)
        val sec = sections(tasks, safeLimit)
        val nowOthers = sec.now.filterNot { it.id == taskId }.toMutableList()
        val restOthers = sec.rest.filterNot { it.id == taskId }.toMutableList()
        val pinned = mutableMapOf<String, Boolean>()
        val newNow: MutableList<TodoTask>
        val newRest: MutableList<TodoTask>
        if (toNow) {
            val maxIndex = minOf(nowOthers.size, safeLimit - 1).coerceAtLeast(0)
            nowOthers.add(targetIndex.coerceIn(0, maxIndex), moved)
            newNow = nowOthers
            if (newNow.size > safeLimit) {
                val overflow = newNow.removeAt(safeLimit)
                newRest = ArrayList<TodoTask>().apply {
                    add(overflow)
                    addAll(restOthers)
                }
                pinned[overflow.id] = false
            } else {
                newRest = restOthers
            }
            pinned[taskId] = false
        } else {
            newNow = nowOthers
            restOthers.add(targetIndex.coerceIn(0, restOthers.size), moved)
            newRest = restOthers
            pinned[taskId] = true
        }
        return applyPlacement(tasks, newNow + newRest, pinned)
    }

    /** 按给定完整顺序重写 sortOrder，并按 [pinned] 覆盖显式「接下来」标记。 */
    private fun applyPlacement(
        tasks: List<TodoTask>,
        ordered: List<TodoTask>,
        pinned: Map<String, Boolean>,
    ): List<TodoTask> {
        val orderById = ordered.withIndex().associate { (index, task) -> task.id to (index + 1) }
        return tasks.map { task ->
            val order = orderById[task.id] ?: return@map task
            val pin = pinned[task.id] ?: task.pinnedNext
            if (task.sortOrder == order && task.pinnedNext == pin) {
                task
            } else {
                task.copy(sortOrder = order, pinnedNext = pin)
            }
        }
    }

    /** 目标步骤排序：先按用户排好的顺序号，再按创建时间兜底。 */
    fun stepsOf(goalId: String, tasks: List<TodoTask>): List<TodoTask> = tasks
        .filter { !it.isGoal && it.parentGoalId == goalId }
        .sortedWith(stepComparator)

    /** 目标进度：已完成步骤数 / 总步骤数。 */
    fun goalProgress(goalId: String, tasks: List<TodoTask>): Pair<Int, Int> {
        val steps = stepsOf(goalId, tasks)
        return steps.count { it.doneAt != null } to steps.size
    }

    /** 步骤是否已经轮到（前面所有步骤都已完成）。 */
    fun isStepUnlocked(step: TodoTask, allSteps: List<TodoTask>): Boolean {
        if (step.isGoal || step.doneAt != null) return false
        return allSteps
            .filter { it.parentGoalId == step.parentGoalId && it.id != step.id }
            .filter { it.stepOrder < step.stepOrder }
            .all { it.doneAt != null }
    }

    /**
     * 重复任务的下一次截止时刻。
     *
     * 以**原截止日期**为锚点往后推 1、2、3… 个周期，直到落在未来：
     * - 周三的事这周三做完，下次还是下周三；
     * - 超过一个周期没做，会直接跳到下一个未来的同日子，不会生成一串补卡；
     * - 每月从原日期直接 `plusMonths(k)`，1 月 31 日到 2 月 28 日、3 月仍是 31 日；
     * - 只有日期的任务按「日期严格晚于今天」判断；有具体时间的按「时刻晚于当前」判断。
     * 不重复的任务返回原值。
     */
    fun nextDueAt(
        dueAt: Long,
        hasTime: Boolean,
        repeat: TodoRepeat,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long {
        if (repeat == TodoRepeat.NONE) return dueAt
        val anchor = Instant.ofEpochMilli(dueAt).atZone(zone)
        val anchorDate = anchor.toLocalDate()
        val anchorTime = anchor.toLocalTime()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()

        for (step in 1..MAX_REPEAT_STEPS) {
            val candidateDate = when (repeat) {
                TodoRepeat.NONE -> anchorDate
                TodoRepeat.DAILY -> anchorDate.plusDays(step.toLong())
                TodoRepeat.WEEKLY -> anchorDate.plusWeeks(step.toLong())
                TodoRepeat.MONTHLY -> anchorDate.plusMonths(step.toLong())
            }
            if (hasTime) {
                val candidate = candidateDate
                    .atTime(anchorTime)
                    .atZone(zone)
                    .toInstant()
                    .toEpochMilli()
                if (candidate > now) return candidate
            } else {
                if (candidateDate.isAfter(today)) {
                    return candidateDate.atStartOfDay(zone).toInstant().toEpochMilli()
                }
            }
        }
        // 极端情况（时钟异常 / 重复 1000 次仍不未来）：保底给下一个周期，至少不会原地卡死。
        val fallbackDate = when (repeat) {
            TodoRepeat.NONE -> anchorDate
            TodoRepeat.DAILY -> today.plusDays(1)
            TodoRepeat.WEEKLY -> today.plusWeeks(1)
            TodoRepeat.MONTHLY -> today.plusMonths(1)
        }
        return if (hasTime) {
            fallbackDate.atTime(anchorTime).atZone(zone).toInstant().toEpochMilli()
        } else {
            fallbackDate.atStartOfDay(zone).toInstant().toEpochMilli()
        }
    }

    /** 提醒开关打开时，重复任务下一次沿用默认提醒时间；关着就继续不提醒。 */
    fun nextRemindAt(
        task: TodoTask,
        nextDueAt: Long,
        nextHasTime: Boolean,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long? {
        if (task.remindAt == null) return null
        return defaultReminderAt(nextDueAt, nextHasTime, zone)
    }

    /** 截止时间的界面文案；没有截止时间返回 null。 */
    fun dueLabel(
        task: TodoTask,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String? {
        val dueAt = task.dueAt ?: return null
        val due = Instant.ofEpochMilli(dueAt).atZone(zone)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val dueDate = due.toLocalDate()
        val overdue = if (task.hasTime) dueAt < now else dueDate.isBefore(today)
        val day = when (dueDate) {
            today -> "今天"
            today.plusDays(1) -> "明天"
            today.minusDays(1) -> "昨天"
            else -> dueDate.format(dateFormatter)
        }
        val timePart = if (task.hasTime) " ${due.toLocalTime().format(timeFormatter)}" else ""
        val prefix = if (overdue && task.doneAt == null) "已逾期 · " else ""
        return "$prefix$day$timePart"
    }

    /** 截止时间 + 提醒时间的完整说明（编辑页 / 列表副标题用）。 */
    fun scheduleSummary(
        dueAt: Long?,
        hasTime: Boolean,
        remindAt: Long?,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        if (dueAt == null) return "未设时间"
        val temp = TodoTask(id = "", title = "", dueAt = dueAt, hasTime = hasTime)
        val due = dueLabel(temp, now, zone).orEmpty()
        if (remindAt == null) return due
        val remind = Instant.ofEpochMilli(remindAt).atZone(zone).toLocalTime().format(timeFormatter)
        return "$due · 提醒 $remind"
    }

    /** 给定本地日期 + 可选时刻（分钟）转成存储用 epoch 毫秒；无时刻按当地 0 点存。 */
    fun combineDateTime(
        date: LocalDate,
        hour: Int?,
        minute: Int?,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long {
        val instant = if (hour != null && minute != null) {
            date.atTime(hour, minute).atZone(zone).toInstant()
        } else {
            date.atStartOfDay(zone).toInstant()
        }
        return instant.toEpochMilli()
    }

    fun localDateOf(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()

    fun localTimeOf(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): Pair<Int, Int> {
        val time = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalTime()
        return time.hour to time.minute
    }

    private val stepComparator = compareBy<TodoTask>(
        { it.stepOrder },
        { it.createdAt },
        { it.id },
    )
}