package com.edgemesh.app.data.local.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.edgemesh.app.domain.model.DomainPack
import com.edgemesh.app.domain.model.ModelManifest

@Entity(tableName = "model_manifests")
data class ModelManifestEntity(
    @PrimaryKey val id: String,
    val domainPack: String,
    val semver: String,
    val quantizationType: String,
    val fileSizeBytes: Long,
    val sha256Hash: String,
    val downloadUrl: String,
    val canaryCohortPercent: Int,
    val isActive: Boolean,
    val localFilePath: String?,
    val previousLocalFilePath: String? = null,
    val previousManifestJson: String? = null,
)

fun ModelManifestEntity.toDomain(): ModelManifest = ModelManifest(
    id = id,
    domainPack = DomainPack.entries.firstOrNull { it.name == domainPack } ?: DomainPack.LOGISTICS,
    semver = semver,
    quantizationType = quantizationType,
    fileSizeBytes = fileSizeBytes,
    sha256Hash = sha256Hash,
    downloadUrl = downloadUrl,
    canaryCohortPercent = canaryCohortPercent,
    localFilePath = localFilePath,
    previousLocalFilePath = previousLocalFilePath,
    previousManifestJson = previousManifestJson,
)

fun ModelManifest.toEntity(
    isActive: Boolean,
    localFilePath: String? = null,
    previousLocalFilePath: String? = null,
    previousManifestJson: String? = null,
): ModelManifestEntity = ModelManifestEntity(
    id = id,
    domainPack = domainPack.name,
    semver = semver,
    quantizationType = quantizationType,
    fileSizeBytes = fileSizeBytes,
    sha256Hash = sha256Hash,
    downloadUrl = downloadUrl,
    canaryCohortPercent = canaryCohortPercent,
    isActive = isActive,
    localFilePath = localFilePath ?: this.localFilePath,
    previousLocalFilePath = previousLocalFilePath ?: this.previousLocalFilePath,
    previousManifestJson = previousManifestJson ?: this.previousManifestJson,
)
