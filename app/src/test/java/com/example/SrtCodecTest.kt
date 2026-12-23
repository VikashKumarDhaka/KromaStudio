package com.example

import com.example.engine.SrtCodec
import com.example.model.SubtitleCue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SrtCodecTest {

    @Test
    fun parse_validMultiLineAndRoundTrip() {
        val raw = """
            1
            00:00:01,250 --> 00:00:03,500
            Golden hour over basalt stacks
            with twilight clouds

            2
            00:01:05,000 --> 00:01:08,750
            Captured on natural light
        """.trimIndent()

        val cues = SrtCodec.parse(raw)
        assertEquals(2, cues.size)
        assertEquals(1250L, cues[0].startMs)
        assertEquals(3500L, cues[0].endMs)
        assertEquals("Golden hour over basalt stacks\nwith twilight clouds", cues[0].text)
        assertEquals(65_000L, cues[1].startMs)

        val encoded = SrtCodec.encode(cues)
        assertTrue(encoded.contains("00:00:01,250 --> 00:00:03,500"))
        assertTrue(encoded.contains("00:01:05,000 --> 00:01:08,750"))
    }

    @Test
    fun parse_skipsMalformedBlocksAndHandlesBom() {
        val raw = "\uFEFFbad header\n\n99\n00:00:10,000 --> 00:00:05,000\nInverted\n\n3\n00:00:02.100 --> 00:00:04.200\nValid cue"
        val cues = SrtCodec.parse(raw)
        assertEquals(1, cues.size)
        assertEquals(1, cues[0].index)
        assertEquals("Valid cue", cues[0].text)
    }

    @Test
    fun encode_sortsByStartTime() {
        val cues = listOf(
            SubtitleCue("b", 2, 5000L, 6000L, "Second"),
            SubtitleCue("a", 1, 1000L, 2000L, "First")
        )
        val encoded = SrtCodec.encode(cues)
        assertTrue(encoded.indexOf("First") < encoded.indexOf("Second"))
    }
}
