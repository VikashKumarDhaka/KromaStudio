package com.example.engine

import com.example.model.*
import org.junit.Assert.*
import org.junit.Test

class VideoTimelinePolicyTest {
    private fun clip(id: String = "a", start: Long = 1000L, end: Long = 5000L, speed: Float = 1f) =
        VideoClipItem(id, id, "content://test/$id", sourceDurationMs = 10000L, trimStartMs = start, trimEndMs = end, speed = speed)

    @Test fun timelineBoundaryUsesNextClipAndSourceTrim() {
        val clips = listOf(clip(speed = 2f), clip("b", 3000, 8000, 0.5f))
        assertEquals(12000L, VideoTimelinePolicy.duration(clips))
        assertEquals(3000L, VideoTimelinePolicy.position(clips, 1000L)?.sourceMs)
        assertEquals("b", VideoTimelinePolicy.position(clips, 2000L)?.clip?.id)
        assertEquals(3000L, VideoTimelinePolicy.position(clips, 2000L)?.sourceMs)
        assertEquals(4000L, VideoTimelinePolicy.position(clips, 4000L)?.sourceMs)
        assertTrue(VideoTimelinePolicy.position(clips, 12000L)!!.sourceMs < 8000L)
    }

    @Test fun freezeUsesOriginalSourceTime() {
        val still = clip().copy(isFreezeFrame = true, freezeAtMs = 3750L)
        assertEquals(3750L, VideoTimelinePolicy.position(listOf(still), 1500L)?.sourceMs)
    }

    @Test fun dimensionsRespectOrientationAndEvenEncoderSizes() {
        assertEquals(VideoTimelinePolicy.Dimensions(1080, 1920), VideoTimelinePolicy.dimensions(1920, 1080, 9f / 16))
        assertEquals(VideoTimelinePolicy.Dimensions(1080, 1080), VideoTimelinePolicy.dimensions(1920, 1080, 1f))
        assertEquals(VideoTimelinePolicy.Dimensions(1920, 1080), VideoTimelinePolicy.dimensions(1920, 1080, 16f / 9))
        assertEquals(VideoTimelinePolicy.Dimensions(1920, 802), VideoTimelinePolicy.dimensions(1920, 1080, 2.39f))
    }

    @Test fun mixClipsTracksToTimelineAndUsesContinuousFades() {
        assertEquals(2000L, VideoTimelinePolicy.audioLength(8000L, 8000L, 5000L, 10000L))
        assertEquals(0L, VideoTimelinePolicy.audioLength(11000L, 5000L, 5000L, 10000L))
        assertEquals(0f, VideoTimelinePolicy.gainAt(0, 1000, 2000, 500, 500, .8f), .0001f)
        assertEquals(.4f, VideoTimelinePolicy.gainAt(250, 1000, 2000, 500, 500, .8f), .0001f)
        assertEquals(.8f, VideoTimelinePolicy.gainAt(1000, 1000, 2000, 500, 500, .8f), .0001f)
        assertEquals(.4f, VideoTimelinePolicy.gainAt(1750, 1000, 2000, 500, 500, .8f), .0001f)
    }

    @Test fun unsupportedEditsCannotSilentlyDisappear() {
        val state = VideoProjectState(clips = listOf(clip(), clip("b").copy(transitionIn = TransitionType.CROSS_DISSOLVE, isReversed = true)))
        val errors = VideoTimelinePolicy.clipErrors(state)
        assertTrue(errors.any { it.contains("reverse") })
        assertTrue(errors.any { it.contains("transition") })
        assertTrue(VideoTimelinePolicy.clipErrors(VideoProjectState(clips = listOf(clip(), clip("b")))).isEmpty())
    }
}
