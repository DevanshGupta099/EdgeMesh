package com.edgemesh.app.feature.scanner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.edgemesh.app.core.platform.ClockProvider
import com.edgemesh.app.core.platform.LocalFileStorage
import com.edgemesh.app.core.platform.SyncScheduler
import com.edgemesh.app.core.platform.createPlatformClock
import com.edgemesh.app.data.local.InspectionRepository
import com.edgemesh.app.domain.model.DetectionBox
import com.edgemesh.app.domain.model.DomainPack
import com.edgemesh.app.domain.model.HardwareDelegate
import com.edgemesh.app.domain.model.InspectionRecord
import com.edgemesh.app.domain.model.RoutingDecision
import com.edgemesh.app.domain.model.SyncStatus
import com.edgemesh.app.domain.model.TelemetrySnapshot
import com.edgemesh.app.domain.model.ThermalState
import com.edgemesh.app.domain.router.HybridConfidenceRouter
import com.edgemesh.app.domain.router.ThermalGovernor
import com.edgemesh.app.domain.router.UuidV7Generator
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

class ScannerViewModel(
    private val repository: InspectionRepository,
    private val fileStorage: LocalFileStorage? = null,
    private val syncScheduler: SyncScheduler? = null,
    private val router: HybridConfidenceRouter = HybridConfidenceRouter(),
    private val thermalGovernor: ThermalGovernor = ThermalGovernor(),
    private val clock: ClockProvider = createPlatformClock(),
    private val uuidGenerator: UuidV7Generator = UuidV7Generator(clock = clock),
    autoStartLoop: Boolean = true,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ScannerUiState())
    val uiState: StateFlow<ScannerUiState> = _uiState.asStateFlow()

    private var frameTick = 0
    private var bannerDismissJob: Job? = null

    init {
        val initialPolicy = thermalGovernor.policyFor(ThermalState.NOMINAL)
        val initialDetections = buildSimulatedDetections(
            pack = DomainPack.LOGISTICS,
            scenario = SimulatedScenario.HIGH_CONFIDENCE,
            tick = 0,
        )
        val initialRouting = router.route(initialDetections, forceEscalate = false)
        _uiState.update {
            it.copy(
                throttlePolicy = initialPolicy,
                activeDelegate = initialPolicy.preferredDelegateFallback.first(),
                detections = initialDetections,
                routingResult = initialRouting,
                telemetry = buildTelemetry(
                    thermalState = ThermalState.NOMINAL,
                    delegate = initialPolicy.preferredDelegateFallback.first(),
                    targetFps = initialPolicy.targetAnalyzerFps,
                    tick = 0,
                ),
            )
        }

        viewModelScope.launch {
            val nextSequence = repository.getNextSequenceNumber()
            _uiState.update { state ->
                val persistedMax = (nextSequence - 1L).coerceAtLeast(0L)
                state.copy(sequenceCounter = maxOf(state.sequenceCounter, persistedMax))
            }
        }

        viewModelScope.launch {
            repository.observeActiveModel().collect { manifest ->
                _uiState.update { state ->
                    val updatedDetections = buildSimulatedDetections(
                        pack = manifest.domainPack,
                        scenario = state.scenario,
                        tick = frameTick,
                    )
                    state.copy(
                        activePack = manifest.domainPack,
                        activeModelVersion = manifest.semver,
                        detections = updatedDetections,
                        routingResult = router.route(updatedDetections, state.forceEscalate),
                    )
                }
            }
        }

        if (autoStartLoop) {
            viewModelScope.launch {
                while (isActive) {
                    delay(700.milliseconds)
                    stepSimulatedFrame()
                }
            }
        }
    }

    fun selectDomainPack(pack: DomainPack) {
        viewModelScope.launch {
            repository.setActivePack(pack)
        }
    }

    fun selectScenario(scenario: SimulatedScenario) {
        _uiState.update { state ->
            val detections = buildSimulatedDetections(state.activePack, scenario, frameTick)
            val routing = router.route(detections, forceEscalate = state.forceEscalate)
            state.copy(
                scenario = scenario,
                detections = detections,
                routingResult = routing,
            )
        }
    }

    fun cycleThermalState() {
        _uiState.update { state ->
            val states = ThermalState.entries
            val nextState = states[(states.indexOf(state.thermalState) + 1) % states.size]
            val policy = thermalGovernor.policyFor(nextState)
            val delegate = policy.preferredDelegateFallback.first()
            state.copy(
                thermalState = nextState,
                throttlePolicy = policy,
                activeDelegate = delegate,
                telemetry = buildTelemetry(
                    thermalState = nextState,
                    delegate = delegate,
                    targetFps = policy.targetAnalyzerFps,
                    tick = frameTick,
                ),
            )
        }
    }

    fun toggleOfflineMode() {
        _uiState.update { it.copy(isOfflineMode = !it.isOfflineMode) }
    }

    fun toggleForceEscalate() {
        _uiState.update { state ->
            val nextForce = !state.forceEscalate
            state.copy(
                forceEscalate = nextForce,
                routingResult = router.route(state.detections, forceEscalate = nextForce),
            )
        }
    }

    fun dismissBanner() {
        bannerDismissJob?.cancel()
        _uiState.update { it.copy(captureBanner = null) }
    }

    fun captureInspection() {
        val current = _uiState.value
        val routing = router.route(current.detections, forceEscalate = current.forceEscalate)
        val idempotencyKey = uuidGenerator.generate()
        val nextSequence = current.sequenceCounter + 1L
        val nowMs = clock.nowEpochMillis()

        val syncStatus = when (routing.decision) {
            RoutingDecision.CLOUD_ESCALATED -> SyncStatus.PENDING_ESCALATION
            RoutingDecision.LOCAL_RESOLVED -> {
                if (current.isOfflineMode) SyncStatus.PENDING_LOCAL else SyncStatus.SYNCED
            }
            RoutingDecision.DISCARDED -> {
                if (current.isOfflineMode) SyncStatus.PENDING_LOCAL else SyncStatus.SYNCED
            }
        }

        val record = InspectionRecord(
            id = "insp-${nextSequence.toString().padStart(3, '0')}",
            clientIdempotencyKey = idempotencyKey,
            orgId = "org-edgemesh-ind",
            deviceId = "edge-handheld-04",
            modelVersion = current.activeModelVersion,
            domainPack = current.activePack,
            routingDecision = routing.decision,
            topConfidence = routing.topConfidence,
            detections = current.detections,
            cropRegion = routing.targetCropRegion,
            cropLocalPath = routing.targetCropRegion?.let { "crops/$idempotencyKey.jpg" },
            capturedAtEpochMs = nowMs,
            deviceSequenceNum = nextSequence,
            syncStatus = syncStatus,
            cloudRootCause = null,
            cloudSeverityScore = null,
        )

        viewModelScope.launch {
            val resolvedCropPath = if (routing.targetCropRegion != null && fileStorage != null) {
                val roiBytes = buildSimulatedCropPayload(
                    idempotencyKey = idempotencyKey,
                    pack = current.activePack,
                    confidence = routing.topConfidence,
                    crop = routing.targetCropRegion,
                )
                fileStorage.saveCropBytes("$idempotencyKey.jpg", roiBytes)
            } else {
                record.cropLocalPath
            }
            repository.saveInspection(record.copy(cropLocalPath = resolvedCropPath))
            if (!current.isOfflineMode && syncStatus != SyncStatus.SYNCED) {
                syncScheduler?.enqueueImmediateSync()
            }
        }

        val (title, subtitle) = when (routing.decision) {
            RoutingDecision.LOCAL_RESOLVED ->
                "LOCAL_RESOLVED • ₹0 Cloud" to "Resolved on-device (${current.activeDelegate.name}) • Seq #$nextSequence"
            RoutingDecision.CLOUD_ESCALATED ->
                "QUEUED FOR CLOUD ESCALATION • ROI Cropped" to if (current.isOfflineMode) {
                    "Buffered offline in outbox • Seq #$nextSequence"
                } else {
                    "ROI crop queued for upload • Seq #$nextSequence"
                }
            RoutingDecision.DISCARDED ->
                "DISCARDED • Below Threshold" to "No cloud cost incurred • Seq #$nextSequence"
        }

        _uiState.update {
            it.copy(
                sequenceCounter = nextSequence,
                routingResult = routing,
                captureBanner = CaptureBanner(
                    title = title,
                    subtitle = subtitle,
                    decision = routing.decision,
                    idempotencyKey = idempotencyKey,
                ),
            )
        }

        bannerDismissJob?.cancel()
        bannerDismissJob = viewModelScope.launch {
            delay(3600L)
            _uiState.update { it.copy(captureBanner = null) }
        }
    }

    private fun stepSimulatedFrame() {
        frameTick += 1
        _uiState.update { state ->
            val detections = buildSimulatedDetections(state.activePack, state.scenario, frameTick)
            val routing = router.route(detections, forceEscalate = state.forceEscalate)
            state.copy(
                detections = detections,
                routingResult = routing,
                telemetry = buildTelemetry(
                    thermalState = state.thermalState,
                    delegate = state.activeDelegate,
                    targetFps = state.throttlePolicy.targetAnalyzerFps,
                    tick = frameTick,
                ),
            )
        }
    }

    private fun buildTelemetry(
        thermalState: ThermalState,
        delegate: HardwareDelegate,
        targetFps: Int,
        tick: Int,
    ): TelemetrySnapshot {
        val baseLatency = when (delegate) {
            HardwareDelegate.NPU -> 11.8
            HardwareDelegate.GPU -> 19.4
            HardwareDelegate.CPU -> 44.2
        }
        val jitter = ((tick % 5) - 2) * 0.6
        val fpsJitter = if (tick % 3 == 0) 0f else -0.4f
        return TelemetrySnapshot(
            inferenceLatencyMs = (baseLatency + jitter).coerceAtLeast(4.0),
            fps = (targetFps.toFloat() + fpsJitter).coerceAtLeast(1f),
            activeDelegate = delegate,
            thermalState = thermalState,
            memoryUsageMb = 182 + (tick % 7) * 2,
            batteryPercent = 82,
            timestampEpochMs = clock.nowEpochMillis(),
        )
    }

    private fun buildSimulatedDetections(
        pack: DomainPack,
        scenario: SimulatedScenario,
        tick: Int,
    ): List<DetectionBox> {
        val dx = when (tick % 4) {
            0 -> 0.00f
            1 -> 0.012f
            2 -> 0.004f
            else -> -0.010f
        }
        val dy = when (tick % 4) {
            0 -> 0.00f
            1 -> -0.008f
            2 -> 0.010f
            else -> 0.003f
        }

        val primaryLabel = when (pack) {
            DomainPack.LOGISTICS -> "parcel_crush"
            DomainPack.SAFETY -> "helmet_missing"
            DomainPack.FACILITY -> "pipe_corrosion"
        }
        val secondaryLabel = when (pack) {
            DomainPack.LOGISTICS -> "label_torn"
            DomainPack.SAFETY -> "vest_occluded"
            DomainPack.FACILITY -> "valve_leak"
        }

        return when (scenario) {
            SimulatedScenario.HIGH_CONFIDENCE -> listOf(
                DetectionBox(
                    left = (0.18f + dx).coerceIn(0f, 0.9f),
                    top = (0.22f + dy).coerceIn(0f, 0.9f),
                    right = (0.72f + dx).coerceIn(0.1f, 1f),
                    bottom = (0.62f + dy).coerceIn(0.1f, 1f),
                    classId = 0,
                    label = primaryLabel,
                    confidence = (0.88f + (tick % 3 - 1) * 0.015f).coerceIn(0.76f, 0.96f),
                ),
            )

            SimulatedScenario.AMBIGUOUS -> listOf(
                DetectionBox(
                    left = (0.16f + dx).coerceIn(0f, 0.85f),
                    top = (0.20f + dy).coerceIn(0f, 0.85f),
                    right = (0.50f + dx).coerceIn(0.2f, 0.95f),
                    bottom = (0.52f + dy).coerceIn(0.2f, 0.95f),
                    classId = 1,
                    label = primaryLabel,
                    confidence = (0.56f + (tick % 3 - 1) * 0.02f).coerceIn(0.45f, 0.68f),
                ),
                DetectionBox(
                    left = (0.46f - dx).coerceIn(0f, 0.85f),
                    top = (0.40f - dy).coerceIn(0f, 0.85f),
                    right = (0.80f - dx).coerceIn(0.2f, 0.98f),
                    bottom = (0.68f - dy).coerceIn(0.2f, 0.98f),
                    classId = 2,
                    label = secondaryLabel,
                    confidence = (0.44f + (tick % 2) * 0.03f).coerceIn(0.38f, 0.54f),
                ),
                DetectionBox(
                    left = 0.06f,
                    top = 0.72f,
                    right = 0.24f,
                    bottom = 0.86f,
                    classId = 9,
                    label = "glare_noise",
                    confidence = 0.19f,
                ),
            )

            SimulatedScenario.LOW_NOISE -> listOf(
                DetectionBox(
                    left = (0.30f + dx).coerceIn(0f, 0.85f),
                    top = (0.34f + dy).coerceIn(0f, 0.85f),
                    right = (0.60f + dx).coerceIn(0.2f, 0.98f),
                    bottom = (0.56f + dy).coerceIn(0.2f, 0.98f),
                    classId = 9,
                    label = "surface_shadow",
                    confidence = (0.22f + (tick % 3 - 1) * 0.02f).coerceIn(0.12f, 0.31f),
                ),
            )
        }
    }

    private fun buildSimulatedCropPayload(
        idempotencyKey: String,
        pack: DomainPack,
        confidence: Float,
        crop: com.edgemesh.app.domain.model.NormalizedRect,
    ): ByteArray = (
        "EDGEMESH_ROI_CROP|key=$idempotencyKey|pack=${pack.name}|conf=$confidence|" +
            "rect=${crop.left},${crop.top},${crop.right},${crop.bottom}"
        ).encodeToByteArray()
}
