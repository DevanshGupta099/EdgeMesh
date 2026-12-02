package com.edgemesh.app.core.platform

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import com.edgemesh.app.domain.model.NormalizedRect
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.math.roundToInt

class AndroidFrameCropper : FrameCropper {

    override fun cropAndCompressWebp(
        frameBytes: ByteArray,
        width: Int,
        height: Int,
        cropRegion: NormalizedRect,
        maxDimensionPx: Int,
        quality: Int,
    ): ByteArray {
        if (frameBytes.isEmpty()) return ByteArray(0)

        val srcBitmap = decodeBitmap(frameBytes, width, height) ?: return ByteArray(0)
        var cropped: Bitmap? = null
        var resized: Bitmap? = null
        return try {
            val safeW = srcBitmap.width.coerceAtLeast(1)
            val safeH = srcBitmap.height.coerceAtLeast(1)
            val leftPx = (cropRegion.left.coerceIn(0f, 1f) * safeW).toInt().coerceIn(0, safeW - 1)
            val topPx = (cropRegion.top.coerceIn(0f, 1f) * safeH).toInt().coerceIn(0, safeH - 1)
            val rightPx = (cropRegion.right.coerceIn(0f, 1f) * safeW).toInt().coerceIn(leftPx + 1, safeW)
            val bottomPx = (cropRegion.bottom.coerceIn(0f, 1f) * safeH).toInt().coerceIn(topPx + 1, safeH)

            val cropW = (rightPx - leftPx).coerceAtLeast(1)
            val cropH = (bottomPx - topPx).coerceAtLeast(1)

            cropped = Bitmap.createBitmap(srcBitmap, leftPx, topPx, cropW, cropH)

            val maxBound = maxDimensionPx.coerceAtLeast(64)
            val largestSide = maxOf(cropped.width, cropped.height)
            val outputBitmap = if (largestSide > maxBound) {
                val scale = maxBound.toFloat() / largestSide.toFloat()
                val targetW = (cropped.width * scale).roundToInt().coerceAtLeast(1)
                val targetH = (cropped.height * scale).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(cropped, targetW, targetH, true).also {
                    resized = it
                }
            } else {
                cropped
            }

            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }

            ByteArrayOutputStream().use { out ->
                outputBitmap.compress(format, quality.coerceIn(1, 100), out)
                out.toByteArray()
            }
        } finally {
            resized?.let { if (!it.isRecycled) it.recycle() }
            cropped?.let { if (!it.isRecycled && it !== resized) it.recycle() }
            if (!srcBitmap.isRecycled) srcBitmap.recycle()
        }
    }

    private fun decodeBitmap(
        frameBytes: ByteArray,
        width: Int,
        height: Int,
    ): Bitmap? {
        if (width > 0 && height > 0 && frameBytes.size == width * height * 4) {
            return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                copyPixelsFromBuffer(ByteBuffer.wrap(frameBytes))
            }
        }
        return BitmapFactory.decodeByteArray(frameBytes, 0, frameBytes.size)
    }
}

actual fun createPlatformFrameCropper(): FrameCropper = AndroidFrameCropper()
