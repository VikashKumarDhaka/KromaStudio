package com.example.ui.screens

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.util.Rational
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.engine.SrtCodec
import com.example.engine.UnifiedPlaybackController
import com.example.model.MediaTrackItem
import com.example.model.PlaybackMode
import com.example.model.PlayerAspectMode
import com.example.model.formatDurationShort
import kotlinx.coroutines.delay
import java.util.UUID

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    controller: UnifiedPlaybackController,
    onBack: () -> Unit,
    onSwitchToAudioPlayer: () -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val activity = context as? Activity
    val state by controller.state.collectAsStateWithLifecycle()

    var showControls by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var aspectMode by remember { mutableStateOf(PlayerAspectMode.FIT) }
    var showStreamDialog by remember { mutableStateOf(false) }
    var streamUrl by remember { mutableStateOf("") }
    var showSubDialog by remember { mutableStateOf(false) }
    var srtDraft by remember { mutableStateOf("") }
    var gestureHudText by remember { mutableStateOf<String?>(null) }
    var screenBrightness by remember { mutableFloatStateOf(0.7f) }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            controller.playTrack(
                MediaTrackItem(
                    id = "vp_${UUID.randomUUID().toString().take(6)}",
                    title = uri.lastPathSegment?.substringAfterLast("/") ?: "Local Video",
                    artist = "Device Media",
                    uri = uri.toString(),
                    isVideo = true
                ),
                mode = PlaybackMode.VIDEO
            )
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            controller.pollPositionAndAbLoop()
            delay(250)
        }
    }

    LaunchedEffect(showControls, state.isPlaying) {
        if (showControls && state.isPlaying && !isLocked) {
            delay(4500)
            showControls = false
        }
    }

    LaunchedEffect(gestureHudText) {
        if (gestureHudText != null) {
            delay(1100)
            gestureHudText = null
        }
    }

    val activeCue = remember(state.subtitleCues, state.positionMs, state.subtitleOffsetMs) {
        val adj = state.positionMs + state.subtitleOffsetMs
        state.subtitleCues.firstOrNull { adj in it.startMs..it.endMs }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(isLocked) {
                detectTapGestures(
                    onTap = { showControls = !showControls },
                    onDoubleTap = { off ->
                        if (!isLocked) {
                            if (off.x < size.width / 2f) {
                                controller.stepRelative(-10_000L)
                                gestureHudText = "−10s"
                            } else {
                                controller.stepRelative(10_000L)
                                gestureHudText = "+10s"
                            }
                        }
                    }
                )
            }
            .pointerInput(isLocked) {
                if (!isLocked) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        val ax = kotlin.math.abs(drag.x)
                        val ay = kotlin.math.abs(drag.y)
                        if (ax > ay * 1.4f) {
                            val deltaMs = (drag.x / size.width.coerceAtLeast(1)) * 60_000f
                            controller.stepRelative(deltaMs.toLong())
                            gestureHudText = formatDurationShort(controller.state.value.positionMs)
                        } else if (ay > ax * 1.2f) {
                            if (change.position.x < size.width / 2f) {
                                // Left half: Brightness
                                screenBrightness = (screenBrightness - drag.y / size.height.coerceAtLeast(1)).coerceIn(0.05f, 1f)
                                activity?.window?.attributes = activity?.window?.attributes?.apply {
                                    this.screenBrightness = screenBrightness
                                }
                                gestureHudText = "Brightness ${(screenBrightness * 100).toInt()}%"
                            } else {
                                // Right half: System media volume
                                val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                                if (am != null) {
                                    val maxV = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                    val curV = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                                    val nextV = (curV + if (drag.y < 0) 1 else -1).coerceIn(0, maxV)
                                    if (kotlin.math.abs(drag.y) > 12f) {
                                        am.setStreamVolume(AudioManager.STREAM_MUSIC, nextV, 0)
                                    }
                                    gestureHudText = "Volume ${(nextV * 100 / maxV)}%"
                                }
                            }
                        }
                    }
                }
            }
    ) {
        if (state.hasActiveMedia && state.mode == PlaybackMode.VIDEO) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        player = controller.exoPlayer
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { view ->
                    view.resizeMode = when (aspectMode) {
                        PlayerAspectMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                        PlayerAspectMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        PlayerAspectMode.STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Default.VideoLibrary, contentDescription = null, modifier = Modifier.size(48.dp), tint = Color(0xFF9C9CAA))
                Text("Open a local video or network stream (HLS / DASH / MP4)", style = MaterialTheme.typography.bodyMedium, color = Color(0xFFECECF1))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(selected = true, onClick = {
                        videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                    }, label = { Text("Pick Video") })
                    FilterChip(selected = false, onClick = { showStreamDialog = true }, label = { Text("Stream URL") })
                }
            }
        }

        // Subtitle Overlay
        if (activeCue != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (showControls) 130.dp else 32.dp, start = 20.dp, end = 20.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.68f))
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Text(activeCue.text, style = MaterialTheme.typography.bodyMedium, color = Color.White)
            }
        }

        // Gesture Feedback HUD
        gestureHudText?.let { hud ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color.Black.copy(alpha = 0.78f),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Text(hud, style = MaterialTheme.typography.titleMedium, color = Color.White, modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp))
            }
        }

        // Auto-hiding Controls Overlay
        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)))
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("video_player_back_button")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                        }
                        Text(
                            state.currentTrack?.title ?: "Universal Video Player",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row {
                        IconButton(onClick = { videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }) {
                            Icon(Icons.Default.VideoLibrary, contentDescription = "Open video", tint = Color.White)
                        }
                        IconButton(onClick = { showStreamDialog = true }) {
                            Icon(Icons.Default.Link, contentDescription = "Open stream URL", tint = Color.White)
                        }
                        IconButton(onClick = { isLocked = !isLocked }) {
                            Icon(if (isLocked) Icons.Default.Lock else Icons.Default.LockOpen, contentDescription = "Lock screen", tint = if (isLocked) MaterialTheme.colorScheme.primary else Color.White)
                        }
                    }
                }

                // Center Play/Pause Transport
                if (!isLocked) {
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { controller.stepRelative(-10_000L) }) {
                            Icon(Icons.Default.Replay10, contentDescription = "Back 10s", modifier = Modifier.size(34.dp), tint = Color.White)
                        }
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(64.dp).clickable { controller.togglePlayPause() }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = "Play/Pause",
                                    modifier = Modifier.size(34.dp),
                                    tint = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }
                        IconButton(onClick = { controller.stepRelative(10_000L) }) {
                            Icon(Icons.Default.Forward10, contentDescription = "Forward 10s", modifier = Modifier.size(34.dp), tint = Color.White)
                        }
                    }
                }

                // Bottom Controls Bar
                if (!isLocked) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(formatDurationShort(state.positionMs), style = MaterialTheme.typography.labelSmall, color = Color.White)
                            Text(
                                if (state.abLoopStartMs != null) "A–B Loop Active" else formatDurationShort(state.durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (state.abLoopStartMs != null) MaterialTheme.colorScheme.primary else Color.White
                            )
                        }
                        Slider(
                            value = state.positionMs.toFloat().coerceIn(0f, state.durationMs.coerceAtLeast(1L).toFloat()),
                            valueRange = 0f..state.durationMs.coerceAtLeast(1L).toFloat(),
                            onValueChange = { controller.seekTo(it.toLong()) },
                            colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = false,
                                onClick = {
                                    controller.switchMode(PlaybackMode.AUDIO_ONLY)
                                    onSwitchToAudioPlayer()
                                },
                                leadingIcon = { Icon(Icons.Default.Headphones, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Play as Audio") }
                            )
                            FilterChip(
                                selected = false,
                                onClick = {
                                    val next = when (state.speed) {
                                        1f -> 1.25f; 1.25f -> 1.5f; 1.5f -> 2f; 2f -> 0.5f; else -> 1f
                                    }
                                    controller.setSpeedAndPitch(next)
                                },
                                leadingIcon = { Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("${state.speed}×") }
                            )
                            FilterChip(
                                selected = false,
                                onClick = {
                                    val entries = PlayerAspectMode.entries
                                    aspectMode = entries[(entries.indexOf(aspectMode) + 1) % entries.size]
                                },
                                leadingIcon = { Icon(Icons.Default.AspectRatio, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text(aspectMode.label) }
                            )
                            FilterChip(
                                selected = state.abLoopStartMs != null,
                                onClick = { controller.toggleAbLoopPoint() },
                                leadingIcon = { Icon(Icons.Default.Repeat, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("A–B") }
                            )
                            FilterChip(
                                selected = state.subtitleCues.isNotEmpty(),
                                onClick = { showSubDialog = true },
                                leadingIcon = { Icon(Icons.Default.ClosedCaption, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("SRT") }
                            )
                            FilterChip(
                                selected = false,
                                onClick = {
                                    controller.addBookmarkAtCurrentPosition()
                                    onMessage("Bookmarked ${formatDurationShort(state.positionMs)}")
                                },
                                leadingIcon = { Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Mark") }
                            )
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null) {
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        try {
                                            activity.enterPictureInPictureMode(
                                                PictureInPictureParams.Builder()
                                                    .setAspectRatio(Rational(16, 9))
                                                    .build()
                                            )
                                        } catch (_: Throwable) {
                                            onMessage("PiP not available in this window mode.")
                                        }
                                    },
                                    leadingIcon = { Icon(Icons.Default.PictureInPictureAlt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    label = { Text("PiP") }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showStreamDialog) {
        AlertDialog(
            onDismissRequest = { showStreamDialog = false },
            title = { Text("Open HTTP / HLS / DASH Stream") },
            text = {
                OutlinedTextField(
                    value = streamUrl,
                    onValueChange = { streamUrl = it },
                    placeholder = { Text("https://example.com/stream.m3u8") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val trimmed = streamUrl.trim()
                    if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                        controller.playTrack(
                            MediaTrackItem("stream_${UUID.randomUUID().toString().take(5)}", "Network Stream", "HLS/DASH/HTTP", trimmed, isVideo = true),
                            mode = PlaybackMode.VIDEO
                        )
                    } else {
                        onMessage("Enter a valid http:// or https:// URL.")
                    }
                    showStreamDialog = false
                }) { Text("Play") }
            },
            dismissButton = { TextButton(onClick = { showStreamDialog = false }) { Text("Cancel") } }
        )
    }

    if (showSubDialog) {
        AlertDialog(
            onDismissRequest = { showSubDialog = false },
            title = { Text("Load .SRT Subtitle Track") },
            text = {
                OutlinedTextField(
                    value = srtDraft,
                    onValueChange = { srtDraft = it },
                    placeholder = { Text("Paste SRT cues here…") },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val cues = SrtCodec.parse(srtDraft)
                    controller.loadSubtitleCues(cues)
                    onMessage("Loaded ${cues.size} subtitle cues.")
                    showSubDialog = false
                }) { Text("Load") }
            },
            dismissButton = { TextButton(onClick = { showSubDialog = false }) { Text("Cancel") } }
        )
    }
}
