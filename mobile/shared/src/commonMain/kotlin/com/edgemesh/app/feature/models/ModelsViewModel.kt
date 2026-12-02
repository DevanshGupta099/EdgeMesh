package com.edgemesh.app.feature.models

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.edgemesh.app.data.local.InspectionRepository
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
)

class ModelsViewModel(
    private val repository: InspectionRepository,
    thermalGovernor: ThermalGovernor = ThermalGovernor(),
) : ViewModel() {

    private val preferredDelegate = MutableStateFlow(HardwareDelegate.NPU)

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
            modelSize = "14.1 MB",
            mapScore = "0.831 mAP",
            note = "Active edge pack (NPU)",
        ),
    )

    val uiState: StateFlow<ModelsUiState> = combine(
        repository.observeAllModels(),
        repository.observeActiveModel(),
        preferredDelegate,
    ) { allModels, activeModel, delegate ->
        ModelsUiState(
            models = allModels,
            activeModel = activeModel,
            preferredDelegate = delegate,
            thermalPolicies = policyTable,
            benchmarks = referenceBenchmarks,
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
}
