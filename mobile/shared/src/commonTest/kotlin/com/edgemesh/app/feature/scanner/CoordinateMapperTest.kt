package com.edgemesh.app.feature.scanner

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CoordinateMapperTest {

    @Test
    fun projectFillCenterAccountsForHorizontalCropWhenSourceIsWiderThanCanvas() {
        // 1280x720 (16:9 landscape) rendered inside 1080x2100 portrait canvas:
        // scale = max(1080/1280 = 0.84375, 2100/720 = 2.91667) = 2.91667
        // renderedWidth = 3733.33, offsetX = (1080 - 3733.33)/2 = -1326.67
        val projected = CoordinateMapper.projectFillCenter(
            normLeft = 0.5f,
            normTop = 0.25f,
            normRight = 0.5f,
            normBottom = 0.75f,
            sourceWidth = 1280,
            sourceHeight = 720,
            canvasWidth = 1080f,
            canvasHeight = 2100f,
        )

        assertApprox(540f, projected.leftPx)
        assertApprox(540f, projected.rightPx)
        assertApprox(525f, projected.topPx)
        assertApprox(1575f, projected.bottomPx)

        // Off-center horizontal point must diverge significantly from naive (norm * canvasWidth)
        val box = CoordinateMapper.projectFillCenter(
            normLeft = 0.4f,
            normTop = 0.2f,
            normRight = 0.6f,
            normBottom = 0.8f,
            sourceWidth = 1280,
            sourceHeight = 720,
            canvasWidth = 1080f,
            canvasHeight = 2100f,
        )
        // Expected width = 0.2 * 3733.3333 = 746.6667 (vs naive 0.2 * 1080 = 216)
        assertApprox(746.67f, box.widthPx, tolerance = 0.2f)
        assertTrue(box.leftPx < 0.4f * 1080f)
    }

    @Test
    fun projectFillCenterAccountsForVerticalCropWhenCanvasIsWiderThanSource() {
        // 480x640 (3:4) rendered inside 1080x1080 square canvas:
        // scale = max(1080/480 = 2.25, 1080/640 = 1.6875) = 2.25
        // renderedWidth = 1080, renderedHeight = 1440, offsetY = (1080 - 1440)/2 = -180
        val projected = CoordinateMapper.projectFillCenter(
            normLeft = 0.25f,
            normTop = 0.5f,
            normRight = 0.75f,
            normBottom = 0.75f,
            sourceWidth = 480,
            sourceHeight = 640,
            canvasWidth = 1080f,
            canvasHeight = 1080f,
        )

        assertApprox(270f, projected.leftPx)
        assertApprox(810f, projected.rightPx)
        assertApprox(540f, projected.topPx)
        assertApprox(900f, projected.bottomPx)
    }

    @Test
    fun projectContentFitCentersImageWithLetterboxPadding() {
        // 1280x720 (16:9) inside 1000x1000 canvas -> rendered 1000x562.5 centered vertically (offsetY = 218.75)
        val projected = CoordinateMapper.projectContentFit(
            normLeft = 0.1f,
            normTop = 0.0f,
            normRight = 0.9f,
            normBottom = 1.0f,
            sourceWidth = 1280,
            sourceHeight = 720,
            canvasWidth = 1000f,
            canvasHeight = 1000f,
        )

        assertApprox(100f, projected.leftPx)
        assertApprox(900f, projected.rightPx)
        assertApprox(218.75f, projected.topPx)
        assertApprox(781.25f, projected.bottomPx)
    }

    @Test
    fun fallsBackToDirectCanvasScalingWhenSourceDimensionsMissing() {
        val projected = CoordinateMapper.projectFillCenter(
            normLeft = 0.2f,
            normTop = 0.3f,
            normRight = 0.8f,
            normBottom = 0.9f,
            sourceWidth = 0,
            sourceHeight = 0,
            canvasWidth = 1000f,
            canvasHeight = 2000f,
        )

        assertEquals(200f, projected.leftPx)
        assertEquals(600f, projected.topPx)
        assertEquals(800f, projected.rightPx)
        assertEquals(1800f, projected.bottomPx)
    }

    private fun assertApprox(expected: Float, actual: Float, tolerance: Float = 0.05f) {
        assertTrue(
            abs(expected - actual) <= tolerance,
            "Expected ~$expected within $tolerance, got $actual",
        )
    }
}
