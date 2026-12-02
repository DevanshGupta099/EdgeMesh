package com.edgemesh.app.core.platform

import com.edgemesh.app.domain.model.DetectionBox
import com.edgemesh.app.domain.model.HardwareDelegate
import kotlin.math.ceil
import kotlin.math.roundToInt

object LiteRtDetectionParser {

    fun parseDetections(
        locations: FloatArray,
        classIds: FloatArray,
        scores: FloatArray,
        count: Int,
        labels: List<String>,
        minConfidence: Float = 0.15f,
        rotationDegrees: Int = 0,
    ): List<DetectionBox> {
        val maxItems = minOf(
            count.coerceAtLeast(0),
            locations.size / 4,
            classIds.size,
            scores.size,
        )
        if (maxItems <= 0) return emptyList()

        val results = ArrayList<DetectionBox>(maxItems)
        for (i in 0 until maxItems) {
            val rawScore = scores[i]
            if (!rawScore.isFinite() || rawScore < minConfidence) continue

            val base = i * 4
            val ymin = locations[base]
            val xmin = locations[base + 1]
            val ymax = locations[base + 2]
            val xmax = locations[base + 3]
            if (!ymin.isFinite() || !xmin.isFinite() || !ymax.isFinite() || !xmax.isFinite()) {
                continue
            }

            val (rotLeft, rotTop, rotRight, rotBottom) = rotateNormalizedBox(
                left = xmin.coerceIn(0f, 1f),
                top = ymin.coerceIn(0f, 1f),
                right = xmax.coerceIn(0f, 1f),
                bottom = ymax.coerceIn(0f, 1f),
                rotationDegrees = rotationDegrees,
            )

            val clampedLeft = rotLeft.coerceIn(0f, 1f)
            val clampedTop = rotTop.coerceIn(0f, 1f)
            val clampedRight = rotRight.coerceIn(0f, 1f)
            val clampedBottom = rotBottom.coerceIn(0f, 1f)

            if (clampedRight <= clampedLeft + 0.005f || clampedBottom <= clampedTop + 0.005f) {
                continue
            }

            val rawClass = classIds[i]
            val classId = if (rawClass.isFinite()) rawClass.roundToInt().coerceAtLeast(0) else 0
            val label = labels.getOrNull(classId)
                ?.trim()
                ?.takeIf { it.isNotEmpty() && it != "???" }
                ?: "class_$classId"

            results.add(
                DetectionBox(
                    left = clampedLeft,
                    top = clampedTop,
                    right = clampedRight,
                    bottom = clampedBottom,
                    classId = classId,
                    label = label,
                    confidence = rawScore.coerceIn(0f, 1f),
                ),
            )
        }

        return results.sortedByDescending { it.confidence }
    }

    fun computeBenchmarkStats(
        durationsMs: List<Double>,
        requestedDelegate: HardwareDelegate,
        resolvedDelegate: HardwareDelegate,
        modelSizeBytes: Long,
        warmupIterations: Int,
    ): BenchmarkResult {
        require(durationsMs.isNotEmpty()) { "durationsMs must not be empty" }
        val sorted = durationsMs.sorted()
        val p50 = percentile(sorted, 0.50)
        val p95 = percentile(sorted, 0.95)
        val avgMs = sorted.average()
        val avgFps = if (avgMs > 0.0) 1000.0 / avgMs else 0.0

        return BenchmarkResult(
            requestedDelegate = requestedDelegate,
            resolvedDelegate = resolvedDelegate,
            fallbackOccurred = requestedDelegate != resolvedDelegate,
            p50Ms = p50,
            p95Ms = p95,
            avgFps = avgFps,
            modelSizeBytes = modelSizeBytes,
            iterations = sorted.size,
            warmupIterations = warmupIterations,
            sampleDurationsMs = durationsMs.toList(),
        )
    }

    fun percentile(sortedValues: List<Double>, fraction: Double): Double {
        require(sortedValues.isNotEmpty()) { "sortedValues must not be empty" }
        val clampedFraction = fraction.coerceIn(0.0, 1.0)
        if (sortedValues.size == 1) return sortedValues.first()
        val rank = ceil(clampedFraction * sortedValues.size).toInt()
            .coerceIn(1, sortedValues.size)
        return sortedValues[rank - 1]
    }

    private fun rotateNormalizedBox(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        rotationDegrees: Int,
    ): FloatArray {
        val normalizedRotation = ((rotationDegrees % 360) + 360) % 360
        return when (normalizedRotation) {
            90 -> floatArrayOf(1f - bottom, left, 1f - top, right)
            180 -> floatArrayOf(1f - right, 1f - bottom, 1f - left, 1f - top)
            270 -> floatArrayOf(top, 1f - right, bottom, 1f - left)
            else -> floatArrayOf(left, top, right, bottom)
        }
    }
}
