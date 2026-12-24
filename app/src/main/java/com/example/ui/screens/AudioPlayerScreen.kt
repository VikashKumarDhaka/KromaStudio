package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.engine.LrcCodec
import com.example.engine.UnifiedPlaybackController
import com.example.model.AudioEqPresets
import com.example.model.MediaTrackItem
import com.example.model.PlaybackMode
import com.example.model.RepeatModeOption
import com.example.model.formatDurationShort
import com.example.ui.components.StudioBadge
import com.example.ui.components.StudioSlider
import com.example.ui.theme.TrackAudioEmerald
import java.util.UUID

@Composable
fun AudioPlayerScreen(
    controller: UnifiedPlaybackController,
    onBack: () -> Unit,
    onOpenLibrary: () -> Unit,
    onSwitchToVideoPlayer: () -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val state by controller.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(controller) { if (state.currentTrack?.isVideo == true) controller.switchMode(PlaybackMode.AUDIO_ONLY) }
    var activeTab by remember { mutableStateOf("QUEUE") } // QUEUE, EQ, LYRICS, TIMER
    var showLrcDialog by remember { mutableStateOf(false) }
    var lrcDraft by remember { mutableStateOf("") }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEachIndexed { idx, uri ->
                runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                val track = MediaTrackItem(
                    id = "aud_${UUID.randomUUID().toString().take(6)}",
                    title = uri.lastPathSegment?.substringAfterLast("/") ?: "Track ${idx + 1}",
                    artist = "Local Audio",
                    uri = uri.toString(),
                    isVideo = false,
                    mimeType = "audio/*",
                    folderLabel = "External"
                )
                com.example.engine.MediaLibraryEngine.registerExternalItem(context, track)
                if (idx == 0 && !state.hasActiveMedia) {
                    controller.playTrack(track, PlaybackMode.AUDIO_ONLY)
                } else {
                    controller.enqueue(track)
                }
            }
            onMessage("Added ${uris.size} audio track(s) to queue.")
        }
    }

    DisposableEffect(controller) {
        onDispose { controller.cancelScrub() }
    }

    val track = state.currentTrack
    val activeLyricIdx = remember(state.lyrics, state.positionMs) {
        LrcCodec.activeLineIndex(state.lyrics, state.positionMs)
    }

    val deckContent: @Composable (Modifier, Dp) -> Unit = { deckModifier, artSize ->
        // Core Player Deck
        Column(
            modifier = deckModifier.verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.size(artSize)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (track?.isVideo == true) Icons.Default.MovieCreation else Icons.Default.MusicNote,
                        contentDescription = null,
                        modifier = Modifier.size(56.dp),
                        tint = TrackAudioEmerald
                    )
                    if (track?.isVideo == true) {
                        StudioBadge(
                            text = "PLAY AS AUDIO",
                            color = TrackAudioEmerald,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp)
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        track?.title ?: "Choose audio",
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        track?.artist ?: "Open files or browse your media library",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (track != null) {
                    IconButton(onClick = { controller.toggleFavorite(track.id) }) {
                        Icon(
                            if (track.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = if (track.isFavorite) "Remove from favorites" else "Add to favorites",
                            tint = if (track.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Slider(
                value = state.displayedPositionMs.toFloat().coerceIn(0f, state.durationMs.coerceAtLeast(1L).toFloat()),
                valueRange = 0f..state.durationMs.coerceAtLeast(1L).toFloat(),
                enabled = state.durationMs > 0L && state.techInfo.isSeekable,
                onValueChange = { controller.updateScrubPreview(it.toLong()) },
                onValueChangeFinished = { controller.commitScrubSeek() },
                colors = SliderDefaults.colors(thumbColor = TrackAudioEmerald, activeTrackColor = TrackAudioEmerald)
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatDurationShort(state.displayedPositionMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    if (state.sleepTimerRemainingSec > 0) "Sleep ${state.sleepTimerRemainingSec / 60}:${"%02d".format(state.sleepTimerRemainingSec % 60)}"
                    else formatDurationShort(state.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Primary Transport
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(enabled = state.queue.size > 1, onClick = { controller.toggleShuffle() }) {
                    Icon(Icons.Default.Shuffle, contentDescription = "Shuffle", tint = if (state.shuffleEnabled) TrackAudioEmerald else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(enabled = state.hasActiveMedia, onClick = { controller.previousTrack() }) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(30.dp))
                }
                Surface(
                    shape = CircleShape,
                    color = TrackAudioEmerald,
                    modifier = Modifier.size(62.dp).clickable(enabled = state.hasActiveMedia) { controller.togglePlayPause() }.testTag("audio_play_pause_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (state.isPlaying) "Pause" else "Play",
                            modifier = Modifier.size(32.dp),
                            tint = MaterialTheme.colorScheme.onTertiary
                        )
                    }
                }
                IconButton(enabled = state.queue.size > 1, onClick = { controller.nextTrack() }) {
                    Icon(Icons.Default.SkipNext, contentDescription = "Next", modifier = Modifier.size(30.dp))
                }
                IconButton(onClick = { controller.cycleRepeatMode() }) {
                    Icon(
                        Icons.Default.Repeat,
                        contentDescription = "Repeat ${state.repeatMode.label}",
                        tint = if (state.repeatMode != RepeatModeOption.OFF) TrackAudioEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }


    }
    val panelContent: @Composable (Modifier) -> Unit = { panelModifier ->
        // Secondary Panel (Queue / 5-Band EQ / Synced Lyrics / Speed & Timer)
        Surface(color = MaterialTheme.colorScheme.surface, modifier = panelModifier) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("QUEUE" to "Queue (${state.queue.size})", "EQ" to "Equalizer", "LYRICS" to "Lyrics", "TIMER" to "Speed / Sleep").forEach { (id, lbl) ->
                        FilterChip(selected = activeTab == id, onClick = { activeTab = id }, label = { Text(lbl) })
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when (activeTab) {
                        "QUEUE" -> {
                            if (state.queue.isEmpty()) {
                                OutlinedButton(onClick = { audioPicker.launch(arrayOf("audio/*")) }) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Select Audio Files from Device")
                                }
                            } else {
                                state.queue.forEachIndexed { idx, item ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (idx == state.currentIndex) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                                            .clickable { controller.playTrack(item, PlaybackMode.AUDIO_ONLY) }
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(if (item.isVideo) "Video · Play as Audio" else item.artist, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        IconButton(onClick = { controller.removeFromQueue(item.id) }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Remove", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }

                        "EQ" -> {
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                AudioEqPresets.all.forEach { p ->
                                    FilterChip(
                                        selected = state.eqBandsDb == p.bandsDb,
                                        onClick = { controller.setEqBandsDb(p.bandsDb) },
                                        label = { Text(p.name, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                            val labels = listOf("60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz")
                            state.eqBandsDb.forEachIndexed { idx, db ->
                                StudioSlider(labels.getOrElse(idx) { "B$idx" }, db, -12f..12f, formatValue = { "%+.1f dB".format(it) }, accentColor = TrackAudioEmerald) { v ->
                                    val copy = state.eqBandsDb.toMutableList()
                                    copy[idx] = v
                                    controller.setEqBandsDb(copy)
                                }
                            }
                            StudioSlider("Bass Boost", state.bassBoostStrength.toFloat(), 0f..1000f, formatValue = { "${(it / 10).toInt()}%" }, accentColor = TrackAudioEmerald) {
                                controller.setBassBoost(it.toInt())
                            }
                        }

                        "LYRICS" -> {
                            OutlinedButton(onClick = { showLrcDialog = true }) { Text("Import / Paste .LRC Lyrics") }
                            if (state.lyrics.isEmpty()) {
                                Text("Paste time-synced .LRC lyrics to highlight lines automatically during playback.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                state.lyrics.forEachIndexed { idx, line ->
                                    Text(
                                        line.text,
                                        style = if (idx == activeLyricIdx) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                                        color = if (idx == activeLyricIdx) TrackAudioEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        "TIMER" -> {
                            StudioSlider("Playback Speed", state.speed, 0.5f..2.5f, defaultValue = 1f, formatValue = { "%.2f×".format(it) }, accentColor = TrackAudioEmerald) {
                                controller.setSpeedAndPitch(it, state.pitch)
                            }
                            StudioSlider("Pitch", state.pitch, 0.6f..1.6f, defaultValue = 1f, formatValue = { "%.2f×".format(it) }, accentColor = TrackAudioEmerald) {
                                controller.setSpeedAndPitch(state.speed, it)
                            }
                            Text("Sleep Timer", style = MaterialTheme.typography.titleSmall)
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(0 to "Off", 15 to "15m", 30 to "30m", 60 to "60m").forEach { (m, lbl) ->
                                    FilterChip(selected = state.sleepTimerRemainingSec / 60 == m && (m > 0 || state.sleepTimerRemainingSec == 0), onClick = { controller.setSleepTimerMinutes(m) }, label = { Text(lbl) })
                                }
                            }
                            OutlinedButton(onClick = { controller.toggleAbLoopPoint() }) {
                                Text(if (state.abLoopStartMs == null) "Set A–B Loop Start (A)" else if (state.abLoopEndMs == null) "Set A–B Loop End (B)" else "Clear A–B Loop")
                            }
                        }
                    }
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("audio_player_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text("Audio player", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row {
                if (track?.isVideo == true) {
                    FilterChip(
                        selected = false,
                        onClick = {
                            controller.switchMode(PlaybackMode.VIDEO)
                            onSwitchToVideoPlayer()
                        },
                        leadingIcon = { Icon(Icons.Default.MovieCreation, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Video") }
                    )
                }
                IconButton(onClick = onOpenLibrary) { Icon(Icons.Default.FolderOpen, contentDescription = "Media library") }
                IconButton(
                    onClick = { audioPicker.launch(arrayOf("audio/*")) },
                    modifier = Modifier.testTag("audio_pick_files_button")
                ) {
                    Icon(Icons.Default.LibraryMusic, contentDescription = "Add audio files")
                }
            }
        }

        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val art = if (maxHeight < 420.dp) 84.dp else 144.dp
            val deckMaxHeight = maxHeight * 0.65f
            if (maxWidth >= 560.dp && maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize()) {
                    deckContent(Modifier.weight(0.9f).fillMaxHeight(), art)
                    panelContent(Modifier.weight(1.1f).fillMaxHeight())
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    deckContent(Modifier.fillMaxWidth().heightIn(max = deckMaxHeight), art)
                    panelContent(Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }

    if (showLrcDialog) {
        AlertDialog(
            onDismissRequest = { showLrcDialog = false },
            title = { Text("Paste Synced .LRC Lyrics") },
            text = {
                OutlinedTextField(
                    value = lrcDraft,
                    onValueChange = { lrcDraft = it },
                    placeholder = { Text("[00:05.00] First line\n[00:10.50] Second line") },
                    minLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    controller.loadLyrics(lrcDraft)
                    showLrcDialog = false
                }) { Text("Load") }
            },
            dismissButton = { TextButton(onClick = { showLrcDialog = false }) { Text("Cancel") } }
        )
    }
}
