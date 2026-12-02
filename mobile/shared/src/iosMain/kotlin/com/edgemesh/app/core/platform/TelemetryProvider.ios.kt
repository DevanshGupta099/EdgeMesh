package com.edgemesh.app.core.platform

import com.edgemesh.app.domain.model.TelemetrySnapshot
import com.edgemesh.app.domain.model.ThermalState
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlin.time.Duration.Companion.seconds

class IosTelemetryProvider(
    private val visionEngine: VisionEngine,
) : TelemetryProvider {
    override fun observeTelemetry(): Flow<TelemetrySnapshot> = flow {
        while (currentCoroutineContext().isActive) {
            emit(
                TelemetrySnapshot(
                    inferenceLatencyMs = visionEngine.lastInferenceDurationMs,
                    fps = visionEngine.rollingFps,
                    activeDelegate = visionEngine.activeDelegate,
                    thermalState = ThermalState.NOMINAL,
                    memoryUsageMb = 128,
                    batteryPercent = 100,
                    timestampEpochMs = 0L,
                ),
            )
            delay(1.seconds)
        }
    }
}

actual fun createPlatformTelemetryProvider(
    visionEngine: VisionEngine,
): TelemetryProvider = IosTelemetryProvider(visionEngine = visionEngine)
