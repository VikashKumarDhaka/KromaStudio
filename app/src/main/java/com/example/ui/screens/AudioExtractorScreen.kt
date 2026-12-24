package com.example.ui.screens

import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import com.example.engine.AudioExtractionEngine
import com.example.engine.MediaExportManager
import com.example.engine.UnifiedPlaybackController
import com.example.model.AudioExportFormat
import com.example.model.AudioExtractionJob
import com.example.model.MediaTrackItem
import com.example.model.PlaybackMode
import com.example.ui.components.StudioBadge
import com.example.ui.components.StudioSlider
import com.example.ui.theme.TrackAudioEmerald
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@Composable
fun AudioExtractorScreen(
    controller: UnifiedPlaybackController,
    onBack: () -> Unit,
    onOpenAudioPlayer: () -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var format by remember { mutableStateOf(AudioExportFormat.M4A_COPY) }
    var volumeGain by remember { mutableFloatStateOf(1f) }
    var normalize by remember { mutableStateOf(false) }
    var fadeInMs by remember { mutableFloatStateOf(0f) }
    var fadeOutMs by remember { mutableFloatStateOf(0f) }
    var jobs by remember { mutableStateOf<List<AudioExtractionJob>>(emptyList()) }
    var isRunning by remember { mutableStateOf(false) }

    val multiVideoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(8)) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val added = withContext(Dispatchers.IO) {
                    uris.map { uri ->
                        val r = MediaMetadataRetriever()
                        val dur = try {
                            r.setDataSource(context, uri)
                            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 10_000L
                        } catch (_: Throwable) {
                            10_000L
                        } finally {
                            try { r.release() } catch (_: Throwable) {}
                        }
                        AudioExtractionJob(
                            id = "job_${UUID.randomUUID().toString().take(6)}",
                            sourceUri = uri.toString(),
                            sourceTitle = uri.lastPathSegment?.substringAfterLast("/") ?: "Video",
                            format = format,
                            trimStartMs = 0L,
                            trimEndMs = dur
                        )
                    }
                }
                jobs = jobs + added
            }
        }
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
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("extractor_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column {
                    Text("Video → Audio Extractor", style = MaterialTheme.typography.titleMedium)
                    Text("Batch stream-copy M4A or lossless PCM WAV", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            OutlinedButton(
                onClick = { multiVideoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                modifier = Modifier.padding(end = 6.dp).testTag("extractor_pick_videos_button")
            ) {
                Icon(Icons.Default.VideoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add Videos")
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AudioExportFormat.entries.forEach { f ->
                    FilterChip(
                        selected = format == f,
                        onClick = {
                            format = f
                            jobs = jobs.map { if (it.outputPath == null) it.copy(format = f) else it }
                        },
                        label = { Text(f.label) }
                    )
                }
            }
            if (format == AudioExportFormat.WAV_PCM) {
                StudioSlider("Gain", volumeGain, 0.25f..2.5f, defaultValue = 1f, formatValue = { "%.2f×".format(it) }, accentColor = TrackAudioEmerald) { volumeGain = it }
                StudioSlider("Fade In", fadeInMs, 0f..5000f, defaultValue = 0f, formatValue = { "%.0f ms".format(it) }, accentColor = TrackAudioEmerald) { fadeInMs = it }
                StudioSlider("Fade Out", fadeOutMs, 0f..5000f, defaultValue = 0f, formatValue = { "%.0f ms".format(it) }, accentColor = TrackAudioEmerald) { fadeOutMs = it }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Peak Normalization", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = normalize, onCheckedChange = { normalize = it })
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (jobs.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.AudioFile, contentDescription = null, modifier = Modifier.size(40.dp), tint = TrackAudioEmerald)
                            Text("Add one or more videos to extract audio tracks", style = MaterialTheme.typography.titleSmall)
                            Text("Lossless M4A stream-copy preserves original quality in seconds; WAV PCM supports gain, fade & normalization.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            items(jobs, key = { it.id }) { job ->
                val estKb = AudioExtractionEngine.estimateOutputSizeBytes(job.trimEndMs - job.trimStartMs, job.format) / 1024L
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(job.sourceTitle, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${job.format.extension.uppercase()} · Est. ~${estKb} KB · ${job.status}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (job.outputPath != null) {
                                Row {
                                    IconButton(onClick = {
                                        val f = File(job.outputPath)
                                        controller.playTrack(
                                            MediaTrackItem(job.id, job.sourceTitle, "Extracted Audio", Uri.fromFile(f).toString(), isVideo = false),
                                            PlaybackMode.AUDIO_ONLY
                                        )
                                        onOpenAudioPlayer()
                                    }) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = "Play extracted audio", tint = TrackAudioEmerald)
                                    }
                                    IconButton(onClick = {
                                        MediaExportManager.shareFile(context, File(job.outputPath), job.format.mimeType)
                                    }) {
                                        Icon(Icons.Default.Share, contentDescription = "Share audio file")
                                    }
                                }
                            } else {
                                StudioBadge(text = job.format.extension.uppercase(), color = TrackAudioEmerald)
                            }
                        }
                        if (job.progress > 0f && job.progress < 1f) {
                            LinearProgressIndicator(progress = { job.progress }, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }

        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
            Button(
                enabled = jobs.any { it.outputPath == null } && !isRunning,
                onClick = {
                    isRunning = true
                    scope.launch {
                        val updatedList = jobs.toMutableList()
                        for (i in updatedList.indices) {
                            val j = updatedList[i]
                            if (j.outputPath != null) continue
                            val configured = j.copy(format = format, volumeGain = volumeGain, normalize = normalize, fadeInMs = fadeInMs.toLong(), fadeOutMs = fadeOutMs.toLong())
                            val done = AudioExtractionEngine.extractAudio(context, configured) { p, msg ->
                                updatedList[i] = configured.copy(progress = p, status = msg)
                                jobs = updatedList.toList()
                            }
                            updatedList[i] = done
                            jobs = updatedList.toList()
                        }
                        isRunning = false
                        onMessage("Batch audio extraction finished.")
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .height(48.dp)
                    .testTag("extractor_start_button")
            ) {
                Text(if (isRunning) "Extracting…" else "Extract All (${jobs.count { it.outputPath == null }})")
            }
        }
    }
}
