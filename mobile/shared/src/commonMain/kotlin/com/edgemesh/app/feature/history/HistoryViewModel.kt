package com.edgemesh.app.feature.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.edgemesh.app.data.local.InspectionRepository
import com.edgemesh.app.domain.model.InspectionRecord
import com.edgemesh.app.domain.model.RoutingDecision
import com.edgemesh.app.domain.model.SyncStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlin.math.roundToInt

enum class HistoryFilter(val label: String) {
    ALL("All"),
    LOCAL("Local"),
    ESCALATED("Escalated"),
    PENDING("Pending"),
}

data class EdgeEfficiencySummary(
    val totalScans: Int = 0,
    val localPercent: Int = 0,
    val pendingCount: Int = 0,
    val cloudCallsSaved: Int = 0,
)

data class HistoryUiState(
    val summary: EdgeEfficiencySummary = EdgeEfficiencySummary(),
    val selectedFilter: HistoryFilter = HistoryFilter.ALL,
    val records: List<InspectionRecord> = emptyList(),
    val selectedRecord: InspectionRecord? = null,
)

class HistoryViewModel(
    repository: InspectionRepository,
) : ViewModel() {

    private val selectedFilter = MutableStateFlow(HistoryFilter.ALL)
    private val selectedRecord = MutableStateFlow<InspectionRecord?>(null)

    val uiState: StateFlow<HistoryUiState> = combine(
        repository.observeInspections(),
        selectedFilter,
        selectedRecord,
    ) { allRecords, filter, detailRecord ->
        val total = allRecords.size
        val localCount = allRecords.count { it.routingDecision == RoutingDecision.LOCAL_RESOLVED }
        val cloudCallsSaved = allRecords.count { it.routingDecision != RoutingDecision.CLOUD_ESCALATED }
        val pendingCount = allRecords.count {
            it.syncStatus == SyncStatus.PENDING_LOCAL ||
                it.syncStatus == SyncStatus.PENDING_ESCALATION ||
                it.syncStatus == SyncStatus.UPLOADING_CROP
        }
        val localPercent = if (total == 0) 0 else ((localCount * 100f) / total).roundToInt()

        val filtered = when (filter) {
            HistoryFilter.ALL -> allRecords
            HistoryFilter.LOCAL -> allRecords.filter { it.routingDecision == RoutingDecision.LOCAL_RESOLVED }
            HistoryFilter.ESCALATED -> allRecords.filter { it.routingDecision == RoutingDecision.CLOUD_ESCALATED }
            HistoryFilter.PENDING -> allRecords.filter {
                it.syncStatus == SyncStatus.PENDING_LOCAL ||
                    it.syncStatus == SyncStatus.PENDING_ESCALATION ||
                    it.syncStatus == SyncStatus.UPLOADING_CROP
            }
        }

        HistoryUiState(
            summary = EdgeEfficiencySummary(
                totalScans = total,
                localPercent = localPercent,
                pendingCount = pendingCount,
                cloudCallsSaved = cloudCallsSaved,
            ),
            selectedFilter = filter,
            records = filtered,
            selectedRecord = detailRecord,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HistoryUiState(),
    )

    fun selectFilter(filter: HistoryFilter) {
        selectedFilter.value = filter
    }

    fun openDetail(record: InspectionRecord) {
        selectedRecord.value = record
    }

    fun closeDetail() {
        selectedRecord.value = null
    }
}
