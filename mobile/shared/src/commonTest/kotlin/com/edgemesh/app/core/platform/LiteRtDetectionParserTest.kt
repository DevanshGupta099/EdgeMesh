package com.edgemesh.app.core.platform

import com.edgemesh.app.domain.model.HardwareDelegate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LiteRtDetectionParserTest {

    @Test
    fun parsesDetectionsSortedDescendingWithLabelMapping() {
        val locations = floatArrayOf(
            // [ymin, xmin, ymax, xmax]
            0.10f, 0.20f, 0.50f, 0.60f,
            0.30f, 0.40f, 0.80f, 0.90f,
            0.05f, 0.05f, 0.20f, 0.20f,
        )
        val classIds = floatArrayOf(1f, 0f, 2f)
        val scores = floatArrayOf(0.55f, 0.91f, 0.10f)
        val labels = listOf("person", "bicycle", "car")

        val result = LiteRtDetectionParser.parseDetections(
            locations = locations,
            classIds = classIds,
            scores = scores,
            count = 3,
            labels = labels,
            minConfidence = 0.15f,
        )

        assertEquals(2, result.size)
        assertEquals("person", result[0].label)
        assertEquals(0, result[0].classId)
        assertEquals(0.91f, result[0].confidence, 0.0001f)
        assertEquals(0.40f, result[0].left, 0.0001f)
        assertEquals(0.30f, result[0].top, 0.0001f)
        assertEquals(0.90f, result[0].right, 0.0001f)
        assertEquals(0.80f, result[0].bottom, 0.0001f)

        assertEquals("bicycle", result[1].label)
        assertEquals(0.55f, result[1].confidence, 0.0001f)
    }

    @Test
    fun clampsOutOfBoundsBoxesAndFiltersDegenerateOrNan() {
        val locations = floatArrayOf(
            -0.20f, -0.10f, 1.30f, 1.15f, // clamped to [0,0,1,1]
            0.50f, 0.50f, 0.50f, 0.80f,   // zero height -> filtered
            Float.NaN, 0.10f, 0.60f, 0.60f, // NaN -> filtered
        )
        val classIds = floatArrayOf(0f, 1f, 2f)
        val scores = floatArrayOf(0.82f, 0.77f, 0.95f)
        val labels = listOf("bottle", "cup", "bowl")

        val result = LiteRtDetectionParser.parseDetections(
            locations = locations,
            classIds = classIds,
            scores = scores,
            count = 3,
            labels = labels,
        )

        assertEquals(1, result.size)
        val box = result.first()
        assertEquals(0f, box.left, 0.0001f)
        assertEquals(0f, box.top, 0.0001f)
        assertEquals(1f, box.right, 0.0001f)
        assertEquals(1f, box.bottom, 0.0001f)
    }

    @Test
    fun fallsBackToClassIdWhenLabelMissingOrPlaceholder() {
        val locations = floatArrayOf(
            0.10f, 0.10f, 0.40f, 0.40f,
            0.50f, 0.50f, 0.90f, 0.90f,
        )
        val classIds = floatArrayOf(11f, 99f)
        val scores = floatArrayOf(0.60f, 0.50f)
        val labels = MutableList(12) { idx -> if (idx == 11) "???" else "item_$idx" }

        val result = LiteRtDetectionParser.parseDetections(
            locations = locations,
            classIds = classIds,
            scores = scores,
            count = 2,
            labels = labels,
        )

        assertEquals(2, result.size)
        assertEquals("class_11", result[0].label)
        assertEquals("class_99", result[1].label)
    }

    @Test
    fun rotatesBoundingBoxAt90And180Degrees() {
        val locations = floatArrayOf(
            // ymin=0.1, xmin=0.2, ymax=0.3, xmax=0.5 -> (left=0.2, top=0.1, right=0.5, bottom=0.3)
            0.1f, 0.2f, 0.3f, 0.5f,
        )
        val classIds = floatArrayOf(0f)
        val scores = floatArrayOf(0.85f)
        val labels = listOf("crate")

        val rot90 = LiteRtDetectionParser.parseDetections(
            locations = locations,
            classIds = classIds,
            scores = scores,
            count = 1,
            labels = labels,
            rotationDegrees = 90,
        ).first()
        assertEquals(0.7f, rot90.left, 0.0001f)
        assertEquals(0.2f, rot90.top, 0.0001f)
        assertEquals(0.9f, rot90.right, 0.0001f)
        assertEquals(0.5f, rot90.bottom, 0.0001f)

        val rot180 = LiteRtDetectionParser.parseDetections(
            locations = locations,
            classIds = classIds,
            scores = scores,
            count = 1,
            labels = labels,
            rotationDegrees = 180,
        ).first()
        assertEquals(0.5f, rot180.left, 0.0001f)
        assertEquals(0.7f, rot180.top, 0.0001f)
        assertEquals(0.8f, rot180.right, 0.0001f)
        assertEquals(0.9f, rot180.bottom, 0.0001f)
    }

    @Test
    fun computesBenchmarkPercentilesAndFallbackFlag() {
        val durations = (1..20).map { it.toDouble() * 2.0 } // 2.0, 4.0, ..., 40.0 (avg 21.0)
        val stats = LiteRtDetectionParser.computeBenchmarkStats(
            durationsMs = durations,
            requestedDelegate = HardwareDelegate.NPU,
            resolvedDelegate = HardwareDelegate.CPU,
            modelSizeBytes = 4_602_795L,
            warmupIterations = 5,
        )

        assertEquals(20.0, stats.p50Ms, 0.0001)
        assertEquals(38.0, stats.p95Ms, 0.0001)
        assertEquals(1000.0 / 21.0, stats.avgFps, 0.01)
        assertTrue(stats.fallbackOccurred)
        assertEquals(20, stats.iterations)
        assertEquals(5, stats.warmupIterations)
        assertEquals(durations, stats.sampleDurationsMs)

        val directStats = LiteRtDetectionParser.computeBenchmarkStats(
            durationsMs = listOf(10.0),
            requestedDelegate = HardwareDelegate.CPU,
            resolvedDelegate = HardwareDelegate.CPU,
            modelSizeBytes = 4_602_795L,
            warmupIterations = 2,
        )
        assertFalse(directStats.fallbackOccurred)
        assertEquals(10.0, directStats.p50Ms, 0.0001)
        assertEquals(10.0, directStats.p95Ms, 0.0001)
        assertEquals(100.0, directStats.avgFps, 0.01)
    }
}
