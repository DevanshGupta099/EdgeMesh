package com.edgemesh.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class InspectionRecord(
    val id: String,
    val clientIdempotencyKey: String,
    val orgId: String,
    val deviceId: String,
    val modelVersion: String,
    val domainPack: DomainPack,
    val routingDecision: RoutingDecision,
    val topConfidence: Float,
    val detections: List<DetectionBox>,
    val cropRegion: NormalizedRect? = null,
    val cropLocalPath: String? = null,
    val capturedAtEpochMs: Long,
    val deviceSequenceNum: Long,
    val syncStatus: SyncStatus,
    val cloudRootCause: String? = null,
    val cloudSeverityScore: Float? = null,
)
