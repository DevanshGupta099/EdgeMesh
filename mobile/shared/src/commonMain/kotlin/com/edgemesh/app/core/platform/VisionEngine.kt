package com.edgemesh.app.core.platform

import com.edgemesh.app.domain.model.DetectionBox
import com.edgemesh.app.domain.model.HardwareDelegate
import com.edgemesh.app.domain.model.ModelManifest

interface VisionEngine {
    val activeDelegate: HardwareDelegate

    suspend fun loadModel(
        manifest: ModelManifest,
        modelPath: String,
        preferredDelegates: List<HardwareDelegate> = HardwareDelegate.entries,
    )

    suspend fun analyzeFrame(
        frameBytes: ByteArray,
        width: Int,
        height: Int,
        rotationDegrees: Int = 0,
    ): List<DetectionBox>

    fun close()
}
