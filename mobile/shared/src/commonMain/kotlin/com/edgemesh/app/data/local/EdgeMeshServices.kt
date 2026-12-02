package com.edgemesh.app.data.local

import com.edgemesh.app.core.platform.ClockProvider
import com.edgemesh.app.core.platform.FrameCropper
import com.edgemesh.app.core.platform.LocalFileStorage
import com.edgemesh.app.core.platform.SyncScheduler
import com.edgemesh.app.core.platform.TelemetryProvider
import com.edgemesh.app.core.platform.VisionEngine
import com.edgemesh.app.core.platform.createPlatformClock
import com.edgemesh.app.core.platform.createPlatformFileStorage
import com.edgemesh.app.core.platform.createPlatformFrameCropper
import com.edgemesh.app.core.platform.createPlatformSyncScheduler
import com.edgemesh.app.core.platform.createPlatformTelemetryProvider
import com.edgemesh.app.core.platform.createPlatformVisionEngine
import com.edgemesh.app.data.local.db.EdgeMeshDatabase
import com.edgemesh.app.data.local.db.createEdgeMeshDatabase
import com.edgemesh.app.data.local.sync.OutboxSyncEngine
import com.edgemesh.app.domain.model.ModelManifest

/**
 * Process-scoped dependency graph shared between Compose UI and background workers.
 */
object EdgeMeshServices {
    const val DEFAULT_BUNDLED_MODEL_URI: String = "asset://models/edgemesh_detector_int8.tflite"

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
    val visionEngine: VisionEngine by lazy { createPlatformVisionEngine() }
    val frameCropper: FrameCropper by lazy { createPlatformFrameCropper() }
    val telemetryProvider: TelemetryProvider by lazy {
        createPlatformTelemetryProvider(visionEngine = visionEngine)
    }

    fun resolveModelPath(manifest: ModelManifest): String =
        manifest.localFilePath?.takeIf { it.isNotBlank() } ?: DEFAULT_BUNDLED_MODEL_URI
}
