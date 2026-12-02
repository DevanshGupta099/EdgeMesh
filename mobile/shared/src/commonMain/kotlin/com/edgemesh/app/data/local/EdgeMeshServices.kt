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
import com.edgemesh.app.data.local.prefs.AppPreferences
import com.edgemesh.app.data.local.prefs.createPlatformAppPreferences
import com.edgemesh.app.data.local.sync.LoopbackSyncTransport
import com.edgemesh.app.data.local.sync.OutboxSyncEngine
import com.edgemesh.app.data.ota.OtaModelManager
import com.edgemesh.app.data.remote.EdgeMeshApiClient
import com.edgemesh.app.data.remote.GatewayConfigStore
import com.edgemesh.app.data.remote.RemoteSyncTransport
import com.edgemesh.app.data.remote.SwitchableSyncTransport
import com.edgemesh.app.domain.model.ModelManifest

/**
 * Process-scoped dependency graph shared between Compose UI and background workers.
 */
object EdgeMeshServices {
    const val DEFAULT_BUNDLED_MODEL_URI: String = "asset://models/edgemesh_detector_int8.tflite"

    val appPreferences: AppPreferences by lazy { createPlatformAppPreferences() }
    val clock: ClockProvider by lazy { createPlatformClock() }
    val database: EdgeMeshDatabase by lazy { createEdgeMeshDatabase() }
    val fileStorage: LocalFileStorage by lazy { createPlatformFileStorage() }
    val repository: RoomInspectionRepository by lazy { RoomInspectionRepository(database = database) }
    val gatewayConfigStore: GatewayConfigStore by lazy {
        GatewayConfigStore(appPreferences = appPreferences)
    }
    val apiClient: EdgeMeshApiClient by lazy {
        EdgeMeshApiClient(gatewayConfigStore = gatewayConfigStore)
    }
    val loopbackSyncTransport: LoopbackSyncTransport by lazy { LoopbackSyncTransport() }
    val remoteSyncTransport: RemoteSyncTransport by lazy {
        RemoteSyncTransport(
            apiClient = apiClient,
            fileStorage = fileStorage,
        )
    }
    val switchableSyncTransport: SwitchableSyncTransport by lazy {
        SwitchableSyncTransport(
            gatewayConfigStore = gatewayConfigStore,
            loopbackTransport = loopbackSyncTransport,
            remoteTransport = remoteSyncTransport,
        )
    }
    val syncScheduler: SyncScheduler by lazy { createPlatformSyncScheduler() }
    val visionEngine: VisionEngine by lazy { createPlatformVisionEngine() }
    val frameCropper: FrameCropper by lazy { createPlatformFrameCropper() }
    val telemetryProvider: TelemetryProvider by lazy {
        createPlatformTelemetryProvider(visionEngine = visionEngine)
    }
    val outboxSyncEngine: OutboxSyncEngine by lazy {
        OutboxSyncEngine(
            database = database,
            fileStorage = fileStorage,
            transport = switchableSyncTransport,
            clock = clock,
            apiClient = apiClient,
            gatewayConfigStore = gatewayConfigStore,
            telemetryProvider = telemetryProvider,
            appPreferences = appPreferences,
        )
    }
    val otaModelManager: OtaModelManager by lazy {
        OtaModelManager(
            repository = repository,
            fileStorage = fileStorage,
            visionEngine = visionEngine,
            apiClient = apiClient,
            gatewayConfigStore = gatewayConfigStore,
            appPreferences = appPreferences,
        )
    }

    fun resolveModelPath(manifest: ModelManifest): String =
        manifest.localFilePath?.takeIf { it.isNotBlank() } ?: DEFAULT_BUNDLED_MODEL_URI
}
