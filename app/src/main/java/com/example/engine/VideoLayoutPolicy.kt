package com.example.engine

/** Pure geometry used by the player. Displayed video size wins over coded track dimensions. */
internal object VideoLayoutPolicy {
    data class Viewport(val width: Float, val height: Float)

    fun displayAspect(width: Int, height: Int, rotation: Int, measuredAspect: Float): Float {
        if (measuredAspect.isFinite() && measuredAspect > 0f) return measuredAspect
        if (width <= 0 || height <= 0) return 0f
        val normalized = ((rotation % 360) + 360) % 360
        return if (normalized == 90 || normalized == 270) height.toFloat() / width else width.toFloat() / height
    }

    fun fitViewport(width: Float, height: Float, aspect: Float): Viewport {
        if (width <= 0f || height <= 0f || !width.isFinite() || !height.isFinite()) return Viewport(0f, 0f)
        if (aspect <= 0f || !aspect.isFinite()) return Viewport(width, height)
        return if (width / height > aspect) Viewport(height * aspect, height)
            else Viewport(width, width / aspect)
    }

    fun originalViewport(width: Float, height: Float, nativeWidth: Float, nativeHeight: Float, aspect: Float): Viewport {
        if (nativeWidth <= 0f || nativeHeight <= 0f) return fitViewport(width, height, aspect)
        return fitViewport(minOf(width, nativeWidth), minOf(height, nativeHeight), aspect)
    }
}
