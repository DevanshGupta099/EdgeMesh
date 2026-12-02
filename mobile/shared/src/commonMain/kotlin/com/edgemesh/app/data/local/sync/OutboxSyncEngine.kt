package com.edgemesh.app.data.local.sync

import com.edgemesh.app.core.platform.ClockProvider
import com.edgemesh.app.core.platform.LocalFileStorage
import com.edgemesh.app.core.platform.TelemetryProvider
import com.edgemesh.app.core.platform.createPlatformClock
import com.edgemesh.app.data.local.db.EdgeMeshDatabase
import com.edgemesh.app.data.local.db.InspectionDao
import com.edgemesh.app.data.local.db.toDomain
import com.edgemesh.app.data.local.prefs.AppPreferences
import com.edgemesh.app.data.local.prefs.AppPreferencesSnapshot
import com.edgemesh.app.data.remote.EdgeMeshApiClient
import com.edgemesh.app.data.remote.GatewayConfigStore
import com.edgemesh.app.data.remote.IngestTelemetryBatchRequest
import com.edgemesh.app.data.remote.TransportMode
import com.edgemesh.app.data.remote.WireTelemetrySample
import com.edgemesh.app.domain.model.SyncStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

data class SyncRunSummary(
    val attempted: Int,
    val synced: Int,
    val failed: Int,
    val evictedCropFiles: Int,
)

class OutboxSyncEngine(
    private val dao: InspectionDao,
    private val fileStorage: LocalFileStorage,
    private val transport: SyncTransport = LoopbackSyncTransport(),
    private val clock: ClockProvider = createPlatformClock(),
    private val maxCropCacheBytes: Long = LocalFileStorage.DEFAULT_LRU_CACHE_CAP_BYTES,
    private val apiClient: EdgeMeshApiClient? = null,
    private val gatewayConfigStore: GatewayConfigStore? = null,
    private val telemetryProvider: TelemetryProvider? = null,
    private val appPreferences: AppPreferences? = null,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    },
) {

    constructor(
        database: EdgeMeshDatabase,
        fileStorage: LocalFileStorage,
        transport: SyncTransport = LoopbackSyncTransport(),
        clock: ClockProvider = createPlatformClock(),
        maxCropCacheBytes: Long = LocalFileStorage.DEFAULT_LRU_CACHE_CAP_BYTES,
        apiClient: EdgeMeshApiClient? = null,
        gatewayConfigStore: GatewayConfigStore? = null,
        telemetryProvider: TelemetryProvider? = null,
        appPreferences: AppPreferences? = null,
        json: Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        },
    ) : this(
        dao = database.inspectionDao(),
        fileStorage = fileStorage,
        transport = transport,
        clock = clock,
        maxCropCacheBytes = maxCropCacheBytes,
        apiClient = apiClient,
        gatewayConfigStore = gatewayConfigStore,
        telemetryProvider = telemetryProvider,
        appPreferences = appPreferences,
        json = json,
    )

    private val syncMutex = Mutex()

    suspend fun syncPending(ignoreRetryBackoff: Boolean = false): SyncRunSummary =
        syncMutex.withLock {
            val nowMs = clock.nowEpochMillis()
            val items = if (ignoreRetryBackoff) {
                dao.getAllOutboxItems()
            } else {
                dao.getPendingOutboxItems(nowMs)
            }

            var synced = 0
            var failed = 0

            for (item in items) {
                val entity = dao.getInspectionByIdempotencyKey(item.idempotencyKey)
                if (entity == null) {
                    dao.deleteOutboxItem(item.idempotencyKey)
                    continue
                }

                val record = entity.toDomain(json)
                if (item.requiresCropUpload) {
                    dao.updateSyncStatus(item.idempotencyKey, SyncStatus.UPLOADING_CROP.name)
                }

                try {
                    val result = transport.syncInspection(record, item)
                    dao.markOutboxSynced(
                        idempotencyKey = item.idempotencyKey,
                        cloudRootCause = result.cloudRootCause,
                        cloudSeverityScore = result.cloudSeverityScore,
                    )
                    synced += 1
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    val nextRetryCount = item.retryCount + 1
                    val backoffMs = 30_000L * (1L shl nextRetryCount.coerceAtMost(5))
                    dao.recordOutboxFailure(
                        idempotencyKey = item.idempotencyKey,
                        retryCount = nextRetryCount,
                        nextRetryAtEpochMs = clock.nowEpochMillis() + backoffMs,
                        lastError = t.message ?: t::class.simpleName ?: "Sync failure",
                    )
                    dao.updateSyncStatus(item.idempotencyKey, SyncStatus.FAILED.name)
                    failed += 1
                }
            }

            if ((synced > 0 || items.isEmpty()) &&
                apiClient != null &&
                gatewayConfigStore?.config?.value?.mode == TransportMode.LIVE_GATEWAY
            ) {
                ingestLiveTelemetrySnapshot()
            }

            // Never evict crop files still waiting in sync_outbox for cloud upload.
            val protectedCropPaths = dao.getAllOutboxItems()
                .mapNotNull { it.cropLocalPath?.takeIf { path -> path.isNotBlank() } }
                .toSet()

            val evicted = fileStorage.enforceLruCapBytes(
                directory = "crops",
                maxBytes = maxCropCacheBytes,
                protectedPaths = protectedCropPaths,
            )

            SyncRunSummary(
                attempted = items.size,
                synced = synced,
                failed = failed,
                evictedCropFiles = evicted,
            )
        }

    private suspend fun ingestLiveTelemetrySnapshot() {
        val client = apiClient ?: return
        val telemetry = runCatching { telemetryProvider?.observeTelemetry()?.firstOrNull() }.getOrNull()
            ?: return
        val prefs = appPreferences?.snapshot()
        runCatching {
            client.ingestTelemetryBatch(
                IngestTelemetryBatchRequest(
                    orgId = prefs?.orgId ?: AppPreferencesSnapshot.DEFAULT_ORG_ID,
                    deviceId = prefs?.deviceId ?: AppPreferencesSnapshot.DEFAULT_DEVICE_ID,
                    samples = listOf(
                        WireTelemetrySample(
                            thermalState = telemetry.thermalState.name,
                            activeDelegate = telemetry.activeDelegate.name,
                            rollingFps = telemetry.fps,
                            inferenceLatencyMs = telemetry.inferenceLatencyMs.toFloat(),
                            heapUsedMb = telemetry.memoryUsageMb.toFloat(),
                            capturedAtEpochMs = telemetry.timestampEpochMs.takeIf { it > 0L }
                                ?: clock.nowEpochMillis(),
                        ),
                    ),
                ),
            )
        }
    }
}
