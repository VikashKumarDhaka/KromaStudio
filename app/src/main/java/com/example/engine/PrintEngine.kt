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
        val paper = PrintCatalog.find(state.paperId)
        val frame = PrintCatalog.find(state.frameId)
        val pw = if (state.landscape) max(paper.widthMm, paper.heightMm) else min(paper.widthMm, paper.heightMm)
        val ph = if (state.landscape) min(paper.widthMm, paper.heightMm) else max(paper.widthMm, paper.heightMm)

        val fw = if (state.landscape) max(frame.widthMm, frame.heightMm) else min(frame.widthMm, frame.heightMm)
        val fh = if (state.landscape) min(frame.widthMm, frame.heightMm) else max(frame.widthMm, frame.heightMm)

        val innerW = max(10f, fw - state.mattingMm * 2f)
        val innerH = max(10f, fh - state.mattingMm * 2f)

        val zoom = state.photoZoom.coerceAtLeast(1f)
        val ppiW = ((imageWidthPx / zoom) / (innerW / 25.4f)).roundToInt()
        val ppiH = ((imageHeightPx / zoom) / (innerH / 25.4f)).roundToInt()
        val effPpi = min(ppiW, ppiH).coerceAtLeast(1)

        val quality = when {
            effPpi >= 280 -> "Excellent (300 PPI ready)"
            effPpi >= 180 -> "Good (Viewing distance ok)"
            else -> "Low PPI — Consider smaller size"
        }

        val gap = 4f
        val cols = max(1, floor((pw + gap) / (fw + gap)).toInt())
        val rows = max(1, floor((ph + gap) / (fh + gap)).toInt())
        val fitted = state.copiesPerSheet.coerceIn(1, cols * rows)
        val usedArea = fitted * fw * fh
        val utilPct = ((usedArea / max(1f, pw * ph)) * 100f).roundToInt().coerceIn(1, 100)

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
        val outW = (pw * scale).roundToInt().coerceAtLeast(300)
        val outH = (ph * scale).roundToInt().coerceAtLeast(300)
        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        drawSheetToCanvas(Canvas(bmp), source, state, outW.toFloat(), outH.toFloat(), pw, ph, tileIndex = 0)
        return bmp
    }

    fun exportTrueSizePdf(context: Context, title: String, source: Bitmap, state: PrintStudioState): File {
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
            drawSheetToCanvas(page.canvas, source, state, ptW.toFloat(), ptH.toFloat(), pwMm, phMm, tileIndex = tileIdx)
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
        tileIndex: Int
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
            val srcW = source.width / tCols
            val srcH = source.height / tRows
            val srcRect = Rect(c * srcW, r * srcH, min(source.width, (c + 1) * srcW), min(source.height, (r + 1) * srcH))
            val margin = if (state.fitMode == PrintFitMode.BORDERLESS) 0f else state.bleedMm * mmToPx
            val dstRect = RectF(margin, margin, canvasW - margin, canvasH - margin)
            canvas.drawBitmap(source, srcRect, dstRect, imgPaint)
            if (state.showCutMarks) canvas.drawRect(dstRect, cutPaint)
            return
        }

        val frame = PrintCatalog.find(state.frameId)
        val fwMm = min(paperWMm, if (state.landscape) max(frame.widthMm, frame.heightMm) else min(frame.widthMm, frame.heightMm))
        val fhMm = min(paperHMm, if (state.landscape) min(frame.widthMm, frame.heightMm) else max(frame.widthMm, frame.heightMm))
        val gapMm = 4f
        val cols = max(1, floor((paperWMm + gapMm) / (fwMm + gapMm)).toInt())
        val rows = max(1, floor((paperHMm + gapMm) / (fhMm + gapMm)).toInt())
        val count = state.copiesPerSheet.coerceIn(1, cols * rows)

        val cellW = fwMm * mmToPx
        val cellH = fhMm * mmToPx
        val gapPx = gapMm * mmToPx
        val usedCols = min(cols, count)
        val usedRows = ceil(count.toFloat() / cols).toInt()
        val totalW = usedCols * cellW + (usedCols - 1) * gapPx
        val totalH = usedRows * cellH + (usedRows - 1) * gapPx
        val startX = (canvasW - totalW) / 2f
        val startY = (canvasH - totalH) / 2f

        for (i in 0 until count) {
            val r = i / cols
            val c = i % cols
            val outer = RectF(startX + c * (cellW + gapPx), startY + r * (cellH + gapPx), startX + c * (cellW + gapPx) + cellW, startY + r * (cellH + gapPx) + cellH)

            // Draw mat background
            val matPx = if (state.fitMode == PrintFitMode.BORDERLESS) 0f else state.mattingMm * mmToPx
            val matPaint = Paint().apply { color = state.matColorArgb.toInt() }
            canvas.drawRect(outer, matPaint)

            val inner = RectF(outer.left + matPx, outer.top + matPx, outer.right - matPx, outer.bottom - matPx)
            if (inner.width() > 4f && inner.height() > 4f) {
                drawBitmapWithFitMode(canvas, source, inner, state, imgPaint)
                if (state.showAlignmentGuides && (kotlin.math.abs(state.photoPanX) > 0.005f || kotlin.math.abs(state.photoPanY) > 0.005f || kotlin.math.abs(state.photoRotationDeg) > 0.5f)) {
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
            if (state.showSafeArea && state.bleedMm > 0f && state.fitMode != PrintFitMode.BORDERLESS) {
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
            val baseScale = when (mode) {
                PrintFitMode.FIT -> min(dst.width() / bw, dst.height() / bh)
                PrintFitMode.FILL, PrintFitMode.BORDERLESS -> max(dst.width() / bw, dst.height() / bh)
                PrintFitMode.STRETCH -> max(dst.width() / bw, dst.height() / bh)
            }
            val scale = baseScale * state.photoZoom.coerceIn(0.5f, 6f)
            val sx = if (state.photoFlipX) -scale else scale
            val matrix = android.graphics.Matrix().apply {
                postTranslate(-bw / 2f, -bh / 2f)
                postScale(sx, scale)
                postRotate(state.photoRotationDeg)
                postTranslate(dst.centerX() + state.photoPanX * dst.width(), dst.centerY() + state.photoPanY * dst.height())
            }
            canvas.drawBitmap(src, matrix, paint)
        }
        canvas.restore()
    }
}
