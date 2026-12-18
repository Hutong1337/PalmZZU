package com.palmzzu.app.data.work

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.palmzzu.app.AppGraph
import com.palmzzu.app.domain.xuexitong.XuexitongSyncOutcome
import java.util.concurrent.TimeUnit

/**
 * 学习通通知周期同步（6 小时一次，联网约束）。
 *
 * - 唯一周期任务 `xuexitong-notice-poll`，`ExistingPeriodicWorkPolicy.KEEP` 幂等：
 *   App 每次冷启动都调用 [schedule]，已有任务不重建（不取消旧任务，不重置周期）。
 * - 无会话时仓库直接返回 NoNew，不发请求。
 * - 网络/解析失败走 `Result.retry()`，最多 3 次（与泥工 `XuexitongNoticeWorker` 的重试上限一致）。
 * - 首次成功同步只落盘基线不提醒；之后发现新未读且通知能发出去才提醒。
 */
class XuexitongNoticeWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val outcome = runCatching { AppGraph.xuexitongRepository.sync() }.getOrElse { e ->
            Log.w(TAG, "sync failed: ${e.javaClass.simpleName}")
            return retryOrGiveUp()
        }
        return when (outcome) {
            is XuexitongSyncOutcome.Retry -> retryOrGiveUp()
            else -> Result.success()
        }
    }

    private fun retryOrGiveUp(): Result =
        if (runAttemptCount < MAX_RETRY) Result.retry() else Result.success()

    companion object {
        private const val TAG = "XuexitongWorker"
        const val UNIQUE_NAME = "xuexitong-notice-poll"
        private const val INTERVAL_HOURS = 6L
        private const val MAX_RETRY = 3

        /** App 启动时调用：只补排、不覆盖（KEEP）。 */
        fun schedule(context: Context) {
            runCatching {
                val request = PeriodicWorkRequestBuilder<XuexitongNoticeWorker>(
                    INTERVAL_HOURS, TimeUnit.HOURS,
                )
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .build(),
                    )
                    .build()
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    UNIQUE_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request,
                )
            }.onFailure { Log.w(TAG, "schedule failed: ${it.javaClass.simpleName}") }
        }
    }
}
