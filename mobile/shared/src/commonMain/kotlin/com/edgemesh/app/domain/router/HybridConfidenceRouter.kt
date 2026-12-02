package com.edgemesh.app.domain.router

import com.edgemesh.app.domain.model.DetectionBox
import com.edgemesh.app.domain.model.NormalizedRect
import com.edgemesh.app.domain.model.RoutingDecision

class HybridConfidenceRouter(
    private val config: RouterConfig = RouterConfig(),
) {
    fun route(
        detections: List<DetectionBox>,
        forceEscalate: Boolean = false,
    ): RoutingResult {
        val topConfidence = detections.maxOfOrNull { it.confidence } ?: 0f

        if (forceEscalate) {
            val cropRegion = if (detections.isEmpty()) {
                NormalizedRect.FULL_FRAME
            } else {
                NormalizedRect
                    .unionOf(detections.map { it.toNormalizedRect() })
                    .padded(config.cropPaddingRatio)
            }
            return RoutingResult(
                decision = RoutingDecision.CLOUD_ESCALATED,
                topConfidence = topConfidence,
                targetCropRegion = cropRegion,
                reason = "Operator forced cloud escalation.",
            )
        }

        if (detections.isEmpty()) {
            return RoutingResult(
                decision = RoutingDecision.DISCARDED,
                topConfidence = 0f,
                targetCropRegion = null,
                reason = "No detections produced on frame.",
            )
        }

        return when {
            topConfidence >= config.highConfidenceThreshold -> RoutingResult(
                decision = RoutingDecision.LOCAL_RESOLVED,
                topConfidence = topConfidence,
                targetCropRegion = null,
                reason = "Top confidence $topConfidence meets local threshold ${config.highConfidenceThreshold}.",
            )

            topConfidence >= config.escalationMinThreshold -> {
                val bandDetections = detections.filter {
                    it.confidence >= config.escalationMinThreshold
                }
                val paddedUnion = NormalizedRect
                    .unionOf(bandDetections.map { it.toNormalizedRect() })
                    .padded(config.cropPaddingRatio)
                RoutingResult(
                    decision = RoutingDecision.CLOUD_ESCALATED,
                    topConfidence = topConfidence,
                    targetCropRegion = paddedUnion,
                    reason = "Top confidence $topConfidence falls in escalation band " +
                        "[${config.escalationMinThreshold}, ${config.highConfidenceThreshold}).",
                )
            }

            else -> RoutingResult(
                decision = RoutingDecision.DISCARDED,
                topConfidence = topConfidence,
                targetCropRegion = null,
                reason = "Top confidence $topConfidence is below escalation minimum ${config.escalationMinThreshold}.",
            )
        }
    }
}
