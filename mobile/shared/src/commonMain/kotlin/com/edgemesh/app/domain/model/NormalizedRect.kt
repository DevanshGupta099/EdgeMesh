package com.edgemesh.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    init {
        require(left in 0f..1f) { "left must be in [0f, 1f], was $left" }
        require(top in 0f..1f) { "top must be in [0f, 1f], was $top" }
        require(right in 0f..1f) { "right must be in [0f, 1f], was $right" }
        require(bottom in 0f..1f) { "bottom must be in [0f, 1f], was $bottom" }
        require(left <= right) { "left ($left) must be <= right ($right)" }
        require(top <= bottom) { "top ($top) must be <= bottom ($bottom)" }
    }

    fun padded(marginRatio: Float = 0.10f): NormalizedRect {
        require(marginRatio >= 0f) { "marginRatio must be >= 0f, was $marginRatio" }
        val padX = (right - left) * marginRatio
        val padY = (bottom - top) * marginRatio
        return NormalizedRect(
            left = (left - padX).coerceIn(0f, 1f),
            top = (top - padY).coerceIn(0f, 1f),
            right = (right + padX).coerceIn(0f, 1f),
            bottom = (bottom + padY).coerceIn(0f, 1f),
        )
    }

    companion object {
        val FULL_FRAME = NormalizedRect(left = 0f, top = 0f, right = 1f, bottom = 1f)

        fun unionOf(rects: Iterable<NormalizedRect>): NormalizedRect {
            val iterator = rects.iterator()
            require(iterator.hasNext()) { "Cannot compute union of empty rect collection" }
            val first = iterator.next()
            var minLeft = first.left
            var minTop = first.top
            var maxRight = first.right
            var maxBottom = first.bottom
            while (iterator.hasNext()) {
                val rect = iterator.next()
                if (rect.left < minLeft) minLeft = rect.left
                if (rect.top < minTop) minTop = rect.top
                if (rect.right > maxRight) maxRight = rect.right
                if (rect.bottom > maxBottom) maxBottom = rect.bottom
            }
            return NormalizedRect(
                left = minLeft,
                top = minTop,
                right = maxRight,
                bottom = maxBottom,
            )
        }
    }
}
