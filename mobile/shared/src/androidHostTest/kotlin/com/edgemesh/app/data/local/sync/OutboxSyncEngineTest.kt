package com.edgemesh.app.data.local.sync

import com.edgemesh.app.core.platform.AndroidLocalFileStorage
import com.edgemesh.app.core.platform.ClockProvider
import com.edgemesh.app.core.platform.TelemetryProvider
import com.edgemesh.app.data.local.RoomInspectionRepository
import com.edgemesh.app.data.local.db.InspectionDao
import com.edgemesh.app.data.local.db.InspectionEntity
import com.edgemesh.app.data.local.db.ModelManifestEntity
import com.edgemesh.app.data.local.db.SyncOutboxEntity
import com.edgemesh.app.data.local.prefs.AppPreferencesSnapshot
import com.edgemesh.app.data.local.prefs.InMemoryAppPreferences
import com.edgemesh.app.data.remote.EdgeMeshApiClient
import com.edgemesh.app.data.remote.GatewayConfigStore
import com.edgemesh.app.data.remote.TransportMode
import com.edgemesh.app.domain.model.DetectionBox
import com.edgemesh.app.domain.model.DomainPack
import com.edgemesh.app.domain.model.HardwareDelegate
import com.edgemesh.app.domain.model.InspectionRecord
import com.edgemesh.app.domain.model.NormalizedRect
import com.edgemesh.app.domain.model.RoutingDecision
import com.edgemesh.app.domain.model.SyncStatus
import com.edgemesh.app.domain.model.TelemetrySnapshot
import com.edgemesh.app.domain.model.ThermalState
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OutboxSyncEngineTest {

    private lateinit var tempDir: File
    private lateinit var storage: AndroidLocalFileStorage
    private lateinit var dao: InMemoryTestInspectionDao
    private lateinit var repository: RoomInspectionRepository

    private val fixedClock = object : ClockProvider {
        override fun nowEpochMillis(): Long = 1_796_200_000_000L
    }

    @BeforeTest
    fun setUp() {
        tempDir = Files.createTempDirectory("edgemesh-outbox-test").toFile()
        storage = AndroidLocalFileStorage(baseDir = tempDir)
        dao = InMemoryTestInspectionDao()
        repository = RoomInspectionRepository(dao = dao)
    }

    @AfterTest
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun syncPendingDrainsOutboxMarksSyncedAndPopulatesCloudRootCause() = runBlocking {
        val cropPath = storage.saveCropBytes("escalated.jpg", "roi-bytes".encodeToByteArray())
        val escalatedKey = "019ab500-0001-7000-8000-000000000001"
        val localKey = "019ab500-0002-7000-8000-000000000002"

        val escalatedRecord = InspectionRecord(
            id = "insp-001",
            clientIdempotencyKey = escalatedKey,
            orgId = "org-edgemesh-ind",
            deviceId = "edge-test-01",
            modelVersion = "v1.0.0",
            domainPack = DomainPack.LOGISTICS,
            routingDecision = RoutingDecision.CLOUD_ESCALATED,
            topConfidence = 0.56f,
            detections = listOf(
                DetectionBox(0.15f, 0.20f, 0.55f, 0.60f, 1, "parcel_crush", 0.56f),
            ),
            cropRegion = NormalizedRect(0.11f, 0.16f, 0.59f, 0.64f),
            cropLocalPath = cropPath,
            capturedAtEpochMs = 1_796_199_990_000L,
            deviceSequenceNum = 1L,
            syncStatus = SyncStatus.PENDING_ESCALATION,
        )
        val localOfflineRecord = InspectionRecord(
            id = "insp-002",
            clientIdempotencyKey = localKey,
            orgId = "org-edgemesh-ind",
            deviceId = "edge-test-01",
            modelVersion = "v1.0.0",
            domainPack = DomainPack.SAFETY,
            routingDecision = RoutingDecision.LOCAL_RESOLVED,
            topConfidence = 0.91f,
            detections = listOf(
                DetectionBox(0.20f, 0.25f, 0.70f, 0.75f, 0, "helmet_missing", 0.91f),
            ),
            cropRegion = null,
            cropLocalPath = null,
            capturedAtEpochMs = 1_796_199_995_000L,
            deviceSequenceNum = 2L,
            syncStatus = SyncStatus.PENDING_LOCAL,
        )

        repository.saveInspection(escalatedRecord)
        // Duplicate idempotency key with different primary ID must be ignored.
        repository.saveInspection(escalatedRecord.copy(id = "insp-duplicate"))
        repository.saveInspection(localOfflineRecord)

        assertEquals(2, repository.observePendingOutboxCount().first())
        assertEquals(3L, repository.getNextSequenceNumber())

        val engine = OutboxSyncEngine(
            dao = dao,
            fileStorage = storage,
            transport = LoopbackSyncTransport(simulatedNetworkLatencyMs = 0L),
            clock = fixedClock,
        )
        val summary = engine.syncPending()

        assertEquals(2, summary.attempted)
        assertEquals(2, summary.synced)
        assertEquals(0, summary.failed)
        assertEquals(0, repository.observePendingOutboxCount().first())

        val persisted = repository.observeInspections().first()
        assertEquals(2, persisted.size)

        val syncedEscalated = persisted.first { it.clientIdempotencyKey == escalatedKey }
        assertEquals(SyncStatus.SYNCED, syncedEscalated.syncStatus)
        assertNotNull(syncedEscalated.cloudRootCause)
        assertNotNull(syncedEscalated.cloudSeverityScore)
        assertTrue(syncedEscalated.cloudRootCause.isNotBlank())

        val syncedLocal = persisted.first { it.clientIdempotencyKey == localKey }
        assertEquals(SyncStatus.SYNCED, syncedLocal.syncStatus)
        assertNull(syncedLocal.cloudRootCause)
        assertNull(syncedLocal.cloudSeverityScore)
    }

    @Test
    fun syncPendingRecordsRetryBackoffWhenTransportFails() = runBlocking {
        val key = "019ab500-0003-7000-8000-000000000003"
        repository.saveInspection(
            InspectionRecord(
                id = "insp-003",
                clientIdempotencyKey = key,
                orgId = "org-edgemesh-ind",
                deviceId = "edge-test-01",
                modelVersion = "v1.0.0",
                domainPack = DomainPack.FACILITY,
                routingDecision = RoutingDecision.CLOUD_ESCALATED,
                topConfidence = 0.52f,
                detections = listOf(
                    DetectionBox(0.2f, 0.2f, 0.6f, 0.6f, 1, "pipe_corrosion", 0.52f),
                ),
                cropRegion = NormalizedRect(0.16f, 0.16f, 0.64f, 0.64f),
                cropLocalPath = null,
                capturedAtEpochMs = 1_796_199_999_000L,
                deviceSequenceNum = 1L,
                syncStatus = SyncStatus.PENDING_ESCALATION,
            ),
        )

        val failingTransport = object : SyncTransport {
            override suspend fun syncInspection(
                record: InspectionRecord,
                outboxItem: SyncOutboxEntity,
            ): SyncTransportResult {
                error("Simulated network timeout")
            }
        }

        val engine = OutboxSyncEngine(
            dao = dao,
            fileStorage = storage,
            transport = failingTransport,
            clock = fixedClock,
        )
        val summary = engine.syncPending()

        assertEquals(1, summary.attempted)
        assertEquals(0, summary.synced)
        assertEquals(1, summary.failed)
        assertEquals(1, repository.observePendingOutboxCount().first())

        val updatedRecord = repository.observeInspections().first().single()
        assertEquals(SyncStatus.FAILED, updatedRecord.syncStatus)
        val outboxItem = dao.getAllOutboxItems().single()
        assertEquals(1, outboxItem.retryCount)
        assertTrue(outboxItem.nextRetryAtEpochMs > fixedClock.nowEpochMillis())
        assertEquals("Simulated network timeout", outboxItem.lastError)
    }

    @Test
    fun syncPendingIngestsTelemetryBatchInLiveGatewayMode() = runBlocking {
        val telemetryBodies = mutableListOf<String>()
        val mockEngine = MockEngine { request ->
            val path = request.url.encodedPath
            when (path) {
                "/edgemesh.v1.TelemetryService/IngestTelemetryBatch" -> {
                    telemetryBodies += request.body.toByteArray().decodeToString()
                    respond(
                        content = """{"ingestedCount":1}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                else -> error("Unexpected path $path")
            }
        }

        val prefs = InMemoryAppPreferences(
            AppPreferencesSnapshot(
                isAuthenticated = true,
                orgId = "org-telemetry-99",
                deviceId = "em-android-9999",
                gatewayMode = TransportMode.LIVE_GATEWAY,
                gatewayBaseUrl = "http://10.0.2.2:8080",
            ),
        )
        val gatewayStore = GatewayConfigStore(prefs)
        val apiClient = EdgeMeshApiClient(gatewayStore, engine = mockEngine)
        val telemetryProvider = object : TelemetryProvider {
            override fun observeTelemetry(): Flow<TelemetrySnapshot> = flowOf(
                TelemetrySnapshot(
                    inferenceLatencyMs = 14.5,
                    fps = 12.0f,
                    activeDelegate = HardwareDelegate.NPU,
                    thermalState = ThermalState.NOMINAL,
                    memoryUsageMb = 120,
                    batteryPercent = 88,
                    timestampEpochMs = fixedClock.nowEpochMillis(),
                ),
            )
        }

        val key = "019ab500-0004-7000-8000-000000000004"
        repository.saveInspection(
            InspectionRecord(
                id = "insp-004",
                clientIdempotencyKey = key,
                orgId = "org-telemetry-99",
                deviceId = "em-android-9999",
                modelVersion = "v1.0.0",
                domainPack = DomainPack.LOGISTICS,
                routingDecision = RoutingDecision.LOCAL_RESOLVED,
                topConfidence = 0.94f,
                detections = emptyList(),
                cropRegion = null,
                cropLocalPath = null,
                capturedAtEpochMs = 1_796_199_999_000L,
                deviceSequenceNum = 1L,
                syncStatus = SyncStatus.PENDING_LOCAL,
            ),
        )

        val engine = OutboxSyncEngine(
            dao = dao,
            fileStorage = storage,
            transport = LoopbackSyncTransport(simulatedNetworkLatencyMs = 0L),
            clock = fixedClock,
            apiClient = apiClient,
            gatewayConfigStore = gatewayStore,
            telemetryProvider = telemetryProvider,
            appPreferences = prefs,
        )

        val summary = engine.syncPending()
        assertEquals(1, summary.synced)
        assertEquals(1, telemetryBodies.size)
        assertTrue(telemetryBodies.single().contains("org-telemetry-99"))
        assertTrue(telemetryBodies.single().contains("em-android-9999"))
        apiClient.close()
    }

    @Test
    fun deleteInspectionRemovesRecordAndOutboxItem() = runBlocking {
        val cropPath = storage.saveCropBytes("to-delete.webp", byteArrayOf(1, 2, 3, 4))
        val key = "019ab500-0005-7000-8000-000000000005"
        repository.saveInspection(
            InspectionRecord(
                id = "insp-005",
                clientIdempotencyKey = key,
                orgId = "org-edgemesh-ind",
                deviceId = "edge-test-01",
                modelVersion = "v1.0.0",
                domainPack = DomainPack.LOGISTICS,
                routingDecision = RoutingDecision.CLOUD_ESCALATED,
                topConfidence = 0.48f,
                detections = emptyList(),
                cropRegion = null,
                cropLocalPath = cropPath,
                capturedAtEpochMs = 1_796_199_999_000L,
                deviceSequenceNum = 1L,
                syncStatus = SyncStatus.PENDING_ESCALATION,
            ),
        )

        assertEquals(1, repository.observeInspections().first().size)
        assertEquals(1, repository.observePendingOutboxCount().first())

        repository.deleteInspection(key)
        assertTrue(storage.deleteFile(cropPath))

        assertEquals(0, repository.observeInspections().first().size)
        assertEquals(0, repository.observePendingOutboxCount().first())
        assertFalse(File(cropPath).exists())
    }

    @Test
    fun lruEvictionNeverDeletesUnsyncedOutboxCropFiles() = runBlocking {
        val pendingCropPath = storage.saveCropBytes("pending_oldest.webp", ByteArray(80) { 1 })
        val syncedCropPath = storage.saveCropBytes("synced_newer.webp", ByteArray(80) { 2 })
        assertTrue(File(pendingCropPath).setLastModified(1_000_000L))
        assertTrue(File(syncedCropPath).setLastModified(2_000_000L))

        val key = "019ab500-0006-7000-8000-000000000006"
        repository.saveInspection(
            InspectionRecord(
                id = key,
                clientIdempotencyKey = key,
                orgId = "org-edgemesh-ind",
                deviceId = "edge-test-01",
                modelVersion = "v1.0.0",
                domainPack = DomainPack.LOGISTICS,
                routingDecision = RoutingDecision.CLOUD_ESCALATED,
                topConfidence = 0.50f,
                detections = emptyList(),
                cropRegion = null,
                cropLocalPath = pendingCropPath,
                capturedAtEpochMs = 1_796_199_999_000L,
                deviceSequenceNum = 1L,
                syncStatus = SyncStatus.PENDING_ESCALATION,
            ),
        )

        val failingTransport = object : SyncTransport {
            override suspend fun syncInspection(
                record: InspectionRecord,
                outboxItem: SyncOutboxEntity,
            ): SyncTransportResult = error("Offline")
        }

        val engine = OutboxSyncEngine(
            dao = dao,
            fileStorage = storage,
            transport = failingTransport,
            clock = fixedClock,
            maxCropCacheBytes = 100L,
        )
        val summary = engine.syncPending()

        assertEquals(1, summary.failed)
        assertEquals(1, summary.evictedCropFiles)
        assertTrue(File(pendingCropPath).exists(), "Unsynced outbox crop must be protected from LRU eviction")
        assertFalse(File(syncedCropPath).exists(), "Orphaned/synced crop should be evicted first")
    }
}

private class InMemoryTestInspectionDao : InspectionDao {
    private val inspections = MutableStateFlow<List<InspectionEntity>>(emptyList())
    private val outbox = MutableStateFlow<List<SyncOutboxEntity>>(emptyList())
    private val models = MutableStateFlow<List<ModelManifestEntity>>(emptyList())

    override fun observeInspections(): Flow<List<InspectionEntity>> =
        inspections.map { list ->
            list.sortedWith(
                compareByDescending<InspectionEntity> { it.capturedAtEpochMs }
                    .thenByDescending { it.deviceSequenceNum },
            )
        }

    override suspend fun getInspectionByIdempotencyKey(idempotencyKey: String): InspectionEntity? =
        inspections.value.firstOrNull { it.clientIdempotencyKey == idempotencyKey }

    override suspend fun getMaxDeviceSequenceNum(): Long =
        inspections.value.maxOfOrNull { it.deviceSequenceNum } ?: 0L

    override suspend fun insertIgnore(entity: InspectionEntity): Long {
        val current = inspections.value
        if (current.any { it.id == entity.id || it.clientIdempotencyKey == entity.clientIdempotencyKey }) {
            return -1L
        }
        inspections.value = current + entity
        return (current.size + 1).toLong()
    }

    override suspend fun updateSyncResult(
        idempotencyKey: String,
        syncStatus: String,
        cloudRootCause: String?,
        cloudSeverityScore: Float?,
    ) {
        inspections.value = inspections.value.map { entity ->
            if (entity.clientIdempotencyKey == idempotencyKey) {
                entity.copy(
                    syncStatus = syncStatus,
                    cloudRootCause = cloudRootCause,
                    cloudSeverityScore = cloudSeverityScore,
                )
            } else {
                entity
            }
        }
    }

    override suspend fun updateSyncStatus(idempotencyKey: String, syncStatus: String) {
        inspections.value = inspections.value.map { entity ->
            if (entity.clientIdempotencyKey == idempotencyKey) {
                entity.copy(syncStatus = syncStatus)
            } else {
                entity
            }
        }
    }

    override suspend fun insertOutboxIgnore(item: SyncOutboxEntity): Long {
        val current = outbox.value
        if (current.any { it.idempotencyKey == item.idempotencyKey }) {
            return -1L
        }
        outbox.value = current + item
        return (current.size + 1).toLong()
    }

    override suspend fun getPendingOutboxItems(nowEpochMs: Long): List<SyncOutboxEntity> =
        outbox.value
            .filter { it.nextRetryAtEpochMs <= nowEpochMs }
            .sortedBy { it.createdAtEpochMs }

    override suspend fun getAllOutboxItems(): List<SyncOutboxEntity> =
        outbox.value.sortedBy { it.createdAtEpochMs }

    override fun observePendingOutboxCount(): Flow<Int> = outbox.map { it.size }

    override suspend fun deleteOutboxItem(idempotencyKey: String) {
        outbox.value = outbox.value.filterNot { it.idempotencyKey == idempotencyKey }
    }

    override suspend fun recordOutboxFailure(
        idempotencyKey: String,
        retryCount: Int,
        nextRetryAtEpochMs: Long,
        lastError: String,
    ) {
        outbox.value = outbox.value.map { item ->
            if (item.idempotencyKey == idempotencyKey) {
                item.copy(
                    retryCount = retryCount,
                    nextRetryAtEpochMs = nextRetryAtEpochMs,
                    lastError = lastError,
                )
            } else {
                item
            }
        }
    }

    override fun observeAllModels(): Flow<List<ModelManifestEntity>> =
        models.map { list -> list.sortedBy { it.id } }

    override fun observeActiveModel(): Flow<ModelManifestEntity?> =
        models.map { list -> list.firstOrNull { it.isActive } }

    override suspend fun countModels(): Int = models.value.size

    override suspend fun insertModelsIgnore(models: List<ModelManifestEntity>) {
        val existingIds = this.models.value.map { it.id }.toSet()
        this.models.value = this.models.value + models.filterNot { it.id in existingIds }
    }

    override suspend fun setActivePack(packName: String) {
        models.value = models.value.map { it.copy(isActive = it.domainPack == packName) }
    }

    override suspend fun upgradeBundledModelMetadataIfMissing(
        id: String,
        fileSizeBytes: Long,
        sha256Hash: String,
        localFilePath: String,
    ) {
        models.value = models.value.map { model ->
            if (model.id == id && model.localFilePath.isNullOrBlank()) {
                model.copy(
                    fileSizeBytes = fileSizeBytes,
                    sha256Hash = sha256Hash,
                    localFilePath = localFilePath,
                )
            } else {
                model
            }
        }
    }

    override suspend fun getModelByPack(packName: String): ModelManifestEntity? =
        models.value.firstOrNull { it.domainPack == packName }

    override suspend fun upsertModel(model: ModelManifestEntity) {
        models.value = models.value.filterNot { it.id == model.id } + model
    }

    override suspend fun deleteOtherModelsForPack(packName: String, keepId: String) {
        models.value = models.value.filterNot { it.domainPack == packName && it.id != keepId }
    }

    override suspend fun rollbackModelPath(packName: String): Int {
        var updated = 0
        models.value = models.value.map { model ->
            if (model.domainPack == packName && !model.previousLocalFilePath.isNullOrBlank()) {
                updated += 1
                model.copy(
                    localFilePath = model.previousLocalFilePath,
                    previousLocalFilePath = null,
                )
            } else {
                model
            }
        }
        return updated
    }

    override suspend fun deleteAllOutboxItems() {
        outbox.value = emptyList()
    }

    override suspend fun deleteAllInspections() {
        inspections.value = emptyList()
    }

    override suspend fun deleteInspectionByKey(idempotencyKey: String) {
        inspections.value = inspections.value.filterNot { it.clientIdempotencyKey == idempotencyKey }
    }
}
