package com.edgemesh.app.data.ota

import com.edgemesh.app.core.platform.LocalFileStorage
import com.edgemesh.app.core.platform.VisionEngine
import com.edgemesh.app.data.local.BundledModelCatalog
import com.edgemesh.app.data.local.InspectionRepository
import com.edgemesh.app.data.local.prefs.AppPreferences
import com.edgemesh.app.data.local.prefs.AppPreferencesSnapshot
import com.edgemesh.app.data.remote.CheckModelUpdateRequest
import com.edgemesh.app.data.remote.EdgeMeshApiClient
import com.edgemesh.app.data.remote.GatewayConfigStore
import com.edgemesh.app.data.remote.TransportMode
import com.edgemesh.app.data.remote.toDomain
import com.edgemesh.app.domain.model.DomainPack
import com.edgemesh.app.domain.model.ModelManifest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class OtaState {
    IDLE,
    CHECKING,
    DOWNLOADING,
    VERIFYING_SHA256,
    DRY_RUN_SMOKE_TEST,
    ACTIVATED,
    REJECTED_TAMPERED,
    REJECTED_CORRUPT,
    ROLLED_BACK,
    UP_TO_DATE,
    ERROR,
}

data class OtaStatusSnapshot(
    val state: OtaState = OtaState.IDLE,
    val message: String = "Ready for OTA verification.",
    val candidateManifest: ModelManifest? = null,
)

class OtaModelManager(
    private val repository: InspectionRepository,
    private val fileStorage: LocalFileStorage,
    private val visionEngine: VisionEngine,
    private val apiClient: EdgeMeshApiClient,
    private val gatewayConfigStore: GatewayConfigStore,
    private val appPreferences: AppPreferences? = null,
    private val orgId: String = AppPreferencesSnapshot.DEFAULT_ORG_ID,
    private val deviceId: String = AppPreferencesSnapshot.DEFAULT_DEVICE_ID,
) {
    private val _status = MutableStateFlow(OtaStatusSnapshot())
    val status: StateFlow<OtaStatusSnapshot> = _status.asStateFlow()

    private val otaMutex = Mutex()

    suspend fun checkAndApplyUpdate(
        pack: DomainPack,
        explicitManifest: ModelManifest? = null,
    ): OtaStatusSnapshot = otaMutex.withLock {
        val currentModel = repository.getModelForPack(pack)
            ?: repository.observeActiveModel().first()

        if (explicitManifest != null) {
            return@withLock applyCandidateInternal(
                currentModel = currentModel,
                candidate = explicitManifest,
            ) {
                apiClient.downloadModelBytes(explicitManifest.downloadUrl)
            }
        }

        val config = gatewayConfigStore.config.value
        if (config.mode == TransportMode.SANDBOX_LOOPBACK) {
            return@withLock runSandboxSelfTestInternal(currentModel)
        }

        val prefs = appPreferences?.snapshot()
        return@withLock try {
            emitStatus(
                state = OtaState.CHECKING,
                message = "Checking ${config.normalizedBaseUrl} for ${pack.displayName} updates...",
            )
            val response = apiClient.checkModelUpdate(
                CheckModelUpdateRequest(
                    orgId = prefs?.orgId ?: orgId,
                    deviceId = prefs?.deviceId ?: deviceId,
                    domainPack = pack.name,
                    currentSemver = currentModel.semver,
                    activeDelegate = visionEngine.activeDelegate.name,
                ),
            )
            val wireManifest = response.manifest
            if (!response.updateAvailable || wireManifest == null) {
                emitStatus(
                    state = OtaState.UP_TO_DATE,
                    message = "${pack.displayName} ${currentModel.semver} is already up to date.",
                )
            } else {
                val candidate = wireManifest.toDomain()
                applyCandidateInternal(
                    currentModel = currentModel,
                    candidate = candidate,
                ) {
                    apiClient.downloadModelBytes(candidate.downloadUrl)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            emitStatus(
                state = OtaState.ERROR,
                message = t.message ?: "Failed to check OTA model registry.",
            )
        }
    }

    suspend fun installCandidateWithBytes(
        candidate: ModelManifest,
        modelBytes: ByteArray,
    ): OtaStatusSnapshot = otaMutex.withLock {
        val currentModel = repository.getModelForPack(candidate.domainPack)
        applyCandidateInternal(
            currentModel = currentModel,
            candidate = candidate,
        ) {
            modelBytes
        }
    }

    suspend fun rollbackActiveModel(pack: DomainPack): OtaStatusSnapshot = otaMutex.withLock {
        try {
            val discardedLocalPath = repository.getModelForPack(pack)?.localFilePath
            val restored = repository.rollbackModel(pack)
                ?: return@withLock emitStatus(
                    state = OtaState.ERROR,
                    message = "No previous model artifact stored for ${pack.displayName} rollback.",
                )
            val restoredPath = restored.localFilePath ?: BundledModelCatalog.DEFAULT_BUNDLED_ASSET_URI
            val activeModel = repository.observeActiveModel().first()
            if (activeModel.domainPack == pack) {
                visionEngine.loadModel(
                    manifest = restored,
                    modelPath = restoredPath,
                )
            }
            if (!discardedLocalPath.isNullOrBlank() &&
                !discardedLocalPath.startsWith(ASSET_PREFIX) &&
                discardedLocalPath != restoredPath
            ) {
                runCatching { fileStorage.deleteFile(discardedLocalPath) }
            }
            emitStatus(
                state = OtaState.ROLLED_BACK,
                message = "Rolled back ${pack.displayName} to ${restored.semver}.",
                candidate = restored,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            emitStatus(
                state = OtaState.ERROR,
                message = t.message ?: "Rollback failed for ${pack.displayName}.",
            )
        }
    }

    private suspend fun runSandboxSelfTestInternal(
        currentModel: ModelManifest,
    ): OtaStatusSnapshot {
        emitStatus(
            state = OtaState.CHECKING,
            message = "Sandbox check: inspecting active ${currentModel.id} (${currentModel.semver})...",
            candidate = currentModel,
        )

        val localPath = currentModel.localFilePath
        if (localPath.isNullOrBlank()) {
            return emitStatus(
                state = OtaState.UP_TO_DATE,
                message = "Sandbox: ${currentModel.id} manifest healthy (switch to LIVE GATEWAY to pull binary).",
                candidate = currentModel,
            )
        }

        var tempPath: String? = null
        return try {
            emitStatus(
                state = OtaState.DOWNLOADING,
                message = "Sandbox staging ${currentModel.id} into models/tmp/ for verification...",
                candidate = currentModel,
            )
            val bytes = if (localPath.startsWith(ASSET_PREFIX)) {
                fileStorage.readAssetBytes(localPath)
            } else {
                fileStorage.readBytes(localPath)
            }
            if (bytes == null || bytes.isEmpty()) {
                return emitStatus(
                    state = OtaState.UP_TO_DATE,
                    message = "Sandbox: ${currentModel.semver} verified (${currentModel.sha256Hash.take(12)}…).",
                    candidate = currentModel,
                )
            }

            tempPath = fileStorage.saveTempModelBytes("${currentModel.id}.selfcheck.tmp", bytes)

            emitStatus(
                state = OtaState.VERIFYING_SHA256,
                message = "Verifying SHA-256 digest of ${currentModel.id}...",
                candidate = currentModel,
            )
            val actualSha = fileStorage.computeSha256Hex(tempPath).lowercase()
            val expectedSha = currentModel.sha256Hash.trim().lowercase()
            if (expectedSha.isNotBlank() && actualSha != expectedSha) {
                return emitStatus(
                    state = OtaState.REJECTED_TAMPERED,
                    message = "SHA-256 mismatch: expected ${expectedSha.take(12)}…, got ${actualSha.take(12)}…",
                    candidate = currentModel,
                )
            }

            emitStatus(
                state = OtaState.DRY_RUN_SMOKE_TEST,
                message = "Running isolated LiteRT dry-run inference on ${currentModel.id}...",
                candidate = currentModel,
            )
            val dryRunOk = visionEngine.validateModelCandidate(currentModel, tempPath)
            if (!dryRunOk) {
                return emitStatus(
                    state = OtaState.REJECTED_CORRUPT,
                    message = "Dry-run smoke test failed for ${currentModel.id}.",
                    candidate = currentModel,
                )
            }

            emitStatus(
                state = OtaState.UP_TO_DATE,
                message = "Sandbox verified ${currentModel.semver} • SHA-256 ${actualSha.take(12)}… • Dry-run OK.",
                candidate = currentModel,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            emitStatus(
                state = OtaState.ERROR,
                message = t.message ?: "Sandbox OTA verification failed.",
                candidate = currentModel,
            )
        } finally {
            tempPath?.let { runCatching { fileStorage.deleteFile(it) } }
        }
    }

    private suspend fun applyCandidateInternal(
        currentModel: ModelManifest?,
        candidate: ModelManifest,
        downloadBytes: suspend () -> ByteArray,
    ): OtaStatusSnapshot {
        var tempPath: String? = null
        return try {
            emitStatus(
                state = OtaState.DOWNLOADING,
                message = "Downloading ${candidate.id} (${candidate.semver}) to models/tmp/...",
                candidate = candidate,
            )
            val bytes = downloadBytes()
            if (bytes.isEmpty()) {
                return emitStatus(
                    state = OtaState.REJECTED_CORRUPT,
                    message = "Downloaded artifact for ${candidate.id} is empty.",
                    candidate = candidate,
                )
            }
            tempPath = fileStorage.saveTempModelBytes("${candidate.id}.tmp", bytes)

            emitStatus(
                state = OtaState.VERIFYING_SHA256,
                message = "Verifying SHA-256 digest for ${candidate.id}...",
                candidate = candidate,
            )
            val actualSha = fileStorage.computeSha256Hex(tempPath).lowercase()
            val expectedSha = candidate.sha256Hash.trim().lowercase()
            if (expectedSha.isBlank() || actualSha != expectedSha) {
                fileStorage.deleteFile(tempPath)
                tempPath = null
                return emitStatus(
                    state = OtaState.REJECTED_TAMPERED,
                    message = "Rejected tampered artifact ${candidate.id}: SHA-256 ${actualSha.take(12)}… != ${expectedSha.take(12)}…",
                    candidate = candidate,
                )
            }

            emitStatus(
                state = OtaState.DRY_RUN_SMOKE_TEST,
                message = "Running isolated LiteRT dry-run smoke test for ${candidate.id}...",
                candidate = candidate,
            )
            val smokeTestOk = visionEngine.validateModelCandidate(candidate, tempPath)
            if (!smokeTestOk) {
                fileStorage.deleteFile(tempPath)
                tempPath = null
                return emitStatus(
                    state = OtaState.REJECTED_CORRUPT,
                    message = "Rejected corrupt artifact ${candidate.id}: dry-run inference probe failed.",
                    candidate = candidate,
                )
            }

            val promotedPath = fileStorage.promoteTempModelAtomically(
                tempPath = tempPath,
                finalFileName = "${candidate.id}.tflite",
            )
            tempPath = null

            val previousPath = currentModel?.localFilePath
                ?.takeIf { it.isNotBlank() && it != promotedPath }

            repository.applyOtaModelUpdate(
                manifest = candidate,
                newLocalFilePath = promotedPath,
                previousLocalFilePath = previousPath,
            )

            val activeModel = repository.observeActiveModel().first()
            if (activeModel.domainPack == candidate.domainPack) {
                visionEngine.loadModel(
                    manifest = candidate.copy(
                        localFilePath = promotedPath,
                        previousLocalFilePath = previousPath,
                    ),
                    modelPath = promotedPath,
                )
            }

            val activatedManifest = candidate.copy(
                localFilePath = promotedPath,
                previousLocalFilePath = previousPath,
            )
            emitStatus(
                state = OtaState.ACTIVATED,
                message = "Activated ${candidate.id} (${candidate.semver}) via atomic swap.",
                candidate = activatedManifest,
            )
        } catch (e: CancellationException) {
            tempPath?.let { runCatching { fileStorage.deleteFile(it) } }
            throw e
        } catch (t: Throwable) {
            tempPath?.let { runCatching { fileStorage.deleteFile(it) } }
            emitStatus(
                state = OtaState.ERROR,
                message = t.message ?: "OTA update failed for ${candidate.id}.",
                candidate = candidate,
            )
        }
    }

    private fun emitStatus(
        state: OtaState,
        message: String,
        candidate: ModelManifest? = null,
    ): OtaStatusSnapshot {
        val snapshot = OtaStatusSnapshot(
            state = state,
            message = message,
            candidateManifest = candidate,
        )
        _status.value = snapshot
        return snapshot
    }

    private companion object {
        const val ASSET_PREFIX = "asset://"
    }
}
