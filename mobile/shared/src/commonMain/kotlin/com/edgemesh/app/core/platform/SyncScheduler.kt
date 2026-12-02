package com.edgemesh.app.core.platform

interface SyncScheduler {
    suspend fun enqueueImmediateSync()

    suspend fun schedulePeriodicSync(intervalMinutes: Long = 15L)
}

expect fun createPlatformSyncScheduler(): SyncScheduler
