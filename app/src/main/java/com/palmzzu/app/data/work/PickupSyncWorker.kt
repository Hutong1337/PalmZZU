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
import java.util.concurrent.TimeUnit

/**
 * 快递平台同步周期任务（2 小时一次，联网约束）。
 *
 * - 唯一周期任务 `pickup_sync`，`ExistingPeriodicWorkPolicy.KEEP` 幂等；
 * - 平台级失败已在仓库内记录，不抛；只有仓库整体异常才重试，最多 3 次。
 */
class PickupSyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val failed = runCatching {
            AppGraph.pickupRepository.refreshPlatforms(force = true)
        }.isFailure
        if (failed) {
            Log.w(TAG, "pickup sync failed")
            return retryOrGiveUp()
        }
        return Result.success()
    }

    private fun retryOrGiveUp(): Result =
        if (runAttemptCount < MAX_RETRY) Result.retry() else Result.success()

    companion object {
        private const val TAG = "PickupSyncWorker"
        const val UNIQUE_NAME = "pickup_sync"
        private const val INTERVAL_HOURS = 2L
        private const val MAX_RETRY = 3

        fun schedule(context: Context) {
            runCatching {
                val request = PeriodicWorkRequestBuilder<PickupSyncWorker>(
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