package com.edgemesh.app.feature.scanner

data class ProjectedRect(
    val leftPx: Float,
    val topPx: Float,
    val rightPx: Float,
    val bottomPx: Float,
) {
    val widthPx: Float
        get() = (rightPx - leftPx).coerceAtLeast(0f)

    val heightPx: Float
        get() = (bottomPx - topPx).coerceAtLeast(0f)
}

object CoordinateMapper {

    /**
     * Projects normalized `[0..1]` source coordinates into a destination canvas
     * rendered with CameraX `PreviewView.ScaleType.FILL_CENTER` (uniform scale
     * filling the destination while center-cropping any excess source dimension).
     */
    fun projectFillCenter(
        normLeft: Float,
        normTop: Float,
        normRight: Float,
        normBottom: Float,
        sourceWidth: Int,
        sourceHeight: Int,
        canvasWidth: Float,
        canvasHeight: Float,
    ): ProjectedRect {
        if (sourceWidth <= 0 || sourceHeight <= 0 || canvasWidth <= 0f || canvasHeight <= 0f) {
            return ProjectedRect(
                leftPx = normLeft * canvasWidth,
                topPx = normTop * canvasHeight,
                rightPx = normRight * canvasWidth,
                bottomPx = normBottom * canvasHeight,
            )
        }

        val scale = maxOf(
            canvasWidth / sourceWidth.toFloat(),
            canvasHeight / sourceHeight.toFloat(),
        )
        val renderedWidth = sourceWidth.toFloat() * scale
        val renderedHeight = sourceHeight.toFloat() * scale
        val offsetX = (canvasWidth - renderedWidth) / 2f
        val offsetY = (canvasHeight - renderedHeight) / 2f

        return ProjectedRect(
            leftPx = offsetX + normLeft * renderedWidth,
            topPx = offsetY + normTop * renderedHeight,
            rightPx = offsetX + normRight * renderedWidth,
            bottomPx = offsetY + normBottom * renderedHeight,
        )
    }

    /**
     * Projects normalized `[0..1]` source coordinates into a destination canvas
     * rendered with `ContentScale.Fit` (uniform scale fitting completely inside
     * the destination while centering any letterbox/pillarbox margin).
     */
    fun projectContentFit(
        normLeft: Float,
        normTop: Float,
        normRight: Float,
        normBottom: Float,
        sourceWidth: Int,
        sourceHeight: Int,
        canvasWidth: Float,
        canvasHeight: Float,
    ): ProjectedRect {
        if (sourceWidth <= 0 || sourceHeight <= 0 || canvasWidth <= 0f || canvasHeight <= 0f) {
            return ProjectedRect(
                leftPx = normLeft * canvasWidth,
                topPx = normTop * canvasHeight,
                rightPx = normRight * canvasWidth,
                bottomPx = normBottom * canvasHeight,
            )
        }

        val scale = minOf(
            canvasWidth / sourceWidth.toFloat(),
            canvasHeight / sourceHeight.toFloat(),
        )
        val renderedWidth = sourceWidth.toFloat() * scale
        val renderedHeight = sourceHeight.toFloat() * scale
        val offsetX = (canvasWidth - renderedWidth) / 2f
        val offsetY = (canvasHeight - renderedHeight) / 2f

        return ProjectedRect(
            leftPx = offsetX + normLeft * renderedWidth,
            topPx = offsetY + normTop * renderedHeight,
            rightPx = offsetX + normRight * renderedWidth,
            bottomPx = offsetY + normBottom * renderedHeight,
        )
    }
}
