package com.example.engine

import com.example.model.MediaTrackItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryIndexPolicyTest {
    private fun media(uri: String, source: String, video: Boolean = true) =
        MediaTrackItem(uri, uri, uri = uri, isVideo = video, folderLabel = "Same name",
            librarySource = source, mimeType = if (video) "video/mp4" else "audio/mpeg")

    @Test fun replacingFolderDoesNotAffectAnotherWithSameLabelOrExternalHistory() {
        val a = media("a", "folder1").copy(isFavorite = true, lastPositionMs = 4200L, bookmarksMs = listOf(200L))
        val b = media("b", "folder2")
        val external = media("shared", "")
        val stale = media("old", "folder1")
        val result = LibraryIndexPolicy.replaceSource(listOf(a, b, external, stale), listOf(media("a", "folder1"), media("a", "folder1")), "folder1")
        assertEquals(listOf("b", "shared", "a"), result.map { it.uri })
        assertTrue(result.last().isFavorite)
        assertEquals(4200L, result.last().lastPositionMs)
        assertEquals(listOf(200L), result.last().bookmarksMs)
    }

    @Test fun traversalHandlesDeepAndCyclicFolderGraphsWithoutTruncation() {
        val visited = mutableListOf<String>()
        LibraryIndexPolicy.walk("0", true, visit = {
            visited += it
            val n = it.toInt()
            if (n < 1000) listOf((n + 1).toString(), "0") else listOf("0")
        })
        assertEquals(1001, visited.size)
        assertEquals(1001, visited.toSet().size)
    }

    @Test fun nonRecursiveTraversalOnlyVisitsRoot() {
        val visited = mutableListOf<String>()
        LibraryIndexPolicy.walk("root", false, visit = { visited += it; listOf("child") })
        assertEquals(listOf("root"), visited)
    }

    @Test fun playbackQueueExcludesPhotosAndRespectsSelectedMediaType() {
        val video = media("v", "folder")
        val audio = media("a", "folder", false)
        val photo = media("p", "folder", false).copy(mimeType = "image/jpeg")
        assertEquals(listOf(video), LibraryIndexPolicy.playbackQueue(listOf(video, audio, photo), true))
        assertEquals(listOf(audio), LibraryIndexPolicy.playbackQueue(listOf(video, audio, photo), false))
    }
}
