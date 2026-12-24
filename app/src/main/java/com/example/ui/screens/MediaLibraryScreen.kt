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
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by MediaLibraryEngine.state.collectAsStateWithLifecycle()

    var section by remember { mutableStateOf("RECENT") } // RECENT, VIDEOS, AUDIO, PHOTOS, FOLDERS, FAV
    var query by remember { mutableStateOf("") }
    var selectedFolder by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { MediaLibraryEngine.ensureLoaded(context) }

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
            "FOLDERS" -> if (selectedFolder != null) state.items.filter { it.folderLabel == selectedFolder } else emptyList()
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
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("media_library_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column {
                    Text("Media Browser", style = MaterialTheme.typography.titleMedium)
                    Text("${state.items.size} indexed · ${state.folders.size} folders", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row {
                IconButton(onClick = { scope.launch { MediaLibraryEngine.rescanAllFolders(context) } }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Rescan folders")
                }
                IconButton(onClick = { folderPicker.launch(null) }, modifier = Modifier.testTag("media_add_folder_button")) {
                    Icon(Icons.Default.CreateNewFolder, contentDescription = "Add folder")
                }
            }
        }
        if (state.isScanning) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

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
                placeholder = { Text("Search indexed media…") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MediaLibrarySort.entries.forEach { s ->
                    FilterChip(
                        selected = state.sort == s,
                        onClick = { MediaLibraryEngine.setSort(s) },
                        label = { Text(s.label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
                val playable = filtered.filter { !it.mimeType.startsWith("image/") }
                if (playable.isNotEmpty()) {
                    FilterChip(
                        selected = false,
                        onClick = {
                            val mode = if (playable.first().isVideo) PlaybackMode.VIDEO else PlaybackMode.AUDIO_ONLY
                            controller.setQueueAndPlay(playable, 0, mode)
                            if (mode == PlaybackMode.VIDEO) onOpenVideoPlayer() else onOpenAudioPlayer()
                        },
                        leadingIcon = { Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Play All") }
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            val shuffled = playable.shuffled()
                            val mode = if (shuffled.first().isVideo) PlaybackMode.VIDEO else PlaybackMode.AUDIO_ONLY
                            controller.setQueueAndPlay(shuffled, 0, mode)
                            if (mode == PlaybackMode.VIDEO) onOpenVideoPlayer() else onOpenAudioPlayer()
                        },
                        leadingIcon = { Icon(Icons.Default.Shuffle, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Shuffle") }
                    )
                }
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
                            Button(onClick = { folderPicker.launch(null) }) { Text("Choose Folder") }
                        }
                    }
                } else {
                    itemsIndexed(state.folders, key = { _, f -> f.treeUri }) { _, folder ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth().clickable { selectedFolder = folder.label }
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
                                IconButton(onClick = { MediaLibraryEngine.removeFolder(context, folder.treeUri) }) {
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
                        Text("Tap the folder+ icon above to index videos, audio, and photos with zero broad storage permissions.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                val playableQueue = filtered.filter { !it.mimeType.startsWith("image/") }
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
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)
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
                Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = FontFamily.Monospace)
            }
            IconButton(onClick = onToggleFav) {
                Icon(
                    if (item.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = "Favorite",
                    tint = if (item.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
