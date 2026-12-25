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
import java.io.OutputStream
import java.util.concurrent.Executors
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
        val poster = if (tiled) PrintGeometry.poster(state, imageWidthPx, imageHeightPx) else null
        val margin = poster?.margin ?: 0f
        val sx = layout.innerWidth / imageWidthPx.coerceAtLeast(1)
        val sy = layout.innerHeight / imageHeightPx.coerceAtLeast(1)
        val mmPerPixel = if (poster != null) {
            max(poster.imageWidth / imageWidthPx.coerceAtLeast(1), poster.imageHeight / imageHeightPx.coerceAtLeast(1))
        } else {
            (if (state.fitMode == PrintFitMode.FIT) min(sx, sy) else max(sx, sy)) * state.photoZoom.coerceIn(0.5f, 5f)
        }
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
    fun drawPreview(canvas: Canvas, source: Bitmap, state: PrintStudioState, width: Float, height: Float, tileIndex: Int = 0) {
        if (width <= 0f || height <= 0f) return
        val size = PrintGeometry.paperSize(state)
        val save = canvas.save()
        try {
            canvas.clipRect(0f, 0f, width, height)
            drawSheetToCanvas(canvas, source, state, width, height, size.width, size.height, tileIndex = tileIndex.coerceIn(0, PrintGeometry.pageCount(state) - 1))
        } finally { canvas.restoreToCount(save) }
    }

    data class PrintExport(val file: File, val metrics: PrintLayoutMetrics)

    private fun loadPrintSource(context: Context, state: PrintStudioState): Bitmap =
        MediaExportManager.loadWorkingBitmap(context, state.sourceUri, state.sampleDrawableName,
            PrintGeometry.exportEdge(Runtime.getRuntime().maxMemory()))
            ?: error("Could not decode source at print resolution. Reselect the photo or use a smaller source.")

    /** Decode independently of the preview; report actual output-source PPI. */
    fun exportOriginalPdf(context: Context, title: String, state: PrintStudioState): PrintExport {
        val source = loadPrintSource(context, state)
        try {
            return PrintExport(exportTrueSizePdf(context, title, source, state),
                calculateMetrics(source.width, source.height, state))
        } finally { source.recycle() }
    }

    fun exportTrueSizePdf(context: Context, title: String, source: Bitmap, state: PrintStudioState): File {
        val paper = PrintCatalog.find(state.paperId)
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safe = title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(32).ifBlank { "kroma_print" }
        val outFile = File(dir, safe + "_" + paper.id + "_" + java.util.UUID.randomUUID() + ".pdf")
        try {
            FileOutputStream(outFile).use { out ->
                writeDocument(out, source, state, (0 until PrintGeometry.pageCount(state)).toList(), null)
            }
            check(outFile.length() > 0L) { "Empty print PDF" }
            return outFile
        } catch (t: Throwable) {
            outFile.delete()
            throw t
        }
    }

    private fun writeDocument(out: OutputStream, source: Bitmap, state: PrintStudioState,
        pages: List<Int>, cancellation: CancellationSignal?) {
        require((PrintGeometry.tiled(state) || PrintGeometry.layout(state).fits) && pages.isNotEmpty()) { "Invalid print layout or page range" }
        val size = PrintGeometry.paperSize(state)
        val ptW = (size.width / 25.4f * 72f).roundToInt().coerceAtLeast(1)
        val ptH = (size.height / 25.4f * 72f).roundToInt().coerceAtLeast(1)
        val doc = PdfDocument()
        try {
            pages.forEach { tileIdx ->
                cancellation?.throwIfCanceled()
                val page = doc.startPage(PdfDocument.PageInfo.Builder(ptW, ptH, tileIdx + 1).create())
                try {
                    drawSheetToCanvas(page.canvas, source, state, ptW.toFloat(), ptH.toFloat(),
                        size.width, size.height, tileIdx, preview = false)
                } finally { doc.finishPage(page) }
            }
            cancellation?.throwIfCanceled()
            doc.writeTo(out)
            cancellation?.throwIfCanceled()
        } finally { doc.close() }
    }

    fun launchNativePrint(context: Context, jobName: String, state: PrintStudioState) =
        launchNativePrint(context, jobName, state) { loadPrintSource(it, state) }

    /** The supplied loader owns a fresh bitmap per onWrite; it runs only on the worker. */
    internal fun launchNativePrint(context: Context, jobName: String, state: PrintStudioState,
        sourceLoader: (Context) -> Bitmap) {
        val pm = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: error("Printing service unavailable")
        val paper = PrintCatalog.find(state.paperId)
        val size = PrintGeometry.paperSize(state)
        val totalTiles = PrintGeometry.pageCount(state)
        val mediaSize = PrintAttributes.MediaSize(paper.id.uppercase(), paper.label,
            (size.width / 25.4f * 1000f).roundToInt(), (size.height / 25.4f * 1000f).roundToInt())
        val app = context.applicationContext
        val adapter = object : PrintDocumentAdapter() {
            private val worker = Executors.newSingleThreadExecutor()
            override fun onLayout(oldAttributes: PrintAttributes?, newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?, callback: LayoutResultCallback?, extras: Bundle?) {
                if (cancellationSignal?.isCanceled == true) { callback?.onLayoutCancelled(); return }
                val selected = newAttributes?.mediaSize
                if (selected != null && (kotlin.math.abs(selected.widthMils - mediaSize.widthMils) > 10 ||
                        kotlin.math.abs(selected.heightMils - mediaSize.heightMils) > 10)) {
                    callback?.onLayoutFailed("Select the same paper size and orientation as in Print & Frame to retain physical dimensions.")
                    return
                }
                callback?.onLayoutFinished(PrintDocumentInfo.Builder(jobName + ".pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_PHOTO).setPageCount(totalTiles).build(),
                    oldAttributes != newAttributes)
            }

            override fun onWrite(pages: Array<out PageRange>?, destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?, callback: WriteResultCallback?) {
                if (destination == null) { callback?.onWriteFailed("Missing output descriptor"); return }
                val requested = PrintGeometry.selectedPages(totalTiles,
                    pages?.map { it.start..it.end } ?: listOf(0 until totalTiles))
                worker.execute {
                    var bitmap: Bitmap? = null
                    try {
                        ParcelFileDescriptor.AutoCloseOutputStream(destination).use { out ->
                            cancellationSignal?.throwIfCanceled()
                            val source = sourceLoader(app)
                            bitmap = source
                            writeDocument(out, source, state, requested, cancellationSignal)
                        }
                        if (cancellationSignal?.isCanceled == true) callback?.onWriteCancelled()
                        else callback?.onWriteFinished(requested.map { PageRange(it, it) }.toTypedArray())
                    } catch (t: Throwable) {
                        if (cancellationSignal?.isCanceled == true) callback?.onWriteCancelled()
                        else {
                            DiagnosticLogger.warn("Print", "nativePrint", "Print failed: " + t.javaClass.simpleName)
                            callback?.onWriteFailed("Could not render requested print pages.")
                        }
                    } finally { bitmap?.recycle() }
                }
            }
            override fun onFinish() { worker.shutdown() }
        }
        pm.print(jobName, adapter, PrintAttributes.Builder().setMediaSize(mediaSize)
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS).build())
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
            val poster = PrintGeometry.poster(state, source.width, source.height)
            val (originX, originY) = poster.origin(tileIndex, tCols)
            val margin = poster.margin * mmToPx
            val dstRect = RectF(margin, margin, margin + poster.contentWidth * mmToPx, margin + poster.contentHeight * mmToPx)
            val image = RectF(
                margin + (poster.imageLeft - originX) * mmToPx,
                margin + (poster.imageTop - originY) * mmToPx,
                margin + (poster.imageLeft + poster.imageWidth - originX) * mmToPx,
                margin + (poster.imageTop + poster.imageHeight - originY) * mmToPx)
            val save = canvas.save()
            try {
                canvas.clipRect(dstRect)
                canvas.drawBitmap(source, null, image, imgPaint)
            } finally { canvas.restoreToCount(save) }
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
