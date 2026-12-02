package com.edgemesh.app.core.platform

import com.edgemesh.app.domain.model.DetectionBox
import com.edgemesh.app.domain.model.HardwareDelegate
import com.edgemesh.app.domain.model.ModelManifest

class IosVisionEngine : VisionEngine {
    override val activeDelegate: HardwareDelegate = HardwareDelegate.CPU

    override suspend fun loadModel(
        manifest: ModelManifest,
        modelPath: String,
        preferredDelegates: List<HardwareDelegate>,
    ) = Unit

    override suspend fun analyzeFrame(
        frameBytes: ByteArray,
        width: Int,
        height: Int,
        rotationDegrees: Int,
    ): List<DetectionBox> = emptyList()

    override suspend fun validateModelCandidate(
        manifest: ModelManifest,
        candidatePath: String,
    ): Boolean = true

    override suspend fun runBenchmark(
        iterations: Int,
        warmup: Int,
    ): BenchmarkResult = BenchmarkResult(
        requestedDelegate = HardwareDelegate.CPU,
        resolvedDelegate = HardwareDelegate.CPU,
        fallbackOccurred = false,
        p50Ms = 0.0,
        p95Ms = 0.0,
        avgFps = 0.0,
        modelSizeBytes = 0L,
        iterations = iterations,
        warmupIterations = warmup,
    )

    override fun close() = Unit
}

actual fun createPlatformVisionEngine(): VisionEngine = IosVisionEngine()
