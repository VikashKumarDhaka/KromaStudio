package com.example

import com.example.engine.PlaybackPositionTracker
import com.example.engine.PlaybackPositionTracker.Decision
import com.example.engine.PlaybackPositionTracker.Phase
import com.example.engine.PlaybackQueuePolicy
import com.example.model.MediaTrackItem
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class PlaybackReliabilityTest {

    @Test
    fun pendingSeekNeverOverwritesConfirmedPosition() {
        val state = PlaybackPositionTracker()
        state.bind("a", 0, 0)
        assertEquals(Decision.UPDATED, state.observe("a", true, 20_000, 100))
        state.request(30_000, 200)
        assertEquals(20_000L, state.confirmedMs)
        assertEquals(Decision.IGNORE, state.observe("a", true, 30_000, 201))
        assertEquals(Decision.IGNORE, state.observe("a", false, 0, 800))
        assertEquals(20_000L, state.confirmedMs)
        assertEquals(Decision.SETTLED, state.observe("a", true, 30_000, 1000))
        assertEquals(30_000L, state.confirmedMs)
        assertNull(state.pending)
    }

    @Test
    fun unexpectedZeroRetriesThenRestoresWithoutCorruptingResume() {
        val state = PlaybackPositionTracker()
        state.bind("a", 0, 0)
        state.observe("a", true, 20_000, 100)
        state.request(30_000, 200)
        assertEquals(Decision.RETRY_EXACT, state.observe("a", true, 0, 1800))
        assertEquals(Phase.RETRY_EXACT, state.pending?.phase)
        assertEquals(20_000L, state.confirmedMs)
        assertEquals(Decision.RESTORE, state.observe("a", true, 0, 3400))
        assertEquals(20_000L, state.pending?.targetMs)
        assertEquals(Phase.RESTORE, state.pending?.phase)
        assertEquals(Decision.SETTLED, state.observe("a", true, 20_000, 3700))
        assertEquals(20_000L, state.confirmedMs)
    }

    @Test
    fun failureIsBoundedAndLateReadsCannotResetResume() {
        val state = PlaybackPositionTracker()
        state.bind("a", 40_000, 0)
        state.observe("a", true, 40_000, 250)
        state.request(50_000, 300)
        assertEquals(Decision.RETRY_EXACT, state.observe("a", true, 0, 1900))
        assertEquals(Decision.RESTORE, state.observe("a", true, 0, 3500))
        assertEquals(Decision.FAILED, state.observe("a", true, 0, 5100))
        assertTrue(state.blocked)
        assertEquals(Decision.IGNORE, state.observe("a", true, 0, 5500))
        assertEquals(40_000L, state.confirmedMs)
        state.request(0, 6000)
        assertEquals(Decision.SETTLED, state.observe("a", true, 0, 6300))
        assertFalse(state.blocked)
        assertEquals(0L, state.confirmedMs)
    }

    @Test
    fun rapidSeeksSupersedeOlderTargetsAndZeroIsValid() {
        val state = PlaybackPositionTracker()
        state.bind("a", 0, 0)
        state.observe("a", true, 10_000, 100)
        state.request(20_000, 200)
        state.request(30_000, 300)
        assertEquals(Decision.IGNORE, state.observe("a", true, 20_000, 600))
        assertEquals(10_000L, state.confirmedMs)
        assertEquals(Decision.SETTLED, state.observe("a", true, 30_000, 700))
        state.request(0, 800)
        assertEquals(Decision.SETTLED, state.observe("a", true, 0, 1100))
        assertEquals(0L, state.confirmedMs)
    }

    @Test
    fun oldItemAndBufferingSamplesCannotCorruptNewItem() {
        val state = PlaybackPositionTracker()
        state.bind("a", 0, 0)
        state.observe("a", true, 44_000, 100)
        state.request(55_000, 200)
        state.bind("b", 8_000, 300)
        assertFalse(state.hasObserved)
        assertEquals(Decision.IGNORE, state.observe("a", true, 55_000, 1000))
        assertEquals(Decision.IGNORE, state.observe("b", false, 0, 1100))
        assertEquals(8_000L, state.confirmedMs)
        assertEquals(Decision.SETTLED, state.observe("b", true, 8_000, 1200))
        assertTrue(state.hasObserved)
    }

    @Test
    fun nonSeekableInitialResumeCanAcceptAvailablePosition() {
        val state = PlaybackPositionTracker()
        state.bind("live", 20_000, 0)
        state.acceptAvailableStart(0)
        assertEquals(0L, state.confirmedMs)
        assertTrue(state.hasObserved)
        assertNull(state.pending)
    }

    @Test
    fun queueResumeIsStoredByOutgoingUriIncludingIntentionalZero() {
        val a = MediaTrackItem("1", "A", uri = "a", lastPositionMs = 100)
        val b = MediaTrackItem("2", "B", uri = "b", lastPositionMs = 200)
        val saved = PlaybackQueuePolicy.savePosition(listOf(a, b), "a", 25_000)
        assertEquals(25_000L, saved[0].lastPositionMs)
        assertEquals(200L, saved[1].lastPositionMs)
        val reset = PlaybackQueuePolicy.savePosition(saved, "a", 0)
        assertEquals(0L, reset[0].lastPositionMs)
        assertEquals(200L, reset[1].lastPositionMs)
    }

    @Test
    fun repeatOffStopsAtBoundaryAndRepeatAllWraps() {
        val q = listOf(MediaTrackItem("1", "A", uri = "a"), MediaTrackItem("2", "B", uri = "b"))
        assertEquals(1, PlaybackQueuePolicy.adjacentIndex(q, 0, true, false))
        assertNull(PlaybackQueuePolicy.adjacentIndex(q, 1, true, false))
        assertEquals(0, PlaybackQueuePolicy.adjacentIndex(q, 1, true, true))
        assertNull(PlaybackQueuePolicy.adjacentIndex(q, 0, false, false))
        assertEquals(1, PlaybackQueuePolicy.adjacentIndex(q, 0, false, true))
    }

    @Test
    fun shuffleVisitsEachItemOnceBeforeWrappingAndReconcilesQueueEdits() {
        val q = (1..5).map { MediaTrackItem(it.toString(), "Track $it", uri = "uri$it") }
        val order = PlaybackQueuePolicy.shuffleOrder(q, q[1].uri, Random(42))
        assertEquals(5, order.distinct().size)
        assertEquals(q[1].uri, order.first())
        var idx = 1
        val visited = mutableListOf(q[idx].uri)
        repeat(4) {
            idx = checkNotNull(PlaybackQueuePolicy.adjacentIndex(q, idx, true, false, order))
            visited += q[idx].uri
        }
        assertEquals(order, visited)
        assertNull(PlaybackQueuePolicy.adjacentIndex(q, idx, true, false, order))
        assertEquals(1, PlaybackQueuePolicy.adjacentIndex(q, idx, true, true, order))
        val updated = q.drop(1) + MediaTrackItem("6", "Track 6", uri = "uri6")
        val reconciled = PlaybackQueuePolicy.reconcileOrder(updated, order, Random(42))
        assertEquals(updated.map { it.uri }.toSet(), reconciled.toSet())
        assertEquals(5, reconciled.size)
    }
}
