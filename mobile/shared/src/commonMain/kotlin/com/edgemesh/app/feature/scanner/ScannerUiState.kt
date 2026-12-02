package com.edgemesh.app.feature.scanner

import com.edgemesh.app.domain.model.DetectionBox
import com.edgemesh.app.domain.model.DomainPack
import com.edgemesh.app.domain.model.HardwareDelegate
import com.edgemesh.app.domain.model.RoutingDecision
import com.edgemesh.app.domain.model.TelemetrySnapshot
import com.edgemesh.app.domain.model.ThermalState
import com.edgemesh.app.domain.router.RoutingResult
import com.edgemesh.app.domain.router.ThrottlePolicy

enum class SimulatedScenario(val shortLabel: String) {
    HIGH_CONFIDENCE("High-Conf ~0.88"),
    AMBIGUOUS("Ambiguous ~0.56"),
    LOW_NOISE("Low Noise ~0.22"),
}

data class CaptureBanner(
    val title: String,
    val subtitle: String,
    val decision: RoutingDecision,
    val idempotencyKey: String,
)

data class ScannerUiState(
    val activePack: DomainPack = DomainPack.LOGISTICS,
    val activeModelVersion: String = "v1.0.0",
    val scenario: SimulatedScenario = SimulatedScenario.HIGH_CONFIDENCE,
    val thermalState: ThermalState = ThermalState.NOMINAL,
    val throttlePolicy: ThrottlePolicy = ThrottlePolicy(
        targetAnalyzerFps = 30,
        preferredDelegateFallback = listOf(
            HardwareDelegate.NPU,
            HardwareDelegate.GPU,
            HardwareDelegate.CPU,
        ),
        emitThrottleWarning = false,
    ),
    val activeDelegate: HardwareDelegate = HardwareDelegate.NPU,
    val isOfflineMode: Boolean = false,
    val forceEscalate: Boolean = false,
    val detections: List<DetectionBox> = emptyList(),
    val routingResult: RoutingResult = RoutingResult(
        decision = RoutingDecision.DISCARDED,
        topConfidence = 0f,
        targetCropRegion = null,
        reason = "Initializing frame loop.",
    ),
    val telemetry: TelemetrySnapshot = TelemetrySnapshot(
        inferenceLatencyMs = 12.4,
        fps = 30f,
        activeDelegate = HardwareDelegate.NPU,
        thermalState = ThermalState.NOMINAL,
        memoryUsageMb = 184,
        batteryPercent = 82,
        timestampEpochMs = 0L,
    ),
    val captureBanner: CaptureBanner? = null,
    val sequenceCounter: Long = 0L,
)
