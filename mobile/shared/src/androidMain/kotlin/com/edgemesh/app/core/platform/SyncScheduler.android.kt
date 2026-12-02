package com.edgemesh.app.core.platform

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.edgemesh.app.data.local.sync.OutboxSyncWorker
import java.util.concurrent.TimeUnit

class AndroidSyncScheduler(
    private val context: Context,
) : SyncScheduler {

    private val workManager: WorkManager
        get() = WorkManager.getInstance(context)

    private val networkConstraints: Constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    override suspend fun enqueueImmediateSync() {
        val request = OneTimeWorkRequestBuilder<OutboxSyncWorker>()
            .setConstraints(networkConstraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                30L,
                TimeUnit.SECONDS,
            )
            .build()

        workManager.enqueueUniqueWork(
            UNIQUE_IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    override suspend fun schedulePeriodicSync(intervalMinutes: Long) {
        val clampedMinutes = intervalMinutes.coerceAtLeast(15L)
        val request = PeriodicWorkRequestBuilder<OutboxSyncWorker>(
            clampedMinutes,
            TimeUnit.MINUTES,
        )
            .setConstraints(networkConstraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                30L,
                TimeUnit.SECONDS,
            )
            .build()

        workManager.enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    private companion object {
        const val UNIQUE_IMMEDIATE_WORK_NAME = "edgemesh_immediate_outbox_sync"
        const val UNIQUE_PERIODIC_WORK_NAME = "edgemesh_periodic_outbox_sync"
    }
}

actual fun createPlatformSyncScheduler(): SyncScheduler =
    AndroidSyncScheduler(AndroidContextHolder.requireAppContext())
