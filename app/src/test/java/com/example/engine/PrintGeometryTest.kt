package com.example.engine

import com.example.model.PrintFitMode
import com.example.model.PrintStudioState
import org.junit.Assert.*
import org.junit.Test

class PrintGeometryTest {
    @Test fun oversizeFrameCannotSilentlyShrinkToPaper() {
        val state = PrintStudioState(paperId = "a4", frameId = "16x20")
        val layout = PrintGeometry.layout(state)
        assertFalse(layout.fits)
        assertEquals(0, layout.count)
        assertEquals(406.4f, layout.frame.width, 0.001f)
    }
    @Test fun framePanUsesOpeningDimensionsNotWholeSheet() {
        val state = PrintStudioState(paperId = "a4", frameId = "5x7", mattingMm = 10f)
        val layout = PrintGeometry.layout(state)
        val scale = 2f
        val cx = (layout.startX + layout.frame.width / 2) * scale
        val cy = (layout.startY + layout.frame.height / 2) * scale
        val moved = PrintGeometry.transformPhoto(state, layout.paper.width * scale, cx, cy,
            layout.innerWidth * scale * 0.1f, 0f, 1f, 0f)
        assertEquals(0.1f, moved.photoPanX, 0.001f)
        assertEquals(0f, moved.photoPanY, 0.001f)
        assertEquals(state.paperId, moved.paperId)
        assertEquals(state.frameId, moved.frameId)
    }
    @Test fun borderlessOpeningAndCenterZoomPreservePhysicalSize() {
        val state = PrintStudioState(fitMode = PrintFitMode.BORDERLESS)
        val l = PrintGeometry.layout(state)
        assertEquals(l.frame.width, l.innerWidth, 0.001f)
        val result = PrintGeometry.transformPhoto(state, l.paper.width, l.startX + l.frame.width / 2,
            l.startY + l.frame.height / 2, 0f, 0f, 2f, 0f)
        assertEquals(2f, result.photoZoom, 0.001f)
        assertEquals(0f, result.photoPanX, 0.001f)
        assertEquals(0f, result.photoPanY, 0.001f)
        assertEquals(l, PrintGeometry.layout(result))
    }
    @Test fun posterFitPreservesAspectAndTilesHaveContinuousOrigins() {
        val state = PrintStudioState(paperId = "a4", tiledCols = 2, tiledRows = 2, bleedMm = 3f, fitMode = PrintFitMode.FIT)
        val poster = PrintGeometry.poster(state, 3000, 2000)
        assertEquals(1.5f, poster.imageWidth / poster.imageHeight, 0.001f)
        assertEquals(poster.contentWidth * 2, poster.imageWidth, 0.001f)
        assertEquals(poster.contentWidth to poster.contentHeight, poster.origin(3, 2))
        assertEquals(4, PrintGeometry.pageCount(state))
    }
    @Test fun posterFillCropsAndStretchIsExplicit() {
        val state = PrintStudioState(paperId = "a4", tiledRows = 2, fitMode = PrintFitMode.FILL)
        val fill = PrintGeometry.poster(state, 3000, 2000)
        assertEquals(1.5f, fill.imageWidth / fill.imageHeight, 0.001f)
        assertEquals(fill.contentHeight * 2, fill.imageHeight, 0.001f)
        assertTrue(fill.imageLeft < 0f)
        val stretch = PrintGeometry.poster(state.copy(fitMode = PrintFitMode.STRETCH), 3000, 2000)
        assertEquals(stretch.contentWidth, stretch.imageWidth, 0.001f)
    }
    @Test fun printPageRangesAreBoundedAndDeduplicated() {
        assertEquals(listOf(0, 2, 3), PrintGeometry.selectedPages(4, listOf(0..0, 2..8, 3..3)))
        assertEquals(listOf(0, 1, 2, 3), PrintGeometry.selectedPages(4, listOf(0..Int.MAX_VALUE)))
        assertTrue(PrintGeometry.exportEdge(64L * 1024 * 1024) < PrintGeometry.exportEdge(512L * 1024 * 1024))
    }
}
