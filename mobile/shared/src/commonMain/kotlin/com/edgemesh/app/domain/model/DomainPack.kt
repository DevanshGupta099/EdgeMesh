package com.edgemesh.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class DomainPack(
    val displayName: String,
    val description: String,
) {
    LOGISTICS(
        displayName = "Logistics",
        description = "Parcel damage, barcode occlusion, and pallet integrity inspection.",
    ),
    SAFETY(
        displayName = "Safety",
        description = "PPE compliance, hazard zone intrusion, and spill detection.",
    ),
    FACILITY(
        displayName = "Facility",
        description = "Structural wear, equipment anomalies, and maintenance diagnostics.",
    ),
}
