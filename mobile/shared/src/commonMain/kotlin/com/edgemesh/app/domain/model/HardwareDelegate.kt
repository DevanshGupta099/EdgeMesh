package com.edgemesh.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class HardwareDelegate(val priority: Int) {
    NPU(priority = 0),
    GPU(priority = 1),
    CPU(priority = 2),
}
