package com.palmzzu.app.data.repo

import android.util.Log
import androidx.room.withTransaction
import com.palmzzu.app.core.AppError
import com.palmzzu.app.core.SyncPolicy
import com.palmzzu.app.data.auth.AuthRepository
import com.palmzzu.app.data.db.AppDatabase
import com.palmzzu.app.data.db.ExamItemEntity
import com.palmzzu.app.data.db.TimetableSyncEntity
import com.palmzzu.app.data.eas.EasClient
import com.palmzzu.app.domain.ExamItem
import com.palmzzu.app.domain.SOURCE_EXAM
import com.palmzzu.app.domain.isValidExamHhmm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest
import java.time.LocalDate

/**
 * 本科教务考试信息仓库。
 *
 * 与课表共用同一枚 CAS `userToken` 和 [EasClient] 网关自动认证，因此**不需要二次登录**。
 * 接口固定返回当前学期（真机实测 `semesterId` 参数无效），所以只在 `semesterId` 是
 * 本地当前学期时同步；查看历史学期时不显示考试。
 *
 * 设计原则与课表一致：**成功才整学期原子替换，失败保留上次成功快照**；
 * 同步状态复用 `timetable_sync`（`source = "exam"`），不新增状态表。
 */
class ExamRepository(
    private val db: AppDatabase,
    private val eas: EasClient,
    private val auth: AuthRepository,
) {
    /** 同一时间只允许一次考试同步（页面/设置/定时任务可能同时触发） */
    private val mutex = Mutex()

    suspend fun exams(semesterId: Int): List<ExamItem> =
        db.examItemDao().bySemester(semesterId).map { it.toDomain() }

    suspend fun lastFetchedAt(semesterId: Int): Long? {
        val row = db.timetableSyncDao().get(SOURCE_EXAM, semesterId) ?: return null
        if (row.cacheVersion != CACHE_VERSION) return null
        return row.fetchedAt.takeIf { it > 0L }
    }

    suspend fun lastError(semesterId: Int): String? =
        db.timetableSyncDao().get(SOURCE_EXAM, semesterId)?.lastError

    suspend fun isStale(semesterId: Int, now: Long, ttlMs: Long = TTL_MS): Boolean =
        SyncPolicy.shouldRefresh(now, lastFetchedAt(semesterId), ttlMs)

    /**
     * 同步当前学期考试。
     *
     * @param force true = 手动刷新/开关刚开启；false = 只在超过 24h TTL 时拉取
     * @return true = 成功或无需同步；false = 失败（旧快照保留，失败原因落库）
     */
    suspend fun sync(semesterId: Int, force: Boolean = false): Boolean = mutex.withLock {
        val current = runCatching { db.semesterDao().current() }.getOrNull() ?: return@withLock true
        if (current.id != semesterId) return@withLock true
        val now = System.currentTimeMillis()
        if (!force && !isStale(semesterId, now)) return@withLock true

        val token = try {
            auth.requireCasToken()
        } catch (e: Throwable) {
            markError(semesterId, e, now)
            return@withLock false
        }

        try {
            val dtos = eas.fetchExams(token)
            val entities = mapExams(dtos, semesterId, now)
            if (dtos.isNotEmpty() && entities.isEmpty()) {
                throw AppError.Parse("考试信息字段异常（${dtos.size} 条均无法解析）")
            }
            val hash = entities.map {
                "${it.id}|${it.courseName}|${it.date}|${it.startTime}|${it.endTime}|${it.place.orEmpty()}|${it.examType.orEmpty()}"
            }.sorted().joinToString("\n").hashCode().toString()

            db.withTransaction {
                db.examItemDao().deleteBySemester(semesterId)
                if (entities.isNotEmpty()) db.examItemDao().upsertAll(entities)
                db.timetableSyncDao().upsert(
                    TimetableSyncEntity(
                        source = SOURCE_EXAM,
                        semesterId = semesterId,
                        fetchedAt = now,
                        lastError = null,
                        lastErrorAt = null,
                        contentHash = hash,
                        cacheVersion = CACHE_VERSION,
                    ),
                )
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "考试同步失败: ${e.javaClass.simpleName}")
            markError(semesterId, e, now)
            false
        }
    }

    /** 关闭开关或退出登录：清掉本机全部考试快照与同步状态（等在跑的同步收尾后再清） */
    suspend fun clearAll() {
        mutex.withLock {
            db.withTransaction {
                db.examItemDao().clear()
                db.timetableSyncDao().clearBySource(SOURCE_EXAM)
            }
        }
    }

    private suspend fun markError(semesterId: Int, e: Throwable, now: Long) {
        val message = (e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName).take(200)
        runCatching {
            val existing = db.timetableSyncDao().get(SOURCE_EXAM, semesterId)
            if (existing == null) {
                db.timetableSyncDao().upsert(
                    TimetableSyncEntity(
                        source = SOURCE_EXAM,
                        semesterId = semesterId,
                        fetchedAt = 0L,
                        lastError = message,
                        lastErrorAt = now,
                        cacheVersion = CACHE_VERSION,
                    ),
                )
            } else {
                db.timetableSyncDao().markError(SOURCE_EXAM, semesterId, message, now)
            }
        }
    }

    private fun ExamItemEntity.toDomain(): ExamItem = ExamItem(
        id = id,
        semesterId = semesterId,
        courseCode = courseCode,
        courseName = courseName,
        date = date,
        startTime = startTime,
        endTime = endTime,
        weekday = weekday,
        place = place,
        examType = examType,
    )

    companion object {
        private const val TAG = "ExamSync"
        internal const val CACHE_VERSION = 1
        /** 与课表相同的 24 小时缓存有效期 */
        const val TTL_MS = 24L * 60 * 60 * 1000

        /**
         * 服务端 DTO → 本地实体：只收有效行（日期 / HHmm / 科目名齐全），
         * 以服务端 id 为主键；无 id 时用自然键摘要。同 id 重复时保留后一条。
         */
        internal fun mapExams(
            dtos: List<EasClient.ExamDto>,
            semesterId: Int,
            now: Long,
        ): List<ExamItemEntity> {
            val out = LinkedHashMap<String, ExamItemEntity>()
            for (dto in dtos) {
                val entity = toEntity(dto, semesterId, now) ?: continue
                out[entity.id] = entity
            }
            return out.values.toList()
        }

        private fun toEntity(dto: EasClient.ExamDto, semesterId: Int, now: Long): ExamItemEntity? {
            val date = dto.examDate.trim()
            val day = runCatching { LocalDate.parse(date) }.getOrNull() ?: return null
            if (!isValidExamHhmm(dto.startTime) || !isValidExamHhmm(dto.endTime) || dto.endTime <= dto.startTime) return null
            val name = dto.courseNameZh.trim().ifEmpty { return null }
            val code = dto.courseCode.trim()
            val id = if (dto.id > 0L) {
                "exam:$semesterId:${dto.id}"
            } else {
                val raw = "$semesterId|$date|${dto.startTime}|${dto.endTime}|$code|$name"
                "exam:$semesterId:n${sha1(raw).take(16)}"
            }
            return ExamItemEntity(
                id = id,
                semesterId = semesterId,
                courseCode = code,
                courseName = name,
                date = date,
                startTime = dto.startTime,
                endTime = dto.endTime,
                weekday = day.dayOfWeek.value,
                place = dto.place?.trim()?.takeIf { it.isNotEmpty() },
                examType = dto.examType?.nameZh?.trim()?.takeIf { it.isNotEmpty() },
                updatedAt = now,
            )
        }

        private fun sha1(text: String): String = MessageDigest.getInstance("SHA-1")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }
}
