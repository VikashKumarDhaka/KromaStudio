package com.example.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioPcmMathTest {
    @Test fun unknownDurationDoesNotTruncate() {
        assertEquals(Long.MAX_VALUE, AudioPcmMath.endUs(0L, 0L, 0L))
        assertEquals(15_000_000L, AudioPcmMath.endUs(0L, 30_000L, 15_000_000L))
        assertEquals(30_000_000L, AudioPcmMath.endUs(0L, 30_000L, 0L))
    }

    @Test fun trimCutsWithinDecodedBuffer() {
        // A 100ms, 100-frame 1kHz buffer starting at 1s, trim 1.025–1.075s.
        assertEquals(25 until 75, AudioPcmMath.frames(1_000_000L, 100, 1000, 1_025_000L, 1_075_000L))
        assertEquals(0 until 100, AudioPcmMath.frames(1_000_000L, 100, 1000, 0L, Long.MAX_VALUE))
        assertTrue(AudioPcmMath.frames(1_000_000L, 100, 1000, 2_000_000L, 3_000_000L).isEmpty())
    }

    @Test fun normalizationUsesActualPeakAndSilenceRemainsSilence() {
        assertEquals(32767, AudioPcmMath.scaled(8192.toShort(), AudioPcmMath.gain(8192, 1f, true)).toInt())
        assertEquals(0, AudioPcmMath.scaled(0.toShort(), AudioPcmMath.gain(0, 1f, true)).toInt())
        assertEquals(32767, AudioPcmMath.scaled(30000.toShort(), 2f).toInt())
        assertEquals(-32768, AudioPcmMath.scaled((-30000).toShort(), 2f).toInt())
    }

    @Test fun fadeIsContinuousAndEndsAtZero() {
        assertEquals(0f, AudioPcmMath.envelope(0, 1001, 100, 100), 0.0001f)
        assertEquals(0.5f, AudioPcmMath.envelope(50, 1001, 100, 100), 0.0001f)
        assertEquals(1f, AudioPcmMath.envelope(500, 1001, 100, 100), 0.0001f)
        assertEquals(0.5f, AudioPcmMath.envelope(950, 1001, 100, 100), 0.0001f)
        assertEquals(0f, AudioPcmMath.envelope(1000, 1001, 100, 100), 0.0001f)
    }
}
