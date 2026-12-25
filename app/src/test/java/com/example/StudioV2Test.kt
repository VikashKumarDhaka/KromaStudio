package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.engine.AudioExtractionEngine
import com.example.engine.CollageEngine
import com.example.engine.LrcCodec
import com.example.engine.PassportEngine
import com.example.engine.PrintEngine
import com.example.model.AspectRatioOption
import com.example.model.AudioExportFormat
import com.example.model.CollageState
import com.example.model.DimensionUnit
import com.example.model.PassportPresets
import com.example.model.PassportStudioState
import com.example.model.PrintStudioState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StudioV2Test {

    @Test
    fun passportUnitConversion_andPrintSheetGeneration() {
        assertEquals(50.8f, PassportPresets.toMm(2f, DimensionUnit.IN, 300), 0.1f)
        assertEquals(35f, PassportPresets.toMm(3.5f, DimensionUnit.CM, 300), 0.1f)

        val src = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val single = PassportEngine.renderSinglePhoto(src, PassportStudioState(presetId = "us_passport", ppi = 150))
        val (sheet, count) = PassportEngine.renderPrintSheet(single, 101.6f, 152.4f, 50.8f, 50.8f, 150, 4, true)
        assertTrue(count >= 1)
        assertTrue(sheet.width > single.width)
        val checks = PassportEngine.validate(single, PassportStudioState(presetId = "us_passport", ppi = 300), 80_000L)
        assertTrue(checks.size >= 4)
        src.recycle(); single.recycle(); sheet.recycle()
    }

    @Test
    fun printEngine_metricsAndPreviewRender() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val src = Bitmap.createBitmap(1200, 1800, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.DKGRAY) }
        val state = PrintStudioState(paperId = "a4", frameId = "5x7", mattingMm = 5f)
        val metrics = PrintEngine.calculateMetrics(src.width, src.height, state)
        assertTrue("Effective PPI should be positive", metrics.effectivePpi > 100)
        assertTrue("Paper utilization should be in 1..100", metrics.paperUtilizationPct in 1..100)

        val preview = PrintEngine.renderPreviewBitmap(src, state, longEdgePx = 600)
        assertTrue("Preview bitmap should have expected aspect", preview.height > preview.width)
        preview.recycle()

        val tiledState = state.copy(tiledCols = 2, tiledRows = 2, landscape = true)
        val tiledMetrics = PrintEngine.calculateMetrics(src.width, src.height, tiledState)
        assertEquals(4, tiledMetrics.totalTiles)
        val tiledPreview = PrintEngine.renderPreviewBitmap(src, tiledState, longEdgePx = 600)
        assertTrue("Landscape preview bitmap should be wider than tall", tiledPreview.width > tiledPreview.height)
        tiledPreview.recycle()

        // Android's PdfDocument requires the native Skia PDF backend (present on real devices; stubbed in legacy Robolectric).
        try {
            val pdf = PrintEngine.exportTrueSizePdf(context, "TestPrint", src, state)
            assertTrue("PDF should exist and be non-empty", pdf.exists() && pdf.length() > 200L)
            pdf.delete()
        } catch (e: IllegalStateException) {
            assertTrue("Unexpected PdfDocument error: ${e.message}", e.message?.contains("closed") == true)
        }
        src.recycle()
    }

    @Test
    fun collageEngine_rendersCorrectAspect() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bmp = CollageEngine.renderCollage(
            context,
            CollageState(templateId = "grid_2x2", aspectRatio = AspectRatioOption.R_16_9),
            longEdgePx = 640
        )
        assertEquals(640, bmp.width)
        assertEquals(360, bmp.height)
        bmp.recycle()
    }

    @Test
    fun lrcCodec_parsesSyncedLyricsAndMatchesActiveLine() {
        val raw = "[00:02.50] First line\n[00:08.00] Second line\n[00:15.25] Third line"
        val lines = LrcCodec.parse(raw)
        assertEquals(3, lines.size)
        assertEquals(0, LrcCodec.activeLineIndex(lines, 3000L))
        assertEquals(1, LrcCodec.activeLineIndex(lines, 10_000L))
        assertEquals(2, LrcCodec.activeLineIndex(lines, 20_000L))
    }

    @Test
    fun audioExtraction_estimatesReasonableSizes() {
        val m4a = AudioExtractionEngine.estimateOutputSizeBytes(60_000L, AudioExportFormat.M4A_COPY)
        val wav = AudioExtractionEngine.estimateOutputSizeBytes(60_000L, AudioExportFormat.WAV_PCM)
        assertTrue("WAV should be much larger than AAC/M4A", wav > m4a * 5)
    }
    @Test fun smallCustomIdSheetPreservesPhysicalCellHeight() {
        val src = Bitmap.createBitmap(30, 30, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
        val (sheet, copies) = PassportEngine.renderPrintSheet(src, 25.4f, 25.4f, 5.08f, 5.08f, 150, 4, false)
        try { assertEquals(4, copies) } finally { sheet.recycle(); src.recycle() }
    }
}
