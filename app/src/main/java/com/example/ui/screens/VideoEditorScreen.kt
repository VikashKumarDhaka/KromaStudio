package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

import androidx.core.content.ContextCompat
import com.example.R
import com.example.model.AspectRatioOption
import com.example.model.EqualizerState
import com.example.model.ScopeMode
import com.example.model.SpeedRampPreset
import com.example.model.TransitionType
import com.example.model.VideoClipItem
import com.example.model.VideoColorGrade
import com.example.model.VideoToolTab
import com.example.model.WorkspaceMode
import com.example.model.formatDurationShort
import com.example.model.formatTimecode
import com.example.ui.StudioUiState
import com.example.ui.components.StudioBadge
import com.example.ui.components.StudioScopeView
import com.example.ui.components.StudioSlider
import com.example.ui.components.WorkspaceModeToggle
import com.example.ui.theme.TrackAudioEmerald
import com.example.ui.theme.TrackCaptionViolet
import com.example.ui.theme.TrackOverlayCyan
import com.example.ui.theme.TrackVideoBlue
import kotlinx.coroutines.delay

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.Slider
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.model.AudioTrackItem
import com.example.model.VideoProjectState
import com.example.ui.components.TimelinePreview
@Composable
fun VideoEditorScreen(
    uiState: StudioUiState,
    onBack: () -> Unit,
    onWorkspaceModeChange: (WorkspaceMode) -> Unit,
    onAddClipClick: () -> Unit,
    onSelectClip: (String) -> Unit,
    onSeek: (Long) -> Unit,
    onTogglePlay: () -> Unit,
    onPlaybackPosition: (Long) -> Unit,
    onPlaybackStopped: () -> Unit,
    onSplitClip: () -> Unit,
    onFreezeFrame: () -> Unit,
    onDuplicateClip: () -> Unit,
    onDeleteClip: () -> Unit,
    onMoveClip: (Int) -> Unit,
    onUpdateSelectedClip: ((VideoClipItem) -> VideoClipItem, String) -> Unit,
    onUpdateColorGrade: ((VideoColorGrade) -> VideoColorGrade) -> Unit,
    onUpdateEqualizer: ((EqualizerState) -> EqualizerState) -> Unit,
    onUpdateProject: ((VideoProjectState) -> VideoProjectState, String) -> Unit,
    onAddAudio: () -> Unit,
    onUpdateAudioTrack: (String, (AudioTrackItem) -> AudioTrackItem) -> Unit,
    onRemoveAudioTrack: (String) -> Unit,
    onAddSubtitle: (String, Long, String) -> Unit,
    onDeleteSubtitle: (String) -> Unit,
    onImportSrt: (String) -> Unit,
    onExportSrt: () -> Unit,
    onSpeakTts: (String) -> Unit,
    onToggleVoiceover: () -> Unit,
    onExtractFrame: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onOpenExport: () -> Unit,
    onStatusMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val state = uiState.videoState
    val total = state.totalDurationMs.coerceAtLeast(1L)
    val clip = state.clips.firstOrNull { it.id == uiState.selectedClipId } ?: state.clips.firstOrNull()
    var tab by remember { mutableStateOf(VideoToolTab.EDIT) }
    val tabs = remember(uiState.workspaceMode) {
        VideoToolTab.entries.filter { uiState.workspaceMode == WorkspaceMode.PRO || !it.proOnly }
    }
    LaunchedEffect(tabs) { if (tab !in tabs) tab = VideoToolTab.EDIT }
    var zoom by remember { mutableFloatStateOf(1f) }
    var showSrt by remember { mutableStateOf(false) }
    var srtDraft by remember { mutableStateOf("") }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) onToggleVoiceover() else onStatusMessage("Microphone access is required for recording.")
    }

    val transport: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(formatTimecode(uiState.playheadMs, state.targetFps), style = MaterialTheme.typography.titleSmall)
                Text("of ${formatDurationShort(total)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { onSeek(uiState.playheadMs - 100L) }) {
                Icon(Icons.Default.SkipPrevious, "Back 100 ms")
            }
            IconButton(onClick = onTogglePlay, enabled = state.clips.isNotEmpty() && !uiState.exportState.isExporting && !uiState.isRecordingVoiceover,
                modifier = Modifier.testTag("video_play_pause_button")) {
                Icon(if (uiState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    if (uiState.isPlaying) "Pause preview" else "Play preview", tint = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = { onSeek(uiState.playheadMs + 100L) }) {
                Icon(Icons.Default.SkipNext, "Forward 100 ms")
            }
            IconButton(onClick = onSplitClip, enabled = clip != null, modifier = Modifier.testTag("video_split_button")) {
                Icon(Icons.Default.ContentCut, "Split at playhead")
            }
            IconButton(onClick = onExtractFrame, enabled = clip != null, modifier = Modifier.testTag("video_extract_frame_button")) {
                Icon(Icons.Default.CameraAlt, "Save source frame")
            }
        }
    }

    val tools: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { maxPanelHeight ->
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                tabs.forEach { item ->
                    FilterChip(selected = tab == item, onClick = { tab = item },
                        label = { Text(item.label) }, modifier = Modifier.testTag("video_tab_${item.name.lowercase()}"))
                }
                WorkspaceModeToggle(mode = uiState.workspaceMode, onModeChange = onWorkspaceModeChange)
            }
            Column(Modifier.fillMaxWidth().heightIn(max = maxPanelHeight)
                .verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (tab) {
                    VideoToolTab.EDIT -> {
                        VideoEditPanel(clip, onSplitClip, onFreezeFrame, onDuplicateClip, onDeleteClip,
                            onUpdateSelectedClip, zoom) { zoom = it }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onMoveClip(-1) }, enabled = clip != null) { Text("Move earlier") }
                            OutlinedButton(onClick = { onMoveClip(1) }, enabled = clip != null) { Text("Move later") }
                        }
                        Text("Output aspect", style = MaterialTheme.typography.titleSmall)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AspectRatioOption.entries.filter { it.ratio != null }.forEach { aspect ->
                                FilterChip(selected = state.aspectRatio == aspect,
                                    onClick = { onUpdateProject({ it.copy(aspectRatio = aspect) }, "Aspect ratio") },
                                    label = { Text(aspect.label) })
                            }
                        }
                        if (clip != null) {
                            StudioSlider("Clip volume", clip.volume * 100f, 0f..100f, defaultValue = 100f,
                                formatValue = { "%.0f%%".format(it) }) { value ->
                                onUpdateSelectedClip({ it.copy(volume = value / 100f) }, "Clip volume")
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Mute clip", Modifier.weight(1f))
                                Switch(checked = clip.isMuted, onCheckedChange = { muted -> onUpdateSelectedClip({ it.copy(isMuted = muted) }, "Mute clip") })
                            }
                        }
                    }
                    VideoToolTab.SPEED -> VideoSpeedPanel(clip, onUpdateSelectedClip)
                    VideoToolTab.COLOR -> VideoColorPanel(state.colorGrade, onUpdateColorGrade)
                    VideoToolTab.TRANSITION -> VideoTransitionPanel(clip, state.clips.indexOfFirst { it.id == clip?.id } > 0, onUpdateSelectedClip)
                    VideoToolTab.OVERLAY -> {
                        Text("Picture-in-picture, chroma key and stabilization are not yet rendered. Existing project settings can be removed to export the supported edit.",
                            style = MaterialTheme.typography.bodySmall)
                        if (state.overlayClips.isNotEmpty()) OutlinedButton(onClick = { onUpdateProject({ it.copy(overlayClips = emptyList()) }, "Remove overlays") }) { Text("Clear overlays") }
                        if (clip?.chromaKeyEnabled == true || clip?.stabilizationEnabled == true) {
                            OutlinedButton(onClick = { onUpdateSelectedClip({ it.copy(chromaKeyEnabled = false, stabilizationEnabled = false) }, "Clear unsupported effects") }) { Text("Clear clip effects") }
                        }
                    }
                    VideoToolTab.KEYFRAME -> {
                        Text("Animated keyframe rendering is not yet available.", style = MaterialTheme.typography.bodySmall)
                        if (clip?.keyframes?.isNotEmpty() == true) OutlinedButton(onClick = { onUpdateSelectedClip({ it.copy(keyframes = emptyList()) }, "Clear keyframes") }) { Text("Clear saved keyframes") }
                    }
                    VideoToolTab.CAPTIONS -> {
                        var title by remember(state.titleOverlayText) { mutableStateOf(state.titleOverlayText) }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Video title") }, modifier = Modifier.weight(1f), singleLine = true)
                            Button(onClick = { onUpdateProject({ it.copy(titleOverlayText = title.trim()) }, "Title") }) { Text("Apply") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("Static", "Fade").forEach { animation ->
                                FilterChip(selected = state.titleAnimation == animation,
                                    onClick = { onUpdateProject({ it.copy(titleAnimation = animation) }, "Title animation") },
                                    label = { Text(animation) })
                            }
                        }
                        VideoCaptionsPanel(state.subtitles, onAddSubtitle, onDeleteSubtitle, { showSrt = true }, onExportSrt, onSpeakTts)
                    }
                    VideoToolTab.AUDIO -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onAddAudio) { Text("Add audio") }
                            Button(onClick = {
                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) onToggleVoiceover()
                                else micPermission.launch(Manifest.permission.RECORD_AUDIO)
                            }, modifier = Modifier.testTag("record_voiceover_button")) {
                                Text(if (uiState.isRecordingVoiceover) "Stop recording" else "Voiceover")
                            }
                        }
                        StudioSlider("Master volume", state.masterVolume * 100f, 0f..100f, defaultValue = 100f,
                            formatValue = { "%.0f%%".format(it) }) { value -> onUpdateProject({ it.copy(masterVolume = value / 100f) }, "Master volume") }
                        AudioTrackControls(state, onUpdateAudioTrack, onRemoveAudioTrack)
                        VideoEqualizerControls(state.equalizer, onUpdateEqualizer)
                    }
                    VideoToolTab.SCOPES -> Text("Live scopes will be enabled after a decoded-frame measurement path is verified. No simulated waveform or vectorscope is shown.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    BoxWithConstraints(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLowest)) {
        val wide = maxWidth >= 620.dp && maxWidth > maxHeight
        val panelHeight = (maxHeight * .25f).coerceIn(100.dp, 210.dp)
        val timelineHeight = (maxHeight * .23f).coerceIn(112.dp, 176.dp)
        val widePanelHeight = (maxHeight - timelineHeight - 122.dp).coerceAtLeast(90.dp)
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("video_back_button")) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back)) }
                Column(Modifier.weight(1f)) {
                    Text(uiState.activeProject?.title ?: "Video editor", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${state.aspectRatio.label} · ${state.clips.size} clips", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onUndo, enabled = uiState.videoCanUndo) { Icon(Icons.AutoMirrored.Filled.Undo, "Undo") }
                IconButton(onClick = onRedo, enabled = uiState.videoCanRedo) { Icon(Icons.AutoMirrored.Filled.Redo, "Redo") }
                Button(onClick = onOpenExport, enabled = state.clips.isNotEmpty() && !uiState.isRecordingVoiceover, modifier = Modifier.testTag("video_export_button").padding(end = 4.dp)) { Text("Export") }
            }
            if (wide) {
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    Column(Modifier.weight(1f).fillMaxSize()) {
                        TimelinePreview(state, uiState.playheadMs, uiState.videoSeekRevision, uiState.isPlaying,
                            !uiState.exportState.isExporting, onPlaybackPosition, onPlaybackStopped,
                            Modifier.fillMaxWidth().weight(1f))
                        transport()
                    }
                    Column(Modifier.weight(1f).fillMaxSize()) {
                        EditorTimeline(state, uiState.selectedClipId, uiState.playheadMs, zoom, onAddClipClick, onSelectClip, onSeek, Modifier.fillMaxWidth().height(timelineHeight))
                        tools(widePanelHeight)
                    }
                }
            } else {
                TimelinePreview(state, uiState.playheadMs, uiState.videoSeekRevision, uiState.isPlaying,
                    !uiState.exportState.isExporting, onPlaybackPosition, onPlaybackStopped,
                    Modifier.fillMaxWidth().weight(1f))
                transport()
                EditorTimeline(state, uiState.selectedClipId, uiState.playheadMs, zoom, onAddClipClick, onSelectClip, onSeek, Modifier.fillMaxWidth().height(timelineHeight))
                tools(panelHeight)
            }
        }
    }

    if (showSrt) AlertDialog(onDismissRequest = { showSrt = false },
        title = { Text("Import SRT") },
        text = { OutlinedTextField(value = srtDraft, onValueChange = { srtDraft = it }, minLines = 4, label = { Text("Paste subtitle text") }) },
        confirmButton = { TextButton(onClick = { onImportSrt(srtDraft); showSrt = false; srtDraft = "" }) { Text("Import") } },
        dismissButton = { TextButton(onClick = { showSrt = false }) { Text("Cancel") } })
}

@Composable
private fun EditorTimeline(state: VideoProjectState, selected: String?, timeMs: Long, zoom: Float,
    onAdd: () -> Unit, onSelect: (String) -> Unit, onSeek: (Long) -> Unit, modifier: Modifier) {
    val total = state.totalDurationMs.coerceAtLeast(1L)
    Column(modifier.background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Slider(value = timeMs.coerceIn(0, total).toFloat(), onValueChange = { onSeek(it.toLong()) },
                valueRange = 0f..total.toFloat(), modifier = Modifier.weight(1f).semantics { contentDescription = "Timeline playhead" })
            IconButton(onClick = onAdd, modifier = Modifier.testTag("timeline_add_clip_button")) { Icon(Icons.Default.Add, "Add video clip") }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val contentWidth = maxWidth * zoom.coerceIn(1f, 4f)
            val horizontal = rememberScrollState()
            val vertical = rememberScrollState()
            Box(Modifier.fillMaxSize().horizontalScroll(horizontal).verticalScroll(vertical)) {
                Column(Modifier.width(contentWidth), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth().height(32.dp)) {
                        state.clips.forEach { clip ->
                            Box(Modifier.weight(clip.effectiveDurationMs.coerceAtLeast(1L).toFloat()).fillMaxSize()
                                .padding(end = 1.dp).clip(RoundedCornerShape(5.dp))
                                .background(if (clip.id == selected) TrackVideoBlue else TrackVideoBlue.copy(alpha = .45f))
                                .clickable { onSelect(clip.id) }.padding(horizontal = 4.dp), contentAlignment = Alignment.CenterStart) {
                                Text(clip.name, style = MaterialTheme.typography.labelSmall,
                                    color = if (clip.id == selected) Color.Black else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    state.audioTracks.forEach { track ->
                        val start = (track.startMs.toDouble() / total).coerceIn(0.0, 1.0).toFloat()
                        val span = (track.durationMs.toDouble() / total).coerceIn(0.0, (1f-start).toDouble()).toFloat()
                        Box(Modifier.fillMaxWidth().height(23.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))) {
                            if (span > 0f) Box(Modifier.offset(x = contentWidth * start).width(contentWidth * span).fillMaxSize()
                                .clip(RoundedCornerShape(4.dp)).background(TrackAudioEmerald.copy(alpha = if (track.isMuted) .25f else .75f))
                                .padding(horizontal = 4.dp), contentAlignment = Alignment.CenterStart) {
                                Text(track.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall, color = Color.Black)
                            }
                        }
                    }
                    if (state.subtitles.isNotEmpty()) {
                        Box(Modifier.fillMaxWidth().height(23.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))) {
                            state.subtitles.forEach { cue ->
                                val start = (cue.startMs.toDouble() / total).coerceIn(0.0, 1.0).toFloat()
                                val span = ((cue.endMs - cue.startMs).toDouble() / total).coerceIn(0.0, (1f-start).toDouble()).toFloat()
                                if (span > 0f) Box(Modifier.offset(x = contentWidth * start).width(contentWidth * span).height(23.dp)
                                    .clip(RoundedCornerShape(4.dp)).background(TrackCaptionViolet.copy(alpha = .8f)).padding(horizontal = 4.dp), contentAlignment = Alignment.CenterStart) {
                                    Text(cue.text, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall, color = Color.White)
                                }
                            }
                        }
                    }
                }
                Canvas(Modifier.matchParentSize()) {
                    val x = size.width * (timeMs.toFloat() / total).coerceIn(0f, 1f)
                    drawLine(Color(0xFFFFB74D), Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
                }
            }
        }
    }
}

@Composable
private fun AudioTrackControls(state: VideoProjectState, onUpdate: (String, (AudioTrackItem) -> AudioTrackItem) -> Unit, onRemove: (String) -> Unit) {
    var selectedId by remember { mutableStateOf<String?>(null) }
    if (state.audioTracks.isEmpty()) {
        Text("Add audio or record a voiceover to mix with the clip audio.", style = MaterialTheme.typography.bodySmall)
        return
    }
    val track = state.audioTracks.firstOrNull { it.id == selectedId } ?: state.audioTracks.first()
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        state.audioTracks.forEach { item ->
            FilterChip(selected = item.id == track.id, onClick = { selectedId = item.id }, label = { Text(item.name) })
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(track.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        Text("Mute")
        Switch(checked = track.isMuted, onCheckedChange = { v -> onUpdate(track.id) { it.copy(isMuted = v) } })
        IconButton(onClick = { onRemove(track.id) }) { Icon(Icons.Default.Delete, "Remove audio track") }
    }
    val total = state.totalDurationMs
    StudioSlider("Track volume", track.volume * 100f, 0f..100f, defaultValue = 85f, formatValue = { "%.0f%%".format(it) }) { v ->
        onUpdate(track.id) { it.copy(volume = v / 100f) }
    }
    if (total > 1L) StudioSlider("Start on timeline", track.startMs.toFloat(), 0f..(total - 1L).toFloat(),
        formatValue = { formatDurationShort(it.toLong()) }) { value ->
        val start = value.toLong()
        onUpdate(track.id) { it.copy(startMs = start, durationMs = minOf(it.durationMs, total - start).coerceAtLeast(1L)) }
    }
    if (track.sourceDurationMs > 1L) StudioSlider("Source trim in", track.sourceStartMs.toFloat(), 0f..(track.sourceDurationMs - 1L).toFloat(),
        formatValue = { formatDurationShort(it.toLong()) }) { value ->
        val start = value.toLong()
        onUpdate(track.id) { it.copy(sourceStartMs = start, durationMs = minOf(it.durationMs, it.sourceDurationMs - start).coerceAtLeast(1)) }
    }
    val maxLength = minOf(track.sourceDurationMs - track.sourceStartMs, total - track.startMs).coerceAtLeast(1L)
    if (maxLength > 1L) StudioSlider("Track length", track.durationMs.toFloat().coerceAtMost(maxLength.toFloat()), 1f..maxLength.toFloat(),
        formatValue = { formatDurationShort(it.toLong()) }) { v -> onUpdate(track.id) { it.copy(durationMs = v.toLong()) } }
    val fadeLimit = track.durationMs.coerceIn(1L, 5000L).toFloat()
    StudioSlider("Fade in", track.fadeInMs.toFloat().coerceAtMost(fadeLimit), 0f..fadeLimit, formatValue = { "%.1fs".format(it/1000f) }) { v -> onUpdate(track.id) { it.copy(fadeInMs = v.toLong()) } }
    StudioSlider("Fade out", track.fadeOutMs.toFloat().coerceAtMost(fadeLimit), 0f..fadeLimit, formatValue = { "%.1fs".format(it/1000f) }) { v -> onUpdate(track.id) { it.copy(fadeOutMs = v.toLong()) } }
    if (track.autoDucking || track.noiseReduction != 0f) OutlinedButton(onClick = { onUpdate(track.id) { it.copy(autoDucking = false, noiseReduction = 0f) } }) { Text("Clear unimplemented audio effects") }
}

@Composable
private fun VideoEqualizerControls(eq: EqualizerState, onUpdate: ((EqualizerState) -> EqualizerState) -> Unit) {
    Text("Timeline equalizer", style = MaterialTheme.typography.titleSmall)
    fun db(v: Float) = "%+.1f dB".format(v)
    StudioSlider("60 Hz", eq.band60Hz, -12f..12f, formatValue = ::db) { v -> onUpdate { it.copy(band60Hz = v) } }
    StudioSlider("230 Hz", eq.band230Hz, -12f..12f, formatValue = ::db) { v -> onUpdate { it.copy(band230Hz = v) } }
    StudioSlider("910 Hz", eq.band910Hz, -12f..12f, formatValue = ::db) { v -> onUpdate { it.copy(band910Hz = v) } }
    StudioSlider("3.6 kHz", eq.band3_6kHz, -12f..12f, formatValue = ::db) { v -> onUpdate { it.copy(band3_6kHz = v) } }
    StudioSlider("14 kHz", eq.band14kHz, -12f..12f, formatValue = ::db) { v -> onUpdate { it.copy(band14kHz = v) } }
}

@Composable
private fun VideoEditPanel(
    clip: VideoClipItem?,
    onSplit: () -> Unit,
    onFreeze: () -> Unit,
    onDup: () -> Unit,
    onDelete: () -> Unit,
    onUpdateClip: ((VideoClipItem) -> VideoClipItem, String) -> Unit,
    zoom: Float,
    onZoomChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onSplit) { Text("Split") }
            OutlinedButton(onClick = onFreeze) { Text("Freeze 2s") }
            OutlinedButton(onClick = onDup) { Text("Duplicate") }
            if (clip?.isReversed == true) OutlinedButton(onClick = { onUpdateClip({ it.copy(isReversed = false) }, "Clear reverse") }) { Text("Clear reverse") }
            OutlinedButton(onClick = onDelete) { Text("Delete") }
        }
        if (clip != null && !clip.isFreezeFrame && clip.sourceDurationMs > 250L) {
            StudioSlider("Trim In", clip.trimStartMs.toFloat(), 0f..(clip.sourceDurationMs - 250L).toFloat(), defaultValue = 0f, formatValue = { formatDurationShort(it.toLong()) }) { v ->
                onUpdateClip({ it.copy(trimStartMs = v.toLong().coerceIn(0L, (it.trimEndMs - 250L).coerceAtLeast(0L))) }, "Trim In")
            }
            StudioSlider("Trim Out", clip.trimEndMs.toFloat(), 250f..clip.sourceDurationMs.toFloat(), defaultValue = clip.sourceDurationMs.toFloat(), formatValue = { formatDurationShort(it.toLong()) }) { v ->
                onUpdateClip({ it.copy(trimEndMs = v.toLong().coerceIn((it.trimStartMs + 250L).coerceAtMost(it.sourceDurationMs), it.sourceDurationMs)) }, "Trim Out")
            }
        }
        StudioSlider("Timeline Zoom", zoom, 1f..4f, defaultValue = 1f, formatValue = { "%.1f×".format(it) }, onValueChange = onZoomChange)
    }
}

@Composable
private fun VideoSpeedPanel(
    clip: VideoClipItem?,
    onUpdateClip: ((VideoClipItem) -> VideoClipItem, String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Playback speed", style = MaterialTheme.typography.titleSmall)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SpeedRampPreset.entries.forEach { preset ->
                FilterChip(
                    selected = clip?.speedRamp == preset,
                    onClick = { onUpdateClip({ it.copy(speed = preset.speedMultiplier, speedRamp = preset) }, "Speed ${preset.label}") },
                    label = { Text(if (preset == SpeedRampPreset.MONTAGE || preset == SpeedRampPreset.HERO) "${preset.speedMultiplier}×" else preset.label, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }
        if (clip != null) {
            StudioSlider("Custom Speed", clip.speed, 0.25f..4f, defaultValue = 1f, formatValue = { "%.2f×".format(it) }) { v ->
                onUpdateClip({ it.copy(speed = v) }, "Speed")
            }
        }
    }
}

@Composable
private fun VideoColorPanel(
    grade: VideoColorGrade,
    onUpdate: ((VideoColorGrade) -> VideoColorGrade) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        StudioSlider("Exposure", grade.exposure, -2f..2f, formatValue = { "%+.2f EV".format(it) }) { v -> onUpdate { it.copy(exposure = v) } }
        StudioSlider("Contrast", grade.contrast, -100f..100f) { v -> onUpdate { it.copy(contrast = v) } }
        StudioSlider("Saturation", grade.saturation, -100f..100f) { v -> onUpdate { it.copy(saturation = v) } }
        StudioSlider("Temperature", grade.temperature, -100f..100f) { v -> onUpdate { it.copy(temperature = v) } }
        StudioSlider("Tint", grade.tint, -100f..100f) { v -> onUpdate { it.copy(tint = v) } }
        StudioSlider("Highlights", grade.highlights, -100f..100f) { v -> onUpdate { it.copy(highlights = v) } }
        StudioSlider("Shadows", grade.shadows, -100f..100f) { v -> onUpdate { it.copy(shadows = v) } }
        if (grade.denoise != 0f) OutlinedButton(onClick = { onUpdate { it.copy(denoise = 0f) } }) { Text("Clear unsupported denoise") }
        StudioSlider("Vignette", grade.vignette, -100f..100f) { v -> onUpdate { it.copy(vignette = v) } }
    }
}

@Composable
private fun VideoTransitionPanel(
    clip: VideoClipItem?,
    hasPrevious: Boolean,
    onUpdateClip: ((VideoClipItem) -> VideoClipItem, String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!hasPrevious) Text("Select the second or a later clip to set its incoming transition.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(TransitionType.NONE, TransitionType.DIP_TO_BLACK).forEach { transition ->
                FilterChip(selected = clip?.transitionIn == transition, enabled = hasPrevious,
                    onClick = { onUpdateClip({ it.copy(transitionIn = transition) }, "Transition") },
                    label = { Text(transition.label) })
            }
        }
        if (hasPrevious && clip?.transitionIn == TransitionType.DIP_TO_BLACK) {
            StudioSlider("Dip duration", clip.transitionDurationMs.toFloat(), 100f..4000f, defaultValue = 500f,
                formatValue = { "%.1fs".format(it / 1000f) }) { value ->
                onUpdateClip({ it.copy(transitionDurationMs = value.toLong()) }, "Dip duration")
            }
            Text("Video fades to black at the cut; clip timing and audio stay unchanged.", style = MaterialTheme.typography.bodySmall)
        }
        if (hasPrevious && clip != null && clip.transitionIn !in setOf(TransitionType.NONE, TransitionType.DIP_TO_BLACK))
            Text("This saved transition is not rendered yet. Select Cut or Dip Black to export.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun VideoCaptionsPanel(
    subtitles: List<com.example.model.SubtitleCue>,
    onAddSubtitle: (String, Long, String) -> Unit,
    onDeleteSubtitle: (String) -> Unit,
    onOpenImportSrt: () -> Unit,
    onExportSrt: () -> Unit,
    onSpeakTts: (String) -> Unit
) {
    var draft by remember { mutableStateOf("") }
    var style by remember { mutableStateOf("Clean") }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text("Caption at playhead…") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(onClick = { onAddSubtitle(draft, 2800L, style); draft = "" }) { Text("Add") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Clean", "Cinema", "BoldYellow").forEach { st ->
                FilterChip(selected = style == st, onClick = { style = st }, label = { Text(st, style = MaterialTheme.typography.labelSmall) })
            }
            OutlinedButton(onClick = onOpenImportSrt) { Text("Import SRT") }
            OutlinedButton(onClick = onExportSrt) { Text("Export SRT") }
        }
        subtitles.forEach { cue ->
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${formatDurationShort(cue.startMs)}: ${cue.text}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Row {
                    IconButton(onClick = { onSpeakTts(cue.text) }) {
                        Icon(Icons.Default.RecordVoiceOver, contentDescription = "Preview TTS voiceover", modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = { onDeleteSubtitle(cue.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete caption", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

