package com.example.engine

import com.example.model.MediaTrackItem

/** Source identity must never depend on a user-visible folder name. */
internal object LibraryIndexPolicy {
    fun replaceSource(
        existing: List<MediaTrackItem>,
        incoming: List<MediaTrackItem>,
        source: String
    ): List<MediaTrackItem> {
        val old = existing.associateBy { it.uri }
        val refreshed = incoming.distinctBy { it.uri }.map { item ->
            val previous = old[item.uri]
            if (previous == null) item else item.copy(
                isFavorite = previous.isFavorite,
                lastPositionMs = previous.lastPositionMs,
                bookmarksMs = previous.bookmarksMs,
                durationMs = item.durationMs.takeIf { it > 0 } ?: previous.durationMs
            )
        }
        val newUris = refreshed.mapTo(HashSet()) { it.uri }
        return existing.filterNot { it.librarySource == source || it.uri in newUris } + refreshed
    }

    /** Iterative, cycle-safe traversal; no arbitrary depth or item ceiling. */
    fun walk(
        root: String,
        recursive: Boolean,
        visit: (String) -> List<String>,
        checkCancelled: () -> Unit = {}
    ) {
        val pending = ArrayDeque<String>().apply { add(root) }
        val visited = HashSet<String>()
        while (pending.isNotEmpty()) {
            checkCancelled()
            val id = pending.removeFirst()
            if (!visited.add(id)) continue
            val children = visit(id)
            if (recursive) children.forEach { if (it !in visited) pending.addLast(it) }
        }
    }

    /** A queue in a video view must not unexpectedly start audio-only items, or vice versa. */
    fun playbackQueue(items: List<MediaTrackItem>, isVideo: Boolean): List<MediaTrackItem> =
        items.filter { it.isVideo == isVideo && !it.mimeType.startsWith("image/") }
}
