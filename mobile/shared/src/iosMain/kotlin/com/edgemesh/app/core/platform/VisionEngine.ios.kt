package com.edgemesh.app.core.platform

import com.edgemesh.app.domain.model.DetectionBox
import com.edgemesh.app.domain.model.HardwareDelegate
import com.edgemesh.app.domain.model.ModelManifest
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.dataWithContentsOfFile
import platform.posix.memcpy

@OptIn(ExperimentalForeignApi::class)
class IosVisionEngine : VisionEngine {
    override val activeDelegate: HardwareDelegate = HardwareDelegate.CPU

    /**
     * Native AVFoundation + CoreML/LiteRT iOS bridge is scheduled for Phase 2;
     * until wired, iOS defaults into SIM mode rather than a blank camera surface.
     */
    override val isLiveCaptureSupported: Boolean = false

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
    ): Boolean {
        if (candidatePath.isBlank()) return false
        if (!NSFileManager.defaultManager.fileExistsAtPath(candidatePath)) return false
        val data = NSData.dataWithContentsOfFile(candidatePath) ?: return false
        if (data.length < 8UL) return false
        val header = ByteArray(8).apply {
            usePinned { pinned ->
                memcpy(pinned.addressOf(0), data.bytes, 8UL)
            }
        }
        // Verify standard TFLite / LiteRT FlatBuffer file identifier ("TFL3" at offset 4..7).
        return header[4] == 'T'.code.toByte() &&
            header[5] == 'F'.code.toByte() &&
            header[6] == 'L'.code.toByte() &&
            header[7] == '3'.code.toByte()
    }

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
