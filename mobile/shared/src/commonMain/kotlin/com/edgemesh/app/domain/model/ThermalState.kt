package com.edgemesh.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class ThermalState {
    NOMINAL,
    MODERATE,
    SEVERE,
    CRITICAL,
}
