package com.edgemesh.app.data.local.sync

import com.edgemesh.app.data.local.db.SyncOutboxEntity
import com.edgemesh.app.domain.model.DetectionBox
import com.edgemesh.app.domain.model.DomainPack
import com.edgemesh.app.domain.model.InspectionRecord
import com.edgemesh.app.domain.model.RoutingDecision
import com.edgemesh.app.domain.model.SyncStatus
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LoopbackSyncTransportTest {

    private val transport = LoopbackSyncTransport(simulatedNetworkLatencyMs = 0L)

    @Test
    fun generalCocoLabelDoesNotReceiveHardcodedStructuralCreaseDiagnostic() = runBlocking {
        val record = sampleRecord(
            domainPack = DomainPack.LOGISTICS,
            routingDecision = RoutingDecision.CLOUD_ESCALATED,
            detections = listOf(
                DetectionBox(0.2f, 0.2f, 0.6f, 0.7f, 84, "book", 0.58f),
            ),
            topConfidence = 0.58f,
        )

        val result = transport.syncInspection(record, sampleOutbox(record))
        val cause = assertNotNull(result.cloudRootCause)

        assertTrue(cause.contains("book"), "Expected label 'book' in root cause: $cause")
        assertTrue(cause.contains("0.58"), "Expected confidence '0.58' in root cause: $cause")
        assertFalse(
            cause.contains("structural crease along load-bearing seam"),
            "Unexpected parcel damage template on 'book': $cause",
        )
    }

    @Test
    fun domainDefectLabelReceivesDomainSpecificRootCause() = runBlocking {
        val record = sampleRecord(
            domainPack = DomainPack.LOGISTICS,
            routingDecision = RoutingDecision.CLOUD_ESCALATED,
            detections = listOf(
                DetectionBox(0.2f, 0.2f, 0.6f, 0.7f, 1, "parcel_crush", 0.54f),
            ),
            topConfidence = 0.54f,
        )

        val result = transport.syncInspection(record, sampleOutbox(record))
        val cause = assertNotNull(result.cloudRootCause)

        assertTrue(cause.contains("parcel_crush"))
        assertTrue(cause.contains("structural crease along load-bearing seam"))
    }

    @Test
    fun manualEscalationWithoutDetectionsExplainsNoLocalBoxDetected() = runBlocking {
        val record = sampleRecord(
            domainPack = DomainPack.SAFETY,
            routingDecision = RoutingDecision.CLOUD_ESCALATED,
            detections = emptyList(),
            topConfidence = 0f,
        )

        val result = transport.syncInspection(record, sampleOutbox(record))
        val cause = assertNotNull(result.cloudRootCause)
        assertTrue(cause.contains("no local bounding box detected"))
    }

    @Test
    fun localResolvedInspectionReturnsNullCloudDiagnosis() = runBlocking {
        val record = sampleRecord(
            domainPack = DomainPack.FACILITY,
            routingDecision = RoutingDecision.LOCAL_RESOLVED,
            detections = listOf(
                DetectionBox(0.2f, 0.2f, 0.6f, 0.7f, 1, "pipe_corrosion", 0.92f),
            ),
            topConfidence = 0.92f,
        )

        val result = transport.syncInspection(record, sampleOutbox(record))
        assertNull(result.cloudRootCause)
        assertNull(result.cloudSeverityScore)
    }

    private fun sampleRecord(
        domainPack: DomainPack,
        routingDecision: RoutingDecision,
        detections: List<DetectionBox>,
        topConfidence: Float,
    ): InspectionRecord = InspectionRecord(
        id = "insp-loopback-1",
        clientIdempotencyKey = "key-loopback-1",
        orgId = "org-edgemesh-ind",
        deviceId = "em-test-01",
        modelVersion = "v1.0.0",
        domainPack = domainPack,
        routingDecision = routingDecision,
        topConfidence = topConfidence,
        detections = detections,
        cropRegion = null,
        cropLocalPath = null,
        capturedAtEpochMs = 1_796_200_000_000L,
        deviceSequenceNum = 1L,
        syncStatus = SyncStatus.PENDING_ESCALATION,
    )

    private fun sampleOutbox(record: InspectionRecord): SyncOutboxEntity =
        SyncOutboxEntity(
            idempotencyKey = record.clientIdempotencyKey,
            inspectionId = record.id,
            requiresCropUpload = false,
            cropLocalPath = null,
            retryCount = 0,
            nextRetryAtEpochMs = 0L,
            lastError = null,
            createdAtEpochMs = record.capturedAtEpochMs,
        )
}
