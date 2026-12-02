package com.edgemesh.app.data.local.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "sync_outbox",
    indices = [
        Index(value = ["createdAtEpochMs"]),
    ],
)
data class SyncOutboxEntity(
    @PrimaryKey val idempotencyKey: String,
    val inspectionId: String,
    val requiresCropUpload: Boolean,
    val cropLocalPath: String?,
    val retryCount: Int,
    val nextRetryAtEpochMs: Long,
    val lastError: String?,
    val createdAtEpochMs: Long,
)
