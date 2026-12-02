package com.edgemesh.app.domain.router

import com.edgemesh.app.domain.model.NormalizedRect
import com.edgemesh.app.domain.model.RoutingDecision
import kotlinx.serialization.Serializable

@Serializable
data class RoutingResult(
    val decision: RoutingDecision,
    val topConfidence: Float,
    val targetCropRegion: NormalizedRect?,
    val reason: String,
)
