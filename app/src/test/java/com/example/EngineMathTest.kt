package com.example

import com.example.engine.HistoryManager
import com.example.engine.PhotoRenderEngine
import com.example.model.CurvePoint
import com.example.model.StudioPresets
import com.example.model.formatTimecode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineMathTest {

    @Test
    fun historyManager_undoRedoAndBranching() {
        val h = HistoryManager(0, maxDepth = 3)
        assertFalse(h.canUndo)
        h.push(1, "Step 1")
        h.push(2, "Step 2")
        h.push(3, "Step 3")
        h.push(4, "Step 4") // exceeds depth 3 -> drops 0
        assertEquals(3, h.undoCount)
        assertEquals(3, h.undo())
        assertEquals(2, h.undo())
        assertTrue(h.canRedo)
        // Branch discards redo stack
        h.push(99, "Branch")
        assertFalse(h.canRedo)
        assertNull(h.redo())
        assertEquals(99, h.current)
    }

    @Test
    fun curveLut_identityPreservesValues() {
        val identity = listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.5f), CurvePoint(1f, 1f))
        val lut = PhotoRenderEngine.buildCurveLut(identity)
        assertEquals(256, lut.size)
        assertEquals(0, lut[0])
        assertTrue(lut[128] in 126..130)
        assertEquals(255, lut[255])
    }

    @Test
    fun presetsAndTimecode_integrity() {
        assertTrue(StudioPresets.looks.size >= 10)
        assertTrue(StudioPresets.socialPresets.size >= 8)
        assertEquals("00:01:15", formatTimecode(1500L, fps = 30))
        assertEquals("01:02:03:00", formatTimecode(3_723_000L, fps = 30))
    }
}
