package com.edgemesh.app.core.platform

import com.edgemesh.app.domain.model.NormalizedRect

class IosFrameCropper : FrameCropper {
    override fun cropAndCompressWebp(
        frameBytes: ByteArray,
        width: Int,
        height: Int,
        cropRegion: NormalizedRect,
        maxDimensionPx: Int,
        quality: Int,
    ): ByteArray = ByteArray(0)
}

actual fun createPlatformFrameCropper(): FrameCropper = IosFrameCropper()
