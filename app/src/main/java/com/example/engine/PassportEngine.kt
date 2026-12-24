package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import com.example.model.PassportPreset
import com.example.model.PassportPresets
import com.example.model.PassportStudioState
import com.example.model.PassportValidationCheck
import com.example.model.PhotoEditState
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Dimension-accurate Passport & ID Photo processing, compliance checker,
 * print sheet generator, and target-KB JPEG compressor.
 */
object PassportEngine {

    fun effectiveSizeMm(state: PassportStudioState): Pair<Float, Float> {
        val preset = PassportPresets.find(state.presetId)
        return if (preset.id == "custom_id") {
            PassportPresets.toMm(state.customWidth, state.customUnit, state.ppi) to
                PassportPresets.toMm(state.customHeight, state.customUnit, state.ppi)
        } else {
            preset.widthMm to preset.heightMm
        }
    }

    fun preparePortrait(source: Bitmap, state: PassportStudioState): Bitmap {
        // Subtle lighting correction allowed even in official compliance mode
        return if (abs(state.brightnessBoost) > 0.01f || state.removeBackground) {
            PhotoRenderEngine.render(
                source,
                PhotoEditState(
                    exposure = state.brightnessBoost.coerceIn(-0.45f, 0.45f),
                    removeBackground = state.removeBackground,
                    bgTolerance = state.bgTolerance,
                    bgReplacementColorArgb = state.bgColorArgb
                ),
                applyOverlays = false
            )
        } else {
            source
        }

    }

    fun renderSinglePhoto(source: Bitmap, state: PassportStudioState): Bitmap {
        val graded = preparePortrait(source, state)
        return try { renderPreparedPhoto(graded, state) }
        finally { if (graded !== source) graded.recycle() }
    }

    fun renderPreparedPhoto(prepared: Bitmap, state: PassportStudioState): Bitmap {
        val (wMm, hMm) = effectiveSizeMm(state)
        val outW = ((wMm / 25.4f) * state.ppi).roundToInt()
        val outH = ((hMm / 25.4f) * state.ppi).roundToInt()
        require(outW in 32..4000 && outH in 32..4000 && outW.toLong() * outH <= 8_000_000L) {
            "Requested ID dimensions exceed supported image size"
        }
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        drawPreparedPhoto(Canvas(out), prepared, state, outW.toFloat(), outH.toFloat())
        return out
    }

    fun drawPreparedPhoto(canvas: Canvas, prepared: Bitmap, state: PassportStudioState, outW: Float, outH: Float) {
        val save = canvas.save()
        canvas.clipRect(0f, 0f, outW, outH)
        val bg = if ((state.bgColorArgb.toInt() ushr 24) == 0) Color.WHITE else state.bgColorArgb.toInt()
        canvas.drawColor(bg)

        val srcW = prepared.width.toFloat()
        val srcH = prepared.height.toFloat()
        val baseScale = max(outW / srcW, outH / srcH) * state.zoom.coerceIn(0.6f, 4f)

        val matrix = Matrix().apply {
            postTranslate(-srcW / 2f, -srcH / 2f)
            postScale(baseScale, baseScale)
            if (abs(state.rotationDeg) > 0.1f) postRotate(state.rotationDeg)
            postTranslate(
                outW / 2f + state.panX * outW,
                outH / 2f + state.panY * outH
            )
        }
        canvas.drawBitmap(prepared, matrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

        canvas.restoreToCount(save)
    }

    /**
     * Generates a true-dimension multi-copy print sheet (4x6, 5x7, A4) with optional hairline cut guides.
     */
    fun renderPrintSheet(
        singlePhoto: Bitmap,
        paperWidthMm: Float,
        paperHeightMm: Float,
        photoWidthMm: Float,
        photoHeightMm: Float,
        ppi: Int,
        requestedCopies: Int,
        showCutMarks: Boolean
    ): Pair<Bitmap, Int> {
        val sheetW = ((paperWidthMm / 25.4f) * ppi).roundToInt()
        val sheetH = ((paperHeightMm / 25.4f) * ppi).roundToInt()
        require(sheetW in 1..6000 && sheetH in 1..6000 && sheetW.toLong() * sheetH <= 16_000_000L) { "Requested print sheet exceeds supported image size" }
        val marginPx = ((4f / 25.4f) * ppi).roundToInt()
        val gapPx = ((3f / 25.4f) * ppi).roundToInt()
        val cellW = ((photoWidthMm / 25.4f) * ppi).roundToInt().coerceAtLeast(1)
        val cellH = ((photoHeightMm / 25.4f) * ppi).roundToInt().coerceAtLeast(80)

        val cols = max(0, floor((sheetW - marginPx * 2 + gapPx).toFloat() / (cellW + gapPx)).toInt())
        val rows = max(0, floor((sheetH - marginPx * 2 + gapPx).toFloat() / (cellH + gapPx)).toInt())
        val maxFit = cols * rows
        val count = if (maxFit == 0) 0 else requestedCopies.coerceIn(1, maxFit)

        val sheet = Bitmap.createBitmap(sheetW, sheetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.WHITE)

        if (count == 0) return sheet to 0

        val totalGridW = min(cols, count) * cellW + (min(cols, count) - 1) * gapPx
        val usedRows = ((count + cols - 1) / cols)
        val totalGridH = usedRows * cellH + (usedRows - 1) * gapPx
        val startX = (sheetW - totalGridW) / 2f
        val startY = (sheetH - totalGridH) / 2f

        val cutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(140, 90, 90, 100)
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
        }
        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        for (i in 0 until count) {
            val r = i / cols
            val c = i % cols
            val left = startX + c * (cellW + gapPx)
            val top = startY + r * (cellH + gapPx)
            val rect = RectF(left, top, left + cellW, top + cellH)
            canvas.drawBitmap(singlePhoto, null, rect, imgPaint)
            if (showCutMarks) {
                canvas.drawRect(rect, cutPaint)
            }
        }
        return sheet to count
    }

    /**
     * Real heuristic quality & official-guideline validation (sharpness variance, corner brightness/uniformity,
     * left/right shadow balance, PPI, and file-size check). Never claims guaranteed agency acceptance.
     */
    fun validate(rendered: Bitmap, state: PassportStudioState, estimatedBytes: Long): List<PassportValidationCheck> {
        val preset = PassportPresets.find(state.presetId)
        val w = rendered.width
        val h = rendered.height
        val checks = mutableListOf<PassportValidationCheck>()

        // 1. Exact dimensions & PPI check
        val (wMm, hMm) = effectiveSizeMm(state)
        val ppiOk = state.ppi >= 300 && w == (wMm / 25.4f * state.ppi).roundToInt() && h == (hMm / 25.4f * state.ppi).roundToInt()
        checks.add(
            PassportValidationCheck(
                id = "dim",
                label = "Dimensions & Resolution",
                detail = "${w}×${h} px (${"%.0f".format(wMm)}×${"%.0f".format(hMm)} mm @ ${state.ppi} PPI)",
                passed = ppiOk,
                isWarning = !ppiOk
            )
        )

        // 2. Corner background uniformity & brightness
        val cornerSamples = listOf(
            rendered.getPixel(4, 4),
            rendered.getPixel(w - 5, 4),
            rendered.getPixel(4, (h * 0.2f).toInt().coerceIn(0, h - 1)),
            rendered.getPixel(w - 5, (h * 0.2f).toInt().coerceIn(0, h - 1))
        )
        val lumas = cornerSamples.map { 0.299f * Color.red(it) + 0.587f * Color.green(it) + 0.114f * Color.blue(it) }
        val avgBg = lumas.average().toFloat()
        val spread = (lumas.maxOrNull() ?: 0f) - (lumas.minOrNull() ?: 0f)
        val bgOk = avgBg >= 180f && spread < 45f
        checks.add(
            PassportValidationCheck(
                id = "bg",
                label = "Background Brightness & Uniformity",
                detail = "Luma ${avgBg.roundToInt()}/255 · Variance ${spread.roundToInt()} (aim for light, even backdrop)",
                passed = bgOk,
                isWarning = !bgOk
            )
        )

        // 3. Sharpness (Laplacian edge energy sample on center region)
        val edgeEnergy = computeCenterSharpness(rendered)
        val sharpOk = edgeEnergy >= 8.5f
        checks.add(
            PassportValidationCheck(
                id = "sharp",
                label = "Focus & Sharpness",
                detail = "Edge detail score ${"%.1f".format(edgeEnergy)} (higher is sharper)",
                passed = sharpOk,
                isWarning = !sharpOk
            )
        )

        // 4. Left vs Right face lighting balance (shadow check)
        val leftLuma = averageRegionLuma(rendered, (w * 0.2f).toInt(), (h * 0.25f).toInt(), (w * 0.5f).toInt(), (h * 0.7f).toInt())
        val rightLuma = averageRegionLuma(rendered, (w * 0.5f).toInt(), (h * 0.25f).toInt(), (w * 0.8f).toInt(), (h * 0.7f).toInt())
        val balanceDiff = abs(leftLuma - rightLuma)
        val shadowOk = balanceDiff < 38f
        checks.add(
            PassportValidationCheck(
                id = "shadow",
                label = "Lighting Symmetry",
                detail = "L/R exposure delta ${balanceDiff.roundToInt()} (check for harsh side shadows)",
                passed = shadowOk,
                isWarning = !shadowOk
            )
        )

        // 5. File-size compliance check (if target or preset max KB set)
        val maxKb = if (state.targetMaxKb > 0) state.targetMaxKb else (preset.maxFileSizeKb ?: 0)
        if (maxKb > 0 && estimatedBytes > 0) {
            val kb = estimatedBytes / 1024L
            checks.add(
                PassportValidationCheck(
                    id = "size",
                    label = "File Size Limit",
                    detail = "$kb KB vs max $maxKb KB limit",
                    passed = estimatedBytes <= maxKb.toLong() * 1024L,
                    isWarning = estimatedBytes > maxKb.toLong() * 1024L
                )
            )
        }
        return checks
    }

    /**
     * Binary-search JPEG compression to hit an optional max KB limit while keeping maximum quality.
     */
    fun compressToTargetBytes(bitmap: Bitmap, maxKb: Int): ByteArray {
        val baos = ByteArrayOutputStream()
        if (maxKb <= 0) {
            bitmap.compress(Bitmap.CompressFormat.JPEG, 96, baos)
            return baos.toByteArray()
        }
        val targetBytes = maxKb * 1024
        var low = 20
        var high = 96
        var best = ByteArray(0)
        while (low <= high) {
            val mid = (low + high) / 2
            baos.reset()
            bitmap.compress(Bitmap.CompressFormat.JPEG, mid, baos)
            val data = baos.toByteArray()
            if (data.size <= targetBytes) {
                best = data
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return if (best.isNotEmpty()) best else baos.toByteArray()
    }

    fun exportPassportJpeg(context: Context, title: String, bitmap: Bitmap, maxKb: Int, ppi: Int? = null): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safe = title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(32).ifBlank { "id_photo" }
        val file = File(dir, "${safe}_${System.currentTimeMillis()}.jpg")
        fun write(targetKb: Int) {
            val bytes = compressToTargetBytes(bitmap, targetKb)
            require(maxKb <= 0 || bytes.size.toLong() <= maxKb.toLong() * 1024L) {
                "Cannot meet selected file size without changing image dimensions"
            }
            FileOutputStream(file).use { it.write(bytes) }
            if (ppi != null && ppi > 0) {
                androidx.exifinterface.media.ExifInterface(file.absolutePath).apply {
                    setAttribute(androidx.exifinterface.media.ExifInterface.TAG_X_RESOLUTION, "$ppi/1")
                    setAttribute(androidx.exifinterface.media.ExifInterface.TAG_Y_RESOLUTION, "$ppi/1")
                    setAttribute(androidx.exifinterface.media.ExifInterface.TAG_RESOLUTION_UNIT, "2")
                    saveAttributes()
                }
            }
        }
        try {
            write(maxKb)
            if (maxKb > 1 && file.length() > maxKb.toLong() * 1024L) write(maxKb - 1)
            require(maxKb <= 0 || file.length() <= maxKb.toLong() * 1024L) {
                "Selected file size cannot be met including image metadata"
            }
        } catch (e: Exception) {
            file.delete()
            throw e
        }
        return file
    }

    private fun computeCenterSharpness(bmp: Bitmap): Float {
        val w = bmp.width
        val h = bmp.height
        val x0 = (w * 0.25f).toInt().coerceAtLeast(1)
        val x1 = (w * 0.75f).toInt().coerceAtMost(w - 2)
        val y0 = (h * 0.2f).toInt().coerceAtLeast(1)
        val y1 = (h * 0.75f).toInt().coerceAtMost(h - 2)
        val step = max(2, sqrt(((x1 - x0) * (y1 - y0)).toDouble() / 2500.0).toInt())
        var sum = 0.0
        var count = 0
        var y = y0
        while (y < y1) {
            var x = x0
            while (x < x1) {
                val c = gray(bmp.getPixel(x, y))
                val lap = abs(4 * c - gray(bmp.getPixel(x - 1, y)) - gray(bmp.getPixel(x + 1, y)) - gray(bmp.getPixel(x, y - 1)) - gray(bmp.getPixel(x, y + 1)))
                sum += lap
                count++
                x += step
            }
            y += step
        }
        return if (count > 0) (sum / count).toFloat() else 0f
    }

    private fun averageRegionLuma(bmp: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int): Float {
        val step = max(2, min(x1 - x0, y1 - y0) / 14)
        var sum = 0.0
        var count = 0
        var y = y0.coerceAtLeast(0)
        while (y < y1.coerceAtMost(bmp.height)) {
            var x = x0.coerceAtLeast(0)
            while (x < x1.coerceAtMost(bmp.width)) {
                sum += gray(bmp.getPixel(x, y))
                count++
                x += step
            }
            y += step
        }
        return if (count > 0) (sum / count).toFloat() else 128f
    }

    private fun gray(c: Int): Float =
        0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
}
