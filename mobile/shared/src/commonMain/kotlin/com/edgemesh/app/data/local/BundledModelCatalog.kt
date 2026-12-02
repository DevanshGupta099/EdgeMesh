package com.edgemesh.app.data.local

import com.edgemesh.app.domain.model.DomainPack
import com.edgemesh.app.domain.model.ModelManifest

/**
 * Single source of truth for bundled fallback model metadata shipped inside the mobile binary.
 *
 * Only [DomainPack.LOGISTICS] includes an embedded INT8 LiteRT detector asset; [DomainPack.SAFETY]
 * and [DomainPack.FACILITY] remain unprovisioned (empty SHA-256 / no local path) until fetched
 * Over-The-Air from the configured EdgeMesh Gateway / Hugging Face registry.
 */
object BundledModelCatalog {
    const val DEFAULT_BUNDLED_ASSET_URI: String = "asset://models/edgemesh_detector_int8.tflite"
    const val DEFAULT_BUNDLED_MODEL_ID: String = "logistics-v1.0.0-int8"
    const val DEFAULT_BUNDLED_MODEL_SEMVER: String = "v1.0.0"
    const val DEFAULT_BUNDLED_MODEL_SIZE_BYTES: Long = 4_563_519L
    const val DEFAULT_BUNDLED_MODEL_SHA256: String =
        "2e04c53bfeac0ac2a30c057c7e2a777594ce39baaac35a92f74fb1e8c4fc4e0b"

    val defaultLogisticsManifest: ModelManifest = ModelManifest(
        id = DEFAULT_BUNDLED_MODEL_ID,
        domainPack = DomainPack.LOGISTICS,
        semver = DEFAULT_BUNDLED_MODEL_SEMVER,
        quantizationType = "INT8",
        fileSizeBytes = DEFAULT_BUNDLED_MODEL_SIZE_BYTES,
        sha256Hash = DEFAULT_BUNDLED_MODEL_SHA256,
        downloadUrl = "",
        canaryCohortPercent = 100,
        localFilePath = DEFAULT_BUNDLED_ASSET_URI,
    )

    val defaultManifests: List<ModelManifest> = listOf(
        defaultLogisticsManifest,
        ModelManifest(
            id = "safety-v1.0.0-int8",
            domainPack = DomainPack.SAFETY,
            semver = "v1.0.0",
            quantizationType = "INT8",
            fileSizeBytes = 0L,
            sha256Hash = "",
            downloadUrl = "",
            canaryCohortPercent = 0,
            localFilePath = null,
        ),
        ModelManifest(
            id = "facility-v1.0.0-int8",
            domainPack = DomainPack.FACILITY,
            semver = "v1.0.0",
            quantizationType = "INT8",
            fileSizeBytes = 0L,
            sha256Hash = "",
            downloadUrl = "",
            canaryCohortPercent = 0,
            localFilePath = null,
        ),
    )

    fun fallbackManifestFor(pack: DomainPack): ModelManifest =
        defaultManifests.firstOrNull { it.domainPack == pack } ?: defaultLogisticsManifest
}
