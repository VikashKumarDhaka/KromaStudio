package com.example.engine

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.example.model.EqualizerState
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/** Peaking biquad cascade; independent delay state per channel, reset on every seek/flush. */
internal class EqualizerFilter(rate: Int, settings: EqualizerState) {
    private class Band(rate: Int, frequency: Double, gainDb: Float) {
        private val a = 10.0.pow(gainDb.coerceIn(-12f, 12f) / 40.0)
        private val omega = 2.0 * PI * frequency.coerceAtMost(rate * 0.47) / rate
        private val alpha = sin(omega) / 2.0
        private val a0 = 1.0 + alpha / a
        private val b0 = (1.0 + alpha * a) / a0
        private val b1 = -2.0 * cos(omega) / a0
        private val b2 = (1.0 - alpha * a) / a0
        private val a1 = -2.0 * cos(omega) / a0
        private val a2 = (1.0 - alpha / a) / a0
        private var z1 = 0.0
        private var z2 = 0.0
        fun process(x: Double): Double {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y
        }
    }
    private val bands = listOf(
        60.0 to settings.band60Hz, 230.0 to settings.band230Hz, 910.0 to settings.band910Hz,
        3600.0 to settings.band3_6kHz, 14000.0 to settings.band14kHz
    ).filter { abs(it.second) >= 0.01f && it.first < rate * 0.49 }.map { Band(rate, it.first, it.second) }
    fun process(input: Double): Double = bands.fold(input) { signal, band -> band.process(signal) }
}

@OptIn(UnstableApi::class)
internal class TimelineEqualizer(private val settings: EqualizerState) : BaseAudioProcessor() {
    private var filters = emptyArray<EqualizerFilter>()
    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT)
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        filters = Array(inputAudioFormat.channelCount) { EqualizerFilter(inputAudioFormat.sampleRate, settings) }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val output = replaceOutputBuffer(inputBuffer.remaining()).order(ByteOrder.nativeOrder())
        inputBuffer.order(ByteOrder.nativeOrder())
        val channels = inputAudioFormat.channelCount
        val float = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val bytesPerSample = if (float) 4 else 2
        require(inputBuffer.remaining() % (channels * bytesPerSample) == 0) { "Unaligned PCM frames" }
        while (inputBuffer.hasRemaining()) {
            for (ch in 0 until channels) {
                if (float) output.putFloat(filters[ch].process(inputBuffer.float.toDouble()).coerceIn(-1.0, 1.0).toFloat())
                else {
                    val sample = filters[ch].process(inputBuffer.short.toDouble())
                    output.putShort(sample.roundToInt().coerceIn(-32768, 32767).toShort())
                }
            }
        }
        output.flip()
    }
    override fun onReset() { filters = emptyArray() }
}
