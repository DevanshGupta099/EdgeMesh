package com.edgemesh.app.data.remote

import com.edgemesh.app.data.local.prefs.AppPreferencesSnapshot
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

expect fun createPlatformHttpClientEngine(): HttpClientEngine

class EdgeMeshApiClient(
    private val gatewayConfigStore: GatewayConfigStore,
    engine: HttpClientEngine = createPlatformHttpClientEngine(),
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    },
) {
    private val httpClient: HttpClient = HttpClient(engine) {
        install(ContentNegotiation) {
            json(json)
        }
        install(HttpTimeout) {
            connectTimeoutMillis = DEFAULT_CONNECT_TIMEOUT_MS
            requestTimeoutMillis = DEFAULT_REQUEST_TIMEOUT_MS
            socketTimeoutMillis = DEFAULT_SOCKET_TIMEOUT_MS
        }
    }

    suspend fun requestPresignedUploads(
        request: RequestPresignedUploadsRequest,
    ): RequestPresignedUploadsResponse = postConnectRpc(
        procedurePath = "/edgemesh.v1.SyncService/RequestPresignedUploads",
        body = request,
    )

    suspend fun syncInspectionBatch(
        request: SyncInspectionBatchRequest,
    ): SyncInspectionBatchResponse = postConnectRpc(
        procedurePath = "/edgemesh.v1.SyncService/SyncInspectionBatch",
        body = request,
    )

    suspend fun checkModelUpdate(
        request: CheckModelUpdateRequest,
    ): CheckModelUpdateResponse = postConnectRpc(
        procedurePath = "/edgemesh.v1.ModelRegistryService/CheckModelUpdate",
        body = request,
    )

    suspend fun ingestTelemetryBatch(
        request: IngestTelemetryBatchRequest,
    ): IngestTelemetryBatchResponse = postConnectRpc(
        procedurePath = "/edgemesh.v1.TelemetryService/IngestTelemetryBatch",
        body = request,
    )

    suspend fun uploadCropToPresignedUrl(
        presignedUrl: String,
        cropBytes: ByteArray,
        contentType: String = "image/webp",
    ) {
        val response: HttpResponse = httpClient.put(presignedUrl) {
            setBody(
                ByteArrayContent(
                    bytes = cropBytes,
                    contentType = ContentType.parse(contentType),
                ),
            )
        }
        if (!response.status.isSuccess()) {
            val detail = response.bodyAsText().take(200)
            error("Presigned crop upload failed with HTTP ${response.status.value}: $detail")
        }
    }

    suspend fun downloadModelBytes(
        downloadUrl: String,
        maxBytes: Long = MAX_OTA_MODEL_BYTES,
    ): ByteArray {
        val parsedDownload = Url(downloadUrl)
        val isLoopback = parsedDownload.host.lowercase() in LOCAL_CLEARTEXT_HOSTS
        require(parsedDownload.protocol == URLProtocol.HTTPS || isLoopback) {
            "Refusing insecure cleartext OTA download from non-local host: ${parsedDownload.host}"
        }

        val cfg = gatewayConfigStore.config.value
        val parsedGateway = runCatching { Url(cfg.normalizedBaseUrl) }.getOrNull()
        val sameOrigin = parsedGateway != null &&
            parsedDownload.protocol == parsedGateway.protocol &&
            parsedDownload.host.equals(parsedGateway.host, ignoreCase = true) &&
            parsedDownload.port == parsedGateway.port

        val response: HttpResponse = httpClient.get(downloadUrl) {
            val token = cfg.authToken?.takeUnless { it.startsWith(AppPreferencesSnapshot.SANDBOX_SESSION_PREFIX) }
            if (!token.isNullOrBlank() && sameOrigin) {
                header(HttpHeaders.Authorization, "Bearer $token")
            }
        }
        if (!response.status.isSuccess()) {
            val detail = response.bodyAsText().take(200)
            error("Model download failed with HTTP ${response.status.value}: $detail")
        }
        val declaredSize = response.contentLength()
        require(declaredSize == null || declaredSize <= maxBytes) {
            "OTA artifact exceeds maximum allowed size ($declaredSize > $maxBytes bytes)"
        }
        val bytes: ByteArray = response.body()
        require(bytes.size.toLong() <= maxBytes) {
            "Downloaded OTA artifact exceeds maximum allowed size (${bytes.size} > $maxBytes bytes)"
        }
        return bytes
    }

    private suspend inline fun <reified Req : Any, reified Res : Any> postConnectRpc(
        procedurePath: String,
        body: Req,
    ): Res {
        val cfg = gatewayConfigStore.config.value
        val endpoint = "${cfg.normalizedBaseUrl}$procedurePath"
        val response: HttpResponse = httpClient.post(endpoint) {
            header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            header(CONNECT_PROTOCOL_HEADER, CONNECT_PROTOCOL_VERSION)
            cfg.authToken
                ?.takeIf { it.isNotBlank() && !it.startsWith(AppPreferencesSnapshot.SANDBOX_SESSION_PREFIX) }
                ?.let { token ->
                    header(HttpHeaders.Authorization, "Bearer $token")
                }
            setBody(body)
        }
        if (!response.status.isSuccess()) {
            val detail = response.bodyAsText().take(240)
            error("ConnectRPC $procedurePath failed (${response.status.value}): $detail")
        }
        return response.body()
    }

    fun close() {
        httpClient.close()
    }

    companion object {
        const val CONNECT_PROTOCOL_HEADER: String = "Connect-Protocol-Version"
        const val CONNECT_PROTOCOL_VERSION: String = "1"
        const val DEFAULT_CONNECT_TIMEOUT_MS: Long = 15_000L
        const val DEFAULT_REQUEST_TIMEOUT_MS: Long = 30_000L
        const val DEFAULT_SOCKET_TIMEOUT_MS: Long = 30_000L
        const val MAX_OTA_MODEL_BYTES: Long = 128L * 1024L * 1024L
        private val LOCAL_CLEARTEXT_HOSTS = setOf("localhost", "127.0.0.1", "10.0.2.2")
    }
}
