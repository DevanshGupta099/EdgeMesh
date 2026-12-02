package com.edgemesh.app.data.local.sync

import com.edgemesh.app.data.local.db.SyncOutboxEntity
import com.edgemesh.app.domain.model.DomainPack
import com.edgemesh.app.domain.model.InspectionRecord
import com.edgemesh.app.domain.model.RoutingDecision
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

data class SyncTransportResult(
    val cloudRootCause: String?,
    val cloudSeverityScore: Float?,
)

interface SyncTransport {
    suspend fun syncInspection(
        record: InspectionRecord,
        outboxItem: SyncOutboxEntity,
    ): SyncTransportResult
}

/**
 * Phase 1 local loopback transport simulating a ConnectRPC + VLM escalation ack.
 * Replaced in Phase 2 by the live Ktor/ConnectRPC client against the Go backend.
 */
class LoopbackSyncTransport(
    private val simulatedNetworkLatencyMs: Long = 400L,
) : SyncTransport {

    override suspend fun syncInspection(
        record: InspectionRecord,
        outboxItem: SyncOutboxEntity,
    ): SyncTransportResult {
        if (simulatedNetworkLatencyMs > 0L) {
            delay(simulatedNetworkLatencyMs.milliseconds)
        }

        if (record.routingDecision != RoutingDecision.CLOUD_ESCALATED) {
            return SyncTransportResult(
                cloudRootCause = null,
                cloudSeverityScore = null,
            )
        }

        val primaryLabel = record.detections.firstOrNull()?.label ?: "anomalous_roi"
        val (rootCause, baseSeverity) = when (record.domainPack) {
            DomainPack.LOGISTICS ->
                "Cloud VLM verified '$primaryLabel' with structural crease along load-bearing seam; reroute parcel for manual repacking." to 0.78f
            DomainPack.SAFETY ->
                "Cloud VLM flagged '$primaryLabel' near active crane zone; enforce PPE latch check before operator clearance." to 0.88f
            DomainPack.FACILITY ->
                "Cloud VLM detected '$primaryLabel' with surface oxidation around flange gasket; schedule ultrasonic inspection." to 0.82f
        }

        val adjustedSeverity = (baseSeverity + (1f - record.topConfidence) * 0.1f)
            .coerceIn(0.45f, 0.99f)

        return SyncTransportResult(
            cloudRootCause = rootCause,
            cloudSeverityScore = adjustedSeverity,
        )
    }
}
