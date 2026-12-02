package com.edgemesh.app.data.local.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.edgemesh.app.core.platform.AndroidContextHolder
import com.edgemesh.app.data.local.EdgeMeshServices

class OutboxSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        AndroidContextHolder.init(applicationContext)
        val summary = EdgeMeshServices.outboxSyncEngine.syncPending(ignoreRetryBackoff = false)
        return if (summary.failed > 0) Result.retry() else Result.success()
    }
}
