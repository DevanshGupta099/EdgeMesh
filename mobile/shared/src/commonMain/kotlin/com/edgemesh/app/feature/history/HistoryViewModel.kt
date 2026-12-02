package com.edgemesh.app.feature.history

import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.edgemesh.app.core.platform.LocalFileStorage
import com.edgemesh.app.core.platform.SyncScheduler
import com.edgemesh.app.core.platform.decodeImageBitmap
import com.edgemesh.app.data.local.InspectionRepository
import com.edgemesh.app.data.local.sync.OutboxSyncEngine
import com.edgemesh.app.domain.model.InspectionRecord
import com.edgemesh.app.domain.model.RoutingDecision
import com.edgemesh.app.domain.model.SyncStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

data class CropPreview(
    val bitmap: ImageBitmap?,
    val fileSizeBytes: Long,
)

data class HistoryUiState(
    val summary: EdgeEfficiencySummary = EdgeEfficiencySummary(),
    val selectedFilter: HistoryFilter = HistoryFilter.ALL,
    val records: List<InspectionRecord> = emptyList(),
    val selectedRecord: InspectionRecord? = null,
    val pendingOutboxCount: Int = 0,
    val failedCount: Int = 0,
    val isSyncing: Boolean = false,
)

class HistoryViewModel(
    private val repository: InspectionRepository,
    private val fileStorage: LocalFileStorage? = null,
    private val outboxSyncEngine: OutboxSyncEngine? = null,
    private val syncScheduler: SyncScheduler? = null,
) : ViewModel() {

    private val selectedFilter = MutableStateFlow(HistoryFilter.ALL)
    private val selectedRecord = MutableStateFlow<InspectionRecord?>(null)
    private val isSyncing = MutableStateFlow(false)

    val uiState: StateFlow<HistoryUiState> = combine(
        repository.observeInspections(),
        repository.observePendingOutboxCount(),
        selectedFilter,
        selectedRecord,
        isSyncing,
    ) { allRecords, outboxCount, filter, detailRecord, syncing ->
        val total = allRecords.size
        val localCount = allRecords.count { it.routingDecision == RoutingDecision.LOCAL_RESOLVED }
        val cloudCallsSaved = allRecords.count { it.routingDecision != RoutingDecision.CLOUD_ESCALATED }
        val failedCount = allRecords.count { it.syncStatus == SyncStatus.FAILED }
        val pendingCount = allRecords.count {
            it.syncStatus == SyncStatus.PENDING_LOCAL ||
                it.syncStatus == SyncStatus.PENDING_ESCALATION ||
                it.syncStatus == SyncStatus.UPLOADING_CROP ||
                it.syncStatus == SyncStatus.FAILED
        }
        val localPercent = if (total == 0) 0 else ((localCount * 100f) / total).roundToInt()

        val filtered = when (filter) {
            HistoryFilter.ALL -> allRecords
            HistoryFilter.LOCAL -> allRecords.filter { it.routingDecision == RoutingDecision.LOCAL_RESOLVED }
            HistoryFilter.ESCALATED -> allRecords.filter { it.routingDecision == RoutingDecision.CLOUD_ESCALATED }
            HistoryFilter.PENDING -> allRecords.filter {
                it.syncStatus == SyncStatus.PENDING_LOCAL ||
                    it.syncStatus == SyncStatus.PENDING_ESCALATION ||
                    it.syncStatus == SyncStatus.UPLOADING_CROP ||
                    it.syncStatus == SyncStatus.FAILED
            }
        }

        val refreshedDetail = detailRecord?.let { currentDetail ->
            allRecords.firstOrNull { it.clientIdempotencyKey == currentDetail.clientIdempotencyKey }
        }

        HistoryUiState(
            summary = EdgeEfficiencySummary(
                totalScans = total,
                localPercent = localPercent,
                pendingCount = maxOf(pendingCount, outboxCount),
                cloudCallsSaved = cloudCallsSaved,
            ),
            selectedFilter = filter,
            records = filtered,
            selectedRecord = refreshedDetail,
            pendingOutboxCount = outboxCount,
            failedCount = failedCount,
            isSyncing = syncing,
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

    fun syncNow() {
        triggerSync(ignoreRetryBackoff = true)
    }

    fun retryFailed() {
        triggerSync(ignoreRetryBackoff = true)
    }

    fun deleteInspection(record: InspectionRecord) {
        selectedRecord.value = null
        viewModelScope.launch {
            repository.deleteInspection(record.clientIdempotencyKey)
            record.cropLocalPath?.takeIf { it.isNotBlank() }?.let { path ->
                runCatching { fileStorage?.deleteFile(path) }
            }
        }
    }

    suspend fun loadCropPreview(path: String?): CropPreview? {
        val cleanPath = path?.takeIf { it.isNotBlank() } ?: return null
        val storage = fileStorage ?: return null
        val bytes = runCatching { storage.readBytes(cleanPath) }.getOrNull() ?: return null
        if (bytes.isEmpty()) return null
        val bitmap = withContext(Dispatchers.Default) {
            decodeImageBitmap(bytes)
        }
        return CropPreview(
            bitmap = bitmap,
            fileSizeBytes = bytes.size.toLong(),
        )
    }

    private fun triggerSync(ignoreRetryBackoff: Boolean) {
        if (isSyncing.value) return
        viewModelScope.launch {
            isSyncing.value = true
            try {
                if (outboxSyncEngine != null) {
                    outboxSyncEngine.syncPending(ignoreRetryBackoff = ignoreRetryBackoff)
                } else {
                    syncScheduler?.enqueueImmediateSync()
                }
            } finally {
                isSyncing.value = false
            }
        }
    }
}
