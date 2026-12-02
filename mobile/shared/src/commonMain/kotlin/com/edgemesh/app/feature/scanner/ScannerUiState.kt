package com.edgemesh.app.feature.scanner

import androidx.compose.ui.graphics.ImageBitmap
import com.edgemesh.app.domain.model.DetectionBox
import com.edgemesh.app.domain.model.DomainPack
import com.edgemesh.app.domain.model.HardwareDelegate
import com.edgemesh.app.domain.model.RoutingDecision
import com.edgemesh.app.domain.model.TelemetrySnapshot
import com.edgemesh.app.domain.model.ThermalState
import com.edgemesh.app.domain.router.RoutingResult
import com.edgemesh.app.domain.router.ThrottlePolicy

enum class ScannerMode(val label: String) {
    LIVE("LIVE"),
    SIM("SIM"),
}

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
    val mode: ScannerMode = ScannerMode.LIVE,
    val isLiveModelReady: Boolean = false,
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
    val frameWidth: Int = 0,
    val frameHeight: Int = 0,
    val useFrontCamera: Boolean = false,
    val torchEnabled: Boolean = false,
    val hasFlashUnit: Boolean = false,
    val hasFrontCamera: Boolean = false,
    val inspectedPhotoBitmap: ImageBitmap? = null,
    val isAnalyzingPhoto: Boolean = false,
    val isLabSheetOpen: Boolean = false,
    val routingResult: RoutingResult = RoutingResult(
        decision = RoutingDecision.DISCARDED,
        topConfidence = 0f,
        targetCropRegion = null,
        reason = "Initializing frame loop.",
    ),
    val telemetry: TelemetrySnapshot = TelemetrySnapshot(
        inferenceLatencyMs = 0.0,
        fps = 0f,
        activeDelegate = HardwareDelegate.NPU,
        thermalState = ThermalState.NOMINAL,
        memoryUsageMb = 184,
        batteryPercent = 100,
        timestampEpochMs = 0L,
    ),
    val captureBanner: CaptureBanner? = null,
    val sequenceCounter: Long = 0L,
) {
    val isInspectingPhoto: Boolean
        get() = inspectedPhotoBitmap != null
}
