package com.edgemesh.app.core.platform

import com.edgemesh.app.domain.model.DetectionBox
import com.edgemesh.app.domain.model.HardwareDelegate
import com.edgemesh.app.domain.model.ModelManifest

data class FrameAnalysisResult(
    val detections: List<DetectionBox>,
    val inferenceDurationMs: Double,
    val activeDelegate: HardwareDelegate,
)

data class BenchmarkResult(
    val requestedDelegate: HardwareDelegate,
    val resolvedDelegate: HardwareDelegate,
    val fallbackOccurred: Boolean,
    val p50Ms: Double,
    val p95Ms: Double,
    val avgFps: Double,
    val modelSizeBytes: Long,
    val iterations: Int,
    val warmupIterations: Int,
    val sampleDurationsMs: List<Double> = emptyList(),
)

interface VisionEngine {
    val activeDelegate: HardwareDelegate

    val isLiveCaptureSupported: Boolean
        get() = true

    val lastInferenceDurationMs: Double
        get() = 0.0

    val rollingFps: Float
        get() = 0f

    val isModelLoaded: Boolean
        get() = false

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

    suspend fun analyzeFrameTimed(
        frameBytes: ByteArray,
        width: Int,
        height: Int,
        rotationDegrees: Int = 0,
    ): FrameAnalysisResult {
        val detections = analyzeFrame(frameBytes, width, height, rotationDegrees)
        return FrameAnalysisResult(
            detections = detections,
            inferenceDurationMs = lastInferenceDurationMs,
            activeDelegate = activeDelegate,
        )
    }

    suspend fun validateModelCandidate(
        manifest: ModelManifest,
        candidatePath: String,
    ): Boolean = true

    suspend fun runBenchmark(
        iterations: Int = 20,
        warmup: Int = 5,
    ): BenchmarkResult

    fun close()
}

expect fun createPlatformVisionEngine(): VisionEngine
