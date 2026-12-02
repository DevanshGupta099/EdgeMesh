package com.edgemesh.app.data.local.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.edgemesh.app.domain.model.DetectionBox
import com.edgemesh.app.domain.model.DomainPack
import com.edgemesh.app.domain.model.InspectionRecord
import com.edgemesh.app.domain.model.NormalizedRect
import com.edgemesh.app.domain.model.RoutingDecision
import com.edgemesh.app.domain.model.SyncStatus
import kotlinx.serialization.json.Json

@Entity(
    tableName = "inspections",
    indices = [
        Index(value = ["clientIdempotencyKey"], unique = true),
        Index(value = ["capturedAtEpochMs"]),
    ],
)
data class InspectionEntity(
    @PrimaryKey val id: String,
    val clientIdempotencyKey: String,
    val orgId: String,
    val deviceId: String,
    val modelVersion: String,
    val domainPack: String,
    val routingDecision: String,
    val topConfidence: Float,
    val detectionsJson: String,
    val cropRegionJson: String?,
    val cropLocalPath: String?,
    val capturedAtEpochMs: Long,
    val deviceSequenceNum: Long,
    val syncStatus: String,
    val cloudRootCause: String?,
    val cloudSeverityScore: Float?,
)

fun InspectionRecord.toEntity(json: Json): InspectionEntity = InspectionEntity(
    id = id,
    clientIdempotencyKey = clientIdempotencyKey,
    orgId = orgId,
    deviceId = deviceId,
    modelVersion = modelVersion,
    domainPack = domainPack.name,
    routingDecision = routingDecision.name,
    topConfidence = topConfidence,
    detectionsJson = json.encodeToString(detections),
    cropRegionJson = cropRegion?.let { json.encodeToString(it) },
    cropLocalPath = cropLocalPath,
    capturedAtEpochMs = capturedAtEpochMs,
    deviceSequenceNum = deviceSequenceNum,
    syncStatus = syncStatus.name,
    cloudRootCause = cloudRootCause,
    cloudSeverityScore = cloudSeverityScore,
)

fun InspectionEntity.toDomain(json: Json): InspectionRecord {
    val parsedDetections = runCatching {
        json.decodeFromString<List<DetectionBox>>(detectionsJson)
    }.getOrDefault(emptyList())

    val parsedCrop = cropRegionJson?.let { raw ->
        runCatching { json.decodeFromString<NormalizedRect>(raw) }.getOrNull()
    }

    return InspectionRecord(
        id = id,
        clientIdempotencyKey = clientIdempotencyKey,
        orgId = orgId,
        deviceId = deviceId,
        modelVersion = modelVersion,
        domainPack = DomainPack.entries.firstOrNull { it.name == domainPack } ?: DomainPack.LOGISTICS,
        routingDecision = RoutingDecision.entries.firstOrNull { it.name == routingDecision }
            ?: RoutingDecision.DISCARDED,
        topConfidence = topConfidence,
        detections = parsedDetections,
        cropRegion = parsedCrop,
        cropLocalPath = cropLocalPath,
        capturedAtEpochMs = capturedAtEpochMs,
        deviceSequenceNum = deviceSequenceNum,
        syncStatus = SyncStatus.entries.firstOrNull { it.name == syncStatus }
            ?: SyncStatus.PENDING_LOCAL,
        cloudRootCause = cloudRootCause,
        cloudSeverityScore = cloudSeverityScore,
    )
}
