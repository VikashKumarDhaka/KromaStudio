package com.example.engine

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import com.example.model.AudioExportFormat
import com.example.model.AudioExtractionJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.ceil
import kotlin.math.abs

/**
 * Genuine Video-to-Audio extraction & conversion engine.
 * - M4A/AAC mode performs lossless direct stream-copy via MediaExtractor + MediaMuxer with trimming.
 * - WAV mode decodes compressed audio via MediaCodec into 16-bit PCM RIFF WAVE with gain,
 *   fade-in/out envelopes, and optional peak normalization.
 */
object AudioExtractionEngine {

    fun estimateOutputSizeBytes(durationMs: Long, format: AudioExportFormat, sampleRate: Int = 44100, channels: Int = 2): Long {
        val sec = (durationMs.coerceAtLeast(0L) / 1000.0)
        return when (format) {
            AudioExportFormat.M4A_COPY -> (sec * 16_000.0).toLong() // ~128 kbps typical AAC
            AudioExportFormat.WAV_PCM -> (sec * sampleRate * channels * 2).toLong() + 44L
        }
    }

    suspend fun extractAudio(
        context: Context,
        job: AudioExtractionJob,
        onProgress: (Float, String) -> Unit
    ): AudioExtractionJob = withContext(Dispatchers.IO) {
        if (job.sourceUri.isBlank()) {
            return@withContext job.copy(status = "Failed: No source file selected", progress = 0f, outputPath = null, outputSizeBytes = 0L)
        }
        val caps = DeviceCapabilityDetector.detect(context)
        if (caps.lowStorageWarning) {
            return@withContext job.copy(status = "Failed: Insufficient storage (<500 MB)", progress = 0f, outputPath = null, outputSizeBytes = 0L)
        }

        val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = job.sourceTitle.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(32).ifBlank { "audio" }
        val outFile = File(outDir, "${safeName}_${java.util.UUID.randomUUID()}.${job.format.extension}")

        try {
            when (job.format) {
                AudioExportFormat.M4A_COPY -> streamCopyToM4a(context, job, outFile, onProgress)
                AudioExportFormat.WAV_PCM -> decodeToWav(context, job, outFile, onProgress)
            }
            require(outFile.length() > 0L) { "No audio data was produced" }
            job.copy(
                status = "Completed (${outFile.length() / 1024} KB)",
                progress = 1f,
                outputPath = outFile.absolutePath,
                outputSizeBytes = outFile.length()
            )
        } catch (t: Throwable) {
            try { if (outFile.exists()) outFile.delete() } catch (_: Throwable) {}
            if (t is CancellationException) throw t
            job.copy(status = "Error: ${t.localizedMessage ?: "Unsupported audio codec"}", progress = 0f, outputPath = null, outputSizeBytes = 0L)
        }
    }

    private suspend fun streamCopyToM4a(
        context: Context,
        job: AudioExtractionJob,
        outFile: File,
        onProgress: (Float, String) -> Unit
    ) {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(context, Uri.parse(job.sourceUri), null)
            var audioIdx = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioIdx = i
                    format = f
                    break
                }
            }
            require(audioIdx >= 0 && format != null) { "Source video contains no audio track" }

            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            val startUs = job.trimStartMs.coerceAtLeast(0L) * 1000L
            val endUs = AudioPcmMath.endUs(job.trimStartMs, job.trimEndMs, durationUs)
            require(endUs > startUs) { "Empty audio trim range" }
            require(format.getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_AAC) { "M4A stream copy needs AAC audio. Select WAV to decode other supported codecs." }

            extractor.selectTrack(audioIdx)
            if (startUs > 0L) extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val muxTrack = muxer.addTrack(format)
            muxer.start()

            val maxInput = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 65536
            require(maxInput <= 16 * 1024 * 1024) { "Audio packets exceed supported buffer size" }
            val buffer = ByteBuffer.allocate(max(65536, maxInput))
            val info = MediaCodec.BufferInfo()
            var baseTimeUs = -1L
            var sampleCount = 0

            onProgress(0.1f, "Stream-copying audio…")
            while (true) {
                coroutineContext.ensureActive()
                buffer.clear()
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                if (sampleSize == 0) { extractor.advance(); continue }
                val pts = extractor.sampleTime
                if (pts >= endUs) break
                if (pts < startUs) { extractor.advance(); continue }
                require((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED) == 0) { "Encrypted audio cannot be exported" }
                require(Build.VERSION.SDK_INT < 26 || (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME) == 0) { "Fragmented AAC requires WAV decoding" }
                if (baseTimeUs < 0L) baseTimeUs = pts

                info.size = sampleSize
                info.offset = 0
                info.presentationTimeUs = (pts - baseTimeUs).coerceAtLeast(0L)
                info.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                require(sampleSize <= buffer.capacity()) { "Audio packet exceeds supported buffer size" }
                muxer.writeSampleData(muxTrack, buffer, info)
                sampleCount++
                extractor.advance()

                if (sampleCount % 64 == 0) onProgress(AudioPcmMath.progress(pts, startUs, endUs, 0.98f), "Stream-copying audio…")
            }
            require(sampleCount > 0) { "Trim range contains no AAC packets" }
            muxer.stop()
        } finally {
            try { extractor.release() } catch (_: Throwable) {}
            try { muxer?.release() } catch (_: Throwable) {}
        }
    }

    private suspend fun decodeToWav(
        context: Context,
        job: AudioExtractionJob,
        outFile: File,
        onProgress: (Float, String) -> Unit
    ) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, Uri.parse(job.sourceUri), null)
            val audioIdx = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: error("Source contains no audio track")
            val format = extractor.getTrackFormat(audioIdx)
            val mime = requireNotNull(format.getString(MediaFormat.KEY_MIME))
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            val startUs = job.trimStartMs.coerceAtLeast(0L) * 1000L
            val endUs = AudioPcmMath.endUs(job.trimStartMs, job.trimEndMs, durationUs)
            require(endUs > startUs) { "Empty audio trim range" }

            var sampleRate = 0
            var channels = 0
            var peak = 0
            var totalPcmBytes = 0L
            extractor.selectTrack(audioIdx)
            if (startUs > 0L) extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            FileOutputStream(outFile).use { fos ->
                fos.write(ByteArray(44))
                val info = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false
                var lastActivity = android.os.SystemClock.elapsedRealtime()
                var lastReport = 0L
                onProgress(0.08f, "Decoding PCM WAV…")
                while (!outputDone) {
                    coroutineContext.ensureActive()
                    require(android.os.SystemClock.elapsedRealtime() - lastActivity < 20_000L) { "Audio decoder stopped responding" }
                    if (!inputDone) {
                        val inIdx = decoder.dequeueInputBuffer(10_000)
                        if (inIdx >= 0) {
                            val buf = requireNotNull(decoder.getInputBuffer(inIdx))
                            buf.clear()
                            val pts = extractor.sampleTime
                            val sz = extractor.readSampleData(buf, 0)
                            if (sz < 0 || pts >= endUs) {
                                decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                require(sz <= buf.capacity()) { "Audio packet exceeds decoder buffer size" }
                                require((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED) == 0) { "Encrypted audio cannot be exported" }
                                val flags = if (Build.VERSION.SDK_INT >= 26 && (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME) != 0) MediaCodec.BUFFER_FLAG_PARTIAL_FRAME else 0
                                decoder.queueInputBuffer(inIdx, 0, sz, pts, flags)
                                extractor.advance()
                            }
                            lastActivity = android.os.SystemClock.elapsedRealtime()
                        }
                    }
                    val outIdx = decoder.dequeueOutputBuffer(info, 10_000)
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) lastActivity = android.os.SystemClock.elapsedRealtime()
                    if (outIdx >= 0) {
                        try {
                            if (info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                val outBuf = requireNotNull(decoder.getOutputBuffer(outIdx))
                                val decodedFormat = decoder.getOutputFormat(outIdx)
                                val rate = decodedFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                                val count = decodedFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                                val encoding = if (decodedFormat.containsKey(MediaFormat.KEY_PCM_ENCODING))
                                    decodedFormat.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
                                require(rate in 1..768000 && count in 1..32) { "Invalid decoded PCM format" }
                                require(encoding == AudioFormat.ENCODING_PCM_16BIT || encoding == AudioFormat.ENCODING_PCM_FLOAT) {
                                    "Unsupported decoded PCM encoding: $encoding"
                                }
                                require(sampleRate == 0 || (sampleRate == rate && channels == count)) { "Audio format changed during decoding" }
                                sampleRate = rate
                                channels = count
                                val bytesPerSample = if (encoding == AudioFormat.ENCODING_PCM_FLOAT) 4 else 2
                                val bytesPerFrame = channels * bytesPerSample
                                require(info.size % bytesPerFrame == 0) { "Decoder produced incomplete PCM frames" }
                                val frameCount = info.size / bytesPerFrame
                                val range = AudioPcmMath.frames(info.presentationTimeUs, frameCount, rate, startUs, endUs)
                                val bytes = ByteBuffer.allocate(range.count() * channels * 2).order(ByteOrder.LITTLE_ENDIAN)
                                outBuf.order(ByteOrder.nativeOrder())
                                outBuf.position(info.offset + range.first * bytesPerFrame)
                                repeat(range.count() * channels) {
                                    val sample = if (encoding == AudioFormat.ENCODING_PCM_FLOAT) {
                                        (outBuf.float.coerceIn(-1f, 1f) * 32767f).roundToInt().toShort()
                                    } else outBuf.short
                                    peak = max(peak, abs(sample.toInt()))
                                    bytes.putShort(sample)
                                }
                                require(totalPcmBytes + bytes.capacity() <= AudioPcmMath.MAX_DATA_BYTES) { "Audio exceeds standard WAV's 4 GB size limit" }
                                fos.write(bytes.array())
                                totalPcmBytes += bytes.capacity()
                                val now = android.os.SystemClock.elapsedRealtime()
                                if (now - lastReport >= 150L) {
                                    onProgress(AudioPcmMath.progress(info.presentationTimeUs, startUs, endUs, 0.75f), "Decoding PCM WAV…")
                                    lastReport = now
                                }
                            }
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                        } finally {
                            decoder.releaseOutputBuffer(outIdx, false)
                        }
                        lastActivity = android.os.SystemClock.elapsedRealtime()
                    }
                }
            }
            require(totalPcmBytes > 0L && sampleRate > 0 && channels > 0) { "Trim range contains no decoded audio" }
            applyWavEffects(outFile, totalPcmBytes, sampleRate, channels, peak, job, onProgress)
            writeWavHeader(outFile, totalPcmBytes, sampleRate, channels, bitsPerSample = 16)
        } finally {
            try { codec?.stop() } catch (_: Throwable) {}
            try { codec?.release() } catch (_: Throwable) {}
            try { extractor.release() } catch (_: Throwable) {}
        }
    }

    private suspend fun applyWavEffects(
        file: File, dataBytes: Long, rate: Int, channels: Int, peak: Int,
        job: AudioExtractionJob, onProgress: (Float, String) -> Unit
    ) {
        val gain = AudioPcmMath.gain(peak, job.volumeGain, job.normalize)
        if (gain == 1f && job.fadeInMs <= 0L && job.fadeOutMs <= 0L) return
        val frameBytes = channels * 2
        val frames = dataBytes / frameBytes
        val fadeInFrames = job.fadeInMs.coerceAtLeast(0L) * rate / 1000L
        val fadeOutFrames = job.fadeOutMs.coerceAtLeast(0L) * rate / 1000L
        val bytes = ByteArray((65536 / frameBytes) * frameBytes)
        RandomAccessFile(file, "rw").use { raf ->
            var frame = 0L
            while (frame < frames) {
                coroutineContext.ensureActive()
                val count = minOf(bytes.size.toLong() / frameBytes, frames - frame).toInt()
                val length = count * frameBytes
                val pos = 44L + frame * frameBytes
                raf.seek(pos)
                raf.readFully(bytes, 0, length)
                val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until count) {
                    val env = gain * AudioPcmMath.envelope(frame + i, frames, fadeInFrames, fadeOutFrames)
                    repeat(channels) { ch ->
                        val offset = (i * channels + ch) * 2
                        buffer.putShort(offset, AudioPcmMath.scaled(buffer.getShort(offset), env))
                    }
                }
                raf.seek(pos)
                raf.write(bytes, 0, length)
                frame += count
                onProgress(0.75f + 0.24f * frame.toFloat() / frames, "Applying audio effects…")
            }
        }
    }

    private fun writeWavHeader(file: File, pcmDataLen: Long, sampleRate: Int, channels: Int, bitsPerSample: Int) {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        val totalLen = pcmDataLen + 36L
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(totalLen.toInt())
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM chunk size
            putShort(1) // AudioFormat = PCM
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign.toShort())
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcmDataLen.toInt())
        }.array()
        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0)
            raf.write(header)
        }
    }
}


/** Trim ranges are half-open; gain and fades operate on samples, not decoder-buffer boundaries. */
internal object AudioPcmMath {
    const val MAX_DATA_BYTES = 0xFFFFFFFFL - 36L
    fun endUs(startMs: Long, endMs: Long, durationUs: Long): Long =
        if (endMs > startMs) {
            val requested = endMs * 1000L
            if (durationUs > 0L) minOf(requested, durationUs) else requested
        } else if (durationUs > 0L) durationUs else Long.MAX_VALUE

    fun frames(ptsUs: Long, count: Int, rate: Int, startUs: Long, endUs: Long): IntRange {
        fun boundary(time: Long): Int = if (time == Long.MAX_VALUE) count else
            ceil((time.toDouble() - ptsUs) * rate / 1_000_000.0).toLong().coerceIn(0L, count.toLong()).toInt()
        val first = boundary(startUs)
        return first until max(first, boundary(endUs))
    }

    fun gain(peak: Int, requested: Float, normalize: Boolean): Float =
        requested.coerceIn(0f, 4f) * if (normalize && peak > 0) (32767f / peak) else 1f

    fun envelope(frame: Long, frames: Long, fadeIn: Long, fadeOut: Long): Float {
        val up = if (fadeIn > 0) (frame.toFloat() / fadeIn).coerceIn(0f, 1f) else 1f
        val down = if (fadeOut > 0) ((frames - 1 - frame).toFloat() / fadeOut).coerceIn(0f, 1f) else 1f
        return up * down
    }

    fun scaled(sample: Short, gain: Float): Short =
        (sample * gain).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()

    fun progress(pts: Long, start: Long, end: Long, max: Float): Float =
        if (end == Long.MAX_VALUE || end <= start) 0.1f
        else ((pts - start).toDouble() / (end - start) * max).toFloat().coerceIn(0.1f, max)
}
