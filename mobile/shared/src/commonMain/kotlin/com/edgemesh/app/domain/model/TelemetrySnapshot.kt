package com.edgemesh.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class TelemetrySnapshot(
    val inferenceLatencyMs: Double,
    val fps: Float,
    val activeDelegate: HardwareDelegate,
    val thermalState: ThermalState,
    val memoryUsageMb: Int,
    val batteryPercent: Int,
    val timestampEpochMs: Long,
)
