package com.example.engine

import org.junit.Assert.*
import org.junit.Test

class ContinuousHistoryTest {
    @Test fun dragValuesUndoAsOneStepAndRedoToFinalValue() {
        val history = HistoryManager(0)
        history.push(1, "Exposure", "exposure", 100)
        history.push(2, "Exposure", "exposure", 200)
        history.push(3, "Exposure", "exposure", 300)
        assertEquals(1, history.undoCount)
        assertEquals(0, history.undo())
        assertEquals(3, history.redo())
    }
    @Test fun discreteActionsAndSeparateGesturesKeepDistinctUndoBoundaries() {
        val history = HistoryManager(0)
        history.push(1, "Exposure", "exposure", 100)
        history.push(2, "Exposure", "exposure", 600)
        history.push(3, "Add clip", nowMs = 650)
        history.push(4, "Add clip", nowMs = 700)
        assertEquals(4, history.undoCount)
        assertEquals(3, history.undo())
        history.push(10, "Exposure", "exposure", 750)
        assertFalse(history.canRedo)
        assertEquals(3, history.undo())
    }
}
