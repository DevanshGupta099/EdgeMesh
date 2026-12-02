package com.edgemesh.app.feature.models

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.edgemesh.app.core.platform.BenchmarkResult
import com.edgemesh.app.core.platform.VisionEngine
import com.edgemesh.app.data.local.InspectionRepository
import com.edgemesh.app.data.local.prefs.AppPreferences
import com.edgemesh.app.data.local.prefs.AppPreferencesSnapshot
import com.edgemesh.app.data.ota.OtaModelManager
import com.edgemesh.app.data.ota.OtaStatusSnapshot
import com.edgemesh.app.data.remote.GatewayConfig
import com.edgemesh.app.data.remote.GatewayConfigStore
import com.edgemesh.app.data.remote.TransportMode
import com.edgemesh.app.domain.model.DomainPack
import com.edgemesh.app.domain.model.HardwareDelegate
import com.edgemesh.app.domain.model.ModelManifest
import com.edgemesh.app.domain.model.ThermalState
import com.edgemesh.app.domain.router.ThermalGovernor
import com.edgemesh.app.domain.router.ThrottlePolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class QuantizationBenchmark(
    val precision: String,
    val avgLatencyMs: String,
    val modelSize: String,
    val mapScore: String,
    val note: String,
)

data class ThermalPolicyRow(
    val state: ThermalState,
    val policy: ThrottlePolicy,
)

data class ModelsUiState(
    val models: List<ModelManifest> = emptyList(),
    val activeModel: ModelManifest? = null,
    val preferredDelegate: HardwareDelegate = HardwareDelegate.NPU,
    val thermalPolicies: List<ThermalPolicyRow> = emptyList(),
    val benchmarks: List<QuantizationBenchmark> = emptyList(),
    val isBenchmarkRunning: Boolean = false,
    val liveBenchmarkResult: BenchmarkResult? = null,
    val benchmarkError: String? = null,
    val gatewayConfig: GatewayConfig = GatewayConfig(),
    val otaStatus: OtaStatusSnapshot = OtaStatusSnapshot(),
    val isOtaBusy: Boolean = false,
    val session: AppPreferencesSnapshot = AppPreferencesSnapshot(),
)

class ModelsViewModel(
    private val repository: InspectionRepository,
    private val visionEngine: VisionEngine? = null,
    private val gatewayConfigStore: GatewayConfigStore? = null,
    private val otaModelManager: OtaModelManager? = null,
    private val appPreferences: AppPreferences? = null,
    private val resolveModelPath: (ModelManifest) -> String = {
        it.localFilePath ?: "asset://models/edgemesh_detector_int8.tflite"
    },
    thermalGovernor: ThermalGovernor = ThermalGovernor(),
) : ViewModel() {

    private val preferredDelegate = MutableStateFlow(HardwareDelegate.NPU)
    private val isBenchmarkRunning = MutableStateFlow(false)
    private val liveBenchmarkResult = MutableStateFlow<BenchmarkResult?>(null)
    private val benchmarkError = MutableStateFlow<String?>(null)
    private val isOtaBusy = MutableStateFlow(false)

    private val policyTable: List<ThermalPolicyRow> = ThermalState.entries.map { state ->
        ThermalPolicyRow(state = state, policy = thermalGovernor.policyFor(state))
    }

    private val referenceBenchmarks: List<QuantizationBenchmark> = listOf(
        QuantizationBenchmark(
            precision = "FP32",
            avgLatencyMs = "48.6 ms",
            modelSize = "56.4 MB",
            mapScore = "0.842 mAP",
            note = "Baseline reference",
        ),
        QuantizationBenchmark(
            precision = "FP16",
            avgLatencyMs = "23.1 ms",
            modelSize = "28.3 MB",
            mapScore = "0.839 mAP",
            note = "GPU preferred",
        ),
        QuantizationBenchmark(
            precision = "INT8",
            avgLatencyMs = "11.8 ms",
            modelSize = "4.4 MB",
            mapScore = "0.831 mAP",
            note = "Active edge pack (NPU)",
        ),
    )

    private val benchmarkState = combine(
        isBenchmarkRunning,
        liveBenchmarkResult,
        benchmarkError,
    ) { running, result, error ->
        Triple(running, result, error)
    }

    private val gatewayAndOtaState = combine(
        gatewayConfigStore?.config ?: flowOf(GatewayConfig()),
        otaModelManager?.status ?: flowOf(OtaStatusSnapshot()),
        isOtaBusy,
        appPreferences?.state ?: flowOf(AppPreferencesSnapshot()),
    ) { config, ota, busy, session ->
        GatewayOtaSessionTuple(config, ota, busy, session)
    }

    val uiState: StateFlow<ModelsUiState> = combine(
        repository.observeAllModels(),
        repository.observeActiveModel(),
        preferredDelegate,
        benchmarkState,
        gatewayAndOtaState,
    ) { allModels, activeModel, delegate, bench, extra ->
        ModelsUiState(
            models = allModels,
            activeModel = activeModel,
            preferredDelegate = delegate,
            thermalPolicies = policyTable,
            benchmarks = referenceBenchmarks,
            isBenchmarkRunning = bench.first,
            liveBenchmarkResult = bench.second,
            benchmarkError = bench.third,
            gatewayConfig = extra.gatewayConfig,
            otaStatus = extra.otaStatus,
            isOtaBusy = extra.isOtaBusy,
            session = extra.session,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ModelsUiState(
            thermalPolicies = policyTable,
            benchmarks = referenceBenchmarks,
        ),
    )

    fun selectPack(pack: DomainPack) {
        viewModelScope.launch {
            repository.setActivePack(pack)
        }
    }

    fun selectDelegate(delegate: HardwareDelegate) {
        preferredDelegate.value = delegate
    }

    fun setTransportMode(mode: TransportMode) {
        gatewayConfigStore?.setMode(mode)
    }

    fun setGatewayUrl(url: String) {
        gatewayConfigStore?.setBaseUrl(url)
    }

    fun signOut() {
        appPreferences?.clearAuthSession()
        gatewayConfigStore?.setAuthToken(null)
    }

    fun checkOtaUpdate() {
        val manager = otaModelManager ?: return
        if (isOtaBusy.value) return
        val pack = uiState.value.activeModel?.domainPack ?: DomainPack.LOGISTICS
        isOtaBusy.value = true
        viewModelScope.launch {
            try {
                manager.checkAndApplyUpdate(pack = pack)
            } finally {
                isOtaBusy.value = false
            }
        }
    }

    fun rollbackActiveModel() {
        val manager = otaModelManager ?: return
        if (isOtaBusy.value) return
        val pack = uiState.value.activeModel?.domainPack ?: DomainPack.LOGISTICS
        isOtaBusy.value = true
        viewModelScope.launch {
            try {
                manager.rollbackActiveModel(pack = pack)
            } finally {
                isOtaBusy.value = false
            }
        }
    }

    fun runOnDeviceBenchmark() {
        val engine = visionEngine ?: run {
            benchmarkError.value = "VisionEngine is not available on this platform."
            return
        }
        if (isBenchmarkRunning.value) return

        val snapshot = uiState.value
        val manifest = snapshot.activeModel ?: snapshot.models.firstOrNull() ?: ModelManifest(
            id = "logistics-v1.0.0-int8",
            domainPack = DomainPack.LOGISTICS,
            semver = "v1.0.0",
            quantizationType = "INT8",
            fileSizeBytes = 4_563_519L,
            sha256Hash = "2e04c53bfeac0ac2a30c057c7e2a777594ce39baaac35a92f74fb1e8c4fc4e0b",
            downloadUrl = "https://ota.edgemesh.io/models/logistics/v1.0.0/logistics-int8.tflite",
            canaryCohortPercent = 100,
            localFilePath = "asset://models/edgemesh_detector_int8.tflite",
        )
        val requested = snapshot.preferredDelegate
        val delegateChain = buildList {
            add(requested)
            HardwareDelegate.entries.sortedBy { it.priority }.forEach { candidate ->
                if (candidate != requested) add(candidate)
            }
        }

        isBenchmarkRunning.value = true
        benchmarkError.value = null

        viewModelScope.launch {
            try {
                engine.loadModel(
                    manifest = manifest,
                    modelPath = resolveModelPath(manifest),
                    preferredDelegates = delegateChain,
                )
                val result = engine.runBenchmark(iterations = 20, warmup = 5)
                liveBenchmarkResult.value = result.copy(
                    requestedDelegate = requested,
                    fallbackOccurred = requested != result.resolvedDelegate,
                )
            } catch (t: Throwable) {
                benchmarkError.value = t.message ?: "Benchmark execution failed."
            } finally {
                isBenchmarkRunning.value = false
            }
        }
    }

    private data class GatewayOtaSessionTuple(
        val gatewayConfig: GatewayConfig,
        val otaStatus: OtaStatusSnapshot,
        val isOtaBusy: Boolean,
        val session: AppPreferencesSnapshot,
    )
}
