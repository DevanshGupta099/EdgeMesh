package com.edgemesh.app.core.platform

import com.edgemesh.app.domain.model.TelemetrySnapshot
import com.edgemesh.app.domain.model.ThermalState
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import platform.Foundation.*
import kotlin.time.Duration.Companion.seconds

class IosTelemetryProvider(
    private val visionEngine: VisionEngine,
    private val clock: ClockProvider = createPlatformClock(),
) : TelemetryProvider {
    override fun observeTelemetry(): Flow<TelemetrySnapshot> = flow {
        while (currentCoroutineContext().isActive) {
            val mappedThermal = when (NSProcessInfo.processInfo.thermalState) {
                NSProcessInfoThermalStateNominal -> ThermalState.NOMINAL
                NSProcessInfoThermalStateFair -> ThermalState.MODERATE
                NSProcessInfoThermalStateSerious -> ThermalState.SEVERE
                NSProcessInfoThermalStateCritical -> ThermalState.CRITICAL
                else -> ThermalState.NOMINAL
            }
            emit(
                TelemetrySnapshot(
                    inferenceLatencyMs = visionEngine.lastInferenceDurationMs,
                    fps = visionEngine.rollingFps,
                    activeDelegate = visionEngine.activeDelegate,
                    thermalState = mappedThermal,
                    memoryUsageMb = 0,
                    batteryPercent = -1,
                    timestampEpochMs = clock.nowEpochMillis(),
                ),
            )
            delay(1.seconds)
        }
    }
}

actual fun createPlatformTelemetryProvider(
    visionEngine: VisionEngine,
): TelemetryProvider = IosTelemetryProvider(visionEngine = visionEngine)
