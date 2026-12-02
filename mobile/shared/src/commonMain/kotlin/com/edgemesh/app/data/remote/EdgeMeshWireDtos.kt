package com.edgemesh.app.data.remote

import com.edgemesh.app.domain.model.DetectionBox
import com.edgemesh.app.domain.model.DomainPack
import com.edgemesh.app.domain.model.InspectionRecord
import com.edgemesh.app.domain.model.ModelManifest
import kotlinx.serialization.Serializable

@Serializable
data class PresignedUploadDescriptor(
    val clientIdempotencyKey: String,
    val contentType: String = "image/webp",
    val byteSize: Long,
)

@Serializable
data class RequestPresignedUploadsRequest(
    val orgId: String,
    val deviceId: String,
    val uploads: List<PresignedUploadDescriptor>,
)

@Serializable
data class PresignedUploadTarget(
    val clientIdempotencyKey: String,
    val uploadUrl: String,
    val objectKey: String = "",
)

@Serializable
data class RequestPresignedUploadsResponse(
    val urls: List<PresignedUploadTarget> = emptyList(),
)

@Serializable
data class WireDetectionBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val classId: Int,
    val label: String,
    val confidence: Float,
)

@Serializable
data class WireInspectionItem(
    val id: String,
    val clientIdempotencyKey: String,
    val orgId: String,
    val deviceId: String,
    val modelVersion: String,
    val domainPack: String,
    val routingDecision: String,
    val topConfidence: Float,
    val detections: List<WireDetectionBox>,
    val cropObjectKey: String? = null,
    val capturedAtEpochMs: Long,
    val deviceSequenceNum: Long,
)

@Serializable
data class SyncInspectionBatchRequest(
    val orgId: String,
    val deviceId: String,
    val inspections: List<WireInspectionItem>,
)

@Serializable
data class WireSyncAck(
    val clientIdempotencyKey: String,
    val accepted: Boolean = true,
    val cloudRootCause: String? = null,
    val cloudSeverityScore: Float? = null,
    val errorMessage: String? = null,
)

@Serializable
data class SyncInspectionBatchResponse(
    val results: List<WireSyncAck> = emptyList(),
)

@Serializable
data class CheckModelUpdateRequest(
    val orgId: String,
    val deviceId: String,
    val domainPack: String,
    val currentSemver: String,
    val activeDelegate: String,
)

@Serializable
data class WireModelManifest(
    val id: String,
    val domainPack: String,
    val semver: String,
    val quantizationType: String = "INT8",
    val fileSizeBytes: Long,
    val sha256Hash: String,
    val downloadUrl: String,
    val canaryCohortPercent: Int = 100,
)

@Serializable
data class CheckModelUpdateResponse(
    val updateAvailable: Boolean = false,
    val manifest: WireModelManifest? = null,
)

@Serializable
data class WireTelemetrySample(
    val thermalState: String,
    val activeDelegate: String,
    val rollingFps: Float,
    val inferenceLatencyMs: Float,
    val heapUsedMb: Float,
    val capturedAtEpochMs: Long,
)

@Serializable
data class IngestTelemetryBatchRequest(
    val orgId: String,
    val deviceId: String,
    val samples: List<WireTelemetrySample>,
)

@Serializable
data class IngestTelemetryBatchResponse(
    val ingestedCount: Int = 0,
)

fun DetectionBox.toWire(): WireDetectionBox = WireDetectionBox(
    left = left,
    top = top,
    right = right,
    bottom = bottom,
    classId = classId,
    label = label,
    confidence = confidence,
)

fun InspectionRecord.toWire(cropObjectKey: String? = null): WireInspectionItem = WireInspectionItem(
    id = id,
    clientIdempotencyKey = clientIdempotencyKey,
    orgId = orgId,
    deviceId = deviceId,
    modelVersion = modelVersion,
    domainPack = domainPack.name,
    routingDecision = routingDecision.name,
    topConfidence = topConfidence,
    detections = detections.map { it.toWire() },
    cropObjectKey = cropObjectKey,
    capturedAtEpochMs = capturedAtEpochMs,
    deviceSequenceNum = deviceSequenceNum,
)

fun WireModelManifest.toDomain(): ModelManifest = ModelManifest(
    id = id,
    domainPack = DomainPack.entries.firstOrNull {
        it.name.equals(domainPack, ignoreCase = true)
    } ?: DomainPack.LOGISTICS,
    semver = semver,
    quantizationType = quantizationType,
    fileSizeBytes = fileSizeBytes,
    sha256Hash = sha256Hash.lowercase(),
    downloadUrl = downloadUrl,
    canaryCohortPercent = canaryCohortPercent,
)
