package com.edgemesh.app.data.remote

import com.edgemesh.app.data.local.db.SyncOutboxEntity
import com.edgemesh.app.data.local.sync.SyncTransport
import com.edgemesh.app.data.local.sync.SyncTransportResult
import com.edgemesh.app.domain.model.InspectionRecord

class SwitchableSyncTransport(
    private val gatewayConfigStore: GatewayConfigStore,
    private val loopbackTransport: SyncTransport,
    private val remoteTransport: SyncTransport,
) : SyncTransport {

    override suspend fun syncInspection(
        record: InspectionRecord,
        outboxItem: SyncOutboxEntity,
    ): SyncTransportResult = when (gatewayConfigStore.config.value.mode) {
        TransportMode.SANDBOX_LOOPBACK -> loopbackTransport.syncInspection(record, outboxItem)
        TransportMode.LIVE_GATEWAY -> remoteTransport.syncInspection(record, outboxItem)
    }
}
