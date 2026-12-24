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
        val scaleFactor = longEdgePx / 380f
        val marginPx = state.outerMarginDp * scaleFactor
        val gapPx = state.spacingDp * scaleFactor
        val radiusPx = state.borderRadiusDp * scaleFactor

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(state.backgroundArgb.toInt())

        val innerLeft = marginPx
        val innerTop = marginPx
        val innerW = (outW - marginPx * 2f).coerceAtLeast(100f)
        val innerH = (outH - marginPx * 2f - if (state.captionText.isNotBlank()) 48f * scaleFactor else 0f).coerceAtLeast(100f)

        val template = CollageTemplates.find(state.templateId)
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val placeholderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(42, 42, 52) }

        template.slots.forEachIndexed { idx, slot ->
            val halfGap = gapPx * 0.5f
            val l = innerLeft + slot.left * innerW + if (slot.left > 0.01f) halfGap else 0f
            val t = innerTop + slot.top * innerH + if (slot.top > 0.01f) halfGap else 0f
            val r = innerLeft + slot.right * innerW - if (slot.right < 0.99f) halfGap else 0f
            val b = innerTop + slot.bottom * innerH - if (slot.bottom < 0.99f) halfGap else 0f
            val rect = RectF(l, t, max(l + 20f, r), max(t + 20f, b))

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
                val bmp = MediaExportManager.loadWorkingBitmap(
                    context, cell.sourceUri, cell.sampleDrawableName,
                    maxEdge = max(rect.width(), rect.height()).roundToInt().coerceIn(512, 1600)
                )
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
                    bmp.recycle()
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
        return out
    }

    fun exportCollage(context: Context, state: CollageState, asPng: Boolean = false): File {
        val bmp = renderCollage(context, state, longEdgePx = 2400)
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val ext = if (asPng) "png" else "jpg"
        val file = File(dir, "kroma_collage_${System.currentTimeMillis()}.$ext")
        FileOutputStream(file).use { fos ->
            bmp.compress(if (asPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 94, fos)
        }
        bmp.recycle()
        return file
    }
}
