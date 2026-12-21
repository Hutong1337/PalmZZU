package com.palmzzu.app.domain

import com.palmzzu.app.core.WeekMath
import com.palmzzu.app.core.WeekStartDay
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * 本科教务考试信息（只读）。
 *
 * 数据来自现有本科教务令牌接口 `GET /eams-micro-server/api/v1/exam/student/exam`，
 * 该接口固定返回当前学期；这里只保存展示必需字段，不保存学号等个人信息。
 */
data class ExamItem(
    /** 稳定身份：优先 `exam:<semesterId>:<服务端 id>`，无 id 时用自然键摘要 */
    val id: String,
    val semesterId: Int,
    val courseCode: String,
    val courseName: String,
    /** ISO 日期 `YYYY-MM-DD` */
    val date: String,
    /** HHmm 整数，如 1430 */
    val startTime: Int,
    val endTime: Int,
    /** 1=周一 … 7=周日（由日期推出，不信任服务端 weekDay 口径） */
    val weekday: Int,
    val place: String?,
    val examType: String?,
)

/** 考试多色盘大小（颜色本体在 ui 层，domain 只分稳定序号） */
const val EXAM_PALETTE_SIZE = 10

/** HHmm 是否合法（0000..2359 且分钟 00..59） */
fun isValidExamHhmm(v: Int): Boolean = v in 0..2359 && v / 100 in 0..23 && v % 100 in 0..59

/** HHmm → `HH:mm`；非法值原样给出可读兜底，避免崩溃 */
fun examHhmmText(v: Int): String {
    if (!isValidExamHhmm(v)) return v.toString()
    return "%02d:%02d".format(v / 100, v % 100)
}

/** HHmm → 当天分钟数 */
fun examMinutes(v: Int): Int = (v / 100) * 60 + (v % 100)

/** 由 ISO 日期推星期（周一=1…周日=7）；格式不对返回 null */
fun examWeekdayOf(date: String): Int? =
    runCatching { LocalDate.parse(date).dayOfWeek.value }.getOrNull()

/**
 * 考试日期落在第几教学周。
 *
 * 与课表周次同一口径：优先用用户/校历确认的第 1 周起始日；没有就用学期起始日
 * 按 `startDay` 对齐后计算。**允许超出 `semester.weekIndices`**（考试周常在
 * 教学周列表之外），返回 null 表示连日期基准都没有。
 */
fun examWeekIndex(
    date: String,
    weekOneStart: LocalDate?,
    startDay: WeekStartDay,
    semesterStart: LocalDate?,
): Int? {
    val d = runCatching { LocalDate.parse(date) }.getOrNull() ?: return null
    val start = weekOneStart ?: semesterStart?.let { WeekMath.startOfWeek(it, startDay) } ?: return null
    val days = ChronoUnit.DAYS.between(WeekMath.startOfWeek(start, startDay), WeekMath.startOfWeek(d, startDay))
    if (days < 0) return null
    return (days / 7).toInt() + 1
}

/** 当前考试列表涉及的周次（升序去重，可能包含教学周之外的考试周） */
fun examWeeksOf(
    exams: List<ExamItem>,
    weekOneStart: LocalDate?,
    startDay: WeekStartDay,
    semesterStart: LocalDate?,
): List<Int> = exams
    .mapNotNull { examWeekIndex(it.date, weekOneStart, startDay, semesterStart) }
    .filter { it >= 1 }
    .distinct()
    .sorted()

/**
 * 考试时间 → 网格节次区间。
 *
 * 规则：取与 [startTime, endTime) 有重叠的节次；一个都不重叠时取时间距离最近的
 * 单节，保证考试不会因为作息表差异而从网格里消失。节次表为空时用全校兜底作息。
 */
fun examPeriodRange(startTime: Int, endTime: Int, periods: List<Period>): IntRange {
    val ps = periods.filter { it.indexNo in 1..10 }.sortedBy { it.indexNo }
        .ifEmpty { DefaultPeriods.all() }
    if (!isValidExamHhmm(startTime) || !isValidExamHhmm(endTime) || endTime <= startTime) {
        val first = ps.firstOrNull()?.indexNo ?: 1
        return first..first
    }
    val s = examMinutes(startTime)
    val e = examMinutes(endTime)
    fun overlaps(p: Period): Boolean = s < examMinutes(p.endTime) && e > examMinutes(p.startTime)
    val hits = ps.filter(::overlaps)
    if (hits.isNotEmpty()) return hits.minOf { it.indexNo }..hits.maxOf { it.indexNo }
    val nearest = ps.minByOrNull { p ->
        val pStart = examMinutes(p.startTime)
        val pEnd = examMinutes(p.endTime)
        when {
            e <= pStart -> pStart - e
            s >= pEnd -> s - pEnd
            else -> 0
        }
    } ?: return 1..1
    return nearest.indexNo..nearest.indexNo
}

/**
 * 考试多色分配：按日期/时间/科目稳定排序，同一天内尽量不撞色。
 * 返回 examId → 色盘序号，网格/详情共用同一份。
 */
fun examColorIndexes(exams: List<ExamItem>): Map<String, Int> {
    val sorted = exams.sortedWith(
        compareBy({ it.date }, { it.startTime }, { it.endTime }, { it.courseName }, { it.id }),
    )
    val usedByDate = mutableMapOf<String, MutableSet<Int>>()
    val out = LinkedHashMap<String, Int>()
    sorted.forEachIndexed { index, exam ->
        val used = usedByDate.getOrPut(exam.date) { mutableSetOf() }
        var color = index % EXAM_PALETTE_SIZE
        var tries = 0
        while (color in used && tries < EXAM_PALETTE_SIZE) {
            color = (color + 1) % EXAM_PALETTE_SIZE
            tries++
        }
        used += color
        out[exam.id] = color
    }
    return out
}

/**
 * 把考试映射成只读的网格条目（[SOURCE_EXAM]）。
 *
 * 只在展示层转成 [Session]：仓库/数据库仍然分表存储，今日页、桌面组件、
 * 课程提醒、课程总览与显示覆盖都不会读到这些条目。
 */
fun ExamItem.toScheduleSession(weekIndex: Int, periods: List<Period>, colorIndex: Int): Session {
    val range = examPeriodRange(startTime, endTime, periods)
    return Session(
        id = "exam:$id",
        semesterId = semesterId,
        source = SOURCE_EXAM,
        courseCode = "exam:$id",
        courseName = courseName,
        weekIndex = weekIndex,
        weekday = weekday,
        startUnit = range.first,
        endUnit = range.last,
        date = date,
        startTime = examHhmmText(startTime),
        endTime = examHhmmText(endTime),
        teacherName = null,
        roomText = place,
        campusText = null,
        color = colorIndex.toString(),
        experiment = false,
    )
}

/**
 * 整批考试 → 网格条目（按当前周次基准映射，无法定位周次的跳过）。
 * 颜色由 [examColorIndexes] 统一分配。
 */
fun List<ExamItem>.toScheduleSessions(
    weekOneStart: LocalDate?,
    startDay: WeekStartDay,
    semesterStart: LocalDate?,
    periods: List<Period>,
): List<Session> {
    val colors = examColorIndexes(this)
    return mapNotNull { item ->
        val week = examWeekIndex(item.date, weekOneStart, startDay, semesterStart) ?: return@mapNotNull null
        item.toScheduleSession(week, periods, colors[item.id] ?: 0)
    }
}
