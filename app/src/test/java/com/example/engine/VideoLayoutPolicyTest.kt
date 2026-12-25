package com.example.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoLayoutPolicyTest {
    @Test fun displayAspectPrefersRenderedSizeOverCodedRotation() {
        assertEquals(9f / 16f, VideoLayoutPolicy.displayAspect(1920, 1080, 90, 0f), 0.0001f)
        assertEquals(16f / 9f, VideoLayoutPolicy.displayAspect(1920, 1080, 90, 16f / 9f), 0.0001f)
        assertEquals(0f, VideoLayoutPolicy.displayAspect(0, 0, 0, Float.NaN), 0f)
    }
    @Test fun forcedAspectFitsPortraitAndLandscapeBounds() {
        val wide = VideoLayoutPolicy.fitViewport(360f, 700f, 16f / 9f)
        assertEquals(360f, wide.width, 0.001f)
        assertEquals(202.5f, wide.height, 0.001f)
        val classic = VideoLayoutPolicy.fitViewport(800f, 360f, 4f / 3f)
        assertEquals(480f, classic.width, 0.001f)
        assertEquals(360f, classic.height, 0.001f)
    }
    @Test fun originalNeverUpscalesSmallNativeFrameOrExceedsViewport() {
        val small = VideoLayoutPolicy.originalViewport(400f, 700f, 100f, 50f, 2f)
        assertEquals(100f, small.width, 0.001f)
        assertEquals(50f, small.height, 0.001f)
        val large = VideoLayoutPolicy.originalViewport(400f, 700f, 800f, 400f, 2f)
        assertEquals(400f, large.width, 0.001f)
        assertEquals(200f, large.height, 0.001f)
    }
}
