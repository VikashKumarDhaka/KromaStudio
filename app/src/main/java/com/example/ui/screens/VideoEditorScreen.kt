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

@Composable
fun VideoEditorScreen(
    uiState: StudioUiState,
    onBack: () -> Unit,
    onWorkspaceModeChange: (WorkspaceMode) -> Unit,
    onAddClipClick: () -> Unit,
    onSelectClip: (String) -> Unit,
    onSeek: (Long) -> Unit,
    onTogglePlay: () -> Unit,
    onSplitClip: () -> Unit,
    onFreezeFrame: () -> Unit,
    onDuplicateClip: () -> Unit,
    onDeleteClip: () -> Unit,
    onUpdateSelectedClip: ((VideoClipItem) -> VideoClipItem, String) -> Unit,
    onAddPip: () -> Unit,
    onToggleKeyframe: () -> Unit,
    onUpdateColorGrade: ((VideoColorGrade) -> VideoColorGrade) -> Unit,
    onUpdateEqualizer: ((EqualizerState) -> EqualizerState) -> Unit,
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
    val vState = uiState.videoState
    val totalMs = vState.totalDurationMs
    val selectedClip = vState.clips.firstOrNull { it.id == uiState.selectedClipId } ?: vState.clips.firstOrNull()

    val availableTabs = remember(uiState.workspaceMode) {
        VideoToolTab.entries.filter { uiState.workspaceMode == WorkspaceMode.PRO || !it.proOnly }
    }
    var activeTab by remember { mutableStateOf(VideoToolTab.EDIT) }
    if (activeTab !in availableTabs) activeTab = VideoToolTab.EDIT

    var scopeMode by remember { mutableStateOf(ScopeMode.HISTOGRAM) }
    var timelineZoom by remember { mutableFloatStateOf(1f) }
    var showImportSrtDialog by remember { mutableStateOf(false) }
    var srtDraft by remember { mutableStateOf("") }

    // Runtime permission launcher for Voiceover recording (RECORD_AUDIO)
    val micPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onToggleVoiceover()
        else onStatusMessage("Microphone permission is required for voiceover recording.")
    }

    // Playhead playback ticker
    LaunchedEffect(uiState.isPlaying, totalMs) {
        if (uiState.isPlaying) {
            while (true) {
                delay(50)
                val next = uiState.playheadMs + 50L
                if (next >= totalMs) {
                    onSeek(0L)
                } else {
                    onSeek(next)
                }
            }
        }
    }

    val activeCue = remember(vState.subtitles, uiState.playheadMs) {
        vState.subtitles.firstOrNull { uiState.playheadMs in it.startMs..it.endMs }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
    ) {
        // Top Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("video_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                }
                Column(modifier = Modifier.width(108.dp)) {
                    Text(uiState.activeProject?.title ?: "Video", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${vState.aspectRatio.label} · ${vState.targetFps}fps", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onUndo, enabled = uiState.videoCanUndo) {
                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.cd_undo))
                }
                IconButton(onClick = onRedo, enabled = uiState.videoCanRedo) {
                    Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = stringResource(R.string.cd_redo))
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = TrackVideoBlue,
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .clickable(onClick = onOpenExport)
                        .testTag("video_export_button")
                ) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color(0xFF0E0E11))
                        Text("Export", style = MaterialTheme.typography.labelLarge, color = Color(0xFF0E0E11))
                    }
                }
            }
        }

        // Video Monitor Preview Canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color(0xFF0A0A0D)),
            contentAlignment = Alignment.Center
        ) {
            uiState.videoPreviewFrame?.let { frame ->
                Image(
                    bitmap = frame.asImageBitmap(),
                    contentDescription = stringResource(R.string.cd_video_preview),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(8.dp)
                )
            } ?: Text("Import a video clip to begin editing", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            // Active Subtitle Overlay
            if (activeCue != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 24.dp, vertical = 18.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            when (activeCue.stylePreset) {
                                "BoldYellow" -> Color.Black.copy(alpha = 0.72f)
                                "Cinema" -> Color.Transparent
                                else -> Color.Black.copy(alpha = 0.62f)
                            }
                        )
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = activeCue.text,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (activeCue.stylePreset == "BoldYellow") Color(0xFFF5D547) else Color.White
                    )
                }
            }

            // Mode Toggle Top-Left
            Row(
                modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WorkspaceModeToggle(mode = uiState.workspaceMode, onModeChange = onWorkspaceModeChange)
            }

            // Scopes Preview Top-Right when in SCOPES tab
            if (activeTab == VideoToolTab.SCOPES) {
                StudioScopeView(
                    histogram = uiState.videoHistogram,
                    scopeMode = scopeMode,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .size(width = 132.dp, height = 84.dp)
                )
            }
        }

        // Frame-Accurate Transport Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${formatTimecode(uiState.playheadMs, vState.targetFps)} / ${formatTimecode(totalMs, vState.targetFps)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onSeek(uiState.playheadMs - 100L) }) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = "Step back frame", modifier = Modifier.size(20.dp))
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(38.dp)
                        .clickable(onClick = onTogglePlay)
                        .testTag("video_play_pause_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (uiState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = stringResource(R.string.cd_play_pause),
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
                IconButton(onClick = { onSeek(uiState.playheadMs + 100L) }) {
                    Icon(Icons.Default.SkipNext, contentDescription = "Step forward frame", modifier = Modifier.size(20.dp))
                }
            }
            Row {
                IconButton(onClick = onSplitClip, modifier = Modifier.testTag("video_split_button")) {
                    Icon(Icons.Default.ContentCut, contentDescription = stringResource(R.string.cd_split_clip), modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onExtractFrame, modifier = Modifier.testTag("video_extract_frame_button")) {
                    Icon(Icons.Default.CameraAlt, contentDescription = "Extract frame PNG", modifier = Modifier.size(18.dp))
                }
            }
        }

        // Multi-Track Visual Timeline (Video, PIP Overlay, Audio/Voiceover, Subtitles)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                .pointerInput(totalMs) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        val frac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onSeek((frac * totalMs).toLong())
                    }
                }
        ) {
            val timelineScroll = rememberScrollState()
            val trackWidthDp = (380f * timelineZoom).coerceAtLeast(360f).dp
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .horizontalScroll(timelineScroll)
                    .padding(vertical = 6.dp, horizontal = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                // Track 1: Main Video Clips
                Row(
                    modifier = Modifier.width(trackWidthDp).height(34.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    vState.clips.forEach { clip ->
                        val weight = (clip.effectiveDurationMs.toFloat() / totalMs.coerceAtLeast(1L)).coerceAtLeast(0.12f)
                        val selected = clip.id == uiState.selectedClipId
                        Box(
                            modifier = Modifier
                                .weight(weight)
                                .fillMaxSize()
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (selected) TrackVideoBlue.copy(alpha = 0.42f) else TrackVideoBlue.copy(alpha = 0.22f))
                                .border(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else TrackVideoBlue, RoundedCornerShape(6.dp))
                                .clickable { onSelectClip(clip.id) }
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                text = "${clip.name} (${formatDurationShort(clip.effectiveDurationMs)})",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .size(width = 32.dp, height = 34.dp)
                            .clickable(onClick = onAddClipClick)
                            .testTag("timeline_add_clip_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Add, contentDescription = "Add clip", modifier = Modifier.size(16.dp))
                        }
                    }
                }

                // Track 2: PIP / Overlay Track
                Row(
                    modifier = Modifier
                        .width(trackWidthDp)
                        .height(22.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f))
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("PIP", style = MaterialTheme.typography.labelSmall, color = TrackOverlayCyan)
                    vState.overlayClips.forEach { pip ->
                        StudioBadge(text = pip.name, color = TrackOverlayCyan)
                    }
                    if (vState.overlayClips.isEmpty()) {
                        Text("No overlays", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                    }
                }

                // Track 3: Audio & Voiceover Track with beat sync ticks
                Box(
                    modifier = Modifier
                        .width(trackWidthDp)
                        .height(28.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(TrackAudioEmerald.copy(alpha = 0.14f))
                        .border(0.5.dp, TrackAudioEmerald.copy(alpha = 0.5f), RoundedCornerShape(5.dp))
                        .padding(horizontal = 6.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val mid = size.height / 2f
                        // Subtle waveform bars
                        val bars = 64
                        for (i in 0 until bars) {
                            val x = i * (w / bars)
                            val amp = ((kotlin.math.sin(i * 0.7) * 0.5 + 0.5) * 0.75 + 0.15).toFloat() * mid
                            drawLine(TrackAudioEmerald.copy(alpha = 0.55f), Offset(x, mid - amp), Offset(x, mid + amp), 2f)
                        }
                        // Beat markers
                        vState.audioTracks.flatMap { it.beatSyncMarkersMs }.forEach { bm ->
                            val bx = (bm.toFloat() / totalMs.coerceAtLeast(1L)) * w
                            drawCircle(Color(0xFFE8A838), 3.5f, Offset(bx, 4f))
                        }
                    }
                    Text(
                        text = if (vState.audioTracks.isEmpty()) "Audio / Voiceover Track" else vState.audioTracks.joinToString(" · ") { it.name },
                        style = MaterialTheme.typography.labelSmall,
                        color = TrackAudioEmerald,
                        modifier = Modifier.align(Alignment.CenterStart),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Track 4: Subtitles Track
                Row(
                    modifier = Modifier
                        .width(trackWidthDp)
                        .height(22.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(TrackCaptionViolet.copy(alpha = 0.14f))
                        .border(0.5.dp, TrackCaptionViolet.copy(alpha = 0.4f), RoundedCornerShape(5.dp))
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("SRT", style = MaterialTheme.typography.labelSmall, color = TrackCaptionViolet)
                    vState.subtitles.take(4).forEach { cue ->
                        Text(cue.text, style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (vState.subtitles.isEmpty()) {
                        Text("Tap Captions tab to add or import .SRT", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                    }
                }
            }

            // Global Playhead Line
            val playheadFraction = (uiState.playheadMs.toFloat() / totalMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val px = size.width * playheadFraction
                drawLine(Color(0xFFE8A838), Offset(px, 0f), Offset(px, size.height), strokeWidth = 3f)
                drawCircle(Color(0xFFE8A838), 6f, Offset(px, 6f))
            }
        }

        // Bottom Tool Dock
        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(152.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    when (activeTab) {
                        VideoToolTab.EDIT -> VideoEditPanel(selectedClip, onSplitClip, onFreezeFrame, onDuplicateClip, onDeleteClip, onUpdateSelectedClip, timelineZoom) { timelineZoom = it }
                        VideoToolTab.SPEED -> VideoSpeedPanel(selectedClip, onUpdateSelectedClip)
                        VideoToolTab.COLOR -> VideoColorPanel(vState.colorGrade, onUpdateColorGrade)
                        VideoToolTab.TRANSITION -> VideoTransitionPanel(selectedClip, onUpdateSelectedClip)
                        VideoToolTab.OVERLAY -> VideoOverlayPanel(selectedClip, onAddPip, onUpdateSelectedClip)
                        VideoToolTab.KEYFRAME -> VideoKeyframePanel(selectedClip, onToggleKeyframe)
                        VideoToolTab.CAPTIONS -> VideoCaptionsPanel(
                            subtitles = vState.subtitles,
                            onAddSubtitle = onAddSubtitle,
                            onDeleteSubtitle = onDeleteSubtitle,
                            onOpenImportSrt = { showImportSrtDialog = true },
                            onExportSrt = onExportSrt,
                            onSpeakTts = onSpeakTts
                        )
                        VideoToolTab.AUDIO -> VideoAudioPanel(
                            eq = vState.equalizer,
                            isRecording = uiState.isRecordingVoiceover,
                            onUpdateEq = onUpdateEqualizer,
                            onRecordClick = {
                                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                if (granted) onToggleVoiceover() else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        )
                        VideoToolTab.SCOPES -> VideoScopesPanel(scopeMode) { scopeMode = it }
                    }
                }

                // Tool Category Tab Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    availableTabs.forEach { tab ->
                        val selected = tab == activeTab
                        val icon = when (tab) {
                            VideoToolTab.EDIT -> Icons.Default.ContentCut
                            VideoToolTab.SPEED -> Icons.Default.Speed
                            VideoToolTab.COLOR -> Icons.Default.Tune
                            VideoToolTab.TRANSITION -> Icons.Default.AutoFixHigh
                            VideoToolTab.OVERLAY -> Icons.Default.Layers
                            VideoToolTab.KEYFRAME -> Icons.Default.Diamond
                            VideoToolTab.CAPTIONS -> Icons.Default.ClosedCaption
                            VideoToolTab.AUDIO -> Icons.Default.Equalizer
                            VideoToolTab.SCOPES -> Icons.Default.GraphicEq
                        }
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                .clickable { activeTab = tab }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .testTag("video_tab_${tab.name.lowercase()}"),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(icon, contentDescription = tab.label, modifier = Modifier.size(18.dp), tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(tab.label, style = MaterialTheme.typography.labelSmall, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    if (showImportSrtDialog) {
        AlertDialog(
            onDismissRequest = { showImportSrtDialog = false },
            title = { Text("Import .SRT Subtitle Text") },
            text = {
                OutlinedTextField(
                    value = srtDraft,
                    onValueChange = { srtDraft = it },
                    placeholder = { Text("1\n00:00:01,000 --> 00:00:04,000\nHello world") },
                    minLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onImportSrt(srtDraft)
                    showImportSrtDialog = false
                }) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { showImportSrtDialog = false }) { Text("Cancel") }
            }
        )
    }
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
            OutlinedButton(onClick = { onUpdateClip({ it.copy(isReversed = !it.isReversed) }, "Reverse") }) {
                Text(if (clip?.isReversed == true) "Reversed ✓" else "Reverse")
            }
            OutlinedButton(onClick = onDelete) { Text("Delete") }
        }
        if (clip != null && !clip.isFreezeFrame) {
            StudioSlider("Trim In", clip.trimStartMs.toFloat(), 0f..(clip.sourceDurationMs - 300L).coerceAtLeast(100L).toFloat(), defaultValue = 0f, formatValue = { formatDurationShort(it.toLong()) }) { v ->
                onUpdateClip({ it.copy(trimStartMs = v.toLong().coerceAtMost(it.trimEndMs - 250L)) }, "Trim In")
            }
            StudioSlider("Trim Out", clip.trimEndMs.toFloat(), 300f..clip.sourceDurationMs.coerceAtLeast(400L).toFloat(), defaultValue = clip.sourceDurationMs.toFloat(), formatValue = { formatDurationShort(it.toLong()) }) { v ->
                onUpdateClip({ it.copy(trimEndMs = v.toLong().coerceAtLeast(it.trimStartMs + 250L)) }, "Trim Out")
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
        Text("Speed & Curve Ramp", style = MaterialTheme.typography.titleSmall)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SpeedRampPreset.entries.forEach { preset ->
                FilterChip(
                    selected = clip?.speedRamp == preset,
                    onClick = { onUpdateClip({ it.copy(speed = preset.speedMultiplier, speedRamp = preset) }, "Speed ${preset.label}") },
                    label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) }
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
        StudioSlider("Vignette", grade.vignette, -100f..100f) { v -> onUpdate { it.copy(vignette = v) } }
    }
}

@Composable
private fun VideoTransitionPanel(
    clip: VideoClipItem?,
    onUpdateClip: ((VideoClipItem) -> VideoClipItem, String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Transition In", style = MaterialTheme.typography.titleSmall)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TransitionType.entries.forEach { t ->
                FilterChip(
                    selected = clip?.transitionIn == t,
                    onClick = { onUpdateClip({ it.copy(transitionIn = t) }, "Transition ${t.label}") },
                    label = { Text(t.label, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }
        if (clip != null && clip.transitionIn != TransitionType.NONE) {
            StudioSlider("Duration", clip.transitionDurationMs.toFloat(), 150f..2000f, defaultValue = 500f, formatValue = { "%.0f ms".format(it) }) { v ->
                onUpdateClip({ it.copy(transitionDurationMs = v.toLong()) }, "Transition Dur")
            }
        }
    }
}

@Composable
private fun VideoOverlayPanel(
    clip: VideoClipItem?,
    onAddPip: () -> Unit,
    onUpdateClip: ((VideoClipItem) -> VideoClipItem, String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onAddPip) { Text("Add PIP Layer") }
            if (clip != null) {
                FilterChip(
                    selected = clip.stabilizationEnabled,
                    onClick = { onUpdateClip({ it.copy(stabilizationEnabled = !it.stabilizationEnabled) }, "Stabilize") },
                    label = { Text("Stabilize") }
                )
            }
        }
        if (clip != null) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Chroma Key (Green Screen)", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = clip.chromaKeyEnabled, onCheckedChange = { v -> onUpdateClip({ it.copy(chromaKeyEnabled = v) }, "Chroma Key") })
            }
            if (clip.chromaKeyEnabled) {
                StudioSlider("Key Similarity", clip.chromaKeySimilarity * 100f, 5f..70f, defaultValue = 32f, formatValue = { "%.0f%%".format(it) }) { v ->
                    onUpdateClip({ it.copy(chromaKeySimilarity = v / 100f) }, "Key Sim")
                }
            }
        }
    }
}

@Composable
private fun VideoKeyframePanel(
    clip: VideoClipItem?,
    onToggleKeyframe: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Motion Keyframes (${clip?.keyframes?.size ?: 0})", style = MaterialTheme.typography.titleSmall)
            Button(onClick = onToggleKeyframe, modifier = Modifier.testTag("toggle_keyframe_button")) {
                Icon(Icons.Default.Diamond, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add / Toggle")
            }
        }
        Text("Place playhead where you want motion emphasis and tap Add/Toggle to store keyframe scale & opacity.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        clip?.keyframes?.forEach { kf ->
            StudioBadge(text = "@ ${formatTimecode(kf.timeMs)} · ${"%.2f".format(kf.scale)}× (${kf.easing})", color = TrackVideoBlue)
        }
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

@Composable
private fun VideoAudioPanel(
    eq: EqualizerState,
    isRecording: Boolean,
    onUpdateEq: ((EqualizerState) -> EqualizerState) -> Unit,
    onRecordClick: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("5-Band Equalizer & Voiceover", style = MaterialTheme.typography.titleSmall)
            Button(onClick = onRecordClick, modifier = Modifier.testTag("record_voiceover_button")) {
                Icon(if (isRecording) Icons.Default.Stop else Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (isRecording) "Stop Rec" else "Voiceover")
            }
        }
        StudioSlider("60 Hz Sub", eq.band60Hz, -12f..12f, formatValue = { "%+.1f dB".format(it) }) { v -> onUpdateEq { it.copy(band60Hz = v) } }
        StudioSlider("230 Hz Warmth", eq.band230Hz, -12f..12f, formatValue = { "%+.1f dB".format(it) }) { v -> onUpdateEq { it.copy(band230Hz = v) } }
        StudioSlider("910 Hz Vocal", eq.band910Hz, -12f..12f, formatValue = { "%+.1f dB".format(it) }) { v -> onUpdateEq { it.copy(band910Hz = v) } }
        StudioSlider("3.6 kHz Presence", eq.band3_6kHz, -12f..12f, formatValue = { "%+.1f dB".format(it) }) { v -> onUpdateEq { it.copy(band3_6kHz = v) } }
        StudioSlider("14 kHz Air", eq.band14kHz, -12f..12f, formatValue = { "%+.1f dB".format(it) }) { v -> onUpdateEq { it.copy(band14kHz = v) } }
    }
}

@Composable
private fun VideoScopesPanel(
    scopeMode: ScopeMode,
    onChange: (ScopeMode) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Live Broadcast Video Scopes", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ScopeMode.entries.forEach { mode ->
                FilterChip(selected = scopeMode == mode, onClick = { onChange(mode) }, label = { Text(mode.label) })
            }
        }
        Text("Displayed in the upper-right corner of the video monitor while grading.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
