package com.edgemesh.app.domain.router

import com.edgemesh.app.domain.model.DetectionBox
import com.edgemesh.app.domain.model.NormalizedRect
import com.edgemesh.app.domain.model.RoutingDecision
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class HybridConfidenceRouterTest {

    private val router = HybridConfidenceRouter()

    private fun box(
        confidence: Float,
        left: Float = 0.2f,
        top: Float = 0.2f,
        right: Float = 0.6f,
        bottom: Float = 0.6f,
        label: String = "defect",
    ) = DetectionBox(
        left = left,
        top = top,
        right = right,
        bottom = bottom,
        classId = 1,
        label = label,
        confidence = confidence,
    )

    @Test
    fun emptyDetectionsReturnsDiscarded() {
        val result = router.route(emptyList())

        assertEquals(RoutingDecision.DISCARDED, result.decision)
        assertEquals(0f, result.topConfidence)
        assertNull(result.targetCropRegion)
    }

    @Test
    fun highConfidenceBoundary075ReturnsLocalResolvedWithNoCrop() {
        val result = router.route(listOf(box(confidence = 0.75f)))

        assertEquals(RoutingDecision.LOCAL_RESOLVED, result.decision)
        assertEquals(0.75f, result.topConfidence)
        assertNull(result.targetCropRegion)
    }

    @Test
    fun justBelowHighThreshold0749ReturnsCloudEscalated() {
        val result = router.route(
            listOf(box(confidence = 0.749f, left = 0.20f, top = 0.30f, right = 0.40f, bottom = 0.50f)),
        )

        assertEquals(RoutingDecision.CLOUD_ESCALATED, result.decision)
        assertEquals(0.749f, result.topConfidence)
        val crop = assertNotNull(result.targetCropRegion)
        // Width = 0.20 -> pad = 0.02; Height = 0.20 -> pad = 0.02
        assertEquals(0.18f, crop.left, 1e-5f)
        assertEquals(0.28f, crop.top, 1e-5f)
        assertEquals(0.42f, crop.right, 1e-5f)
        assertEquals(0.52f, crop.bottom, 1e-5f)
    }

    @Test
    fun escalationMinBoundary035ReturnsCloudEscalated() {
        val result = router.route(listOf(box(confidence = 0.35f)))

        assertEquals(RoutingDecision.CLOUD_ESCALATED, result.decision)
        assertEquals(0.35f, result.topConfidence)
        assertNotNull(result.targetCropRegion)
    }

    @Test
    fun justBelowEscalationMin0349ReturnsDiscarded() {
        val result = router.route(listOf(box(confidence = 0.349f)))

        assertEquals(RoutingDecision.DISCARDED, result.decision)
        assertEquals(0.349f, result.topConfidence)
        assertNull(result.targetCropRegion)
    }

    @Test
    fun forceEscalateWithEmptyDetectionsUsesFullFrame() {
        val result = router.route(detections = emptyList(), forceEscalate = true)

        assertEquals(RoutingDecision.CLOUD_ESCALATED, result.decision)
        assertEquals(0f, result.topConfidence)
        assertEquals(NormalizedRect.FULL_FRAME, result.targetCropRegion)
    }

    @Test
    fun forceEscalateOverridesHighConfidenceAndComputesPaddedUnion() {
        val detections = listOf(
            box(confidence = 0.95f, left = 0.10f, top = 0.10f, right = 0.30f, bottom = 0.30f),
            box(confidence = 0.20f, left = 0.50f, top = 0.50f, right = 0.70f, bottom = 0.70f),
        )

        val result = router.route(detections = detections, forceEscalate = true)

        assertEquals(RoutingDecision.CLOUD_ESCALATED, result.decision)
        assertEquals(0.95f, result.topConfidence)
        val crop = assertNotNull(result.targetCropRegion)
        // Union [0.10, 0.10, 0.70, 0.70] -> span 0.60 -> 10% pad = 0.06 -> [0.04, 0.04, 0.76, 0.76]
        assertEquals(0.04f, crop.left, 1e-5f)
        assertEquals(0.04f, crop.top, 1e-5f)
        assertEquals(0.76f, crop.right, 1e-5f)
        assertEquals(0.76f, crop.bottom, 1e-5f)
    }

    @Test
    fun paddedUnionClampsToFrameEdgesAndIgnoresSubThresholdNoise() {
        val detections = listOf(
            // Edge boxes inside escalation band [0.35, 0.75)
            box(confidence = 0.55f, left = 0.01f, top = 0.02f, right = 0.21f, bottom = 0.22f),
            box(confidence = 0.60f, left = 0.75f, top = 0.78f, right = 0.99f, bottom = 0.98f),
            // Low-confidence noise that should not widen the escalation crop
            box(confidence = 0.12f, left = 0.00f, top = 0.00f, right = 1.00f, bottom = 1.00f),
        )

        val result = router.route(detections)

        assertEquals(RoutingDecision.CLOUD_ESCALATED, result.decision)
        assertEquals(0.60f, result.topConfidence)
        val crop = assertNotNull(result.targetCropRegion)
        // Union of band boxes = [0.01, 0.02, 0.99, 0.98] -> padded 10% -> clamped to [0.0, 0.0, 1.0, 1.0]
        assertEquals(0f, crop.left, 1e-5f)
        assertEquals(0f, crop.top, 1e-5f)
        assertEquals(1f, crop.right, 1e-5f)
        assertEquals(1f, crop.bottom, 1e-5f)
    }

    @Test
    fun detectionBoxValidationRejectsOutOfBoundsValues() {
        assertFailsWith<IllegalArgumentException> {
            box(confidence = 1.01f)
        }
        assertFailsWith<IllegalArgumentException> {
            box(confidence = 0.5f, left = 0.6f, right = 0.4f)
        }
        assertFailsWith<IllegalArgumentException> {
            box(confidence = 0.5f, top = -0.1f)
        }
    }
}
