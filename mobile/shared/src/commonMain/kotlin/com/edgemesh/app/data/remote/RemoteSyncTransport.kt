package com.edgemesh.app.data.remote

import com.edgemesh.app.core.platform.LocalFileStorage
import com.edgemesh.app.data.local.db.SyncOutboxEntity
import com.edgemesh.app.data.local.sync.SyncTransport
import com.edgemesh.app.data.local.sync.SyncTransportResult
import com.edgemesh.app.domain.model.InspectionRecord

class RemoteSyncTransport(
    private val apiClient: EdgeMeshApiClient,
    private val fileStorage: LocalFileStorage,
) : SyncTransport {

    override suspend fun syncInspection(
        record: InspectionRecord,
        outboxItem: SyncOutboxEntity,
    ): SyncTransportResult {
        var uploadedObjectKey: String? = null
        val cropPath = outboxItem.cropLocalPath ?: record.cropLocalPath

        if (outboxItem.requiresCropUpload && !cropPath.isNullOrBlank()) {
            val cropBytes = fileStorage.readBytes(cropPath)
            if (cropBytes != null && cropBytes.isNotEmpty()) {
                val resolvedContentType = resolveCropContentType(cropPath, cropBytes)
                val presignedResponse = apiClient.requestPresignedUploads(
                    RequestPresignedUploadsRequest(
                        orgId = record.orgId,
                        deviceId = record.deviceId,
                        uploads = listOf(
                            PresignedUploadDescriptor(
                                clientIdempotencyKey = record.clientIdempotencyKey,
                                contentType = resolvedContentType,
                                byteSize = cropBytes.size.toLong(),
                            ),
                        ),
                    ),
                )
                val target = presignedResponse.urls.firstOrNull {
                    it.clientIdempotencyKey == record.clientIdempotencyKey
                } ?: presignedResponse.urls.firstOrNull()
                    ?: error("Gateway returned no presigned URL for ${record.clientIdempotencyKey}")

                apiClient.uploadCropToPresignedUrl(
                    presignedUrl = target.uploadUrl,
                    cropBytes = cropBytes,
                    contentType = resolvedContentType,
                )
                uploadedObjectKey = target.objectKey.ifBlank { null }
            }
        }

        val batchResponse = apiClient.syncInspectionBatch(
            SyncInspectionBatchRequest(
                orgId = record.orgId,
                deviceId = record.deviceId,
                inspections = listOf(record.toWire(cropObjectKey = uploadedObjectKey)),
            ),
        )

        val ack = batchResponse.results.firstOrNull {
            it.clientIdempotencyKey == record.clientIdempotencyKey
        } ?: batchResponse.results.firstOrNull()

        if (ack != null && !ack.accepted) {
            error(ack.errorMessage ?: "Gateway rejected inspection ${record.clientIdempotencyKey}")
        }

        return SyncTransportResult(
            cloudRootCause = ack?.cloudRootCause,
            cloudSeverityScore = ack?.cloudSeverityScore,
        )
    }

    private fun resolveCropContentType(path: String, bytes: ByteArray): String {
        val isWebpMagic = bytes.size >= 12 &&
            bytes[0] == 0x52.toByte() && bytes[1] == 0x49.toByte() &&
            bytes[2] == 0x46.toByte() && bytes[3] == 0x46.toByte() &&
            bytes[8] == 0x57.toByte() && bytes[9] == 0x45.toByte() &&
            bytes[10] == 0x42.toByte() && bytes[11] == 0x50.toByte()
        if (isWebpMagic || path.endsWith(".webp", ignoreCase = true)) {
            return "image/webp"
        }
        val isJpegMagic = bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
        if (isJpegMagic) {
            return "image/jpeg"
        }
        if (path.endsWith(".txt", ignoreCase = true) || bytes.startsWithAsciiPrefix("EDGEMESH_ROI_CROP|")) {
            return "text/plain"
        }
        return if (path.endsWith(".jpg", ignoreCase = true) || path.endsWith(".jpeg", ignoreCase = true)) {
            "image/jpeg"
        } else {
            "application/octet-stream"
        }
    }

    private fun ByteArray.startsWithAsciiPrefix(prefix: String): Boolean {
        val prefixBytes = prefix.encodeToByteArray()
        if (size < prefixBytes.size) return false
        for (i in prefixBytes.indices) {
            if (this[i] != prefixBytes[i]) return false
        }
        return true
    }
}
