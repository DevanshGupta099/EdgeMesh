package com.edgemesh.app.data.remote

import com.edgemesh.app.core.platform.LocalFileStorage
import com.edgemesh.app.data.local.db.SyncOutboxEntity
import com.edgemesh.app.data.local.sync.SyncTransport
import com.edgemesh.app.data.local.sync.SyncTransportResult
import com.edgemesh.app.domain.model.DetectionBox
import com.edgemesh.app.domain.model.DomainPack
import com.edgemesh.app.domain.model.InspectionRecord
import com.edgemesh.app.domain.model.NormalizedRect
import com.edgemesh.app.domain.model.RoutingDecision
import com.edgemesh.app.domain.model.SyncStatus
import com.edgemesh.app.feature.auth.AuthViewModel
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RemoteSyncTransportTest {

    @Test
    fun remoteTransportRequestsPresignedUrlUploadsWebpCropAndSyncsBatch() = runBlocking {
        val observedPaths = mutableListOf<String>()
        var uploadedCropBytes: ByteArray? = null
        var syncBatchRequestBody = ""
        val expectedCropBytes = byteArrayOf(0x52, 0x49, 0x46, 0x46, 0x57, 0x45, 0x42, 0x50)
        val idempotencyKey = "019ab600-1111-7000-8000-000000000001"

        val mockEngine = MockEngine { request ->
            val urlPath = request.url.encodedPath
            observedPaths += "${request.method.value} $urlPath"

            when {
                urlPath == "/edgemesh.v1.SyncService/RequestPresignedUploads" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    assertEquals("1", request.headers[EdgeMeshApiClient.CONNECT_PROTOCOL_HEADER])
                    assertEquals("Bearer dev-jwt-token", request.headers[HttpHeaders.Authorization])
                    respond(
                        content = """
                            {
                              "urls": [
                                {
                                  "clientIdempotencyKey": "$idempotencyKey",
                                  "uploadUrl": "https://minio.edgemesh.local/crops/$idempotencyKey.webp?sig=abc",
                                  "objectKey": "crops/$idempotencyKey.webp"
                                }
                              ]
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }

                request.method == HttpMethod.Put && urlPath.startsWith("/crops/") -> {
                    uploadedCropBytes = request.body.toByteArray()
                    respond(
                        content = "",
                        status = HttpStatusCode.OK,
                    )
                }

                urlPath == "/edgemesh.v1.SyncService/SyncInspectionBatch" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    assertEquals("1", request.headers[EdgeMeshApiClient.CONNECT_PROTOCOL_HEADER])
                    syncBatchRequestBody = request.body.toByteArray().decodeToString()
                    respond(
                        content = """
                            {
                              "results": [
                                {
                                  "clientIdempotencyKey": "$idempotencyKey",
                                  "accepted": true,
                                  "cloudRootCause": "Severe carton seam tear along lower pallet corner; divert to QA bay 3.",
                                  "cloudSeverityScore": 0.91
                                }
                              ]
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }

                else -> error("Unexpected request: ${request.method.value} ${request.url}")
            }
        }

        val configStore = GatewayConfigStore(
            GatewayConfig(
                mode = TransportMode.LIVE_GATEWAY,
                baseUrl = "http://10.0.2.2:8080",
                authToken = "dev-jwt-token",
            ),
        )
        val apiClient = EdgeMeshApiClient(
            gatewayConfigStore = configStore,
            engine = mockEngine,
        )
        val fakeStorage = FakeCropFileStorage(
            files = mapOf("/data/edgemesh/crops/escalated.webp" to expectedCropBytes),
        )
        val transport = RemoteSyncTransport(
            apiClient = apiClient,
            fileStorage = fakeStorage,
        )

        val record = InspectionRecord(
            id = "insp-remote-001",
            clientIdempotencyKey = idempotencyKey,
            orgId = "org-edgemesh-ind",
            deviceId = "edge-handheld-04",
            modelVersion = "v1.0.0",
            domainPack = DomainPack.LOGISTICS,
            routingDecision = RoutingDecision.CLOUD_ESCALATED,
            topConfidence = 0.54f,
            detections = listOf(
                DetectionBox(0.15f, 0.2f, 0.65f, 0.7f, 0, "damaged_box", 0.54f),
            ),
            cropRegion = NormalizedRect(0.1f, 0.15f, 0.7f, 0.75f),
            cropLocalPath = "/data/edgemesh/crops/escalated.webp",
            capturedAtEpochMs = 1_796_210_000_000L,
            deviceSequenceNum = 10L,
            syncStatus = SyncStatus.PENDING_ESCALATION,
        )
        val outboxItem = SyncOutboxEntity(
            idempotencyKey = idempotencyKey,
            inspectionId = record.id,
            requiresCropUpload = true,
            cropLocalPath = record.cropLocalPath,
            retryCount = 0,
            nextRetryAtEpochMs = 0L,
            lastError = null,
            createdAtEpochMs = record.capturedAtEpochMs,
        )

        val result = transport.syncInspection(record, outboxItem)

        assertEquals(
            listOf(
                "POST /edgemesh.v1.SyncService/RequestPresignedUploads",
                "PUT /crops/$idempotencyKey.webp",
                "POST /edgemesh.v1.SyncService/SyncInspectionBatch",
            ),
            observedPaths,
        )
        assertTrue(expectedCropBytes.contentEquals(uploadedCropBytes))
        assertTrue(syncBatchRequestBody.contains(idempotencyKey))
        assertTrue(syncBatchRequestBody.contains("crops/$idempotencyKey.webp"))
        assertEquals(
            "Severe carton seam tear along lower pallet corner; divert to QA bay 3.",
            result.cloudRootCause,
        )
        assertEquals(0.91f, result.cloudSeverityScore)
        apiClient.close()
    }

    @Test
    fun switchableSyncTransportRoutesByGatewayMode() = runBlocking {
        val store = GatewayConfigStore()
        var loopbackCalls = 0
        var remoteCalls = 0

        val loopback = object : SyncTransport {
            override suspend fun syncInspection(
                record: InspectionRecord,
                outboxItem: SyncOutboxEntity,
            ): SyncTransportResult {
                loopbackCalls += 1
                return SyncTransportResult("loopback", 0.5f)
            }
        }
        val remote = object : SyncTransport {
            override suspend fun syncInspection(
                record: InspectionRecord,
                outboxItem: SyncOutboxEntity,
            ): SyncTransportResult {
                remoteCalls += 1
                return SyncTransportResult("remote", 0.9f)
            }
        }

        val switchable = SwitchableSyncTransport(store, loopback, remote)
        val record = InspectionRecord(
            id = "insp-switch-1",
            clientIdempotencyKey = "key-switch-1",
            orgId = "org",
            deviceId = "dev",
            modelVersion = "v1.0.0",
            domainPack = DomainPack.LOGISTICS,
            routingDecision = RoutingDecision.LOCAL_RESOLVED,
            topConfidence = 0.92f,
            detections = emptyList(),
            cropRegion = null,
            cropLocalPath = null,
            capturedAtEpochMs = 1_000L,
            deviceSequenceNum = 1L,
            syncStatus = SyncStatus.PENDING_LOCAL,
        )
        val item = SyncOutboxEntity(
            idempotencyKey = "key-switch-1",
            inspectionId = "insp-switch-1",
            requiresCropUpload = false,
            cropLocalPath = null,
            retryCount = 0,
            nextRetryAtEpochMs = 0L,
            lastError = null,
            createdAtEpochMs = 1_000L,
        )

        assertEquals("loopback", switchable.syncInspection(record, item).cloudRootCause)
        store.setMode(TransportMode.LIVE_GATEWAY)
        assertEquals("remote", switchable.syncInspection(record, item).cloudRootCause)
        assertEquals(1, loopbackCalls)
        assertEquals(1, remoteCalls)
    }

    @Test
    fun downloadModelBytesDoesNotLeakBearerTokenToPrefixSpoofedHostOrSendSandboxToken() = runBlocking {
        val observedAuthHeaders = mutableListOf<String?>()
        val mockEngine = MockEngine { request ->
            observedAuthHeaders += request.headers[HttpHeaders.Authorization]
            respond(
                content = byteArrayOf(1, 2, 3, 4),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.OctetStream.toString()),
            )
        }

        val liveStore = GatewayConfigStore(
            GatewayConfig(
                mode = TransportMode.LIVE_GATEWAY,
                baseUrl = "https://api.edgemesh.io",
                authToken = "real-jwt-token",
            ),
        )
        val apiClient = EdgeMeshApiClient(gatewayConfigStore = liveStore, engine = mockEngine)

        // Same origin -> sends Bearer header
        apiClient.downloadModelBytes("https://api.edgemesh.io/models/v1.tflite")
        // Prefix-spoofed lookalike host -> MUST NOT send Bearer header
        apiClient.downloadModelBytes("https://api.edgemesh.io.evil.com/models/v1.tflite")

        // Sandbox session token -> MUST NOT be sent even to same origin
        liveStore.setAuthToken("${AuthViewModel.SANDBOX_SESSION_PREFIX}019ab600-0000-7000-8000-000000000001")
        apiClient.downloadModelBytes("https://api.edgemesh.io/models/v1.tflite")

        // Non-local cleartext HTTP -> rejected before network call
        assertFailsWith<IllegalArgumentException> {
            apiClient.downloadModelBytes("http://cdn.edgemesh.io/models/v1.tflite")
        }

        assertEquals(3, observedAuthHeaders.size)
        assertEquals("Bearer real-jwt-token", observedAuthHeaders[0])
        assertNull(observedAuthHeaders[1])
        assertNull(observedAuthHeaders[2])
        apiClient.close()
    }
}

private class FakeCropFileStorage(
    private val files: Map<String, ByteArray>,
) : LocalFileStorage {
    override suspend fun saveCropBytes(fileName: String, bytes: ByteArray): String = fileName
    override suspend fun saveTempModelBytes(fileName: String, bytes: ByteArray): String = fileName
    override suspend fun promoteTempModelAtomically(tempPath: String, finalFileName: String): String = finalFileName
    override suspend fun readBytes(path: String): ByteArray? = files[path]
    override suspend fun deleteFile(path: String): Boolean = true
    override suspend fun computeSha256Hex(path: String): String = ""
    override suspend fun enforceLruCapBytes(
        directory: String,
        maxBytes: Long,
        protectedPaths: Set<String>,
    ): Int = 0
}
