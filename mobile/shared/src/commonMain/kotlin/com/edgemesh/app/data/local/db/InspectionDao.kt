package com.edgemesh.app.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.edgemesh.app.domain.model.SyncStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface InspectionDao {

    @Query("SELECT * FROM inspections ORDER BY capturedAtEpochMs DESC, deviceSequenceNum DESC")
    fun observeInspections(): Flow<List<InspectionEntity>>

    @Query("SELECT * FROM inspections WHERE clientIdempotencyKey = :idempotencyKey LIMIT 1")
    suspend fun getInspectionByIdempotencyKey(idempotencyKey: String): InspectionEntity?

    @Query("SELECT COALESCE(MAX(deviceSequenceNum), 0) FROM inspections")
    suspend fun getMaxDeviceSequenceNum(): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: InspectionEntity): Long

    @Query(
        "UPDATE inspections " +
            "SET syncStatus = :syncStatus, " +
            "cloudRootCause = :cloudRootCause, " +
            "cloudSeverityScore = :cloudSeverityScore " +
            "WHERE clientIdempotencyKey = :idempotencyKey",
    )
    suspend fun updateSyncResult(
        idempotencyKey: String,
        syncStatus: String,
        cloudRootCause: String?,
        cloudSeverityScore: Float?,
    )

    @Query("UPDATE inspections SET syncStatus = :syncStatus WHERE clientIdempotencyKey = :idempotencyKey")
    suspend fun updateSyncStatus(
        idempotencyKey: String,
        syncStatus: String,
    )

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertOutboxIgnore(item: SyncOutboxEntity): Long

    @Query("SELECT * FROM sync_outbox WHERE nextRetryAtEpochMs <= :nowEpochMs ORDER BY createdAtEpochMs ASC")
    suspend fun getPendingOutboxItems(nowEpochMs: Long): List<SyncOutboxEntity>

    @Query("SELECT * FROM sync_outbox ORDER BY createdAtEpochMs ASC")
    suspend fun getAllOutboxItems(): List<SyncOutboxEntity>

    @Query("SELECT COUNT(*) FROM sync_outbox")
    fun observePendingOutboxCount(): Flow<Int>

    @Query("DELETE FROM sync_outbox WHERE idempotencyKey = :idempotencyKey")
    suspend fun deleteOutboxItem(idempotencyKey: String)

    @Query(
        "UPDATE sync_outbox " +
            "SET retryCount = :retryCount, " +
            "nextRetryAtEpochMs = :nextRetryAtEpochMs, " +
            "lastError = :lastError " +
            "WHERE idempotencyKey = :idempotencyKey",
    )
    suspend fun recordOutboxFailure(
        idempotencyKey: String,
        retryCount: Int,
        nextRetryAtEpochMs: Long,
        lastError: String,
    )

    @Transaction
    suspend fun insertInspectionWithOutbox(
        inspection: InspectionEntity,
        outboxItem: SyncOutboxEntity?,
    ) {
        val insertedRowId = insertIgnore(inspection)
        if (insertedRowId != -1L && outboxItem != null) {
            insertOutboxIgnore(outboxItem)
        }
    }

    @Transaction
    suspend fun markOutboxSynced(
        idempotencyKey: String,
        cloudRootCause: String?,
        cloudSeverityScore: Float?,
    ) {
        updateSyncResult(
            idempotencyKey = idempotencyKey,
            syncStatus = SyncStatus.SYNCED.name,
            cloudRootCause = cloudRootCause,
            cloudSeverityScore = cloudSeverityScore,
        )
        deleteOutboxItem(idempotencyKey)
    }

    @Query("SELECT * FROM model_manifests ORDER BY id ASC")
    fun observeAllModels(): Flow<List<ModelManifestEntity>>

    @Query("SELECT * FROM model_manifests WHERE isActive = 1 LIMIT 1")
    fun observeActiveModel(): Flow<ModelManifestEntity?>

    @Query("SELECT COUNT(*) FROM model_manifests")
    suspend fun countModels(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertModelsIgnore(models: List<ModelManifestEntity>)

    @Query("UPDATE model_manifests SET isActive = CASE WHEN domainPack = :packName THEN 1 ELSE 0 END")
    suspend fun setActivePack(packName: String)

    @Query(
        "UPDATE model_manifests " +
            "SET fileSizeBytes = :fileSizeBytes, " +
            "sha256Hash = :sha256Hash, " +
            "localFilePath = :localFilePath " +
            "WHERE id = :id AND (localFilePath IS NULL OR localFilePath = '' OR sha256Hash != :sha256Hash)",
    )
    suspend fun upgradeBundledModelMetadataIfMissing(
        id: String,
        fileSizeBytes: Long,
        sha256Hash: String,
        localFilePath: String,
    )

    @Query("SELECT * FROM model_manifests WHERE domainPack = :packName LIMIT 1")
    suspend fun getModelByPack(packName: String): ModelManifestEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertModel(model: ModelManifestEntity)

    @Query("DELETE FROM model_manifests WHERE domainPack = :packName AND id != :keepId")
    suspend fun deleteOtherModelsForPack(packName: String, keepId: String)

    @Transaction
    suspend fun applyOtaModelUpdate(model: ModelManifestEntity) {
        upsertModel(model)
        deleteOtherModelsForPack(packName = model.domainPack, keepId = model.id)
    }

    @Query(
        "UPDATE model_manifests " +
            "SET localFilePath = previousLocalFilePath, " +
            "previousLocalFilePath = NULL " +
            "WHERE domainPack = :packName AND previousLocalFilePath IS NOT NULL",
    )
    suspend fun rollbackModelPath(packName: String): Int

    @Query("DELETE FROM sync_outbox")
    suspend fun deleteAllOutboxItems()

    @Query("DELETE FROM inspections")
    suspend fun deleteAllInspections()

    @Query("DELETE FROM inspections WHERE clientIdempotencyKey = :idempotencyKey")
    suspend fun deleteInspectionByKey(idempotencyKey: String)

    @Transaction
    suspend fun deleteInspectionAndOutbox(idempotencyKey: String) {
        deleteOutboxItem(idempotencyKey)
        deleteInspectionByKey(idempotencyKey)
    }

    @Transaction
    suspend fun clearAllInspectionsAndOutbox() {
        deleteAllOutboxItems()
        deleteAllInspections()
    }
}
