package com.edgemesh.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class SyncStatus {
    PENDING_LOCAL,
    PENDING_ESCALATION,
    UPLOADING_CROP,
    SYNCED,
    FAILED,
}
