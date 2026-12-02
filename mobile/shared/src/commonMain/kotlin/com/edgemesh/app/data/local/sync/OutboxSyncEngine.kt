package com.edgemesh.app.data.local.sync

import com.edgemesh.app.core.platform.ClockProvider
import com.edgemesh.app.core.platform.LocalFileStorage
import com.edgemesh.app.core.platform.createPlatformClock
import com.edgemesh.app.data.local.db.EdgeMeshDatabase
import com.edgemesh.app.data.local.db.InspectionDao
import com.edgemesh.app.data.local.db.toDomain
import com.edgemesh.app.domain.model.SyncStatus
import kotlinx.coroutines.CancellationException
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

            val evicted = fileStorage.enforceLruCapBytes(
                directory = "crops",
                maxBytes = maxCropCacheBytes,
            )

            SyncRunSummary(
                attempted = items.size,
                synced = synced,
                failed = failed,
                evictedCropFiles = evicted,
            )
        }
}
