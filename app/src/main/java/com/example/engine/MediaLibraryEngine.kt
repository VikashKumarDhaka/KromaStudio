package com.example.engine

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import com.example.model.MediaTrackItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class MediaLibrarySort(val label: String) {
    NAME("Name"),
    DATE("Newest"),
    DURATION("Duration"),
    SIZE("Size")
}

data class LibraryFolder(
    val treeUri: String,
    val label: String,
    val includeSubfolders: Boolean = true,
    val itemCount: Int = 0,
    val lastScannedMs: Long = 0L
)

data class MediaLibraryState(
    val folders: List<LibraryFolder> = emptyList(),
    val items: List<MediaTrackItem> = emptyList(),
    val recentUris: List<String> = emptyList(),
    val isScanning: Boolean = false,
    val sort: MediaLibrarySort = MediaLibrarySort.NAME,
    val statusMessage: String? = null
)

/**
 * Play-Policy-compliant Media Library & Folder Scanner.
 * Uses Android Storage Access Framework (`OpenDocumentTree` + `DocumentsContract`) with
 * persistable read permissions—zero broad storage permissions required.
 */
object MediaLibraryEngine {
    private const val MAX_SCAN_DEPTH = 4
    private const val MAX_ITEMS_PER_FOLDER = 250

    private val _state = MutableStateFlow(MediaLibraryState())
    val state: StateFlow<MediaLibraryState> = _state.asStateFlow()

    @Volatile
    private var loaded = false

    private fun storeFile(context: Context): File =
        File(context.applicationContext.filesDir, "media_library.json")

    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val file = storeFile(context)
        if (!file.exists()) return
        try {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val foldersArr = root.optJSONArray("folders") ?: JSONArray()
            val folders = buildList {
                for (i in 0 until foldersArr.length()) {
                    val o = foldersArr.getJSONObject(i)
                    add(
                        LibraryFolder(
                            treeUri = o.getString("uri"),
                            label = o.optString("label", "Folder"),
                            includeSubfolders = o.optBoolean("sub", true),
                            itemCount = o.optInt("count", 0),
                            lastScannedMs = o.optLong("scanned", 0L)
                        )
                    )
                }
            }
            val itemsArr = root.optJSONArray("items") ?: JSONArray()
            val items = buildList {
                for (i in 0 until itemsArr.length()) {
                    val o = itemsArr.getJSONObject(i)
                    add(
                        MediaTrackItem(
                            id = o.optString("id", UUID.randomUUID().toString().take(8)),
                            title = o.optString("title", "Media"),
                            artist = o.optString("artist", "Device"),
                            uri = o.getString("uri"),
                            isVideo = o.optBoolean("video", false),
                            durationMs = o.optLong("dur", 0L),
                            isFavorite = o.optBoolean("fav", false),
                            lastPositionMs = o.optLong("pos", 0L),
                            folderLabel = o.optString("folder", "Library"),
                            sizeBytes = o.optLong("size", 0L),
                            dateAddedMs = o.optLong("date", 0L),
                            mimeType = o.optString("mime", "")
                        )
                    )
                }
            }
            val recentArr = root.optJSONArray("recent") ?: JSONArray()
            val recents = buildList {
                for (i in 0 until recentArr.length()) add(recentArr.getString(i))
            }
            _state.value = MediaLibraryState(folders = folders, items = items, recentUris = recents)
        } catch (t: Throwable) {
            DiagnosticLogger.warn("Library", "loadStore", "Failed to load saved media library: ${t.message}")
        }
    }

    private fun persist(context: Context) {
        val st = _state.value
        try {
            val root = JSONObject()
            val foldersArr = JSONArray()
            st.folders.forEach { f ->
                foldersArr.put(JSONObject().apply {
                    put("uri", f.treeUri)
                    put("label", f.label)
                    put("sub", f.includeSubfolders)
                    put("count", f.itemCount)
                    put("scanned", f.lastScannedMs)
                })
            }
            val itemsArr = JSONArray()
            st.items.forEach { it ->
                itemsArr.put(JSONObject().apply {
                    put("id", it.id)
                    put("title", it.title)
                    put("artist", it.artist)
                    put("uri", it.uri)
                    put("video", it.isVideo)
                    put("dur", it.durationMs)
                    put("fav", it.isFavorite)
                    put("pos", it.lastPositionMs)
                    put("folder", it.folderLabel)
                    put("size", it.sizeBytes)
                    put("date", it.dateAddedMs)
                    put("mime", it.mimeType)
                })
            }
            val recentArr = JSONArray()
            st.recentUris.take(40).forEach { recentArr.put(it) }
            root.put("folders", foldersArr)
            root.put("items", itemsArr)
            root.put("recent", recentArr)
            storeFile(context).writeText(root.toString(), Charsets.UTF_8)
        } catch (t: Throwable) {
            DiagnosticLogger.warn("Library", "persist", "Failed to save library state: ${t.message}")
        }
    }

    suspend fun addAndScanFolder(context: Context, treeUri: Uri, includeSubfolders: Boolean = true) = withContext(Dispatchers.IO) {
        ensureLoaded(context)
        try {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (t: Throwable) {
            DiagnosticLogger.warn("Library", "persistPerm", "Could not persist folder permission: ${t.message}")
        }

        val label = treeUri.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/')?.ifBlank { "Folder" } ?: "Folder"
        val existingFolders = _state.value.folders.filterNot { it.treeUri == treeUri.toString() }
        val newFolder = LibraryFolder(treeUri.toString(), label, includeSubfolders, 0, System.currentTimeMillis())
        _state.update { it.copy(folders = existingFolders + newFolder, isScanning = true, statusMessage = "Scanning $label…") }

        val scanned = scanTreeUri(context, treeUri, label, includeSubfolders)
        val merged = mergePreservingMetadata(_state.value.items, scanned, label)
        _state.update { st ->
            st.copy(
                folders = st.folders.map { if (it.treeUri == treeUri.toString()) it.copy(itemCount = scanned.size, lastScannedMs = System.currentTimeMillis()) else it },
                items = merged,
                isScanning = false,
                statusMessage = "Indexed ${scanned.size} items from $label"
            )
        }
        persist(context)
        DiagnosticLogger.info("Library", "scanFolder", "Indexed ${scanned.size} media items from '$label'")
    }

    suspend fun rescanAllFolders(context: Context) = withContext(Dispatchers.IO) {
        ensureLoaded(context)
        val folders = _state.value.folders
        if (folders.isEmpty()) return@withContext
        _state.update { it.copy(isScanning = true) }
        val allNew = mutableListOf<MediaTrackItem>()
        val updatedFolders = folders.map { folder ->
            val found = scanTreeUri(context, Uri.parse(folder.treeUri), folder.label, folder.includeSubfolders)
            allNew.addAll(found)
            folder.copy(itemCount = found.size, lastScannedMs = System.currentTimeMillis())
        }
        val merged = mergePreservingMetadata(_state.value.items, allNew, replaceFolder = null)
        _state.update {
            it.copy(
                folders = updatedFolders,
                items = merged,
                isScanning = false,
                statusMessage = "Rescanned ${updatedFolders.size} folder(s) · ${merged.size} items"
            )
        }
        persist(context)
    }

    fun removeFolder(context: Context, treeUri: String) {
        val folder = _state.value.folders.firstOrNull { it.treeUri == treeUri } ?: return
        _state.update { st ->
            st.copy(
                folders = st.folders.filterNot { it.treeUri == treeUri },
                items = st.items.filterNot { it.folderLabel == folder.label }
            )
        }
        persist(context)
    }

    fun registerExternalItem(context: Context, item: MediaTrackItem) {
        ensureLoaded(context)
        _state.update { st ->
            val existing = st.items.firstOrNull { it.uri == item.uri }
            val nextItems = if (existing == null) listOf(item) + st.items else st.items
            val nextRecent = (listOf(item.uri) + st.recentUris.filterNot { it == item.uri }).take(40)
            st.copy(items = nextItems, recentUris = nextRecent)
        }
        persist(context)
    }

    fun recordPlaybackPosition(context: Context, track: MediaTrackItem, positionMs: Long) {
        ensureLoaded(context)
        _state.update { st ->
            val has = st.items.any { it.uri == track.uri }
            val nextItems = if (has) {
                st.items.map { if (it.uri == track.uri) it.copy(lastPositionMs = positionMs) else it }
            } else {
                listOf(track.copy(lastPositionMs = positionMs)) + st.items
            }
            val nextRecent = (listOf(track.uri) + st.recentUris.filterNot { it == track.uri }).take(40)
            st.copy(items = nextItems, recentUris = nextRecent)
        }
        persist(context)
    }

    fun toggleFavorite(context: Context, uri: String) {
        _state.update { st ->
            st.copy(items = st.items.map { if (it.uri == uri) it.copy(isFavorite = !it.isFavorite) else it })
        }
        persist(context)
    }

    fun setSort(sort: MediaLibrarySort) {
        _state.update { it.copy(sort = sort) }
    }

    fun sortItems(items: List<MediaTrackItem>, sort: MediaLibrarySort): List<MediaTrackItem> = when (sort) {
        MediaLibrarySort.NAME -> items.sortedBy { it.title.lowercase() }
        MediaLibrarySort.DATE -> items.sortedByDescending { it.dateAddedMs }
        MediaLibrarySort.DURATION -> items.sortedByDescending { it.durationMs }
        MediaLibrarySort.SIZE -> items.sortedByDescending { it.sizeBytes }
    }

    private fun mergePreservingMetadata(
        existing: List<MediaTrackItem>,
        incoming: List<MediaTrackItem>,
        replaceFolder: String?
    ): List<MediaTrackItem> {
        val byUri = existing.associateBy { it.uri }
        val kept = if (replaceFolder != null) existing.filterNot { it.folderLabel == replaceFolder } else emptyList()
        val incomingUris = incoming.map { it.uri }.toSet()
        val preserved = if (replaceFolder == null) existing.filter { it.uri !in incomingUris && it.folderLabel == "External" } else kept
        val enriched = incoming.map { item ->
            val old = byUri[item.uri]
            if (old != null) {
                item.copy(
                    isFavorite = old.isFavorite,
                    lastPositionMs = old.lastPositionMs,
                    bookmarksMs = old.bookmarksMs,
                    durationMs = if (item.durationMs > 0L) item.durationMs else old.durationMs
                )
            } else item
        }
        return (preserved + enriched).distinctBy { it.uri }
    }

    private fun scanTreeUri(context: Context, treeUri: Uri, folderLabel: String, includeSubfolders: Boolean): List<MediaTrackItem> {
        val results = mutableListOf<MediaTrackItem>()
        try {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            scanDirectory(context, treeUri, rootDocId, folderLabel, includeSubfolders, depth = 0, results = results)
        } catch (t: Throwable) {
            DiagnosticLogger.error("Library", "scanTreeError", "Failed reading folder '$folderLabel': ${t.message}", throwable = t)
        }
        return results
    }

    private fun scanDirectory(
        context: Context,
        treeUri: Uri,
        parentDocId: String,
        folderLabel: String,
        includeSubfolders: Boolean,
        depth: Int,
        results: MutableList<MediaTrackItem>
    ) {
        if (depth > MAX_SCAN_DEPTH || results.size >= MAX_ITEMS_PER_FOLDER) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            while (cursor.moveToNext() && results.size < MAX_ITEMS_PER_FOLDER) {
                val docId = cursor.getString(0) ?: continue
                val name = cursor.getString(1) ?: "Untitled"
                val mime = cursor.getString(2) ?: ""
                val size = cursor.getLong(3)
                val modified = cursor.getLong(4)

                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    if (includeSubfolders) {
                        scanDirectory(context, treeUri, docId, folderLabel, true, depth + 1, results)
                    }
                } else if (mime.startsWith("video/") || mime.startsWith("audio/") || mime.startsWith("image/")) {
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    val isVideo = mime.startsWith("video/")
                    val durationMs = if ((isVideo || mime.startsWith("audio/")) && results.size < 40) {
                        probeDurationSafe(context, docUri)
                    } else 0L
                    results.add(
                        MediaTrackItem(
                            id = "lib_${docId.hashCode().toUInt().toString(16)}",
                            title = name.substringBeforeLast('.'),
                            artist = folderLabel,
                            uri = docUri.toString(),
                            isVideo = isVideo,
                            durationMs = durationMs,
                            folderLabel = folderLabel,
                            sizeBytes = size,
                            dateAddedMs = modified,
                            mimeType = mime
                        )
                    )
                }
            }
        }
    }

    private fun probeDurationSafe(context: Context, uri: Uri): Long {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, uri)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            try { r.release() } catch (_: Throwable) {}
        }
    }
}
