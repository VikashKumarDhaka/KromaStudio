package com.example

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import com.example.engine.DiagnosticLogger
import com.example.engine.IncomingMediaRoute
import com.example.engine.IntentRouter
import com.example.engine.LogSeverity
import com.example.engine.MediaLibraryEngine
import com.example.engine.MediaLibrarySort
import com.example.engine.PrintEngine
import com.example.model.MediaTrackItem
import com.example.model.PrintStudioState
import com.example.model.SeekPolicy
import com.example.ui.components.ViewportMath
import com.example.ui.components.ViewportTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StudioV3Test {

    @Test
    fun seekPolicy_neverClampsToZeroWhenDurationUnknown() {
        // Critical regression test: previously duration=0 clamped seeks to 0..1ms!
        val resolved = SeekPolicy.resolveSafeTargetMs(
            requestedMs = 45_000L,
            knownDurationMs = 0L,
            isSeekable = true,
            fallbackPositionMs = 12_000L
        )
        assertEquals(45_000L, resolved)

        val clamped = SeekPolicy.resolveSafeTargetMs(
            requestedMs = 120_000L,
            knownDurationMs = 60_000L,
            isSeekable = true,
            fallbackPositionMs = 10_000L
        )
        assertEquals(60_000L, clamped)

        val blocked = SeekPolicy.resolveSafeTargetMs(
            requestedMs = 30_000L,
            knownDurationMs = 90_000L,
            isSeekable = false,
            fallbackPositionMs = 5_000L
        )
        assertNull(blocked)

        assertTrue(SeekPolicy.isTransientResetToZero(reportedPositionMs = 0L, previousValidPositionMs = 20_000L, pendingSeekTargetMs = 35_000L))
        assertFalse(SeekPolicy.isTransientResetToZero(reportedPositionMs = 34_800L, previousValidPositionMs = 20_000L, pendingSeekTargetMs = 35_000L))
    }

    @Test
    fun viewportMath_anchorsCentroidAndClampsPanAndSnapsAngle() {
        val next = ViewportMath.applyCentroidGesture(
            current = ViewportTransform(scale = 1f, panX = 0f, panY = 0f, rotationDeg = 0f),
            zoomChange = 2f,
            panChange = Offset.Zero,
            rotationChange = 0f,
            centroid = Offset(200f, 300f),
            viewportWidth = 400f,
            viewportHeight = 600f
        )
        assertEquals(2f, next.scale, 0.001f)
        assertEquals(0f, next.panX, 0.01f)
        assertEquals(0f, next.panY, 0.01f)

        val offCenter = ViewportMath.applyCentroidGesture(
            current = ViewportTransform(scale = 1f, panX = 0f, panY = 0f, rotationDeg = 0f),
            zoomChange = 2f,
            panChange = Offset.Zero,
            rotationChange = 0f,
            centroid = Offset(300f, 300f),
            viewportWidth = 400f,
            viewportHeight = 600f
        )
        assertTrue("Zooming right of center should shift pan left", offCenter.panX < 0f)
        assertEquals(0f, ViewportMath.snapAngleIfClose(1.5f), 0.01f)
        assertEquals(90f, ViewportMath.snapAngleIfClose(88.5f), 0.01f)
    }

    @Test
    fun diagnosticLogger_redactsSensitiveDataAndExportsJsonAndTxt() {
        val raw = "Opening https://cdn.example.com/v.m3u8?token=abc123&sig=xyz user@example.com /data/user/0/com.example/files/secret"
        val redacted = DiagnosticLogger.redact(raw)
        assertFalse(redacted.contains("abc123"))
        assertFalse(redacted.contains("user@example.com"))
        assertFalse(redacted.contains("/data/user/0/"))
        assertTrue(redacted.contains("[redacted]"))

        DiagnosticLogger.log(LogSeverity.INFO, "Test", "verify", raw, seekTelemetry = "prev=1000 req=5000")
        assertTrue(DiagnosticLogger.exportAsText().contains("Kroma Studio Diagnostics Report"))
        assertTrue(DiagnosticLogger.exportAsJson().contains("\"mod\":\"Test\""))
    }

    @Test
    fun intentRouter_routesViewEditSendAndMultiple() {
        val viewVideo = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse("content://media/external/video/1"), "video/mp4")
        }
        val r1 = IntentRouter.parse(viewVideo) { null }
        assertTrue(r1 is IncomingMediaRoute.OpenVideo && !r1.forEdit)

        val editPhoto = Intent(Intent.ACTION_EDIT).apply {
            setDataAndType(Uri.parse("content://media/external/images/2"), "image/jpeg")
        }
        val r2 = IntentRouter.parse(editPhoto) { null }
        assertTrue(r2 is IncomingMediaRoute.OpenPhoto && r2.forEdit)

        val sendAudio = Intent(Intent.ACTION_SEND).apply {
            type = "audio/mpeg"
            putExtra(Intent.EXTRA_STREAM, Uri.parse("content://media/external/audio/3"))
        }
        val r3 = IntentRouter.parse(sendAudio) { null }
        assertTrue(r3 is IncomingMediaRoute.OpenAudio)

        val multi = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "video/mp4"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(Uri.parse("content://v/1"), Uri.parse("content://v/2")))
        }
        val r4 = IntentRouter.parse(multi) { null }
        assertNotNull(r4)
        assertEquals(2, (r4 as IncomingMediaRoute.OpenMultipleVideos).uris.size)
    }

    @Test
    fun printEngine_reflectsPhotoZoomInEffectivePpi() {
        val src = Bitmap.createBitmap(1800, 1200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        val base = PrintEngine.calculateMetrics(src.width, src.height, PrintStudioState(photoZoom = 1f))
        val zoomed = PrintEngine.calculateMetrics(src.width, src.height, PrintStudioState(photoZoom = 2f))
        assertTrue("Zooming photo 2x should roughly halve effective PPI", zoomed.effectivePpi < base.effectivePpi)

        val preview = PrintEngine.renderPreviewBitmap(src, PrintStudioState(photoZoom = 1.6f, photoPanX = 0.08f, photoRotationDeg = 12f, photoFlipX = true), 500)
        assertTrue(preview.width > 100 && preview.height > 100)
        preview.recycle()
        src.recycle()
    }

    @Test
    fun mediaLibrary_sortsByNameDateDurationAndSize() {
        val items = listOf(
            MediaTrackItem("1", "Bravo", uri = "u1", durationMs = 2000, sizeBytes = 500, dateAddedMs = 100),
            MediaTrackItem("2", "Alpha", uri = "u2", durationMs = 5000, sizeBytes = 100, dateAddedMs = 300),
            MediaTrackItem("3", "Charlie", uri = "u3", durationMs = 1000, sizeBytes = 900, dateAddedMs = 200)
        )
        assertEquals("Alpha", MediaLibraryEngine.sortItems(items, MediaLibrarySort.NAME).first().title)
        assertEquals("Alpha", MediaLibraryEngine.sortItems(items, MediaLibrarySort.DATE).first().title)
        assertEquals("Alpha", MediaLibraryEngine.sortItems(items, MediaLibrarySort.DURATION).first().title)
        assertEquals("Charlie", MediaLibraryEngine.sortItems(items, MediaLibrarySort.SIZE).first().title)
    }

    @Test
    fun intentRouter_resolvesClipDataWildcardsAndMixedFiles() {
        val video = Uri.parse("content://test/a.mp4")
        val audio = Uri.parse("content://test/b.mp3")
        val photo = Uri.parse("content://test/c.jpg")
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "*/*"
            clipData = android.content.ClipData.newRawUri("media", video).apply {
                addItem(android.content.ClipData.Item(audio))
                addItem(android.content.ClipData.Item(video))
                addItem(android.content.ClipData.Item(photo))
            }
        }
        val route = IntentRouter.parse(intent) { null } as IncomingMediaRoute.OpenMixed
        assertEquals(listOf(video), route.videos)
        assertEquals(listOf(audio), route.audio)
        assertEquals(listOf(photo), route.photos)
        val mislabeled = Intent(Intent.ACTION_VIEW).apply { setDataAndType(audio, "video/*") }
        assertTrue(IntentRouter.parse(mislabeled) { "audio/mpeg" } is IncomingMediaRoute.OpenAudio)
        assertEquals(null, IntentRouter.parse(Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse("https://example.com/a.mp4"), "video/mp4")
        }) { null })
    }

    @Test
    fun viewportMath_limitsPanToActualFittedImageInsteadOfLetterbox() {
        val next = ViewportMath.applyCentroidGesture(
            current = ViewportTransform(scale = 1f), zoomChange = 2f,
            panChange = Offset(1000f, 1000f), rotationChange = 0f,
            centroid = Offset(200f, 300f), viewportWidth = 400f, viewportHeight = 600f,
            contentAspect = 3f
        )
        assertEquals(200f, next.panX, 0.001f)
        assertEquals(0f, next.panY, 0.001f)
    }

    @Test
    fun customIdUsesExactPixelSizeAndDoesNotClipOversizeSheet() {
        val source = Bitmap.createBitmap(256, 384, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        val state = com.example.model.PassportStudioState(presetId = "custom_id",
            customWidth = 64f, customHeight = 96f, customUnit = com.example.model.DimensionUnit.PX, ppi = 300)
        val photo = com.example.engine.PassportEngine.renderSinglePhoto(source, state)
        assertEquals(64, photo.width)
        assertEquals(96, photo.height)
        val (sheet, count) = com.example.engine.PassportEngine.renderPrintSheet(photo, 101.6f, 152.4f, 200f, 200f, 150, 4, false)
        assertEquals(0, count)
        photo.recycle(); source.recycle(); sheet.recycle()
    }

    @Test
    fun collageRectsScaleWithCanvasAndUseSameNormalizedGeometry() {
        val state = com.example.model.CollageState(templateId = "grid_2x2", captionText = "Caption")
        val small = com.example.engine.CollageEngine.slotRects(state, 380f, 380f)
        val large = com.example.engine.CollageEngine.slotRects(state, 1900f, 1900f)
        assertEquals(4, small.size)
        assertEquals(4, large.size)
        for (i in small.indices) {
            assertEquals(small[i].left * 5f, large[i].left, 0.01f)
            assertEquals(small[i].bottom * 5f, large[i].bottom, 0.01f)
        }
    }
}
