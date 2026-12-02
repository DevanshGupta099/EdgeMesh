package com.edgemesh.app.core.platform

private class IosSyncScheduler : SyncScheduler {
    override suspend fun enqueueImmediateSync() {
        // Phase 2: wire BGAppRefreshTask / BGProcessingTask for background outbox drain.
    }

    override suspend fun schedulePeriodicSync(intervalMinutes: Long) {
        // Phase 2: schedule periodic BGProcessingTask on iOS.
    }
}

actual fun createPlatformSyncScheduler(): SyncScheduler = IosSyncScheduler()
