package com.edgemesh.app.core.platform

import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import com.edgemesh.app.domain.model.TelemetrySnapshot
import com.edgemesh.app.domain.model.ThermalState
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive

class AndroidTelemetryProvider(
    private val context: Context,
    private val visionEngine: VisionEngine,
) : TelemetryProvider {

    override fun observeTelemetry(): Flow<TelemetrySnapshot> = flow {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager

        while (currentCoroutineContext().isActive) {
            val thermalState = readThermalState(powerManager)
            val batteryPercent = batteryManager
                ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                ?.takeIf { it in 0..100 }
                ?: 100

            val runtime = Runtime.getRuntime()
            val jvmUsedBytes = (runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L)
            val nativeUsedBytes = Debug.getNativeHeapAllocatedSize().coerceAtLeast(0L)
            val memoryMb = ((jvmUsedBytes + nativeUsedBytes) / (1024L * 1024L))
                .toInt()
                .coerceAtLeast(1)

            emit(
                TelemetrySnapshot(
                    inferenceLatencyMs = visionEngine.lastInferenceDurationMs,
                    fps = visionEngine.rollingFps,
                    activeDelegate = visionEngine.activeDelegate,
                    thermalState = thermalState,
                    memoryUsageMb = memoryMb,
                    batteryPercent = batteryPercent,
                    timestampEpochMs = System.currentTimeMillis(),
                ),
            )
            delay(1_000L)
        }
    }

    private fun readThermalState(powerManager: PowerManager?): ThermalState {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || powerManager == null) {
            return ThermalState.NOMINAL
        }
        return when (powerManager.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE,
            PowerManager.THERMAL_STATUS_LIGHT,
            -> ThermalState.NOMINAL

            PowerManager.THERMAL_STATUS_MODERATE -> ThermalState.MODERATE
            PowerManager.THERMAL_STATUS_SEVERE -> ThermalState.SEVERE
            PowerManager.THERMAL_STATUS_CRITICAL,
            PowerManager.THERMAL_STATUS_EMERGENCY,
            PowerManager.THERMAL_STATUS_SHUTDOWN,
            -> ThermalState.CRITICAL

            else -> ThermalState.NOMINAL
        }
    }
}

actual fun createPlatformTelemetryProvider(
    visionEngine: VisionEngine,
): TelemetryProvider = AndroidTelemetryProvider(
    context = AndroidContextHolder.requireAppContext(),
    visionEngine = visionEngine,
)
