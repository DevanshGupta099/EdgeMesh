package com.edgemesh.app.data.local

import com.edgemesh.app.domain.model.DomainPack
import com.edgemesh.app.domain.model.InspectionRecord
import com.edgemesh.app.domain.model.ModelManifest
import kotlinx.coroutines.flow.Flow

interface InspectionRepository {
    fun observeInspections(): Flow<List<InspectionRecord>>

    suspend fun saveInspection(record: InspectionRecord)

    suspend fun getNextSequenceNumber(): Long

    fun observePendingOutboxCount(): Flow<Int>

    suspend fun markSynced(
        idempotencyKey: String,
        cloudRootCause: String?,
        cloudSeverityScore: Float?,
    )

    fun observeActiveModel(): Flow<ModelManifest>

    fun observeAllModels(): Flow<List<ModelManifest>>

    suspend fun getModelForPack(pack: DomainPack): ModelManifest?

    suspend fun setActivePack(pack: DomainPack)

    suspend fun applyOtaModelUpdate(
        manifest: ModelManifest,
        newLocalFilePath: String,
        previousLocalFilePath: String?,
    )

    suspend fun rollbackModel(pack: DomainPack): ModelManifest?

    suspend fun deleteInspection(idempotencyKey: String)

    suspend fun clearAll()
}
