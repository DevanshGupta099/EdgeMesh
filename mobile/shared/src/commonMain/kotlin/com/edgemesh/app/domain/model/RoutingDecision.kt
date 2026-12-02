package com.edgemesh.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class RoutingDecision {
    LOCAL_RESOLVED,
    CLOUD_ESCALATED,
    DISCARDED,
}
