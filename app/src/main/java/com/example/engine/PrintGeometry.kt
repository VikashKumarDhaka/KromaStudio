package com.example.engine

import com.example.model.PrintCatalog
import com.example.model.PrintFitMode
import com.example.model.PrintStudioState
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

internal object PrintGeometry {
    data class Size(val width: Float, val height: Float)
    data class Layout(
        val paper: Size, val frame: Size, val mat: Float,
        val cols: Int, val count: Int, val startX: Float, val startY: Float
    ) {
        val innerWidth: Float get() = frame.width - mat * 2f
        val innerHeight: Float get() = frame.height - mat * 2f
        val fits: Boolean get() = count > 0 && innerWidth > 0f && innerHeight > 0f
    }

    fun paperSize(state: PrintStudioState): Size {
        val paper = PrintCatalog.find(state.paperId)
        return oriented(paper.widthMm, paper.heightMm, state.landscape)
    }

    private fun oriented(w: Float, h: Float, landscape: Boolean): Size =
        if (landscape) Size(max(w, h), min(w, h)) else Size(min(w, h), max(w, h))

    const val GAP_MM = 4f

    fun layout(state: PrintStudioState): Layout {
        val paper = paperSize(state)
        val preset = PrintCatalog.find(state.frameId)
        val frame = oriented(preset.widthMm, preset.heightMm, state.landscape)
        val cols = floor((paper.width + GAP_MM) / (frame.width + GAP_MM)).toInt()
        val rows = floor((paper.height + GAP_MM) / (frame.height + GAP_MM)).toInt()
        val capacity = cols * rows
        val count = if (capacity > 0) state.copiesPerSheet.coerceIn(1, capacity) else 0
        val mat = if (state.fitMode == PrintFitMode.BORDERLESS) 0f else state.mattingMm.coerceAtLeast(0f)
        if (count == 0) return Layout(paper, frame, mat, 0, 0, 0f, 0f)
        val usedCols = min(cols, count)
        val usedRows = ceil(count.toFloat() / cols).toInt()
        return Layout(paper, frame, mat, cols, count,
            (paper.width - usedCols * frame.width - (usedCols - 1) * GAP_MM) / 2f,
            (paper.height - usedRows * frame.height - (usedRows - 1) * GAP_MM) / 2f)
    }

    fun tiled(state: PrintStudioState): Boolean = state.tiledCols > 1 || state.tiledRows > 1

    fun pageCount(state: PrintStudioState): Int =
        state.tiledCols.coerceIn(1, 4) * state.tiledRows.coerceIn(1, 4)

    data class Poster(val contentWidth: Float, val contentHeight: Float, val margin: Float,
        val imageWidth: Float, val imageHeight: Float, val imageLeft: Float, val imageTop: Float) {
        fun origin(pageIndex: Int, columns: Int): Pair<Float, Float> =
            (pageIndex % columns * contentWidth) to (pageIndex / columns * contentHeight)
    }

    /** One fit/crop calculation for the assembled poster, then clip each page to its tile. */
    fun poster(state: PrintStudioState, sourceWidth: Int, sourceHeight: Int): Poster {
        val paper = paperSize(state)
        val margin = if (state.fitMode == PrintFitMode.BORDERLESS) 0f else
            state.bleedMm.coerceIn(0f, min(paper.width, paper.height) / 4f)
        val w = paper.width - margin * 2f
        val h = paper.height - margin * 2f
        val totalW = w * state.tiledCols.coerceIn(1, 4)
        val totalH = h * state.tiledRows.coerceIn(1, 4)
        val sx = totalW / sourceWidth.coerceAtLeast(1)
        val sy = totalH / sourceHeight.coerceAtLeast(1)
        val factor = if (state.fitMode == PrintFitMode.FIT) min(sx, sy) else max(sx, sy)
        val iw = if (state.fitMode == PrintFitMode.STRETCH) totalW else sourceWidth.coerceAtLeast(1) * factor
        val ih = if (state.fitMode == PrintFitMode.STRETCH) totalH else sourceHeight.coerceAtLeast(1) * factor
        return Poster(w, h, margin, iw, ih, (totalW - iw) / 2f, (totalH - ih) / 2f)
    }

    fun selectedPages(pageCount: Int, ranges: List<IntRange>): List<Int> =
        (0 until pageCount).filter { page -> ranges.any { page in it } }

    // Keep multiple decoded bitmap allocations (EXIF transform, PDF) within a
    // conservative fraction of the process heap; never promise an arbitrary PPI.
    fun exportEdge(heapBytes: Long): Int =
        kotlin.math.sqrt(heapBytes.coerceAtLeast(24L * 1024 * 1024) / 24.0).toInt().coerceIn(1200, 6000)

    /**
     * Pan is stored as a fraction of the physical photo opening, not the entire sheet.
     * Preserve the point under a pinch/rotate gesture, including multi-copy layouts.
     */
    fun transformPhoto(state: PrintStudioState, sheetWidthPx: Float, touchX: Float, touchY: Float,
        panX: Float, panY: Float, zoom: Float, rotation: Float): PrintStudioState {
        val layout = layout(state)
        if (!layout.fits || tiled(state) || sheetWidthPx <= 0f || !zoom.isFinite() || !rotation.isFinite()) return state
        val scale = sheetWidthPx / layout.paper.width
        val tx = touchX / scale
        val ty = touchY / scale
        val cell = (0 until layout.count).minByOrNull { i ->
            val x = layout.startX + (i % layout.cols) * (layout.frame.width + GAP_MM) + layout.frame.width / 2f
            val y = layout.startY + (i / layout.cols) * (layout.frame.height + GAP_MM) + layout.frame.height / 2f
            (tx - x) * (tx - x) + (ty - y) * (ty - y)
        } ?: return state
        val cx = layout.startX + (cell % layout.cols) * (layout.frame.width + GAP_MM) + layout.frame.width / 2f
        val cy = layout.startY + (cell / layout.cols) * (layout.frame.height + GAP_MM) + layout.frame.height / 2f
        val newZoom = (state.photoZoom * zoom).coerceIn(0.5f, 5f)
        val factor = newZoom / state.photoZoom.coerceAtLeast(0.5f)
        val radians = Math.toRadians(rotation.toDouble())
        val c = cos(radians).toFloat()
        val s = sin(radians).toFloat()
        val dx = (cx + state.photoPanX * layout.innerWidth - tx) * factor
        val dy = (cy + state.photoPanY * layout.innerHeight - ty) * factor
        val nextX = tx + dx * c - dy * s + panX / scale
        val nextY = ty + dx * s + dy * c + panY / scale
        val angle = ((state.photoRotationDeg + rotation + 180f) % 360f + 360f) % 360f - 180f
        return state.copy(photoZoom = newZoom, photoPanX = ((nextX - cx) / layout.innerWidth).coerceIn(-0.5f, 0.5f),
            photoPanY = ((nextY - cy) / layout.innerHeight).coerceIn(-0.5f, 0.5f), photoRotationDeg = angle)
    }
}
