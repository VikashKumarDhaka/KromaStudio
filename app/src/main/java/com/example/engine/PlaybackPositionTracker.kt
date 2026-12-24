package com.example.engine

import com.example.model.MediaTrackItem
import kotlin.math.abs
import kotlin.random.Random

/** Tracks player-reported positions separately from requested targets. Main player looper only. */
internal class PlaybackPositionTracker {
    internal enum class Phase { REQUEST, RETRY_EXACT, RESTORE }
    internal enum class Decision { IGNORE, UPDATED, SETTLED, RETRY_EXACT, RESTORE, FAILED }
    internal data class Pending(val targetMs: Long, val startedAtMs: Long, val phase: Phase)

    var mediaKey: String? = null
        private set
    var confirmedMs: Long = 0L
        private set
    var hasObserved: Boolean = false
        private set
    var pending: Pending? = null
        private set
    var blocked: Boolean = false
        private set

    fun bind(key: String, savedPositionMs: Long, nowMs: Long) {
        mediaKey = key
        confirmedMs = savedPositionMs.coerceAtLeast(0L)
        hasObserved = false
        blocked = false
        pending = if (confirmedMs > 0L) Pending(confirmedMs, nowMs, Phase.REQUEST) else null
    }

    fun clear() {
        mediaKey = null
        confirmedMs = 0L
        hasObserved = false
        pending = null
        blocked = false
    }

    fun request(targetMs: Long, nowMs: Long) {
        if (mediaKey == null) return
        pending = Pending(targetMs.coerceAtLeast(0L), nowMs, Phase.REQUEST)
        blocked = false
    }

    fun acceptAvailableStart(actualMs: Long) {
        confirmedMs = actualMs.coerceAtLeast(0L)
        hasObserved = true
        pending = null
        blocked = false
    }

    fun fail() {
        pending = null
        blocked = true
    }

    fun observe(key: String?, ready: Boolean, actualMs: Long, nowMs: Long): Decision {
        // Ignore buffering/idle positions and callbacks for the previous item.
        if (mediaKey == null || key != mediaKey || !ready || actualMs < 0L || blocked) return Decision.IGNORE
        val seek = pending
        if (seek == null) {
            confirmedMs = actualMs
            hasObserved = true
            return Decision.UPDATED
        }
        val elapsed = (nowMs - seek.startedAtMs).coerceAtLeast(0L)
        // seekTo can immediately expose a provisional position. Wait for a later READY sample.
        if (elapsed < 200L) return Decision.IGNORE
        val unexpectedZero = seek.targetMs > 1500L && actualMs <= 250L
        if (!unexpectedZero && abs(actualMs - seek.targetMs) <= 750L) {
            confirmedMs = actualMs
            hasObserved = true
            pending = null
            return Decision.SETTLED
        }
        if (elapsed < 1500L) return Decision.IGNORE
        return when (seek.phase) {
            Phase.REQUEST -> {
                pending = seek.copy(startedAtMs = nowMs, phase = Phase.RETRY_EXACT)
                Decision.RETRY_EXACT
            }
            Phase.RETRY_EXACT -> {
                pending = Pending(confirmedMs, nowMs, Phase.RESTORE)
                Decision.RESTORE
            }
            Phase.RESTORE -> {
                fail()
                Decision.FAILED
            }
        }
    }
}

/** The UI queue is authoritative; ExoPlayer is fed one item at a time. */
internal object PlaybackQueuePolicy {
    fun savePosition(queue: List<MediaTrackItem>, uri: String, positionMs: Long): List<MediaTrackItem> =
        queue.map { if (it.uri == uri) it.copy(lastPositionMs = positionMs.coerceAtLeast(0L)) else it }

    fun shuffleOrder(queue: List<MediaTrackItem>, currentUri: String?, random: Random = Random.Default): List<String> {
        val uris = queue.map { it.uri }.distinct()
        return listOfNotNull(currentUri?.takeIf { it in uris }) + uris.filterNot { it == currentUri }.shuffled(random)
    }

    fun reconcileOrder(queue: List<MediaTrackItem>, previousOrder: List<String>, random: Random = Random.Default): List<String> {
        val uris = queue.map { it.uri }.distinct()
        val retained = previousOrder.filter { it in uris }.distinct()
        return retained + uris.filterNot { it in retained }.shuffled(random)
    }

    fun adjacentIndex(
        queue: List<MediaTrackItem>, currentIndex: Int, forward: Boolean,
        wrap: Boolean, shuffleOrder: List<String>? = null
    ): Int? {
        val current = queue.getOrNull(currentIndex) ?: return null
        val order = shuffleOrder ?: queue.map { it.uri }
        val cursor = order.indexOf(current.uri)
        if (cursor < 0 || order.isEmpty()) return null
        val next = cursor + if (forward) 1 else -1
        val uri = when {
            next in order.indices -> order[next]
            wrap -> order[if (forward) 0 else order.lastIndex]
            else -> return null
        }
        return queue.indexOfFirst { it.uri == uri }.takeIf { it >= 0 }
    }
}
