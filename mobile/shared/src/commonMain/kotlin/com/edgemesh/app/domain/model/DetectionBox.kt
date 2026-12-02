package com.edgemesh.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class DetectionBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val classId: Int,
    val label: String,
    val confidence: Float,
) {
    init {
        require(left in 0f..1f) { "left must be in [0f, 1f], was $left" }
        require(top in 0f..1f) { "top must be in [0f, 1f], was $top" }
        require(right in 0f..1f) { "right must be in [0f, 1f], was $right" }
        require(bottom in 0f..1f) { "bottom must be in [0f, 1f], was $bottom" }
        require(left <= right) { "left ($left) must be <= right ($right)" }
        require(top <= bottom) { "top ($top) must be <= bottom ($bottom)" }
        require(confidence in 0f..1f) { "confidence must be in [0f, 1f], was $confidence" }
    }

    fun toNormalizedRect(): NormalizedRect = NormalizedRect(
        left = left,
        top = top,
        right = right,
        bottom = bottom,
    )

    fun paddedCropRegion(marginRatio: Float = 0.10f): NormalizedRect =
        toNormalizedRect().padded(marginRatio)
}
