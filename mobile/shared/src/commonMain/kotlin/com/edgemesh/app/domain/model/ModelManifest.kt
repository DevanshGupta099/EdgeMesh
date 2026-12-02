package com.edgemesh.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class ModelManifest(
    val id: String,
    val domainPack: DomainPack,
    val semver: String,
    val quantizationType: String,
    val fileSizeBytes: Long,
    val sha256Hash: String,
    val downloadUrl: String,
    val canaryCohortPercent: Int,
    val localFilePath: String? = null,
    val previousLocalFilePath: String? = null,
    val previousManifestJson: String? = null,
)
