package com.edgemesh.app.core.platform

import com.edgemesh.app.domain.model.NormalizedRect

interface FrameCropper {
    fun cropAndCompressWebp(
        frameBytes: ByteArray,
        width: Int,
        height: Int,
        cropRegion: NormalizedRect,
        maxDimensionPx: Int = 640,
        quality: Int = 80,
    ): ByteArray
}

expect fun createPlatformFrameCropper(): FrameCropper
