package com.example.engine

import com.example.model.*
import kotlin.math.abs
import kotlin.math.roundToInt

/** Source time and timeline time are distinct. Never export a different edit silently. */
internal object VideoTimelinePolicy {
    data class Position(val clip: VideoClipItem, val timelineStartMs: Long, val sourceMs: Long)
    data class Dimensions(val width: Int, val height: Int)

    fun duration(clips: List<VideoClipItem>): Long = clips.sumOf { it.effectiveDurationMs }

    fun position(clips: List<VideoClipItem>, timeMs: Long): Position? {
        if (clips.isEmpty()) return null
        val capped = timeMs.coerceIn(0L, (duration(clips) - 1L).coerceAtLeast(0L))
        var start = 0L
        for (clip in clips) {
            val end = start + clip.effectiveDurationMs
            if (capped < end) {
                val sourceOffset = ((capped - start) * clip.speed).toLong()
                val source = when {
                    clip.isFreezeFrame -> clip.freezeAtMs
                    clip.isReversed -> clip.trimEndMs - 1L - sourceOffset
                    else -> clip.trimStartMs + sourceOffset
                }
                return Position(clip, start, source.coerceIn(0L, (clip.sourceDurationMs - 1L).coerceAtLeast(0L)))
            }
            start = end
        }
        return null
    }

    fun dimensions(width: Int, height: Int, aspect: Float?): Dimensions {
        require(width >= 2 && height >= 2)
        val ratio = aspect?.takeIf { it.isFinite() && it > 0f } ?: width.toFloat() / height
        val landscape = ratio >= 1f
        val maxWidth = if (landscape) maxOf(width, height) else minOf(width, height)
        val maxHeight = if (landscape) minOf(width, height) else maxOf(width, height)
        var w = maxWidth
        var h = (w / ratio).roundToInt()
        if (h > maxHeight) { h = maxHeight; w = (h * ratio).roundToInt() }
        fun even(v: Int) = (v / 2 * 2).coerceAtLeast(2)
        return Dimensions(even(w), even(h))
    }

    fun clipErrors(state: VideoProjectState): List<String> = buildList {
        if (state.clips.isEmpty()) add("Add a video or image to the timeline.")
        state.clips.forEachIndexed { i, clip ->
            val label = "Clip ${i + 1}"
            if (clip.sourceDurationMs <= 0L || clip.trimStartMs < 0L || clip.trimEndMs <= clip.trimStartMs || clip.trimEndMs > clip.sourceDurationMs) add("$label: invalid source or trim range")
            if (!clip.speed.isFinite() || clip.speed !in 0.1f..8f) add("$label: invalid speed")
            if (clip.isReversed) add("$label: reverse playback")
            if (clip.transitionIn !in setOf(TransitionType.NONE, TransitionType.DIP_TO_BLACK) && i > 0) add("$label: ${clip.transitionIn.label} transition")
            if (clip.chromaKeyEnabled) add("$label: chroma key")
            if (clip.stabilizationEnabled) add("$label: stabilization")
            if (clip.keyframes.isNotEmpty()) add("$label: transform keyframes")
            if (abs(clip.opacity - 1f) > 0.001f) add("$label: opacity")
            if (clip.autoReframeAspect != AspectRatioOption.ORIGINAL) add("$label: auto reframe")
            if (!clip.volume.isFinite() || clip.volume !in 0f..1f) add("$label: gain outside 0–100%")
        }
        if (state.overlayClips.isNotEmpty()) add("Picture-in-picture layers")
        if (state.backgroundBlur != 0f) add("Background blur")
        if (state.motionBlurAmount != 0f) add("Motion blur")
        if (state.colorGrade.denoise != 0f) add("Video noise reduction")
        if (state.masterVolume !in 0f..1f) add("Master gain outside 0–100%")
        state.audioTracks.filterNot { it.isMuted }.forEachIndexed { i, track ->
            if (track.sourceUri.isBlank() || track.startMs < 0 || track.durationMs <= 0 || track.sourceStartMs < 0 || track.sourceStartMs >= track.sourceDurationMs || track.volume !in 0f..1f) add("Audio track ${i + 1}: invalid source or range")
            if (track.noiseReduction != 0f) add("Audio track ${i + 1}: noise reduction")
            if (track.autoDucking) add("Audio track ${i + 1}: auto ducking")
        }
    }

    data class Dip(val boundaryMs: Long, val beforeMs: Long, val afterMs: Long) {
        fun alpha(timeMs: Long): Float {
            val delta = timeMs - boundaryMs
            return when {
                delta < 0L && beforeMs > 0L -> (1f + delta.toFloat() / beforeMs).coerceIn(0f, 1f)
                delta >= 0L && afterMs > 0L -> (1f - delta.toFloat() / afterMs).coerceIn(0f, 1f)
                else -> 0f
            }
        }
    }

    fun dips(clips: List<VideoClipItem>): List<Dip> = buildList {
        var boundary = 0L
        clips.forEachIndexed { index, clip ->
            if (index > 0 && clip.transitionIn == TransitionType.DIP_TO_BLACK) {
                val half = (clip.transitionDurationMs.coerceIn(100L, 4000L) / 2L)
                // A dip occupies existing time; it never silently overlaps or shortens clips.
                add(Dip(boundary, minOf(half, clips[index - 1].effectiveDurationMs / 2L),
                    minOf(half, clip.effectiveDurationMs / 2L)))
            }
            boundary += clip.effectiveDurationMs
        }
    }

    fun audioLength(startMs: Long, requestedMs: Long, sourceMs: Long, timelineMs: Long): Long =
        minOf(requestedMs, sourceMs, timelineMs - startMs).coerceAtLeast(0L)

    fun gainAt(samplePosition: Long, rate: Int, durationMs: Long, fadeInMs: Long, fadeOutMs: Long, volume: Float): Float {
        val ms = samplePosition.toDouble() * 1000.0 / rate
        val up = if (fadeInMs > 0) (ms / fadeInMs).coerceIn(0.0, 1.0) else 1.0
        val down = if (fadeOutMs > 0) ((durationMs - ms) / fadeOutMs).coerceIn(0.0, 1.0) else 1.0
        return (volume.coerceIn(0f, 1f) * up * down).toFloat()
    }
}
