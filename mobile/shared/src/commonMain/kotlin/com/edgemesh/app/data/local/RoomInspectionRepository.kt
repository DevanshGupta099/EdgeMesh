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

    private val defaultModelManifests: List<ModelManifestEntity> = listOf(
        ModelManifestEntity(
            id = "logistics-v1.0.0-int8",
            domainPack = DomainPack.LOGISTICS.name,
            semver = "v1.0.0",
            quantizationType = "INT8",
            fileSizeBytes = 4_563_519L,
            sha256Hash = "2e04c53bfeac0ac2a30c057c7e2a777594ce39baaac35a92f74fb1e8c4fc4e0b",
            downloadUrl = "https://ota.edgemesh.io/models/logistics/v1.0.0/logistics-int8.tflite",
            canaryCohortPercent = 100,
            isActive = true,
            localFilePath = "asset://models/edgemesh_detector_int8.tflite",
        ),
        ModelManifestEntity(
            id = "safety-v1.0.0-int8",
            domainPack = DomainPack.SAFETY.name,
            semver = "v1.0.0",
            quantizationType = "INT8",
            fileSizeBytes = 18_432_000L,
            sha256Hash = "7c12d84f6b0e91a53c2f8d4e7a9b0c1d2e3f4a5b6c7d8e9f0a1b2c3d4e5f6071",
            downloadUrl = "https://ota.edgemesh.io/models/safety/v1.0.0/safety-int8.tflite",
            canaryCohortPercent = 25,
            isActive = false,
            localFilePath = null,
        ),
        ModelManifestEntity(
            id = "facility-v1.0.0-int8",
            domainPack = DomainPack.FACILITY.name,
            semver = "v1.0.0",
            quantizationType = "INT8",
            fileSizeBytes = 16_105_472L,
            sha256Hash = "e91b04a7c5f32d6814b9e0a2c7f5d38192a4b6c8d0e2f4a6b8c0d2e4f6a8b0c2",
            downloadUrl = "https://ota.edgemesh.io/models/facility/v1.0.0/facility-int8.tflite",
            canaryCohortPercent = 10,
            isActive = false,
            localFilePath = null,
        ),
    )

    private suspend fun ensureModelsSeeded() {
        if (seeded) return
        seedMutex.withLock {
            if (!seeded) {
                if (dao.countModels() == 0) {
                    dao.insertModelsIgnore(defaultModelManifests)
                } else {
                    dao.upgradeBundledModelMetadataIfMissing(
                        id = "logistics-v1.0.0-int8",
                        fileSizeBytes = 4_563_519L,
                        sha256Hash = "2e04c53bfeac0ac2a30c057c7e2a777594ce39baaac35a92f74fb1e8c4fc4e0b",
                        localFilePath = "asset://models/edgemesh_detector_int8.tflite",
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
        dao.applyOtaModelUpdate(
            manifest.toEntity(
                isActive = shouldBeActive,
                localFilePath = newLocalFilePath,
                previousLocalFilePath = previousLocalFilePath,
            ),
        )
    }

    override suspend fun rollbackModel(pack: DomainPack): ModelManifest? {
        ensureModelsSeeded()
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
