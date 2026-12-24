package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.example.model.PrintCatalog
import com.example.model.PrintFitMode
import com.example.model.PrintLayoutMetrics
import com.example.model.PrintStudioState
import java.io.File
import java.io.FileOutputStream
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Dimension-accurate Photo Printing & Frame Studio engine.
 * Computes exact effective PPI, paper utilization %, large-format tiled poster pages,
 * true-size PDF generation via Android PdfDocument, and native Android PrintManager integration.
 */
object PrintEngine {

    fun calculateMetrics(
        imageWidthPx: Int,
        imageHeightPx: Int,
        state: PrintStudioState
    ): PrintLayoutMetrics {
        val layout = PrintGeometry.layout(state)
        val tiled = PrintGeometry.tiled(state)
        val margin = if (state.fitMode == PrintFitMode.BORDERLESS) 0f else state.bleedMm.coerceAtLeast(0f)
        val targetW = if (tiled) (layout.paper.width - 2f * margin) * state.tiledCols.coerceIn(1, 4) else layout.innerWidth
        val targetH = if (tiled) (layout.paper.height - 2f * margin) * state.tiledRows.coerceIn(1, 4) else layout.innerHeight
        val sx = targetW / imageWidthPx.coerceAtLeast(1)
        val sy = targetH / imageHeightPx.coerceAtLeast(1)
        val mmPerPixel = if (tiled) max(sx, sy) else when (state.fitMode) {
            PrintFitMode.FIT -> min(sx, sy)
            PrintFitMode.FILL, PrintFitMode.BORDERLESS, PrintFitMode.STRETCH -> max(sx, sy)
        } * state.photoZoom.coerceIn(0.5f, 5f)
        val effPpi = if ((!tiled && !layout.fits) || mmPerPixel <= 0f) 0 else (25.4f / mmPerPixel).roundToInt().coerceAtLeast(1)

        val quality = when {
            effPpi <= 0 -> "Invalid frame layout"
            effPpi >= 280 -> "High resolution"
            effPpi >= 180 -> "Good (Viewing distance ok)"
            else -> "Low PPI — Consider smaller size"
        }

        val fitted = if (layout.fits) layout.count else 0
        val usedArea = if (tiled) (layout.paper.width - margin * 2f) * (layout.paper.height - margin * 2f)
            else fitted * layout.frame.width * layout.frame.height
        val utilPct = (usedArea / (layout.paper.width * layout.paper.height) * 100f).roundToInt().coerceIn(0, 100)

        return PrintLayoutMetrics(
            effectivePpi = effPpi,
            ppiQualityLabel = quality,
            paperUtilizationPct = utilPct,
            fittedCopies = fitted,
            totalTiles = (state.tiledCols.coerceAtLeast(1) * state.tiledRows.coerceAtLeast(1))
        )
    }

    fun renderPreviewBitmap(source: Bitmap, state: PrintStudioState, longEdgePx: Int = 1200): Bitmap {
        val paper = PrintCatalog.find(state.paperId)
        val pw = if (state.landscape) max(paper.widthMm, paper.heightMm) else min(paper.widthMm, paper.heightMm)
        val ph = if (state.landscape) min(paper.widthMm, paper.heightMm) else max(paper.widthMm, paper.heightMm)

        val scale = longEdgePx / max(pw, ph)
        val outW = (pw * scale).roundToInt().coerceAtLeast(1)
        val outH = (ph * scale).roundToInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        drawSheetToCanvas(Canvas(bmp), source, state, outW.toFloat(), outH.toFloat(), pw, ph, tileIndex = 0)
        return bmp
    }

    /** Draw directly into a hardware-backed preview canvas without allocating a sheet bitmap. */
    fun drawPreview(canvas: Canvas, source: Bitmap, state: PrintStudioState, width: Float, height: Float) {
        if (width <= 0f || height <= 0f) return
        val size = PrintGeometry.paperSize(state)
        val save = canvas.save()
        try {
            canvas.clipRect(0f, 0f, width, height)
            drawSheetToCanvas(canvas, source, state, width, height, size.width, size.height, tileIndex = 0)
        } finally { canvas.restoreToCount(save) }
    }

    fun exportTrueSizePdf(context: Context, title: String, source: Bitmap, state: PrintStudioState): File {
        require(PrintGeometry.tiled(state) || PrintGeometry.layout(state).fits) { "Selected frame does not fit the paper" }
        val paper = PrintCatalog.find(state.paperId)
        val pwMm = if (state.landscape) max(paper.widthMm, paper.heightMm) else min(paper.widthMm, paper.heightMm)
        val phMm = if (state.landscape) min(paper.widthMm, paper.heightMm) else max(paper.widthMm, paper.heightMm)
        val ptW = ((pwMm / 25.4f) * 72f).roundToInt().coerceAtLeast(100)
        val ptH = ((phMm / 25.4f) * 72f).roundToInt().coerceAtLeast(100)

        val totalTiles = (state.tiledCols.coerceIn(1, 4) * state.tiledRows.coerceIn(1, 4))
        val doc = PdfDocument()
        for (tileIdx in 0 until totalTiles) {
            val pageInfo = PdfDocument.PageInfo.Builder(ptW, ptH, tileIdx + 1).create()
            val page = doc.startPage(pageInfo)
            drawSheetToCanvas(page.canvas, source, state, ptW.toFloat(), ptH.toFloat(), pwMm, phMm, tileIndex = tileIdx, preview = false)
            doc.finishPage(page)
        }

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safe = title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(32).ifBlank { "kroma_print" }
        val outFile = File(dir, "${safe}_${paper.id}_${System.currentTimeMillis()}.pdf")
        FileOutputStream(outFile).use { doc.writeTo(it) }
        doc.close()
        return outFile
    }

    fun launchNativePrint(context: Context, jobName: String, source: Bitmap, state: PrintStudioState) {
        val pm = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val paper = PrintCatalog.find(state.paperId)
        val pwMm = if (state.landscape) max(paper.widthMm, paper.heightMm) else min(paper.widthMm, paper.heightMm)
        val phMm = if (state.landscape) min(paper.widthMm, paper.heightMm) else max(paper.widthMm, paper.heightMm)
        val totalTiles = (state.tiledCols.coerceIn(1, 4) * state.tiledRows.coerceIn(1, 4))

        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder("$jobName.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_PHOTO)
                    .setPageCount(totalTiles)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                if (destination == null) {
                    callback?.onWriteFailed("Missing output descriptor")
                    return
                }
                try {
                    val file = exportTrueSizePdf(context, jobName, source, state)
                    FileOutputStream(destination.fileDescriptor).use { out ->
                        file.inputStream().use { inp -> inp.copyTo(out) }
                    }
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (t: Throwable) {
                    callback?.onWriteFailed(t.localizedMessage ?: "Print failed")
                }
            }
        }

        val mediaSize = PrintAttributes.MediaSize(
            paper.id.uppercase(),
            paper.label,
            (pwMm / 25.4f * 1000f).roundToInt(),
            (phMm / 25.4f * 1000f).roundToInt()
        )
        pm.print(jobName, adapter, PrintAttributes.Builder().setMediaSize(mediaSize).build())
    }

    private fun drawSheetToCanvas(
        canvas: Canvas,
        source: Bitmap,
        state: PrintStudioState,
        canvasW: Float,
        canvasH: Float,
        paperWMm: Float,
        paperHMm: Float,
        tileIndex: Int,
        preview: Boolean = true
    ) {
        val mmToPx = canvasW / paperWMm
        canvas.drawColor(Color.WHITE)

        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val cutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(170, 90, 90, 100)
            style = Paint.Style.STROKE
            strokeWidth = max(1f, 0.25f * mmToPx)
            pathEffect = DashPathEffect(floatArrayOf(3f * mmToPx, 2f * mmToPx), 0f)
        }
        val safePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(110, 232, 168, 56)
            style = Paint.Style.STROKE
            strokeWidth = max(1f, 0.2f * mmToPx)
        }

        val tCols = state.tiledCols.coerceIn(1, 4)
        val tRows = state.tiledRows.coerceIn(1, 4)
        if (tCols > 1 || tRows > 1) {
            // Large-format poster tiling mode across multiple pages
            val r = tileIndex / tCols
            val c = tileIndex % tCols
            val srcRect = Rect(c * source.width / tCols, r * source.height / tRows, (c + 1) * source.width / tCols, (r + 1) * source.height / tRows)
            val margin = if (state.fitMode == PrintFitMode.BORDERLESS) 0f else state.bleedMm * mmToPx
            val dstRect = RectF(margin, margin, canvasW - margin, canvasH - margin)
            canvas.drawBitmap(source, srcRect, dstRect, imgPaint)
            if (state.showCutMarks) canvas.drawRect(dstRect, cutPaint)
            return
        }

        val layout = PrintGeometry.layout(state)
        if (!layout.fits) return
        val cols = layout.cols
        val count = layout.count
        val cellW = layout.frame.width * mmToPx
        val cellH = layout.frame.height * mmToPx
        val gapPx = PrintGeometry.GAP_MM * mmToPx
        val startX = layout.startX * mmToPx
        val startY = layout.startY * mmToPx

        for (i in 0 until count) {
            val r = i / cols
            val c = i % cols
            val outer = RectF(startX + c * (cellW + gapPx), startY + r * (cellH + gapPx), startX + c * (cellW + gapPx) + cellW, startY + r * (cellH + gapPx) + cellH)

            // Draw mat background
            val matPx = layout.mat * mmToPx
            val matPaint = Paint().apply { color = state.matColorArgb.toInt() }
            canvas.drawRect(outer, matPaint)

            val inner = RectF(outer.left + matPx, outer.top + matPx, outer.right - matPx, outer.bottom - matPx)
            if (inner.width() > 4f && inner.height() > 4f) {
                drawBitmapWithFitMode(canvas, source, inner, state, imgPaint)
                if (preview && state.showAlignmentGuides && (kotlin.math.abs(state.photoPanX) > 0.005f || kotlin.math.abs(state.photoPanY) > 0.005f || kotlin.math.abs(state.photoRotationDeg) > 0.5f)) {
                    val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.argb(140, 232, 168, 56)
                        style = Paint.Style.STROKE
                        strokeWidth = max(1f, 0.18f * mmToPx)
                        pathEffect = DashPathEffect(floatArrayOf(2f * mmToPx, 2f * mmToPx), 0f)
                    }
                    canvas.drawLine(inner.centerX(), inner.top, inner.centerX(), inner.bottom, guidePaint)
                    canvas.drawLine(inner.left, inner.centerY(), inner.right, inner.centerY(), guidePaint)
                }
            }

            if (state.showCutMarks) {
                canvas.drawRect(outer, cutPaint)
            }
            if (preview && state.showSafeArea && state.bleedMm > 0f && state.fitMode != PrintFitMode.BORDERLESS) {
                val bPx = state.bleedMm * mmToPx
                canvas.drawRect(RectF(outer.left + bPx, outer.top + bPx, outer.right - bPx, outer.bottom - bPx), safePaint)
            }
        }
    }

    private fun drawBitmapWithFitMode(canvas: Canvas, src: Bitmap, dst: RectF, state: PrintStudioState, paint: Paint) {
        val bw = src.width.toFloat()
        val bh = src.height.toFloat()
        val mode = state.fitMode
        canvas.save()
        canvas.clipRect(dst)
        if (mode == PrintFitMode.STRETCH && state.photoZoom == 1f && state.photoPanX == 0f && state.photoPanY == 0f && state.photoRotationDeg == 0f && !state.photoFlipX) {
            canvas.drawBitmap(src, null, dst, paint)
        } else {
            val fitX = dst.width() / bw
            val fitY = dst.height() / bh
            val baseScale = if (mode == PrintFitMode.FIT) min(fitX, fitY) else max(fitX, fitY)
            val zoom = state.photoZoom.coerceIn(0.5f, 5f)
            val sx = (if (mode == PrintFitMode.STRETCH) fitX else baseScale) * zoom * if (state.photoFlipX) -1f else 1f
            val sy = (if (mode == PrintFitMode.STRETCH) fitY else baseScale) * zoom
            val matrix = android.graphics.Matrix().apply {
                postTranslate(-bw / 2f, -bh / 2f)
                postScale(sx, sy)
                postRotate(state.photoRotationDeg)
                postTranslate(dst.centerX() + state.photoPanX * dst.width(), dst.centerY() + state.photoPanY * dst.height())
            }
            canvas.drawBitmap(src, matrix, paint)
        }
        canvas.restore()
    }
}
