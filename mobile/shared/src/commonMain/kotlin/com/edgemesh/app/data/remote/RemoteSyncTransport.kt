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
                val presignedResponse = apiClient.requestPresignedUploads(
                    RequestPresignedUploadsRequest(
                        orgId = record.orgId,
                        deviceId = record.deviceId,
                        uploads = listOf(
                            PresignedUploadDescriptor(
                                clientIdempotencyKey = record.clientIdempotencyKey,
                                contentType = "image/webp",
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
                    contentType = "image/webp",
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
}
