package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.example.model.AspectRatioOption
import com.example.model.CollageCell
import com.example.model.CollageState
import com.example.model.CollageTemplates
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Full-resolution non-destructive Collage rendering and export engine.
 */
object CollageEngine {

    fun renderCollage(
        context: Context,
        state: CollageState,
        longEdgePx: Int = 1800
    ): Bitmap {
        val ratio = state.aspectRatio.ratio ?: 1f
        val (outW, outH) = if (ratio >= 1f) {
            longEdgePx to (longEdgePx / ratio).roundToInt().coerceAtLeast(16)
        } else {
            (longEdgePx * ratio).roundToInt().coerceAtLeast(16) to longEdgePx
        }
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        try {
            draw(Canvas(out), state, outW.toFloat(), outH.toFloat(), recycleLoaded = true) { cell, edge ->
                MediaExportManager.loadWorkingBitmap(context, cell.sourceUri, cell.sampleDrawableName, maxEdge = edge)
                    ?: error("Cannot open photo in collage cell ${cell.slotIndex + 1}")
            }
            return out
        } catch (e: Exception) {
            out.recycle()
            throw e
        }
    }

    fun sourceKey(cell: CollageCell): Pair<String, String?> = cell.sourceUri to cell.sampleDrawableName

    fun slotRects(state: CollageState, width: Float, height: Float): List<RectF> {
        val scale = max(width, height) / 380f
        val margin = state.outerMarginDp * scale
        val halfGap = state.spacingDp * scale * 0.5f
        val innerW = (width - margin * 2f).coerceAtLeast(1f)
        val innerH = (height - margin * 2f - if (state.captionText.isNotBlank()) 48f * scale else 0f).coerceAtLeast(1f)
        return CollageTemplates.find(state.templateId).slots.map { slot ->
            val l = margin + slot.left * innerW + if (slot.left > 0.01f) halfGap else 0f
            val t = margin + slot.top * innerH + if (slot.top > 0.01f) halfGap else 0f
            val r = margin + slot.right * innerW - if (slot.right < 0.99f) halfGap else 0f
            val b = margin + slot.bottom * innerH - if (slot.bottom < 0.99f) halfGap else 0f
            RectF(l, t, max(l + 1f, r), max(t + 1f, b))
        }
    }

    fun drawPreview(canvas: Canvas, state: CollageState, width: Float, height: Float,
        bitmaps: Map<Pair<String, String?>, Bitmap>) {
        val save = canvas.save()
        try {
            canvas.clipRect(0f, 0f, width, height)
            draw(canvas, state, width, height, recycleLoaded = false) { cell, _ -> bitmaps[sourceKey(cell)] }
        } finally { canvas.restoreToCount(save) }
    }

    private fun draw(canvas: Canvas, state: CollageState, outW: Float, outH: Float,
        recycleLoaded: Boolean, load: (CollageCell, Int) -> Bitmap?) {
        val scaleFactor = max(outW, outH) / 380f
        val marginPx = state.outerMarginDp * scaleFactor
        val radiusPx = state.borderRadiusDp * scaleFactor
        canvas.drawColor(state.backgroundArgb.toInt())
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val placeholderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(42, 42, 52) }
        slotRects(state, outW, outH).forEachIndexed { idx, rect ->
            val path = Path().apply {
                addRoundRect(rect, radiusPx, radiusPx, Path.Direction.CW)
            }
            if (state.shadowEnabled) {
                val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(95, 0, 0, 0)
                }
                val shifted = RectF(rect.left, rect.top + 3f * scaleFactor, rect.right, rect.bottom + 5f * scaleFactor)
                canvas.drawRoundRect(shifted, radiusPx, radiusPx, shadowPaint)
            }

            canvas.save()
            canvas.clipPath(path)
            canvas.drawRect(rect, placeholderPaint)

            val cell: CollageCell? = state.cells.firstOrNull { it.slotIndex == idx }
            if (cell != null && (cell.sourceUri.isNotBlank() || !cell.sampleDrawableName.isNullOrBlank())) {
                val edge = (max(rect.width(), rect.height()) * cell.zoom.coerceAtLeast(1f)).roundToInt().coerceIn(512, 3200)
                val bmp = load(cell, edge)
                if (bmp != null) {
                    val bw = bmp.width.toFloat()
                    val bh = bmp.height.toFloat()
                    val coverScale = max(rect.width() / bw, rect.height() / bh) * cell.zoom.coerceIn(0.6f, 4f)
                    val matrix = Matrix().apply {
                        postTranslate(-bw / 2f, -bh / 2f)
                        postScale(coverScale, coverScale)
                        postRotate(cell.rotationDeg)
                        postTranslate(rect.centerX() + cell.panX * rect.width(), rect.centerY() + cell.panY * rect.height())
                    }
                    canvas.drawBitmap(bmp, matrix, cellPaint)
                    if (recycleLoaded) bmp.recycle()
                }
            }
            canvas.restore()
        }

        if (state.captionText.isNotBlank()) {
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = state.captionColorArgb.toInt()
                textAlign = Paint.Align.CENTER
                textSize = 20f * scaleFactor
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            canvas.drawText(state.captionText.trim(), outW / 2f, outH - marginPx - 14f * scaleFactor, textPaint)
        }
    }

    fun exportCollage(context: Context, state: CollageState, asPng: Boolean = false): File {
        val bmp = renderCollage(context, state, longEdgePx = 2400)
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val ext = if (asPng) "png" else "jpg"
        val file = File(dir, "kroma_collage_${System.currentTimeMillis()}.$ext")
        try {
            FileOutputStream(file).use { fos ->
                check(bmp.compress(if (asPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 94, fos)) { "Could not encode collage" }
            }
            return file
        } catch (e: Exception) {
            file.delete()
            throw e
        } finally { bmp.recycle() }
    }
}
