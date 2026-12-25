package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.engine.PrintEngine
import com.example.engine.PhotoRenderEngine
import com.example.engine.PassportEngine
import com.example.engine.CollageEngine
import com.example.engine.AudioExtractionEngine
import com.example.engine.UnifiedPlaybackController
import com.example.engine.VideoTimelineEngine
import com.example.engine.VideoTimelinePolicy
import com.example.model.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.abs

/** Real platform codecs and PdfRenderer; deterministic fixtures, no personal media. */
@RunWith(AndroidJUnit4::class)
@OptIn(UnstableApi::class)
class StudioDeviceRegressionTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun temporary(suffix: String) = File(context.cacheDir, "regression_" + UUID.randomUUID() + suffix)

    private fun silentWav(): File {
        val rate = 44100
        val bytes = rate * 4 * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII)).putInt(36 + bytes)
        header.put("WAVEfmt ".toByteArray(Charsets.US_ASCII)).putInt(16)
        header.putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        header.put("data".toByteArray(Charsets.US_ASCII)).putInt(bytes)
        return temporary(".wav").also { file ->
            file.outputStream().use { it.write(header.array()); it.write(ByteArray(bytes)) }
        }
    }

    private suspend fun encode(composition: Composition, file: File, audioOnly: Boolean = false) =
        withContext(Dispatchers.Main) {
            val completed = CompletableDeferred<ExportResult>()
            val builder = Transformer.Builder(context).setAudioMimeType(MimeTypes.AUDIO_AAC)
            if (!audioOnly) builder.setVideoMimeType(MimeTypes.VIDEO_H264)
            val transformer = builder.addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) { completed.complete(exportResult) }
                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    completed.completeExceptionally(exportException)
                }
            }).build()
            try {
                transformer.start(composition, file.absolutePath)
                withTimeout(90_000L) { completed.await() }
            } finally {
                if (!completed.isCompleted) transformer.cancel()
            }
        }

    private fun trackMimes(file: File): List<String> {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            return (0 until extractor.trackCount).mapNotNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)
            }
        } finally { extractor.release() }
    }

    @Test fun timelineUsesBothClipsAndAudioAndSupportsRealDecoderSeek() = runBlocking {
        val wav = silentWav()
        val mp4 = temporary(".mp4")
        val m4a = temporary(".m4a")
        val state = VideoProjectState(
            clips = listOf("img_sample_editorial", "img_sample_portrait").map { sample ->
                VideoClipItem(sample, sample, "", sampleDrawableName = sample, sourceDurationMs = 2000L)
            },
            audioTracks = listOf(AudioTrackItem("fixture", "Fixture", Uri.fromFile(wav).toString(),
                durationMs = 4000L, sourceDurationMs = 4000L, fadeInMs = 0L, fadeOutMs = 0L)),
            aspectRatio = AspectRatioOption.R_16_9, targetFps = 24
        )
        try {
            withContext(Dispatchers.IO) {
                VideoTimelineEngine.prepare(context, state, VideoTimelinePolicy.Dimensions(320, 180), 24)
            }.use { encode(it.composition, mp4) }
            assertTrue(mp4.length() > 1000)
            val mimes = trackMimes(mp4)
            assertTrue(mimes.any { it.startsWith("video/") })
            assertTrue(mimes.any { it.startsWith("audio/") })
            val retriever = MediaMetadataRetriever()
            val duration = try {
                retriever.setDataSource(mp4.absolutePath)
                val first = checkNotNull(retriever.getFrameAtTime(1000000L, MediaMetadataRetriever.OPTION_CLOSEST))
                val second = checkNotNull(retriever.getFrameAtTime(3000000L, MediaMetadataRetriever.OPTION_CLOSEST))
                try {
                    val a = Bitmap.createScaledBitmap(first, 16, 9, true)
                    val b = Bitmap.createScaledBitmap(second, 16, 9, true)
                    try {
                        val difference = (0 until 16).sumOf { x ->
                            (0 until 9).sumOf { y ->
                                val c = a.getPixel(x, y); val d = b.getPixel(x, y)
                                abs(Color.red(c) - Color.red(d)) + abs(Color.green(c) - Color.green(d)) + abs(Color.blue(c) - Color.blue(d))
                            }
                        }
                        assertTrue("The two timeline clips must encode different frames", difference > 2000)
                    } finally { if (a !== first) a.recycle(); if (b !== second) b.recycle() }
                } finally { first.recycle(); second.recycle() }
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
            } finally { retriever.release() }
            assertTrue("Both 2-second clips must be present, got " + duration, duration in 3700L..4400L)
            withContext(Dispatchers.IO) {
                VideoTimelineEngine.prepare(context, state, VideoTimelinePolicy.Dimensions(320, 180), 24, audioOnly = true)
            }.use { encode(it.composition, m4a, true) }
            assertTrue(trackMimes(m4a).any { it.startsWith("audio/") })
            assertFalse(trackMimes(m4a).any { it.startsWith("video/") })

            // Exercise the user-facing standalone video-to-audio export, not just the timeline.
            for (format in listOf(AudioExportFormat.M4A_COPY, AudioExportFormat.WAV_PCM)) {
                val extraction = AudioExtractionEngine.extractAudio(context, AudioExtractionJob(
                    "fixture", Uri.fromFile(mp4).toString(), "Regression", format = format,
                    trimStartMs = 500L, trimEndMs = 2500L), { _, _ -> })
                assertTrue(extraction.status, extraction.status.startsWith("Completed"))
                val output = File(checkNotNull(extraction.outputPath))
                try {
                    assertTrue(output.length() > 44L)
                    assertTrue(trackMimes(output).all { it.startsWith("audio/") })
                    assertTrue(trackMimes(output).isNotEmpty())
                    if (format == AudioExportFormat.WAV_PCM) {
                        val bytes = ByteArray(44).also { header -> java.io.DataInputStream(output.inputStream()).use { it.readFully(header) } }
                        assertEquals("RIFF", String(bytes, 0, 4, Charsets.US_ASCII))
                    }
                } finally { output.delete() }
            }

            withContext(Dispatchers.Main) {
                val controller = UnifiedPlaybackController(context)
                try {
                    controller.setQueueAndPlay(listOf(MediaTrackItem("fixture", "Fixture", uri = Uri.fromFile(mp4).toString(),
                        isVideo = true, durationMs = duration, mimeType = "video/mp4")), 0, PlaybackMode.VIDEO)
                    controller.pause()
                    withTimeout(15_000L) {
                        while (!controller.exoPlayer.isCurrentMediaItemSeekable) {
                            controller.pollPositionAndAbLoop(); delay(100L)
                        }
                    }
                    controller.seekTo(2600L)
                    withTimeout(15_000L) {
                        while (controller.exoPlayer.playbackState != Player.STATE_READY ||
                               controller.state.value.isBuffering ||
                               abs(controller.exoPlayer.currentPosition - 2600L) > 350L ||
                               abs(controller.state.value.positionMs - 2600L) > 350L) {
                            controller.pollPositionAndAbLoop(); delay(100L)
                        }
                    }
                    controller.seekTo(800L)
                    withTimeout(15_000L) {
                        while (controller.exoPlayer.playbackState != Player.STATE_READY ||
                               controller.state.value.isBuffering ||
                               abs(controller.exoPlayer.currentPosition - 800L) > 350L ||
                               abs(controller.state.value.positionMs - 800L) > 350L) {
                            controller.pollPositionAndAbLoop(); delay(100L)
                        }
                    }
                    assertTrue(controller.state.value.positionMs in 450L..1150L)
                    assertNull(controller.state.value.errorMessage)
                } finally { controller.release() }
            }
        } finally { wav.delete(); mp4.delete(); m4a.delete() }
    }

    @Test fun renderedPhotoAndIdOutputHaveRealPixelsAndDimensions() {
        val source = Bitmap.createBitmap(100, 50, Bitmap.Config.ARGB_8888).apply {
            for (x in 0 until width) for (y in 0 until height) setPixel(x, y, if (x < 50) Color.RED else Color.BLUE)
        }
        var output: File? = null
        try {
            val photo = PhotoRenderEngine.render(source,
                PhotoEditState(transform = CropTransformState(flipHorizontal = true)),
                isExport = true, maxOutputEdge = 100)
            try {
                assertEquals(100, photo.width)
                assertEquals(50, photo.height)
                assertTrue(Color.blue(photo.getPixel(10, 25)) > Color.red(photo.getPixel(10, 25)))
                assertTrue(Color.red(photo.getPixel(90, 25)) > Color.blue(photo.getPixel(90, 25)))
                assertEquals(Color.RED, source.getPixel(10, 25))
            } finally { photo.recycle() }
            val id = PassportEngine.renderSinglePhoto(source, PassportStudioState(
                presetId = "custom_id", customWidth = 1f, customHeight = 1.5f, customUnit = DimensionUnit.IN, ppi = 300))
            try {
                assertEquals(300, id.width)
                assertEquals(450, id.height)
                val jpeg = PassportEngine.exportPassportJpeg(context, "Regression", id, 40, 300)
                output = jpeg
                assertTrue(jpeg.length() <= 40L * 1024L)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(jpeg.absolutePath, bounds)
                assertEquals(300, bounds.outWidth)
                assertEquals(450, bounds.outHeight)
                val exif = androidx.exifinterface.media.ExifInterface(jpeg.absolutePath)
                assertEquals(300.0, exif.getAttributeDouble(androidx.exifinterface.media.ExifInterface.TAG_X_RESOLUTION, 0.0), .01)
            } finally { id.recycle() }
            val collage = CollageEngine.renderCollage(context, CollageState(templateId = "split_h", cells = listOf(
                CollageCell("a", 0, sampleDrawableName = "img_sample_editorial"),
                CollageCell("b", 1, sampleDrawableName = "img_sample_portrait")
            )), 320)
            try {
                assertEquals(320, collage.width)
                assertEquals(320, collage.height)
                assertNotEquals(collage.getPixel(80, 160), collage.getPixel(240, 160))
            } finally { collage.recycle() }
        } finally { source.recycle(); output?.delete() }
    }

    @Test fun printPdfContainsExactPageCountAndPhysicalSize() {
        val source = Bitmap.createBitmap(480, 320, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        var pdf: File? = null
        try {
            pdf = PrintEngine.exportTrueSizePdf(context, "Regression", source, PrintStudioState(
                paperId = "a4", tiledCols = 2, tiledRows = 1, fitMode = PrintFitMode.FIT))
            PdfRenderer(ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY)).use { document ->
                assertEquals(2, document.pageCount)
                document.openPage(0).use { page ->
                    assertEquals(595, page.width)
                    assertEquals(842, page.height)
                }
                document.openPage(1).use { page ->
                    assertEquals(595, page.width)
                    assertEquals(842, page.height)
                }
            }
        } finally { source.recycle(); pdf?.delete() }
    }
}
