package com.edgemesh.app.data.local.sync

import com.edgemesh.app.core.designsystem.formatFixed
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
 * Local sandbox loopback transport simulating a ConnectRPC + VLM escalation ack.
 * Generates label- and confidence-aware diagnostic text so general COCO labels
 * (e.g. "book", "bottle", "person") receive realistic contextual explanations
 * rather than hard-coded domain defect templates.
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

        val primaryBox = record.detections.maxByOrNull { it.confidence }
        val primaryLabel = primaryBox?.label?.trim()?.takeIf { it.isNotEmpty() }
        val confText = formatFixed(record.topConfidence, 2)
        val normalizedLabel = primaryLabel?.lowercase().orEmpty()

        val (rootCause, baseSeverity) = when {
            primaryLabel == null -> when (record.domainPack) {
                DomainPack.LOGISTICS ->
                    "Sandbox VLM reviewed manually escalated parcel frame (no local bounding box detected); flagged for visual manifest check." to 0.42f
                DomainPack.SAFETY ->
                    "Sandbox VLM reviewed manually escalated safety frame (no local bounding box detected); no immediate PPE hazard isolated." to 0.40f
                DomainPack.FACILITY ->
                    "Sandbox VLM reviewed manually escalated facility frame (no local bounding box detected); log visual check for maintenance audit." to 0.41f
            }

            normalizedLabel in LOGISTICS_DEFECT_LABELS ->
                "Cloud VLM verified '$primaryLabel' (conf $confText) with structural crease along load-bearing seam; reroute parcel for manual repacking." to 0.78f

            normalizedLabel in SAFETY_DEFECT_LABELS ->
                "Cloud VLM flagged '$primaryLabel' (conf $confText) near active work zone; enforce PPE latch check before operator clearance." to 0.88f

            normalizedLabel in FACILITY_DEFECT_LABELS ->
                "Cloud VLM detected '$primaryLabel' (conf $confText) around flange/joint surface; schedule ultrasonic inspection." to 0.82f

            else -> when (record.domainPack) {
                DomainPack.LOGISTICS ->
                    "Sandbox VLM identified general object '$primaryLabel' (edge conf $confText) under ${record.domainPack.displayName}; verify parcel contents against manifest rather than automated damage tagging." to 0.46f
                DomainPack.SAFETY ->
                    "Sandbox VLM observed '$primaryLabel' (edge conf $confText) in ${record.domainPack.displayName} frame; confirm surrounding area clearance and PPE compliance." to 0.52f
                DomainPack.FACILITY ->
                    "Sandbox VLM classified '$primaryLabel' (edge conf $confText) in ${record.domainPack.displayName} scan; confirm whether ambient item or equipment component." to 0.48f
            }
        }

        val adjustedSeverity = (baseSeverity + (1f - record.topConfidence) * 0.08f)
            .coerceIn(0.35f, 0.99f)

        return SyncTransportResult(
            cloudRootCause = rootCause,
            cloudSeverityScore = adjustedSeverity,
        )
    }

    private companion object {
        val LOGISTICS_DEFECT_LABELS = setOf(
            "parcel_crush",
            "crushed_corner",
            "label_torn",
            "damaged_box",
        )
        val SAFETY_DEFECT_LABELS = setOf(
            "helmet_missing",
            "vest_occluded",
            "harness_unclipped",
            "ppe_violation",
        )
        val FACILITY_DEFECT_LABELS = setOf(
            "pipe_corrosion",
            "valve_leak",
            "coolant_seepage",
        )
    }
}
