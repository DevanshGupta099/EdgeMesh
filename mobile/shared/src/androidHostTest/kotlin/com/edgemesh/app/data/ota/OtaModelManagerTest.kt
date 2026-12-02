package com.edgemesh.app.data.ota

import com.edgemesh.app.core.platform.AndroidLocalFileStorage
import com.edgemesh.app.core.platform.BenchmarkResult
import com.edgemesh.app.core.platform.VisionEngine
import com.edgemesh.app.data.local.BundledModelCatalog
import com.edgemesh.app.data.local.InMemoryInspectionRepository
import com.edgemesh.app.data.remote.EdgeMeshApiClient
import com.edgemesh.app.data.remote.GatewayConfig
import com.edgemesh.app.data.remote.GatewayConfigStore
import com.edgemesh.app.data.remote.TransportMode
import com.edgemesh.app.domain.model.DetectionBox
import com.edgemesh.app.domain.model.DomainPack
import com.edgemesh.app.domain.model.HardwareDelegate
import com.edgemesh.app.domain.model.ModelManifest
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OtaModelManagerTest {

    private lateinit var tempDir: File
    private lateinit var storage: AndroidLocalFileStorage
    private lateinit var repository: InMemoryInspectionRepository

    @BeforeTest
    fun setUp() {
        tempDir = Files.createTempDirectory("edgemesh-ota-test").toFile()
        storage = AndroidLocalFileStorage(baseDir = tempDir)
        repository = InMemoryInspectionRepository()
    }

    @AfterTest
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun tamperedArtifactIsRejectedAndTempFileIsDeleted() = runBlocking {
        val candidateBytes = "tampered-tflite-payload".encodeToByteArray()
        val wrongSha = "0".repeat(64)
        val fakeEngine = FakeOtaVisionEngine(dryRunResult = true)
        val apiClient = createMockModelClient(
            updateJson = """
                {
                  "updateAvailable": true,
                  "manifest": {
                    "id": "logistics-v1.1.0-int8",
                    "domainPack": "LOGISTICS",
                    "semver": "v1.1.0",
                    "quantizationType": "INT8",
                    "fileSizeBytes": ${candidateBytes.size},
                    "sha256Hash": "$wrongSha",
                    "downloadUrl": "https://ota.edgemesh.test/logistics-v1.1.0.tflite",
                    "canaryCohortPercent": 100
                  }
                }
            """.trimIndent(),
            binaryBytes = candidateBytes,
        )
        val store = GatewayConfigStore(
            GatewayConfig(mode = TransportMode.LIVE_GATEWAY, baseUrl = "https://ota.edgemesh.test"),
        )
        val manager = OtaModelManager(
            repository = repository,
            fileStorage = storage,
            visionEngine = fakeEngine,
            apiClient = apiClient,
            gatewayConfigStore = store,
        )

        val status = manager.checkAndApplyUpdate(DomainPack.LOGISTICS)

        assertEquals(OtaState.REJECTED_TAMPERED, status.state)
        assertEquals(0, fakeEngine.validateCalls)
        assertEquals(0, fakeEngine.loadCalls)
        val activeAfter = repository.observeActiveModel().first()
        assertEquals("v1.0.0", activeAfter.semver)
        assertEquals("asset://models/edgemesh_detector_int8.tflite", activeAfter.localFilePath)
        assertEquals(0, File(tempDir, "models/tmp").listFiles().orEmpty().size)
        apiClient.close()
    }

    @Test
    fun corruptArtifactFailingDryRunIsRejectedWithoutReplacingActiveModel() = runBlocking {
        val candidateBytes = "valid-sha-but-corrupt-flatbuffer".encodeToByteArray()
        val validSha = sha256Hex(candidateBytes)
        val fakeEngine = FakeOtaVisionEngine(dryRunResult = false)
        val apiClient = createMockModelClient(
            updateJson = """
                {
                  "updateAvailable": true,
                  "manifest": {
                    "id": "logistics-v1.1.0-int8",
                    "domainPack": "LOGISTICS",
                    "semver": "v1.1.0",
                    "quantizationType": "INT8",
                    "fileSizeBytes": "${candidateBytes.size}",
                    "sha256Hash": "$validSha",
                    "downloadUrl": "https://ota.edgemesh.test/logistics-v1.1.0.tflite",
                    "canaryCohortPercent": 100
                  }
                }
            """.trimIndent(),
            binaryBytes = candidateBytes,
        )
        val store = GatewayConfigStore(
            GatewayConfig(mode = TransportMode.LIVE_GATEWAY, baseUrl = "https://ota.edgemesh.test"),
        )
        val manager = OtaModelManager(
            repository = repository,
            fileStorage = storage,
            visionEngine = fakeEngine,
            apiClient = apiClient,
            gatewayConfigStore = store,
        )

        val status = manager.checkAndApplyUpdate(DomainPack.LOGISTICS)

        assertEquals(OtaState.REJECTED_CORRUPT, status.state)
        assertEquals(1, fakeEngine.validateCalls)
        assertEquals(0, fakeEngine.loadCalls)
        val activeAfter = repository.observeActiveModel().first()
        assertEquals("v1.0.0", activeAfter.semver)
        assertNull(activeAfter.previousLocalFilePath)
        assertEquals(0, File(tempDir, "models/tmp").listFiles().orEmpty().size)
        apiClient.close()
    }

    @Test
    fun validArtifactActivatesAtomicallyAndRollbackRestoresPreviousModelPath() = runBlocking {
        val candidateBytes = "valid-tflite-v1.1.0-model-bytes".encodeToByteArray()
        val validSha = sha256Hex(candidateBytes)
        val fakeEngine = FakeOtaVisionEngine(dryRunResult = true)
        val apiClient = createMockModelClient(
            updateJson = """
                {
                  "updateAvailable": true,
                  "manifest": {
                    "id": "logistics-v1.1.0-int8",
                    "domainPack": "LOGISTICS",
                    "semver": "v1.1.0",
                    "quantizationType": "INT8",
                    "fileSizeBytes": "${candidateBytes.size}",
                    "sha256Hash": "$validSha",
                    "downloadUrl": "https://ota.edgemesh.test/logistics-v1.1.0.tflite",
                    "canaryCohortPercent": 100
                  }
                }
            """.trimIndent(),
            binaryBytes = candidateBytes,
        )
        val store = GatewayConfigStore(
            GatewayConfig(mode = TransportMode.LIVE_GATEWAY, baseUrl = "https://ota.edgemesh.test"),
        )
        val manager = OtaModelManager(
            repository = repository,
            fileStorage = storage,
            visionEngine = fakeEngine,
            apiClient = apiClient,
            gatewayConfigStore = store,
        )

        val activationStatus = manager.checkAndApplyUpdate(DomainPack.LOGISTICS)

        assertEquals(OtaState.ACTIVATED, activationStatus.state)
        assertEquals(1, fakeEngine.validateCalls)
        assertEquals(1, fakeEngine.loadCalls)
        val updatedActive = repository.observeActiveModel().first()
        assertEquals("logistics-v1.1.0-int8", updatedActive.id)
        assertEquals("v1.1.0", updatedActive.semver)
        assertEquals("asset://models/edgemesh_detector_int8.tflite", updatedActive.previousLocalFilePath)
        val promotedPath = updatedActive.localFilePath
        assertNotNull(promotedPath)
        assertTrue(File(promotedPath).exists())
        assertEquals(promotedPath, fakeEngine.lastLoadedPath)

        val rollbackStatus = manager.rollbackActiveModel(DomainPack.LOGISTICS)

        assertEquals(OtaState.ROLLED_BACK, rollbackStatus.state)
        assertEquals(2, fakeEngine.loadCalls)
        assertEquals("asset://models/edgemesh_detector_int8.tflite", fakeEngine.lastLoadedPath)
        val restoredActive = repository.observeActiveModel().first()
        assertEquals(BundledModelCatalog.DEFAULT_BUNDLED_MODEL_ID, restoredActive.id)
        assertEquals(BundledModelCatalog.DEFAULT_BUNDLED_MODEL_SEMVER, restoredActive.semver)
        assertEquals(BundledModelCatalog.DEFAULT_BUNDLED_MODEL_SHA256, restoredActive.sha256Hash)
        assertEquals("asset://models/edgemesh_detector_int8.tflite", restoredActive.localFilePath)
        assertNull(restoredActive.previousLocalFilePath)
        assertFalse(File(promotedPath).exists(), "Discarded rolled-back OTA artifact should be cleaned up")
        apiClient.close()
    }

    private fun createMockModelClient(
        updateJson: String,
        binaryBytes: ByteArray,
    ): EdgeMeshApiClient {
        val mockEngine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/edgemesh.v1.ModelRegistryService/CheckModelUpdate" -> respond(
                    content = updateJson,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )

                "/logistics-v1.1.0.tflite" -> respond(
                    content = binaryBytes,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.OctetStream.toString()),
                )

                else -> error("Unexpected OTA test request: ${request.url}")
            }
        }
        return EdgeMeshApiClient(
            gatewayConfigStore = GatewayConfigStore(
                GatewayConfig(mode = TransportMode.LIVE_GATEWAY, baseUrl = "https://ota.edgemesh.test"),
            ),
            engine = mockEngine,
        )
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { b -> (b.toInt() and 0xFF).toString(16).padStart(2, '0') }
}

private class FakeOtaVisionEngine(
    private val dryRunResult: Boolean,
) : VisionEngine {
    override val activeDelegate: HardwareDelegate = HardwareDelegate.CPU
    var validateCalls: Int = 0
    var loadCalls: Int = 0
    var lastLoadedPath: String? = null

    override suspend fun validateModelCandidate(
        manifest: ModelManifest,
        candidatePath: String,
    ): Boolean {
        validateCalls += 1
        return dryRunResult
    }

    override suspend fun loadModel(
        manifest: ModelManifest,
        modelPath: String,
        preferredDelegates: List<HardwareDelegate>,
    ) {
        loadCalls += 1
        lastLoadedPath = modelPath
    }

    override suspend fun analyzeFrame(
        frameBytes: ByteArray,
        width: Int,
        height: Int,
        rotationDegrees: Int,
    ): List<DetectionBox> = emptyList()

    override suspend fun runBenchmark(iterations: Int, warmup: Int): BenchmarkResult = BenchmarkResult(
        requestedDelegate = HardwareDelegate.CPU,
        resolvedDelegate = HardwareDelegate.CPU,
        fallbackOccurred = false,
        p50Ms = 10.0,
        p95Ms = 12.0,
        avgFps = 60.0,
        modelSizeBytes = 1024L,
        iterations = iterations,
        warmupIterations = warmup,
    )

    override fun close() = Unit
}
