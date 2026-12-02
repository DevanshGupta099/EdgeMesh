package com.edgemesh.app.data.local

import com.edgemesh.app.domain.model.DetectionBox
import com.edgemesh.app.domain.model.DomainPack
import com.edgemesh.app.domain.model.InspectionRecord
import com.edgemesh.app.domain.model.ModelManifest
import com.edgemesh.app.domain.model.NormalizedRect
import com.edgemesh.app.domain.model.RoutingDecision
import com.edgemesh.app.domain.model.SyncStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

class InMemoryInspectionRepository : InspectionRepository {

    private val defaultModels: List<ModelManifest> = listOf(
        ModelManifest(
            id = "logistics-v1.0.0-int8",
            domainPack = DomainPack.LOGISTICS,
            semver = "v1.0.0",
            quantizationType = "INT8",
            fileSizeBytes = 4_563_519L,
            sha256Hash = "2e04c53bfeac0ac2a30c057c7e2a777594ce39baaac35a92f74fb1e8c4fc4e0b",
            downloadUrl = "https://ota.edgemesh.io/models/logistics/v1.0.0/logistics-int8.tflite",
            canaryCohortPercent = 100,
            localFilePath = "asset://models/edgemesh_detector_int8.tflite",
        ),
        ModelManifest(
            id = "safety-v1.0.0-int8",
            domainPack = DomainPack.SAFETY,
            semver = "v1.0.0",
            quantizationType = "INT8",
            fileSizeBytes = 18_432_000L,
            sha256Hash = "7c12d84f6b0e91a53c2f8d4e7a9b0c1d2e3f4a5b6c7d8e9f0a1b2c3d4e5f6071",
            downloadUrl = "https://ota.edgemesh.io/models/safety/v1.0.0/safety-int8.tflite",
            canaryCohortPercent = 25,
        ),
        ModelManifest(
            id = "facility-v1.0.0-int8",
            domainPack = DomainPack.FACILITY,
            semver = "v1.0.0",
            quantizationType = "INT8",
            fileSizeBytes = 16_105_472L,
            sha256Hash = "e91b04a7c5f32d6814b9e0a2c7f5d38192a4b6c8d0e2f4a6b8c0d2e4f6a8b0c2",
            downloadUrl = "https://ota.edgemesh.io/models/facility/v1.0.0/facility-int8.tflite",
            canaryCohortPercent = 10,
        ),
    )

    private val seededRecords: List<InspectionRecord> = listOf(
        InspectionRecord(
            id = "insp-003",
            clientIdempotencyKey = "019ab412-9040-7f12-8a3b-4c910e2a3b03",
            orgId = "org-edgemesh-ind",
            deviceId = "edge-handheld-04",
            modelVersion = "v1.0.0",
            domainPack = DomainPack.FACILITY,
            routingDecision = RoutingDecision.CLOUD_ESCALATED,
            topConfidence = 0.51f,
            detections = listOf(
                DetectionBox(
                    left = 0.34f,
                    top = 0.44f,
                    right = 0.66f,
                    bottom = 0.78f,
                    classId = 4,
                    label = "coolant_seepage",
                    confidence = 0.51f,
                ),
            ),
            cropRegion = NormalizedRect(left = 0.308f, top = 0.406f, right = 0.692f, bottom = 0.814f),
            cropLocalPath = "crops/019ab412-9040-7f12-8a3b-4c910e2a3b03.jpg",
            capturedAtEpochMs = 1_796_182_200_000L,
            deviceSequenceNum = 3L,
            syncStatus = SyncStatus.PENDING_ESCALATION,
            cloudRootCause = null,
            cloudSeverityScore = null,
        ),
        InspectionRecord(
            id = "insp-002",
            clientIdempotencyKey = "019ab410-12a4-7b8e-9c12-71a2b3c4d502",
            orgId = "org-edgemesh-ind",
            deviceId = "edge-handheld-04",
            modelVersion = "v1.0.0",
            domainPack = DomainPack.SAFETY,
            routingDecision = RoutingDecision.CLOUD_ESCALATED,
            topConfidence = 0.58f,
            detections = listOf(
                DetectionBox(
                    left = 0.26f,
                    top = 0.20f,
                    right = 0.58f,
                    bottom = 0.68f,
                    classId = 2,
                    label = "harness_unclipped",
                    confidence = 0.58f,
                ),
            ),
            cropRegion = NormalizedRect(left = 0.228f, top = 0.152f, right = 0.612f, bottom = 0.728f),
            cropLocalPath = "crops/019ab410-12a4-7b8e-9c12-71a2b3c4d502.jpg",
            capturedAtEpochMs = 1_796_181_540_000L,
            deviceSequenceNum = 2L,
            syncStatus = SyncStatus.SYNCED,
            cloudRootCause = "Dorsal D-ring strap unlatched beneath high-visibility vest; verify PPE latch before gantry entry.",
            cloudSeverityScore = 0.86f,
        ),
        InspectionRecord(
            id = "insp-001",
            clientIdempotencyKey = "019ab40c-6820-7d41-a110-112233445501",
            orgId = "org-edgemesh-ind",
            deviceId = "edge-handheld-04",
            modelVersion = "v1.0.0",
            domainPack = DomainPack.LOGISTICS,
            routingDecision = RoutingDecision.LOCAL_RESOLVED,
            topConfidence = 0.91f,
            detections = listOf(
                DetectionBox(
                    left = 0.18f,
                    top = 0.24f,
                    right = 0.72f,
                    bottom = 0.69f,
                    classId = 0,
                    label = "crushed_corner",
                    confidence = 0.91f,
                ),
            ),
            cropRegion = null,
            cropLocalPath = null,
            capturedAtEpochMs = 1_796_180_900_000L,
            deviceSequenceNum = 1L,
            syncStatus = SyncStatus.SYNCED,
            cloudRootCause = null,
            cloudSeverityScore = null,
        ),
    )

    private val _inspections = MutableStateFlow(seededRecords)
    private val _models = MutableStateFlow(defaultModels)
    private val _activePack = MutableStateFlow(DomainPack.LOGISTICS)

    override fun observeInspections(): Flow<List<InspectionRecord>> = _inspections.asStateFlow()

    override suspend fun saveInspection(record: InspectionRecord) {
        _inspections.update { current ->
            if (current.any { it.clientIdempotencyKey == record.clientIdempotencyKey }) {
                current
            } else {
                listOf(record) + current
            }
        }
    }

    override suspend fun getNextSequenceNumber(): Long =
        (_inspections.value.maxOfOrNull { it.deviceSequenceNum } ?: 0L) + 1L

    override fun observePendingOutboxCount(): Flow<Int> =
        _inspections.map { list ->
            list.count { it.syncStatus != SyncStatus.SYNCED }
        }

    override suspend fun markSynced(
        idempotencyKey: String,
        cloudRootCause: String?,
        cloudSeverityScore: Float?,
    ) {
        _inspections.update { current ->
            current.map { record ->
                if (record.clientIdempotencyKey == idempotencyKey) {
                    record.copy(
                        syncStatus = SyncStatus.SYNCED,
                        cloudRootCause = cloudRootCause,
                        cloudSeverityScore = cloudSeverityScore,
                    )
                } else {
                    record
                }
            }
        }
    }

    override fun observeActiveModel(): Flow<ModelManifest> =
        combine(_models, _activePack) { models, pack ->
            models.firstOrNull { it.domainPack == pack } ?: models.first()
        }

    override fun observeAllModels(): Flow<List<ModelManifest>> = _models.asStateFlow()

    override suspend fun getModelForPack(pack: DomainPack): ModelManifest? =
        _models.value.firstOrNull { it.domainPack == pack }

    override suspend fun setActivePack(pack: DomainPack) {
        _activePack.value = pack
    }

    override suspend fun applyOtaModelUpdate(
        manifest: ModelManifest,
        newLocalFilePath: String,
        previousLocalFilePath: String?,
    ) {
        _models.update { current ->
            val updated = manifest.copy(
                localFilePath = newLocalFilePath,
                previousLocalFilePath = previousLocalFilePath,
            )
            current.filterNot { it.domainPack == manifest.domainPack } + updated
        }
    }

    override suspend fun rollbackModel(pack: DomainPack): ModelManifest? {
        var rolledBack: ModelManifest? = null
        _models.update { current ->
            current.map { model ->
                if (model.domainPack == pack && !model.previousLocalFilePath.isNullOrBlank()) {
                    val restored = model.copy(
                        localFilePath = model.previousLocalFilePath,
                        previousLocalFilePath = null,
                    )
                    rolledBack = restored
                    restored
                } else {
                    model
                }
            }
        }
        return rolledBack
    }

    override suspend fun deleteInspection(idempotencyKey: String) {
        _inspections.update { current ->
            current.filterNot { it.clientIdempotencyKey == idempotencyKey }
        }
    }

    override suspend fun clearAll() {
        _inspections.value = emptyList()
    }
}
