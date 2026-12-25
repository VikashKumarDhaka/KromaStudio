package com.example.engine

import android.content.Context
import android.content.Intent
import android.Manifest
import android.content.ContentUris
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import android.util.AtomicFile
import androidx.core.content.ContextCompat
import android.net.Uri
import android.provider.DocumentsContract
import com.example.model.MediaTrackItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    val statusMessage: String? = null,
    val deviceAccess: String = "Choose media access",
    val hiddenDeviceItems: List<MediaTrackItem> = emptyList()
)

/** SAF folder indexing plus opt-in, scoped MediaStore discovery. */
object MediaLibraryEngine {
    private const val DEVICE_PREFIX = "device:"
    private val scanMutex = Mutex()
    private val writes = Channel<Context>(Channel.CONFLATED)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        ioScope.launch { for (context in writes) persist(context) }
    }

    private val _state = MutableStateFlow(MediaLibraryState())
    val state: StateFlow<MediaLibraryState> = _state.asStateFlow()

    @Volatile
    private var loaded = false

    private fun storeFile(context: Context): File =
        File(context.applicationContext.filesDir, "media_library.json")

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val file = storeFile(context)
        if (!file.exists() && !File(file.path + ".bak").exists()) return
        try {
            val root = JSONObject(AtomicFile(file).readFully().toString(Charsets.UTF_8))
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
                            mimeType = o.optString("mime", ""),
                            librarySource = o.optString("source", "").ifBlank { legacyFolderSource(o.getString("uri"), folders) },
                            bookmarksMs = (o.optJSONArray("bookmarks") ?: JSONArray()).let { arr -> List(arr.length()) { arr.getLong(it) } }
                        )
                    )
                }
            }
            val recentArr = root.optJSONArray("recent") ?: JSONArray()
            val recents = buildList {
                for (i in 0 until recentArr.length()) add(recentArr.getString(i))
            }
            _state.value = MediaLibraryState(
                folders = folders, items = items.filterNot { it.librarySource.startsWith(DEVICE_PREFIX) },
                recentUris = recents, hiddenDeviceItems = items.filter { it.librarySource.startsWith(DEVICE_PREFIX) }
            )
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
            (st.items + st.hiddenDeviceItems).distinctBy { it.uri }.forEach { it ->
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
                    put("source", it.librarySource)
                    put("bookmarks", JSONArray(it.bookmarksMs))
                })
            }
            val recentArr = JSONArray()
            st.recentUris.take(40).forEach { recentArr.put(it) }
            root.put("folders", foldersArr)
            root.put("items", itemsArr)
            root.put("recent", recentArr)
            val atomic = AtomicFile(storeFile(context))
            val output = atomic.startWrite()
            try {
                output.write(root.toString().toByteArray(Charsets.UTF_8))
                atomic.finishWrite(output)
            } catch (e: Exception) {
                atomic.failWrite(output)
                throw e
            }
        } catch (t: Throwable) {
            DiagnosticLogger.warn("Library", "persist", "Failed to save library state: ${t.message}")
        }
    }

    private fun schedulePersist(context: Context) {
        writes.trySend(context.applicationContext)
    }

    private fun legacyFolderSource(uriString: String, folders: List<LibraryFolder>): String {
        val uri = Uri.parse(uriString)
        return runCatching {
            if (!DocumentsContract.isTreeUri(uri)) return@runCatching ""
            folders.firstOrNull { folder ->
                val tree = Uri.parse(folder.treeUri)
                tree.authority == uri.authority &&
                    DocumentsContract.getTreeDocumentId(tree) == DocumentsContract.getTreeDocumentId(uri)
            }?.treeUri.orEmpty()
        }.getOrDefault("")
    }

    private suspend fun scanOperation(context: Context, label: String, work: suspend () -> Unit) =
        withContext(Dispatchers.IO) {
            scanMutex.withLock {
                ensureLoaded(context)
                _state.update { it.copy(isScanning = true, statusMessage = label) }
                try {
                    work()
                } catch (e: CancellationException) {
                    _state.update { it.copy(statusMessage = "Scan cancelled") }
                    throw e
                } catch (e: Exception) {
                    DiagnosticLogger.warn("Library", "scan", "Media scan failed: " + e.javaClass.simpleName)
                    _state.update { it.copy(statusMessage = "Scan failed. Check storage access and retry.") }
                } finally {
                    _state.update { it.copy(isScanning = false) }
                    schedulePersist(context)
                }
            }
        }

    suspend fun addAndScanFolder(context: Context, treeUri: Uri, includeSubfolders: Boolean = true) =
        scanOperation(context, "Scanning folder…") {
            val persisted = runCatching {
                context.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.isSuccess
            val source = treeUri.toString()
            val label = treeUri.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/')?.ifBlank { "Folder" } ?: "Folder"
            // Never replace a previous successful index with an incomplete one.
            val scanned = scanTreeUri(context, treeUri, label, includeSubfolders)
            val folder = LibraryFolder(source, label, includeSubfolders, scanned.size, System.currentTimeMillis())
            _state.update { st ->
                st.copy(
                    folders = st.folders.filterNot { it.treeUri == source } + folder,
                    items = LibraryIndexPolicy.replaceSource(st.items, scanned, source),
                    statusMessage = if (persisted) "Indexed ${scanned.size} media files"
                        else "Indexed ${scanned.size} files; folder permission may expire"
                )
            }
        }

    suspend fun rescanAllFolders(context: Context) = scanOperation(context, "Refreshing folders…") {
        val folders = _state.value.folders
        var failed = 0
        for (folder in folders) {
            currentCoroutineContext().ensureActive()
            try {
                val found = scanTreeUri(context, Uri.parse(folder.treeUri), folder.label, folder.includeSubfolders)
                _state.update { st -> st.copy(
                    folders = st.folders.map { if (it.treeUri == folder.treeUri) it.copy(itemCount = found.size, lastScannedMs = System.currentTimeMillis()) else it },
                    items = LibraryIndexPolicy.replaceSource(st.items, found, folder.treeUri)
                ) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed++
                DiagnosticLogger.warn("Library", "rescan", "Folder scan failed: " + e.javaClass.simpleName)
            }
        }
        _state.update { it.copy(statusMessage = if (failed == 0) "Refreshed ${folders.size} folders"
            else "${failed} folder(s) unavailable; previous index retained. Reconnect and refresh.") }
    }

    fun removeFolder(context: Context, treeUri: String) {
        ensureLoaded(context)
        if (_state.value.isScanning) return
        _state.update { st ->
            st.copy(
                folders = st.folders.filterNot { it.treeUri == treeUri },
                items = st.items.filterNot { it.librarySource == treeUri }
            )
        }
        // Removing the index is not deleting files or revoking grants used by saved projects.
        schedulePersist(context)
    }

    fun permissionsForDeviceMedia(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_AUDIO)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    private fun granted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun accessFor(context: Context, kind: String): Boolean {
        if (Build.VERSION.SDK_INT < 33) return granted(context, Manifest.permission.READ_EXTERNAL_STORAGE)
        val permission = when (kind) {
            "video" -> Manifest.permission.READ_MEDIA_VIDEO
            "audio" -> Manifest.permission.READ_MEDIA_AUDIO
            else -> Manifest.permission.READ_MEDIA_IMAGES
        }
        return granted(context, permission) ||
            (kind != "audio" && Build.VERSION.SDK_INT >= 34 && granted(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED))
    }

    suspend fun refreshDeviceMedia(context: Context) = scanOperation(context, "Refreshing device media…") {
        val kinds = listOf("video", "audio", "image")
        var failed = 0
        for (kind in kinds) {
            currentCoroutineContext().ensureActive()
            val source = DEVICE_PREFIX + kind
            if (!accessFor(context, kind)) {
                // Hide inaccessible index entries when the user revokes permission.
                hideDeviceSource(source)
                continue
            }
            try {
                val found = scanMediaStore(context, kind)
                _state.update { st ->
                    val oldHidden = st.hiddenDeviceItems.filter { it.librarySource == source }
                    val oldSource = st.items.filter { it.librarySource == source } + oldHidden
                    val foundUris = found.mapTo(HashSet()) { it.uri }
                    val keepHidden = oldSource.filter { it.uri !in foundUris && (it.isFavorite || it.lastPositionMs > 0L ||
                        it.bookmarksMs.isNotEmpty() || it.uri in st.recentUris) }.distinctBy { it.uri }
                    st.copy(
                        items = LibraryIndexPolicy.replaceSource(st.items + oldHidden, found, source),
                        hiddenDeviceItems = st.hiddenDeviceItems.filterNot { it.librarySource == source } + keepHidden
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed++
                DiagnosticLogger.warn("Library", "deviceScan", "Device media query failed: " + e.javaClass.simpleName)
                // A stale index might expose deselected files after access changes.
                hideDeviceSource(source)
            }
        }
        val allowed = kinds.count { accessFor(context, it) }
        val partial = Build.VERSION.SDK_INT >= 34 && granted(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) &&
            (!granted(context, Manifest.permission.READ_MEDIA_IMAGES) || !granted(context, Manifest.permission.READ_MEDIA_VIDEO))
        _state.update { it.copy(
            deviceAccess = when {
                allowed == 0 -> "Choose media access"
                allowed == kinds.size && !partial -> "Device media access"
                else -> "Limited media access"
            },
            statusMessage = when {
                failed > 0 -> "Some device media could not be refreshed"
                allowed == 0 -> "Folder access is available without device media permission"
                else -> "Device media refreshed"
            }
        ) }
    }

    private fun hideDeviceSource(source: String) {
        _state.update { st ->
            st.copy(items = st.items.filterNot { it.librarySource == source },
                hiddenDeviceItems = (st.items.filter { it.librarySource == source } + st.hiddenDeviceItems).distinctBy { it.uri })
        }
    }

    private suspend fun scanMediaStore(context: Context, kind: String): List<MediaTrackItem> {
        val collection = when (kind) {
            "video" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            "audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            else -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val duration = kind != "image"
        val projection = arrayOf(android.provider.BaseColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED) +
            if (duration) arrayOf("duration") else emptyArray()
        val result = mutableListOf<MediaTrackItem>()
        val coroutine = currentCoroutineContext()
        val cursor = context.contentResolver.query(collection, projection, null, null, null)
            ?: error("MediaStore query unavailable")
        cursor.use {
            while (it.moveToNext()) {
                coroutine.ensureActive()
                val uri = ContentUris.withAppendedId(collection, it.getLong(0)).toString()
                val name = it.getString(1) ?: "Untitled"
                val mime = it.getString(2)?.takeIf { value -> value.startsWith("$kind/") } ?: "$kind/*"
                result += MediaTrackItem(
                    id = uri, title = name.substringBeforeLast('.'), artist = "On device", uri = uri,
                    isVideo = kind == "video", durationMs = if (duration) it.getLong(5).coerceAtLeast(0L) else 0L,
                    folderLabel = "On device", sizeBytes = it.getLong(3).coerceAtLeast(0L),
                    dateAddedMs = it.getLong(4).coerceAtLeast(0L) * 1000L, mimeType = mime,
                    librarySource = DEVICE_PREFIX + kind
                )
            }
        }
        return result
    }

    fun registerExternalItem(context: Context, item: MediaTrackItem) {
        ensureLoaded(context)
        _state.update { st ->
            val existing = st.items.firstOrNull { it.uri == item.uri }
            val archived = st.hiddenDeviceItems.firstOrNull { it.uri == item.uri }
            val imported = if (archived == null) item else item.copy(isFavorite = archived.isFavorite,
                lastPositionMs = archived.lastPositionMs, bookmarksMs = archived.bookmarksMs,
                durationMs = archived.durationMs)
            val nextItems = if (existing == null) listOf(imported) + st.items else st.items.map {
                if (it.uri == item.uri && it.mimeType.isBlank()) it.copy(mimeType = item.mimeType, isVideo = item.isVideo) else it
            }
            val nextRecent = (listOf(item.uri) + st.recentUris.filterNot { it == item.uri }).take(40)
            st.copy(items = nextItems, recentUris = nextRecent, hiddenDeviceItems = st.hiddenDeviceItems.filterNot { it.uri == item.uri })
        }
        schedulePersist(context)
    }

    fun recordPlaybackPosition(context: Context, track: MediaTrackItem, positionMs: Long) {
        ensureLoaded(context)
        _state.update { st ->
            if (st.hiddenDeviceItems.any { it.uri == track.uri } && st.items.none { it.uri == track.uri }) {
                return@update st.copy(hiddenDeviceItems = st.hiddenDeviceItems.map {
                    if (it.uri == track.uri) it.copy(lastPositionMs = positionMs) else it
                }, recentUris = (listOf(track.uri) + st.recentUris.filterNot { it == track.uri }).take(40))
            }
            val has = st.items.any { it.uri == track.uri }
            val nextItems = if (has) {
                st.items.map { if (it.uri == track.uri) it.copy(lastPositionMs = positionMs) else it }
            } else {
                listOf(track.copy(lastPositionMs = positionMs)) + st.items
            }
            val nextRecent = (listOf(track.uri) + st.recentUris.filterNot { it == track.uri }).take(40)
            st.copy(items = nextItems, recentUris = nextRecent)
        }
        schedulePersist(context)
    }

    fun updatePlaybackMetadata(context: Context, track: MediaTrackItem) {
        ensureLoaded(context)
        _state.update { st ->
            val existing = st.items.firstOrNull { it.uri == track.uri }
            val archived = st.hiddenDeviceItems.firstOrNull { it.uri == track.uri }
            if (existing == null && archived != null) {
                st.copy(hiddenDeviceItems = st.hiddenDeviceItems.map {
                    if (it.uri == track.uri) it.copy(isFavorite = track.isFavorite, bookmarksMs = track.bookmarksMs) else it
                })
            } else {
                val next = if (existing == null) listOf(track) + st.items else st.items.map {
                    if (it.uri == track.uri) it.copy(isFavorite = track.isFavorite, bookmarksMs = track.bookmarksMs) else it
                }
                st.copy(items = next)
            }
        }
        schedulePersist(context)
    }

    fun toggleFavorite(context: Context, uri: String) {
        _state.update { st ->
            st.copy(items = st.items.map { if (it.uri == uri) it.copy(isFavorite = !it.isFavorite) else it })
        }
        schedulePersist(context)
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

    private suspend fun scanTreeUri(
        context: Context, treeUri: Uri, label: String, recursive: Boolean
    ): List<MediaTrackItem> {
        val results = mutableListOf<MediaTrackItem>()
        val source = treeUri.toString()
        val coroutine = currentCoroutineContext()
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        LibraryIndexPolicy.walk(DocumentsContract.getTreeDocumentId(treeUri), recursive, visit = { parent ->
            val children = mutableListOf<String>()
            val uri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parent)
            val cursor = context.contentResolver.query(uri, projection, null, null, null)
                ?: error("Folder query unavailable")
            cursor.use {
                while (it.moveToNext()) {
                    coroutine.ensureActive()
                    val id = it.getString(0) ?: continue
                    val name = it.getString(1) ?: "Untitled"
                    val reported = it.getString(2).orEmpty()
                    if (reported == DocumentsContract.Document.MIME_TYPE_DIR) {
                        children += id
                        continue
                    }
                    val mime = reported.takeIf { m -> m.startsWith("video/") || m.startsWith("audio/") || m.startsWith("image/") }
                        ?: IntentRouter.guessMimeFromName(name)
                    if (mime.isEmpty()) continue
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id).toString()
                    results += MediaTrackItem(
                        id = docUri, title = name.substringBeforeLast('.'), artist = label,
                        uri = docUri, isVideo = mime.startsWith("video/"), folderLabel = label,
                        sizeBytes = it.getLong(3).coerceAtLeast(0L), dateAddedMs = it.getLong(4).coerceAtLeast(0L),
                        mimeType = mime, librarySource = source
                    )
                }
            }
            children
        }, checkCancelled = { coroutine.ensureActive() })
        // No expensive per-file decoder probes while traversing remote or very large folders.
        return results.distinctBy { it.uri }
    }
}
