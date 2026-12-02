package com.edgemesh.app.data.remote

import com.edgemesh.app.domain.model.DomainPack
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EdgeMeshWireDtosTest {

    private val gatewayJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun decodesLiveGoConnectRpcProtojsonManifestWithStringInt64() {
        val raw = """
            {
              "updateAvailable": true,
              "manifest": {
                "id": "logistics-v1.0.0-int8",
                "domainPack": "LOGISTICS",
                "semver": "v1.0.0",
                "quantizationType": "INT8",
                "fileSizeBytes": "4563519",
                "sha256Hash": "2E04C53BFEAC0AC2A30C057C7E2A777594CE39BAAAC35A92F74FB1E8C4FC4E0B",
                "downloadUrl": "http://10.0.2.2:9000/edgemesh-models/logistics-v1.0.0-int8.tflite",
                "canaryCohortPercent": 100,
                "status": "ACTIVE",
                "benchmarkMapScore": 0.831,
                "createdAtEpochMs": "1796212351481"
              }
            }
        """.trimIndent()

        val response = gatewayJson.decodeFromString<CheckModelUpdateResponse>(raw)
        assertTrue(response.updateAvailable)
        val wire = assertNotNull(response.manifest)
        assertEquals(4_563_519L, wire.fileSizeBytes)
        assertEquals(100, wire.canaryCohortPercent)

        val domain = wire.toDomain()
        assertEquals("logistics-v1.0.0-int8", domain.id)
        assertEquals(DomainPack.LOGISTICS, domain.domainPack)
        assertEquals(4_563_519L, domain.fileSizeBytes)
        assertEquals(
            "2e04c53bfeac0ac2a30c057c7e2a777594ce39baaac35a92f74fb1e8c4fc4e0b",
            domain.sha256Hash,
        )
    }

    @Test
    fun decodesNumericInt64AndProto3OmittedZeroDefaults() {
        val numericRaw = """
            {
              "updateAvailable": true,
              "manifest": {
                "id": "safety-v1.1.0-int8",
                "domainPack": "SAFETY",
                "semver": "v1.1.0",
                "fileSizeBytes": 123456,
                "sha256Hash": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                "downloadUrl": "https://huggingface.co/edgemesh/safety-v1.1.0-int8.tflite"
              }
            }
        """.trimIndent()

        val decoded = gatewayJson.decodeFromString<CheckModelUpdateResponse>(numericRaw)
        val manifest = assertNotNull(decoded.manifest)
        assertEquals(123_456L, manifest.fileSizeBytes)
        assertEquals(0, manifest.canaryCohortPercent)

        val emptyUpdate = gatewayJson.decodeFromString<CheckModelUpdateResponse>("{}")
        assertFalse(emptyUpdate.updateAvailable)
        assertNull(emptyUpdate.manifest)
    }

    @Test
    fun proto3OmittedFalseAcceptedInWireSyncAckDecodesAsRejected() {
        // Go protojson omits `"accepted": false` because false is the proto3 boolean default.
        val raw = """
            {
              "results": [
                {
                  "clientIdempotencyKey": "019ab600-0000-7000-8000-000000000001",
                  "accepted": true
                },
                {
                  "clientIdempotencyKey": "019ab600-0000-7000-8000-000000000002",
                  "errorMessage": "crop_object_key outside authenticated organization prefix"
                }
              ]
            }
        """.trimIndent()

        val response = gatewayJson.decodeFromString<SyncInspectionBatchResponse>(raw)
        assertEquals(2, response.results.size)
        assertTrue(response.results[0].accepted)
        assertFalse(response.results[1].accepted)
        assertEquals(
            "crop_object_key outside authenticated organization prefix",
            response.results[1].errorMessage,
        )
    }
}
