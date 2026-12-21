package com.palmzzu.app.data.work

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.palmzzu.app.AppGraph
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/**
 * 每天早上 7 点同步一次课表。
 *
 * 为什么需要它：教务系统会临时调课、换教室，而 App 只在打开课表页时才拉。
 * 用户早上打开就看到旧课表，最容易踩空。这里在早课前自动刷一遍。
 *
 * 为什么不用 `PeriodicWorkRequest(24h)`：周期任务只保证「间隔约 24 小时」，
 * 首次执行时间由系统决定，对不齐 7:00。所以用一次性任务 + 执行完再排下一天，
 * 每天的触发点才能稳定落在 7:00 附近（WorkManager 在 Doze 下可能晚几分钟到几十分钟，
 * 但早课前足够）。
 */
class ScheduleSyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val catchUp = inputData.getBoolean(KEY_CATCH_UP, false)
        var succeeded = false
        val result = try {
            sync()
            markSuccess(applicationContext)
            succeeded = true
            Result.success()
        } catch (e: Throwable) {
            // 网络抖动、令牌过期都走重试；当天再试几次，不行也不影响下一天。
            Log.i(TAG, "sync failed: ${e.message}")
            Result.retry()
        }
        // 只有成功才排下一天：失败重试期间也追加会让主链任务单调增长（每天多份完整同步）。
        // 补同步（catch-up）走独立队列，也不往主链追加。
        if (succeeded && !catchUp) scheduleNext(applicationContext)
        return result
    }

    private suspend fun sync() {
        val graph = AppGraph
        if (!graph.authRepository.isLoggedIn()) return
        val repo = graph.scheduleRepository
        // 先刷学期：教务可能换了当前学期，课表要跟着换。
        repo.refreshSemesters()
        val semester = repo.currentSemester() ?: return
        repo.refreshCourseTable(semester.id)
        // 课表接口不带节次，网格表头要靠它。
        repo.refreshPeriods()
        // 考试同步与课表同节奏：只有开关开启时才请求；失败只记状态，不影响课表同步结果。
        val examEnabled = runCatching {
            graph.uiPrefsStore.flow.first().examSyncEnabled
        }.getOrDefault(false)
        if (examEnabled) {
            runCatching { graph.examRepository.sync(semester.id, force = false) }
        }
    }

    companion object {
        private const val TAG = "ScheduleSync"
        private const val UNIQUE_NAME = "palmzzu-schedule-sync"
        private const val CATCHUP_NAME = "palmzzu-schedule-sync-catchup"
        private const val PREFS = "schedule_sync"
        private const val KEY_LAST_SUCCESS = "last_success_at"
        private const val KEY_CATCH_UP = "catch_up"

        /** 早上 7 点：早课前，又不至于太早（太早教务还没刷新当天的调整）。 */
        private const val SYNC_HOUR = 7

        /**
         * App 启动时调用：只补排、不覆盖。
         *
         * 用 KEEP 而不是 REPLACE 很关键：进程冷启动时 `Application.onCreate` 会先执行，
         * 而 7:00 那次执行正是系统拉起进程跑 Worker 的。如果这里用 REPLACE，
         * 会把刚到点、正要执行的任务取消掉 —— 表现就是「每天都不生效」。
         */
        fun scheduleOnStart(context: Context) {
            enqueue(context, ExistingWorkPolicy.KEEP)
        }

        /**
         * Worker 结束时调用：把下一次追加在当前任务之后。
         *
         * APPEND_OR_REPLACE 在「当前任务成功/失败」两种情况下都会把新任务排上；
         * 用 REPLACE 会在任务还处于 RUNNING 时把它自己取消。
         */
        fun scheduleNext(context: Context) {
            enqueue(context, ExistingWorkPolicy.APPEND_OR_REPLACE)
        }

        /**
         * 补一次同步：过了今天 7 点、但今天还没成功同步过，就立刻排一个无延迟的任务。
         *
         * 为什么需要：7 点那次如果被系统清掉（强行停止、省电冻结到第二天），
         * 用户 8 点打开 App 时课表页只读本地数据、不会主动拉 —— 看到的还是旧课表。
         * 这里在启动时补一把，保证「当天打开就一定是新的」。
         */
        fun scheduleCatchUpIfNeeded(context: Context) {
            val now = LocalDateTime.now()
            val todaySeven = now.toLocalDate().atTime(SYNC_HOUR, 0)
            if (!now.isAfter(todaySeven)) return
            val last = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getLong(KEY_LAST_SUCCESS, 0L)
            val lastAt = runCatching {
                java.time.Instant.ofEpochMilli(last)
                    .atZone(java.time.ZoneId.systemDefault())
                    .toLocalDateTime()
            }.getOrNull()
            if (lastAt != null && !lastAt.isBefore(todaySeven)) return  // 今天已经同步过

            val request = OneTimeWorkRequestBuilder<ScheduleSyncWorker>()
                .setInputData(androidx.work.workDataOf(KEY_CATCH_UP to true))
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            runCatching {
                WorkManager.getInstance(context).enqueueUniqueWork(
                    CATCHUP_NAME,
                    ExistingWorkPolicy.REPLACE,
                    request,
                )
                Log.i(TAG, "catch-up sync enqueued (last=$lastAt)")
            }
        }

        private fun markSuccess(context: Context) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putLong(KEY_LAST_SUCCESS, System.currentTimeMillis())
                .apply()
        }

        private fun enqueue(context: Context, policy: ExistingWorkPolicy) {
            val now = LocalDateTime.now()
            var next = now.toLocalDate().atTime(SYNC_HOUR, 0)
            if (!next.isAfter(now)) next = next.plusDays(1)
            val delayMinutes = Duration.between(now, next).toMinutes().coerceAtLeast(0)

            val request = OneTimeWorkRequestBuilder<ScheduleSyncWorker>()
                .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build()

            runCatching {
                WorkManager.getInstance(context).enqueueUniqueWork(
                    UNIQUE_NAME,
                    policy,
                    request,
                )
                Log.i(TAG, "next sync in ${delayMinutes}min ($next)")
            }
        }

        fun cancel(context: Context) {
            runCatching { WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_NAME) }
        }
    }
}
