package com.edgemesh.app.domain.router

import kotlinx.serialization.Serializable

@Serializable
data class RouterConfig(
    val highConfidenceThreshold: Float = 0.75f,
    val escalationMinThreshold: Float = 0.35f,
    val cropPaddingRatio: Float = 0.10f,
) {
    init {
        require(escalationMinThreshold in 0f..1f) {
            "escalationMinThreshold must be in [0f, 1f], was $escalationMinThreshold"
        }
        require(highConfidenceThreshold in escalationMinThreshold..1f) {
            "highConfidenceThreshold ($highConfidenceThreshold) must be in [$escalationMinThreshold, 1f]"
        }
        require(cropPaddingRatio >= 0f) {
            "cropPaddingRatio must be >= 0f, was $cropPaddingRatio"
        }
    }
}
