package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.engine.LibraryIndexPolicy
import com.example.engine.MediaLibraryEngine
import com.example.engine.MediaLibrarySort
import com.example.engine.UnifiedPlaybackController
import com.example.model.MediaTrackItem
import com.example.model.PlaybackMode
import com.example.model.formatDurationShort
import com.example.ui.theme.TrackAudioEmerald
import com.example.ui.theme.TrackVideoBlue
import kotlinx.coroutines.launch

@Composable
fun MediaLibraryScreen(
    controller: UnifiedPlaybackController,
    onBack: () -> Unit,
    onOpenVideoPlayer: () -> Unit,
    onOpenAudioPlayer: () -> Unit,
    onOpenPhotoUri: (Uri) -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    showBack: Boolean = true
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by MediaLibraryEngine.state.collectAsStateWithLifecycle()

    var section by rememberSaveable { mutableStateOf("RECENT") }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedFolder by rememberSaveable { mutableStateOf<String?>(null) }

    val leave: () -> Unit = {
        if (selectedFolder != null) selectedFolder = null else onBack()
    }
    BackHandler(enabled = showBack || selectedFolder != null, onBack = leave)
    val accessPicker = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        scope.launch { MediaLibraryEngine.refreshDeviceMedia(context) }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) scope.launch { MediaLibraryEngine.refreshDeviceMedia(context) }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            scope.launch {
                MediaLibraryEngine.addAndScanFolder(context, uri, includeSubfolders = true)
                onMessage(MediaLibraryEngine.state.value.statusMessage ?: "Folder indexed.")
            }
        }
    }

    val filtered = remember(state.items, state.recentUris, state.sort, section, query, selectedFolder) {
        val q = query.trim().lowercase()
        val base = when (section) {
            "RECENT" -> {
                val map = state.items.associateBy { it.uri }
                state.recentUris.mapNotNull { map[it] }.ifEmpty { state.items.filter { it.lastPositionMs > 0L } }
            }
            "VIDEOS" -> state.items.filter { it.isVideo }
            "AUDIO" -> state.items.filter { !it.isVideo && !it.mimeType.startsWith("image/") }
            "PHOTOS" -> state.items.filter { it.mimeType.startsWith("image/") }
            "FAV" -> state.items.filter { it.isFavorite }
            "FOLDERS" -> if (selectedFolder != null) state.items.filter { it.librarySource == selectedFolder } else emptyList()
            else -> state.items
        }
        val searched = if (q.isEmpty()) base else base.filter { it.title.lowercase().contains(q) || it.folderLabel.lowercase().contains(q) }
        if (section == "RECENT") searched else MediaLibraryEngine.sortItems(searched, state.sort)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                if (showBack || selectedFolder != null) IconButton(onClick = leave, modifier = Modifier.testTag("media_library_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column {
                    Text("Media", style = MaterialTheme.typography.titleLarge)
                    Text("${state.items.size} files · ${state.folders.size} folders", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row {
                IconButton(enabled = !state.isScanning, onClick = { scope.launch {
                    MediaLibraryEngine.refreshDeviceMedia(context)
                    MediaLibraryEngine.rescanAllFolders(context)
                } }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Rescan folders")
                }
                IconButton(enabled = !state.isScanning, onClick = { folderPicker.launch(null) }, modifier = Modifier.testTag("media_add_folder_button")) {
                    Icon(Icons.Default.CreateNewFolder, contentDescription = "Add folder")
                }
            }
        }
        if (state.isScanning) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(state.deviceAccess, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            TextButton(enabled = !state.isScanning, onClick = {
                accessPicker.launch(MediaLibraryEngine.permissionsForDeviceMedia())
            }) { Text("Manage access") }
        }
        state.statusMessage?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }

        // Section Tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "RECENT" to "Recent",
                "VIDEOS" to "Videos",
                "AUDIO" to "Audio",
                "PHOTOS" to "Photos",
                "FOLDERS" to "Folders",
                "FAV" to "Favorites"
            ).forEach { (id, lbl) ->
                FilterChip(
                    selected = section == id,
                    onClick = {
                        section = id
                        if (id != "FOLDERS") selectedFolder = null
                    },
                    label = { Text(lbl) }
                )
            }
        }

        // Search + Sort + Play All bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search media") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            val playable = filtered.filter { !it.mimeType.startsWith("image/") }
            var sortOpen by remember { mutableStateOf(false) }
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.layout.Box {
                    TextButton(enabled = section != "RECENT", onClick = { sortOpen = true }) {
                        Icon(Icons.Default.Sort, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (section == "RECENT") "Recent" else state.sort.label)
                    }
                    DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                        MediaLibrarySort.entries.forEach { sort ->
                            DropdownMenuItem(text = { Text(sort.label) }, onClick = {
                                MediaLibraryEngine.setSort(sort)
                                sortOpen = false
                            })
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                if (playable.isNotEmpty()) {
                    val playGroup = LibraryIndexPolicy.playbackQueue(playable, playable.first().isVideo)
                    TextButton(onClick = {
                        val mode = if (playGroup.first().isVideo) PlaybackMode.VIDEO else PlaybackMode.AUDIO_ONLY
                        controller.setQueueAndPlay(playGroup, 0, mode)
                        if (mode == PlaybackMode.VIDEO) onOpenVideoPlayer() else onOpenAudioPlayer()
                    }) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(if (playGroup.size == playable.size) "Play all" else if (playGroup.first().isVideo) "Play videos" else "Play audio")
                    }
                    IconButton(onClick = {
                        val shuffled = playGroup.shuffled()
                        val mode = if (shuffled.first().isVideo) PlaybackMode.VIDEO else PlaybackMode.AUDIO_ONLY
                        controller.setQueueAndPlay(shuffled, 0, mode)
                        if (mode == PlaybackMode.VIDEO) onOpenVideoPlayer() else onOpenAudioPlayer()
                    }) { Icon(Icons.Default.Shuffle, contentDescription = "Shuffle playback") }
                }
            }
            if (selectedFolder != null) {
                Text(state.folders.firstOrNull { it.treeUri == selectedFolder }?.label ?: "Folder",
                    style = MaterialTheme.typography.titleMedium)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (section == "FOLDERS" && selectedFolder == null) {
                if (state.folders.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(44.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("No folders added yet", style = MaterialTheme.typography.titleMedium)
                            Text("Select a storage folder using Android's secure folder picker to enable continuous folder playback.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Button(enabled = !state.isScanning, onClick = { folderPicker.launch(null) }) { Text("Choose Folder") }
                        }
                    }
                } else {
                    itemsIndexed(state.folders, key = { _, f -> f.treeUri }) { _, folder ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth().clickable { selectedFolder = folder.treeUri }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(folder.label, style = MaterialTheme.typography.titleSmall)
                                    Text("${folder.itemCount} items", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(enabled = !state.isScanning, onClick = { MediaLibraryEngine.removeFolder(context, folder.treeUri) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove folder")
                                }
                            }
                        }
                    }
                }
            } else if (filtered.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("No media items in this view", style = MaterialTheme.typography.titleSmall)
                        Text("Allow device media access or add a folder to see your files here.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button(onClick = { folderPicker.launch(null) }) { Text("Add Folder") }
                    }
                }
            } else {
                itemsIndexed(filtered, key = { _, item -> item.uri }) { idx, item ->
                    LibraryMediaRow(
                        item = item,
                        onOpen = {
                            if (item.mimeType.startsWith("image/")) {
                                onOpenPhotoUri(Uri.parse(item.uri))
                            } else {
                                val playableQueue = LibraryIndexPolicy.playbackQueue(filtered, item.isVideo)
                                val startIdx = playableQueue.indexOfFirst { it.uri == item.uri }.coerceAtLeast(0)
                                val mode = if (item.isVideo) PlaybackMode.VIDEO else PlaybackMode.AUDIO_ONLY
                                controller.setQueueAndPlay(playableQueue, startIdx, mode)
                                if (item.isVideo) onOpenVideoPlayer() else onOpenAudioPlayer()
                            }
                        },
                        onToggleFav = { MediaLibraryEngine.toggleFavorite(context, item.uri) }
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryMediaRow(
    item: MediaTrackItem,
    onOpen: () -> Unit,
    onToggleFav: () -> Unit
) {
    val isImage = item.mimeType.startsWith("image/")
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = onOpen)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                when {
                    item.isVideo -> Icons.Default.Videocam
                    isImage -> Icons.Default.Image
                    else -> Icons.Default.AudioFile
                },
                contentDescription = null,
                tint = when {
                    item.isVideo -> TrackVideoBlue
                    isImage -> MaterialTheme.colorScheme.primary
                    else -> TrackAudioEmerald
                }
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val meta = buildList {
                    add(item.folderLabel)
                    if (item.durationMs > 0L) add(formatDurationShort(item.durationMs))
                    if (item.lastPositionMs > 1500L) add("Resume ${formatDurationShort(item.lastPositionMs)}")
                }.joinToString(" · ")
                Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onToggleFav) {
                Icon(
                    if (item.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = if (item.isFavorite) "Remove from favorites" else "Add to favorites",
                    tint = if (item.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
