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
}
