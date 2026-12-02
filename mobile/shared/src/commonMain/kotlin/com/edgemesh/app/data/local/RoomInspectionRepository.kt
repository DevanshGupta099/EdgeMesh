package com.edgemesh.app.data.local

import com.edgemesh.app.data.local.db.EdgeMeshDatabase
import com.edgemesh.app.data.local.db.InspectionDao
import com.edgemesh.app.data.local.db.ModelManifestEntity
import com.edgemesh.app.data.local.db.SyncOutboxEntity
import com.edgemesh.app.data.local.db.toDomain
import com.edgemesh.app.data.local.db.toEntity
import com.edgemesh.app.domain.model.DomainPack
import com.edgemesh.app.domain.model.InspectionRecord
import com.edgemesh.app.domain.model.ModelManifest
import com.edgemesh.app.domain.model.RoutingDecision
import com.edgemesh.app.domain.model.SyncStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

class RoomInspectionRepository(
    private val dao: InspectionDao,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    },
) : InspectionRepository {

    constructor(
        database: EdgeMeshDatabase,
        json: Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        },
    ) : this(dao = database.inspectionDao(), json = json)

    private val seedMutex = Mutex()
    private var seeded = false

    private val defaultModelManifests: List<ModelManifestEntity> =
        BundledModelCatalog.defaultManifests.map { manifest ->
            manifest.toEntity(
                isActive = manifest.domainPack == DomainPack.LOGISTICS,
                localFilePath = manifest.localFilePath,
            )
        }

    private suspend fun ensureModelsSeeded() {
        if (seeded) return
        seedMutex.withLock {
            if (!seeded) {
                if (dao.countModels() == 0) {
                    dao.insertModelsIgnore(defaultModelManifests)
                } else {
                    dao.upgradeBundledModelMetadataIfMissing(
                        id = BundledModelCatalog.DEFAULT_BUNDLED_MODEL_ID,
                        fileSizeBytes = BundledModelCatalog.DEFAULT_BUNDLED_MODEL_SIZE_BYTES,
                        sha256Hash = BundledModelCatalog.DEFAULT_BUNDLED_MODEL_SHA256,
                        localFilePath = BundledModelCatalog.DEFAULT_BUNDLED_ASSET_URI,
                    )
                }
                seeded = true
            }
        }
    }

    override fun observeInspections(): Flow<List<InspectionRecord>> =
        dao.observeInspections().map { entities ->
            entities.map { it.toDomain(json) }
        }

    override suspend fun saveInspection(record: InspectionRecord) {
        ensureModelsSeeded()
        val inspectionEntity = record.toEntity(json)
        val outboxItem = if (record.syncStatus != SyncStatus.SYNCED) {
            SyncOutboxEntity(
                idempotencyKey = record.clientIdempotencyKey,
                inspectionId = record.id,
                requiresCropUpload = record.routingDecision == RoutingDecision.CLOUD_ESCALATED &&
                    !record.cropLocalPath.isNullOrBlank(),
                cropLocalPath = record.cropLocalPath,
                retryCount = 0,
                nextRetryAtEpochMs = 0L,
                lastError = null,
                createdAtEpochMs = record.capturedAtEpochMs,
            )
        } else {
            null
        }
        dao.insertInspectionWithOutbox(
            inspection = inspectionEntity,
            outboxItem = outboxItem,
        )
    }

    override suspend fun getNextSequenceNumber(): Long {
        ensureModelsSeeded()
        return dao.getMaxDeviceSequenceNum() + 1L
    }

    override fun observePendingOutboxCount(): Flow<Int> =
        dao.observePendingOutboxCount()

    override suspend fun markSynced(
        idempotencyKey: String,
        cloudRootCause: String?,
        cloudSeverityScore: Float?,
    ) {
        dao.markOutboxSynced(
            idempotencyKey = idempotencyKey,
            cloudRootCause = cloudRootCause,
            cloudSeverityScore = cloudSeverityScore,
        )
    }

    override fun observeActiveModel(): Flow<ModelManifest> = flow {
        ensureModelsSeeded()
        emitAll(
            dao.observeActiveModel().map { entity ->
                entity?.toDomain() ?: defaultModelManifests.first().toDomain()
            },
        )
    }

    override fun observeAllModels(): Flow<List<ModelManifest>> = flow {
        ensureModelsSeeded()
        emitAll(
            dao.observeAllModels().map { list ->
                list.map { it.toDomain() }
            },
        )
    }

    override suspend fun getModelForPack(pack: DomainPack): ModelManifest? {
        ensureModelsSeeded()
        return dao.getModelByPack(pack.name)?.toDomain()
    }

    override suspend fun setActivePack(pack: DomainPack) {
        ensureModelsSeeded()
        dao.setActivePack(pack.name)
    }

    override suspend fun applyOtaModelUpdate(
        manifest: ModelManifest,
        newLocalFilePath: String,
        previousLocalFilePath: String?,
    ) {
        ensureModelsSeeded()
        val existing = dao.getModelByPack(manifest.domainPack.name)
        val shouldBeActive = existing?.isActive ?: false
        val previousSnapshotJson = existing?.toDomain()
            ?.copy(previousLocalFilePath = null, previousManifestJson = null)
            ?.let { snapshot -> json.encodeToString(snapshot) }
        dao.applyOtaModelUpdate(
            manifest.toEntity(
                isActive = shouldBeActive,
                localFilePath = newLocalFilePath,
                previousLocalFilePath = previousLocalFilePath,
                previousManifestJson = previousSnapshotJson,
            ),
        )
    }

    override suspend fun rollbackModel(pack: DomainPack): ModelManifest? {
        ensureModelsSeeded()
        val current = dao.getModelByPack(pack.name) ?: return null
        val snapshotRaw = current.previousManifestJson
        if (!snapshotRaw.isNullOrBlank()) {
            val restored = runCatching { json.decodeFromString<ModelManifest>(snapshotRaw) }.getOrNull()
            if (restored != null) {
                val restoredPath = restored.localFilePath ?: current.previousLocalFilePath
                dao.applyOtaModelUpdate(
                    restored.toEntity(
                        isActive = current.isActive,
                        localFilePath = restoredPath,
                        previousLocalFilePath = null,
                        previousManifestJson = null,
                    ),
                )
                return dao.getModelByPack(pack.name)?.toDomain()
            }
        }
        val updatedRows = dao.rollbackModelPath(pack.name)
        if (updatedRows <= 0) return null
        return dao.getModelByPack(pack.name)?.toDomain()
    }

    override suspend fun deleteInspection(idempotencyKey: String) {
        dao.deleteInspectionAndOutbox(idempotencyKey)
    }

    override suspend fun clearAll() {
        dao.clearAllInspectionsAndOutbox()
    }
}
