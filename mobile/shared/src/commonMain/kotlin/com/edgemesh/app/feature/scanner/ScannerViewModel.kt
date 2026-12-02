package com.edgemesh.app.feature.scanner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.edgemesh.app.core.platform.ClockProvider
import com.edgemesh.app.core.platform.FrameCropper
import com.edgemesh.app.core.platform.LocalFileStorage
import com.edgemesh.app.core.platform.SyncScheduler
import com.edgemesh.app.core.platform.TelemetryProvider
import com.edgemesh.app.core.platform.VisionEngine
import com.edgemesh.app.core.platform.createPlatformClock
import com.edgemesh.app.core.platform.decodeImageBitmap
import com.edgemesh.app.data.local.BundledModelCatalog
import com.edgemesh.app.data.local.InspectionRepository
import com.edgemesh.app.data.local.prefs.AppPreferences
import com.edgemesh.app.data.local.prefs.AppPreferencesSnapshot
import com.edgemesh.app.domain.model.DetectionBox
import com.edgemesh.app.domain.model.DomainPack
import com.edgemesh.app.domain.model.HardwareDelegate
import com.edgemesh.app.domain.model.InspectionRecord
import com.edgemesh.app.domain.model.ModelManifest
import com.edgemesh.app.domain.model.NormalizedRect
import com.edgemesh.app.domain.model.RoutingDecision
import com.edgemesh.app.domain.model.SyncStatus
import com.edgemesh.app.domain.model.TelemetrySnapshot
import com.edgemesh.app.domain.model.ThermalState
import com.edgemesh.app.domain.router.HybridConfidenceRouter
import com.edgemesh.app.domain.router.ThermalGovernor
import com.edgemesh.app.domain.router.ThrottlePolicy
import com.edgemesh.app.domain.router.UuidV7Generator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.milliseconds

class ScannerViewModel(
    private val repository: InspectionRepository,
    private val fileStorage: LocalFileStorage? = null,
    private val syncScheduler: SyncScheduler? = null,
    val visionEngine: VisionEngine? = null,
    private val frameCropper: FrameCropper? = null,
    private val telemetryProvider: TelemetryProvider? = null,
    private val appPreferences: AppPreferences? = null,
    private val resolveModelPath: (ModelManifest) -> String = {
        it.localFilePath ?: BundledModelCatalog.DEFAULT_BUNDLED_ASSET_URI
    },
    private val router: HybridConfidenceRouter = HybridConfidenceRouter(),
    private val thermalGovernor: ThermalGovernor = ThermalGovernor(),
    private val clock: ClockProvider = createPlatformClock(),
    private val uuidGenerator: UuidV7Generator = UuidV7Generator(clock = clock),
    autoStartLoop: Boolean = true,
) : ViewModel() {

    private class CapturedLiveFrame(
        val bytes: ByteArray,
        val width: Int,
        val height: Int,
    )

    private val initialMode = if (visionEngine != null && visionEngine.isLiveCaptureSupported) {
        ScannerMode.LIVE
    } else {
        ScannerMode.SIM
    }
    private val _uiState = MutableStateFlow(ScannerUiState(mode = initialMode))
    val uiState: StateFlow<ScannerUiState> = _uiState.asStateFlow()

    private var frameTick = 0
    private var bannerDismissJob: Job? = null
    private var latestActiveManifest: ModelManifest? = null
    private var preferredDelegatePreference: HardwareDelegate =
        appPreferences?.snapshot()?.preferredDelegate ?: HardwareDelegate.NPU

    @Volatile
    private var latestLiveFrame: CapturedLiveFrame? = null

    init {
        val initialPolicy = thermalGovernor.policyFor(ThermalState.NOMINAL)
        val initialDetections = if (initialMode == ScannerMode.SIM) {
            buildSimulatedDetections(
                pack = DomainPack.LOGISTICS,
                scenario = SimulatedScenario.HIGH_CONFIDENCE,
                tick = 0,
            )
        } else {
            emptyList()
        }
        val initialRouting = router.route(initialDetections, forceEscalate = false)
        _uiState.update {
            it.copy(
                throttlePolicy = initialPolicy,
                activeDelegate = visionEngine?.activeDelegate ?: initialPolicy.preferredDelegateFallback.first(),
                detections = initialDetections,
                routingResult = initialRouting,
                telemetry = if (initialMode == ScannerMode.SIM) {
                    buildSimulatedTelemetry(
                        thermalState = ThermalState.NOMINAL,
                        delegate = initialPolicy.preferredDelegateFallback.first(),
                        targetFps = initialPolicy.targetAnalyzerFps,
                        tick = 0,
                    )
                } else {
                    it.telemetry.copy(
                        activeDelegate = visionEngine?.activeDelegate ?: HardwareDelegate.CPU,
                        thermalState = ThermalState.NOMINAL,
                    )
                },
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
                latestActiveManifest = manifest
                _uiState.update { state ->
                    if (state.mode == ScannerMode.SIM && !state.isInspectingPhoto) {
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
                    } else {
                        state.copy(
                            activePack = manifest.domainPack,
                            activeModelVersion = manifest.semver,
                        )
                    }
                }
                if (visionEngine != null) {
                    loadEngineForManifest(
                        manifest,
                        effectiveDelegateChain(
                            _uiState.value.throttlePolicy,
                            preferredDelegatePreference,
                        ),
                    )
                }
            }
        }

        if (appPreferences != null) {
            viewModelScope.launch {
                appPreferences.state
                    .map { it.preferredDelegate }
                    .distinctUntilChanged()
                    .collect { preferred ->
                        preferredDelegatePreference = preferred
                        val manifest = latestActiveManifest
                        if (visionEngine != null && manifest != null) {
                            loadEngineForManifest(
                                manifest,
                                effectiveDelegateChain(_uiState.value.throttlePolicy, preferred),
                            )
                        }
                    }
            }
        }

        if (telemetryProvider != null) {
            viewModelScope.launch {
                telemetryProvider.observeTelemetry().collect { snapshot ->
                    val currentState = _uiState.value
                    if (currentState.mode != ScannerMode.LIVE || currentState.isInspectingPhoto) return@collect

                    val newPolicy = thermalGovernor.policyFor(snapshot.thermalState)
                    val fallbackChanged =
                        currentState.throttlePolicy.preferredDelegateFallback != newPolicy.preferredDelegateFallback

                    _uiState.update { state ->
                        if (state.mode != ScannerMode.LIVE || state.isInspectingPhoto) return@update state
                        state.copy(
                            thermalState = snapshot.thermalState,
                            throttlePolicy = newPolicy,
                            activeDelegate = snapshot.activeDelegate,
                            isLiveModelReady = visionEngine?.isModelLoaded == true,
                            telemetry = snapshot,
                        )
                    }

                    if (fallbackChanged && visionEngine != null) {
                        latestActiveManifest?.let { manifest ->
                            loadEngineForManifest(
                                manifest,
                                effectiveDelegateChain(newPolicy, preferredDelegatePreference),
                            )
                        }
                    }
                }
            }
        }

        if (autoStartLoop) {
            viewModelScope.launch {
                while (isActive) {
                    delay(700.milliseconds)
                    val cur = _uiState.value
                    if (cur.mode == ScannerMode.SIM && !cur.isInspectingPhoto) {
                        stepSimulatedFrame()
                    }
                }
            }
        }
    }

    private fun effectiveDelegateChain(
        policy: ThrottlePolicy,
        preferred: HardwareDelegate,
    ): List<HardwareDelegate> {
        if (preferred !in policy.preferredDelegateFallback) {
            return policy.preferredDelegateFallback
        }
        return buildList {
            add(preferred)
            policy.preferredDelegateFallback.forEach { candidate ->
                if (candidate != preferred) add(candidate)
            }
        }
    }

    private suspend fun loadEngineForManifest(
        manifest: ModelManifest,
        preferredDelegates: List<HardwareDelegate>,
    ) {
        val engine = visionEngine ?: return
        runCatching {
            engine.loadModel(
                manifest = manifest,
                modelPath = resolveModelPath(manifest),
                preferredDelegates = preferredDelegates,
            )
        }.onSuccess {
            _uiState.update { state ->
                state.copy(
                    isLiveModelReady = engine.isModelLoaded,
                    activeDelegate = engine.activeDelegate,
                )
            }
        }
    }

    fun setScannerMode(mode: ScannerMode) {
        if (mode == ScannerMode.LIVE && visionEngine == null) return
        if (_uiState.value.mode == mode && !_uiState.value.isInspectingPhoto) return

        if (mode == ScannerMode.LIVE) {
            latestLiveFrame = null
            _uiState.update { state ->
                val emptyRouting = router.route(emptyList(), forceEscalate = state.forceEscalate)
                state.copy(
                    mode = ScannerMode.LIVE,
                    inspectedPhotoBitmap = null,
                    frameWidth = 0,
                    frameHeight = 0,
                    isLiveModelReady = visionEngine?.isModelLoaded == true,
                    activeDelegate = visionEngine?.activeDelegate ?: state.activeDelegate,
                    detections = emptyList(),
                    routingResult = emptyRouting,
                )
            }
            latestActiveManifest?.let { manifest ->
                viewModelScope.launch {
                    loadEngineForManifest(
                        manifest,
                        effectiveDelegateChain(_uiState.value.throttlePolicy, preferredDelegatePreference),
                    )
                }
            }
        } else {
            latestLiveFrame = null
            _uiState.update { state ->
                val policy = thermalGovernor.policyFor(state.thermalState)
                val delegate = policy.preferredDelegateFallback.first()
                val detections = buildSimulatedDetections(state.activePack, state.scenario, frameTick)
                state.copy(
                    mode = ScannerMode.SIM,
                    inspectedPhotoBitmap = null,
                    frameWidth = 0,
                    frameHeight = 0,
                    torchEnabled = false,
                    throttlePolicy = policy,
                    activeDelegate = delegate,
                    detections = detections,
                    routingResult = router.route(detections, forceEscalate = state.forceEscalate),
                    telemetry = buildSimulatedTelemetry(
                        thermalState = state.thermalState,
                        delegate = delegate,
                        targetFps = policy.targetAnalyzerFps,
                        tick = frameTick,
                    ),
                )
            }
        }
    }

    fun onLiveFrameAnalyzed(
        detections: List<DetectionBox>,
        inferenceMs: Double,
        activeDelegate: HardwareDelegate,
        uprightRgbaBytes: ByteArray,
        frameWidth: Int,
        frameHeight: Int,
    ) {
        val current = _uiState.value
        if (current.mode != ScannerMode.LIVE || current.isInspectingPhoto) return
        latestLiveFrame = CapturedLiveFrame(
            bytes = uprightRgbaBytes,
            width = frameWidth,
            height = frameHeight,
        )
        _uiState.update { state ->
            if (state.mode != ScannerMode.LIVE || state.isInspectingPhoto) return@update state
            val routing = router.route(detections, forceEscalate = state.forceEscalate)
            val engineFps = visionEngine?.rollingFps?.takeIf { it > 0f } ?: state.telemetry.fps
            state.copy(
                isLiveModelReady = true,
                activeDelegate = activeDelegate,
                detections = detections,
                frameWidth = frameWidth,
                frameHeight = frameHeight,
                routingResult = routing,
                telemetry = state.telemetry.copy(
                    inferenceLatencyMs = inferenceMs,
                    fps = engineFps,
                    activeDelegate = activeDelegate,
                    timestampEpochMs = clock.nowEpochMillis(),
                ),
            )
        }
    }

    fun inspectPhoto(photoBytes: ByteArray) {
        val engine = visionEngine ?: return
        if (photoBytes.isEmpty() || _uiState.value.isAnalyzingPhoto) return

        _uiState.update { it.copy(isAnalyzingPhoto = true, torchEnabled = false) }
        viewModelScope.launch {
            try {
                val bitmap = withContext(Dispatchers.Default) {
                    decodeImageBitmap(photoBytes)
                }
                if (bitmap == null) {
                    _uiState.update { it.copy(isAnalyzingPhoto = false) }
                    return@launch
                }

                if (!engine.isModelLoaded) {
                    val manifest = latestActiveManifest
                        ?: BundledModelCatalog.fallbackManifestFor(_uiState.value.activePack)
                    loadEngineForManifest(
                        manifest,
                        effectiveDelegateChain(_uiState.value.throttlePolicy, preferredDelegatePreference),
                    )
                }

                val result = engine.analyzeFrameTimed(
                    frameBytes = photoBytes,
                    width = bitmap.width,
                    height = bitmap.height,
                    rotationDegrees = 0,
                )

                latestLiveFrame = CapturedLiveFrame(
                    bytes = photoBytes,
                    width = bitmap.width,
                    height = bitmap.height,
                )

                _uiState.update { state ->
                    val routing = router.route(result.detections, forceEscalate = state.forceEscalate)
                    state.copy(
                        inspectedPhotoBitmap = bitmap,
                        frameWidth = bitmap.width,
                        frameHeight = bitmap.height,
                        detections = result.detections,
                        routingResult = routing,
                        isLiveModelReady = engine.isModelLoaded,
                        activeDelegate = result.activeDelegate,
                        isAnalyzingPhoto = false,
                        telemetry = state.telemetry.copy(
                            inferenceLatencyMs = result.inferenceDurationMs,
                            activeDelegate = result.activeDelegate,
                            timestampEpochMs = clock.nowEpochMillis(),
                        ),
                    )
                }
            } catch (_: Throwable) {
                _uiState.update { it.copy(isAnalyzingPhoto = false) }
            }
        }
    }

    fun exitPhotoInspect() {
        latestLiveFrame = null
        _uiState.update { state ->
            val detections = if (state.mode == ScannerMode.SIM) {
                buildSimulatedDetections(state.activePack, state.scenario, frameTick)
            } else {
                emptyList()
            }
            state.copy(
                inspectedPhotoBitmap = null,
                frameWidth = 0,
                frameHeight = 0,
                detections = detections,
                routingResult = router.route(detections, forceEscalate = state.forceEscalate),
            )
        }
    }

    fun toggleTorch() {
        _uiState.update { state ->
            if (!state.hasFlashUnit || state.useFrontCamera || state.mode != ScannerMode.LIVE) {
                state
            } else {
                state.copy(torchEnabled = !state.torchEnabled)
            }
        }
    }

    fun toggleCameraLens() {
        _uiState.update { state ->
            if (!state.hasFrontCamera || state.mode != ScannerMode.LIVE) {
                state
            } else {
                val nextFront = !state.useFrontCamera
                state.copy(
                    useFrontCamera = nextFront,
                    torchEnabled = if (nextFront) false else state.torchEnabled,
                )
            }
        }
    }

    fun onTorchAvailabilityChanged(available: Boolean) {
        _uiState.update { state ->
            state.copy(
                hasFlashUnit = available,
                torchEnabled = if (available) state.torchEnabled else false,
            )
        }
    }

    fun onFrontCameraAvailabilityChanged(available: Boolean) {
        _uiState.update { state ->
            state.copy(
                hasFrontCamera = available,
                useFrontCamera = if (available) state.useFrontCamera else false,
            )
        }
    }

    fun openLabSheet() {
        _uiState.update { it.copy(isLabSheetOpen = true) }
    }

    fun closeLabSheet() {
        _uiState.update { it.copy(isLabSheetOpen = false) }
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
            if (state.mode != ScannerMode.SIM) return@update state
            val states = ThermalState.entries
            val nextState = states[(states.indexOf(state.thermalState) + 1) % states.size]
            val policy = thermalGovernor.policyFor(nextState)
            val delegate = policy.preferredDelegateFallback.first()
            state.copy(
                thermalState = nextState,
                throttlePolicy = policy,
                activeDelegate = delegate,
                telemetry = buildSimulatedTelemetry(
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
        val liveFrameSnapshot = latestLiveFrame
        val modeSnapshot = current.mode
        val isRealFrame = (modeSnapshot == ScannerMode.LIVE || current.isInspectingPhoto) && liveFrameSnapshot != null
        val prefs = appPreferences?.snapshot()

        val syncStatus = when (routing.decision) {
            RoutingDecision.CLOUD_ESCALATED -> SyncStatus.PENDING_ESCALATION
            // Routine local detections still sync lightweight metadata (zero crop upload, zero cloud LLM spend)
            // so the fleet dashboard and rolling confidence-drift detector stay accurate.
            RoutingDecision.LOCAL_RESOLVED -> SyncStatus.PENDING_LOCAL
            RoutingDecision.DISCARDED -> SyncStatus.SYNCED
        }

        val initialExtension = if (isRealFrame) "webp" else "txt"

        val record = InspectionRecord(
            id = idempotencyKey,
            clientIdempotencyKey = idempotencyKey,
            orgId = prefs?.orgId ?: AppPreferencesSnapshot.DEFAULT_ORG_ID,
            deviceId = prefs?.deviceId ?: AppPreferencesSnapshot.DEFAULT_DEVICE_ID,
            modelVersion = current.activeModelVersion,
            domainPack = current.activePack,
            routingDecision = routing.decision,
            topConfidence = routing.topConfidence,
            detections = current.detections,
            cropRegion = routing.targetCropRegion,
            cropLocalPath = routing.targetCropRegion?.let { "crops/$idempotencyKey.$initialExtension" },
            capturedAtEpochMs = nowMs,
            deviceSequenceNum = nextSequence,
            syncStatus = syncStatus,
            cloudRootCause = null,
            cloudSeverityScore = null,
        )

        viewModelScope.launch {
            val resolvedCropPath = if (routing.targetCropRegion != null && fileStorage != null) {
                if (isRealFrame && frameCropper != null && liveFrameSnapshot != null) {
                    val webpBytes = withContext(Dispatchers.Default) {
                        frameCropper.cropAndCompressWebp(
                            frameBytes = liveFrameSnapshot.bytes,
                            width = liveFrameSnapshot.width,
                            height = liveFrameSnapshot.height,
                            cropRegion = routing.targetCropRegion,
                            maxDimensionPx = 640,
                            quality = 80,
                        )
                    }
                    if (webpBytes.isNotEmpty()) {
                        fileStorage.saveCropBytes("$idempotencyKey.webp", webpBytes)
                    } else {
                        val fallbackPayload = buildSimulatedCropPayload(
                            idempotencyKey = idempotencyKey,
                            pack = current.activePack,
                            confidence = routing.topConfidence,
                            crop = routing.targetCropRegion,
                        )
                        fileStorage.saveCropBytes("$idempotencyKey.txt", fallbackPayload)
                    }
                } else {
                    val roiBytes = buildSimulatedCropPayload(
                        idempotencyKey = idempotencyKey,
                        pack = current.activePack,
                        confidence = routing.topConfidence,
                        crop = routing.targetCropRegion,
                    )
                    fileStorage.saveCropBytes("$idempotencyKey.txt", roiBytes)
                }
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
            RoutingDecision.CLOUD_ESCALATED -> {
                val formatLabel = if (isRealFrame) "WebP ROI" else "ROI"
                "QUEUED FOR CLOUD ESCALATION • $formatLabel Cropped" to if (current.isOfflineMode) {
                    "Buffered offline in outbox • Seq #$nextSequence"
                } else {
                    "$formatLabel crop queued for upload • Seq #$nextSequence"
                }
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
            if (state.mode != ScannerMode.SIM || state.isInspectingPhoto) return@update state
            val detections = buildSimulatedDetections(state.activePack, state.scenario, frameTick)
            val routing = router.route(detections, forceEscalate = state.forceEscalate)
            state.copy(
                detections = detections,
                routingResult = routing,
                telemetry = buildSimulatedTelemetry(
                    thermalState = state.thermalState,
                    delegate = state.activeDelegate,
                    targetFps = state.throttlePolicy.targetAnalyzerFps,
                    tick = frameTick,
                ),
            )
        }
    }

    private fun buildSimulatedTelemetry(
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
        crop: NormalizedRect,
    ): ByteArray = (
        "EDGEMESH_ROI_CROP|key=$idempotencyKey|pack=${pack.name}|conf=$confidence|" +
            "rect=${crop.left},${crop.top},${crop.right},${crop.bottom}"
        ).encodeToByteArray()
}
