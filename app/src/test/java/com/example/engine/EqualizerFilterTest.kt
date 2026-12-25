package com.example.engine
import com.example.model.EqualizerState
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class EqualizerFilterTest {
    private fun measuredGain(freq: Double, settings: EqualizerState): Double {
        val rate = 48000
        val filter = EqualizerFilter(rate, settings)
        var input = 0.0
        var output = 0.0
        for (i in 0 until rate) {
            val x = sin(2 * PI * freq * i / rate) * .10
            val y = filter.process(x)
            if (i > rate / 2) { input += x*x; output += y*y }
        }
        return 10 * log10(output / input)
    }
    @Test fun flatIsIdentityAndBandControlsAreFrequencySelective() {
        assertEquals(0.0, measuredGain(910.0, EqualizerState()), .01)
        assertEquals(6.0, measuredGain(910.0, EqualizerState(band910Hz = 6f)), .15)
        assertEquals(-6.0, measuredGain(910.0, EqualizerState(band910Hz = -6f)), .15)
        assertTrue(abs(measuredGain(14000.0, EqualizerState(band910Hz = 6f))) < 1.0)
    }
    @Test fun resetNewChannelDoesNotLeakSignal() {
        val a = EqualizerFilter(48000, EqualizerState(band60Hz = 12f))
        val b = EqualizerFilter(48000, EqualizerState(band60Hz = 12f))
        repeat(1000) { a.process(.2) }
        assertEquals(0.0, b.process(0.0), .00001)
    }
}
