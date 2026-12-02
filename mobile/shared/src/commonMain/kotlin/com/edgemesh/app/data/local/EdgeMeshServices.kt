package com.edgemesh.app.data.local

import com.edgemesh.app.core.platform.ClockProvider
import com.edgemesh.app.core.platform.LocalFileStorage
import com.edgemesh.app.core.platform.SyncScheduler
import com.edgemesh.app.core.platform.createPlatformClock
import com.edgemesh.app.core.platform.createPlatformFileStorage
import com.edgemesh.app.core.platform.createPlatformSyncScheduler
import com.edgemesh.app.data.local.db.EdgeMeshDatabase
import com.edgemesh.app.data.local.db.createEdgeMeshDatabase
import com.edgemesh.app.data.local.sync.OutboxSyncEngine

/**
 * Process-scoped dependency graph shared between Compose UI and background workers.
 */
object EdgeMeshServices {
    val clock: ClockProvider by lazy { createPlatformClock() }
    val database: EdgeMeshDatabase by lazy { createEdgeMeshDatabase() }
    val fileStorage: LocalFileStorage by lazy { createPlatformFileStorage() }
    val repository: RoomInspectionRepository by lazy { RoomInspectionRepository(database = database) }
    val outboxSyncEngine: OutboxSyncEngine by lazy {
        OutboxSyncEngine(
            database = database,
            fileStorage = fileStorage,
            clock = clock,
        )
    }
    val syncScheduler: SyncScheduler by lazy { createPlatformSyncScheduler() }
}
