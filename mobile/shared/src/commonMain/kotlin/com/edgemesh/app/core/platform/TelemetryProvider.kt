package com.edgemesh.app.core.platform

import com.edgemesh.app.domain.model.TelemetrySnapshot
import kotlinx.coroutines.flow.Flow

interface TelemetryProvider {
    fun observeTelemetry(): Flow<TelemetrySnapshot>
}

expect fun createPlatformTelemetryProvider(
    visionEngine: VisionEngine,
): TelemetryProvider
