package com.example.engine

import com.example.model.starterVideoProject
import org.junit.Assert.*
import org.junit.Test

class StarterTimelineTest {
    @Test fun newStarterTimelineHasNoMissingMediaOrUnsupportedEffects() {
        val project = starterVideoProject()
        assertTrue(VideoTimelinePolicy.clipErrors(project).isEmpty())
        assertEquals(11000L, VideoTimelinePolicy.duration(project.clips))
        assertEquals(2, project.clips.size)
        assertTrue(project.audioTracks.isEmpty())
    }
}
