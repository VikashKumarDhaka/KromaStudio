package com.example.ui.screens

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.os.Build
import android.util.Rational
import android.view.ViewGroup
import android.view.WindowManager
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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.engine.DiagnosticLogger
import com.example.engine.MediaExportManager
import com.example.engine.SrtCodec
import com.example.engine.UnifiedPlaybackController
import com.example.engine.VideoLayoutPolicy
import com.example.model.MediaTrackItem
import com.example.model.PlaybackMode
import com.example.model.PlayerAspectMode
import com.example.model.PlayerOrientationMode
import com.example.model.formatDurationShort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.abs

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    controller: UnifiedPlaybackController,
    onBack: () -> Unit,
    onOpenLibrary: () -> Unit,
    onSwitchToAudioPlayer: () -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val state by controller.state.collectAsStateWithLifecycle()
    val hasVideo = state.currentTrack?.isVideo == true && state.mode == PlaybackMode.VIDEO
    LaunchedEffect(controller) { if (state.currentTrack?.isVideo == true) controller.switchMode(PlaybackMode.VIDEO) }

    var showControls by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var aspectMode by remember { mutableStateOf(PlayerAspectMode.FIT) }
    var showStreamDialog by remember { mutableStateOf(false) }
    var streamUrl by remember { mutableStateOf("") }
    var showSubDialog by remember { mutableStateOf(false) }
    var srtDraft by remember { mutableStateOf("") }
    var showInfoDialog by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showAudioTrackDialog by remember { mutableStateOf(false) }
    var showAdvancedDialog by remember { mutableStateOf(false) }
    var showRemainingTime by remember { mutableStateOf(false) }
    var showTopMenu by remember { mutableStateOf(false) }
    var showToolsMenu by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showAspectMenu by remember { mutableStateOf(false) }
    var showOrientationMenu by remember { mutableStateOf(false) }
    val menusOpen = showTopMenu || showToolsMenu || showSpeedMenu || showAspectMenu || showOrientationMenu ||
        showStreamDialog || showSubDialog || showInfoDialog || showAudioTrackDialog || showAdvancedDialog || showQueueSheet

    var gestureHudText by remember { mutableStateOf<String?>(null) }
    var screenBrightness by remember { mutableFloatStateOf(activity?.window?.attributes?.screenBrightness?.takeIf { it > 0f } ?: 0.7f) }

    // GPU-accelerated pinch-to-zoom & pan for video frame inspection
    var videoZoom by remember { mutableFloatStateOf(1f) }
    var videoPan by remember { mutableStateOf(Offset.Zero) }
    var dragSeekAccumMs by remember { mutableLongStateOf(0L) }
    var dragMode by remember { mutableStateOf("") } // "SEEK", "BRIGHT", "VOL", ""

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

    val handleBack = {
        if (showQueueSheet) {
            showQueueSheet = false
        } else {
            onBack()
        }
    }
    BackHandler(onBack = handleBack)

    val displayAspect = VideoLayoutPolicy.displayAspect(state.techInfo.width, state.techInfo.height,
        state.techInfo.rotationDeg, state.techInfo.displayAspectRatio)
    LaunchedEffect(state.currentTrack?.uri) {
        videoZoom = 1f
        videoPan = Offset.Zero
        showControls = true
        isLocked = false
    }
    LaunchedEffect(state.orientationMode, displayAspect, hasVideo) {
        val act = activity ?: return@LaunchedEffect
        act.requestedOrientation = when (state.orientationMode) {
            PlayerOrientationMode.AUTO_VIDEO -> when {
                hasVideo && displayAspect > 1.05f -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                hasVideo && displayAspect > 0f && displayAspect < 0.95f -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            PlayerOrientationMode.DEVICE -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            PlayerOrientationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            PlayerOrientationMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            PlayerOrientationMode.LOCKED -> ActivityInfo.SCREEN_ORIENTATION_LOCKED
        }
    }

    // Immersive system bars matching auto-hiding controls
    LaunchedEffect(showControls, hasVideo) {
        val window = activity?.window ?: return@LaunchedEffect
        val insets = WindowCompat.getInsetsController(window, view)
        insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (showControls || !hasVideo) {
            insets.show(WindowInsetsCompat.Type.systemBars())
        } else {
            insets.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Cleanly restore orientation, brightness, and system bars on exit
    DisposableEffect(Unit) {
        onDispose {
            controller.cancelScrub()
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.let { w ->
                val attrs = w.attributes
                attrs.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                w.attributes = attrs
                WindowCompat.getInsetsController(w, view).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }


    LaunchedEffect(showControls, state.isPlaying, state.isScrubbing, menusOpen, isLocked) {
        if (showControls && state.isPlaying && !isLocked && !state.isScrubbing && !menusOpen) {
            delay(4200)
            showControls = false
        }
    }

    LaunchedEffect(gestureHudText, state.isScrubbing) {
        if (gestureHudText != null && !state.isScrubbing) {
            delay(950)
            gestureHudText = null
        }
    }

    val displayedPosMs = state.displayedPositionMs
    val activeCue = remember(state.subtitleCues, displayedPosMs, state.subtitleOffsetMs) {
        val adj = displayedPosMs + state.subtitleOffsetMs
        state.subtitleCues.firstOrNull { adj in it.startMs..it.endMs }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val isLandscapeLayout = maxWidth > maxHeight
        val density = LocalDensity.current
        val forcedAspect = when (aspectMode) {
            PlayerAspectMode.R_16_9 -> 16f / 9f
            PlayerAspectMode.R_4_3 -> 4f / 3f
            else -> 0f
        }
        val viewport = when {
            forcedAspect > 0f -> VideoLayoutPolicy.fitViewport(maxWidth.value, maxHeight.value, forcedAspect)
            aspectMode == PlayerAspectMode.ORIGINAL -> VideoLayoutPolicy.originalViewport(maxWidth.value, maxHeight.value,
                with(density) { state.techInfo.displayWidth.toDp().value }, with(density) { state.techInfo.displayHeight.toDp().value }, displayAspect)
            else -> VideoLayoutPolicy.Viewport(maxWidth.value, maxHeight.value)
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(isLocked, state.seekIntervalSec) {
                    detectTapGestures(
                        onTap = { if (hasVideo) showControls = !showControls },
                        onDoubleTap = { off ->
                            if (!isLocked && hasVideo) {
                                val intervalMs = state.seekIntervalSec * 1000L
                                if (off.x < size.width * 0.42f) {
                                    controller.stepRelative(-intervalMs)
                                    gestureHudText = "−${state.seekIntervalSec}s · ${formatDurationShort(controller.state.value.positionMs)}"
                                } else if (off.x > size.width * 0.58f) {
                                    controller.stepRelative(intervalMs)
                                    gestureHudText = "+${state.seekIntervalSec}s · ${formatDurationShort(controller.state.value.positionMs)}"
                                } else {
                                    // Center double-tap toggles zoom/fit
                                    if (videoZoom > 1.05f) {
                                        videoZoom = 1f
                                        videoPan = Offset.Zero
                                        gestureHudText = "Fit"
                                    } else {
                                        videoZoom = 2f
                                        gestureHudText = "Zoom 2.0×"
                                    }
                                }
                            }
                        }
                    )
                }
                .pointerInput(isLocked, hasVideo) {
                    if (!isLocked) {
                        awaitEachGesture {
                            val firstDown = awaitFirstDown(requireUnconsumed = false)
                            var prevX = firstDown.position.x
                            var prevY = firstDown.position.y
                            var totalDx = 0f
                            var totalDy = 0f
                            dragMode = ""
                            var scrubbed = false
                            val startPos = controller.state.value.positionMs

                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break

                                if (pressed.size >= 2) {
                                    // Multi-finger pinch-to-zoom & pan on video frame
                                    val zoomChange = event.calculateZoom()
                                    val panChange = event.calculatePan()
                                    val centroid = event.calculateCentroid(useCurrent = true)
                                    if (zoomChange != 1f || panChange != Offset.Zero) {
                                        val nextZoom = (videoZoom * zoomChange).coerceIn(1f, 5f)
                                        val factor = nextZoom / videoZoom
                                        val center = Offset(size.width / 2f, size.height / 2f)
                                        val nextPan = (videoPan + center - centroid) * factor - (center - centroid) + panChange
                                        val maxPanX = (size.width * (nextZoom - 1f)) * 0.5f
                                        val maxPanY = (size.height * (nextZoom - 1f)) * 0.5f
                                        videoZoom = nextZoom
                                        videoPan = Offset(nextPan.x.coerceIn(-maxPanX, maxPanX), nextPan.y.coerceIn(-maxPanY, maxPanY))
                                        gestureHudText = if (nextZoom <= 1.02f) "Fit" else "${"%.1f".format(nextZoom)}×"
                                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                                    }
                                } else if (pressed.size == 1) {
                                    val c = pressed.first()
                                    val dx = c.position.x - prevX
                                    val dy = c.position.y - prevY
                                    prevX = c.position.x
                                    prevY = c.position.y
                                    totalDx += dx
                                    totalDy += dy

                                    if (videoZoom > 1.05f) {
                                        // Pan zoomed video freely
                                        val maxPanX = (size.width * (videoZoom - 1f)) * 0.5f
                                        val maxPanY = (size.height * (videoZoom - 1f)) * 0.5f
                                        videoPan = Offset(
                                            (videoPan.x + dx).coerceIn(-maxPanX, maxPanX),
                                            (videoPan.y + dy).coerceIn(-maxPanY, maxPanY)
                                        )
                                        c.consume()
                                    } else {
                                        if (dragMode.isEmpty() && (abs(totalDx) > 22f || abs(totalDy) > 22f)) {
                                            dragMode = if (abs(totalDx) > abs(totalDy) * 1.35f) "SEEK"
                                            else if (firstDown.position.x < size.width / 2f) "BRIGHT" else "VOL"
                                        }
                                        when (dragMode) {
                                            "SEEK" -> if (hasVideo) {
                                                // Coalesced scrub preview: ExoPlayer is ONLY seeked once finger lifts!
                                                val deltaMs = ((totalDx / size.width.coerceAtLeast(1)) * 90_000f).toLong()
                                                dragSeekAccumMs = deltaMs
                                                if (!scrubbed) {
                                                    controller.beginScrub(startPos + deltaMs)
                                                    scrubbed = true
                                                } else {
                                                    controller.updateScrubPreview(startPos + deltaMs)
                                                }
                                                val sign = if (deltaMs >= 0) "+" else "−"
                                                gestureHudText = "${formatDurationShort(controller.state.value.scrubPreviewMs)} ($sign${abs(deltaMs) / 1000}s)"
                                                c.consume()
                                            }
                                            "BRIGHT" -> {
                                                screenBrightness = (screenBrightness - dy / (size.height.coerceAtLeast(1) * 0.9f)).coerceIn(0.05f, 1f)
                                                activity?.window?.let { w ->
                                                    val attrs = w.attributes
                                                    attrs.screenBrightness = screenBrightness
                                                    w.attributes = attrs
                                                }
                                                gestureHudText = "Brightness ${(screenBrightness * 100).toInt()}%"
                                                c.consume()
                                            }
                                            "VOL" -> {
                                                val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                                                if (am != null && abs(dy) > 10f) {
                                                    val maxV = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                                    val curV = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                                                    val nextV = (curV + if (dy < 0) 1 else -1).coerceIn(0, maxV)
                                                    am.setStreamVolume(AudioManager.STREAM_MUSIC, nextV, 0)
                                                    gestureHudText = "Volume ${(nextV * 100 / maxV)}%"
                                                }
                                                c.consume()
                                            }
                                        }
                                    }
                                }
                            }
                            if (scrubbed) {
                                controller.commitScrubSeek()
                            }
                            dragMode = ""
                        }
                    }
                }
        ) {
            if (hasVideo && state.mode == PlaybackMode.VIDEO) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            keepScreenOn = true
                            player = controller.exoPlayer
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        }
                    },
                    update = { view ->
                        if (view.player !== controller.exoPlayer) {
                            view.player = controller.exoPlayer
                        }
                        view.resizeMode = when (aspectMode) {
                            PlayerAspectMode.FIT, PlayerAspectMode.ORIGINAL -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                            PlayerAspectMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            PlayerAspectMode.STRETCH, PlayerAspectMode.R_16_9, PlayerAspectMode.R_4_3 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                        }
                    },
                    onRelease = { view -> view.player = null; view.keepScreenOn = false },
                    modifier = Modifier
                        .align(Alignment.Center).width(viewport.width.dp).height(viewport.height.dp)
                        .graphicsLayer {
                            scaleX = videoZoom
                            scaleY = videoZoom
                            translationX = videoPan.x
                            translationY = videoPan.y
                        }
                )
            } else {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Default.VideoLibrary, contentDescription = null, modifier = Modifier.size(48.dp), tint = Color(0xFF9C9CAA))
                    Text("Open a video", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                    Button(onClick = { videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }) { Text("Choose file") }
                    TextButton(onClick = onOpenLibrary) { Text("Browse media library") }
                    TextButton(onClick = { showStreamDialog = true }) { Text("Open network stream") }
                }
            }

            if (state.isBuffering && hasVideo) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(40.dp).align(Alignment.Center)
                )
            }

            // Subtitle Overlay
            if (activeCue != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = if (showControls) (if (isLandscapeLayout) 118.dp else 148.dp) else 28.dp, start = 20.dp, end = 20.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(
                        activeCue.text,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = (15f * state.subtitleFontScale).sp),
                        color = Color.White
                    )
                }
            }

            // Gesture Feedback HUD
            gestureHudText?.let { hud ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color.Black.copy(alpha = 0.80f),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Text(hud, style = MaterialTheme.typography.titleMedium, color = Color.White, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp))
                }
            }

            // Auto-hiding Controls Overlay
            AnimatedVisibility(
                visible = showControls || !hasVideo,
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
                            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.82f), Color.Transparent)))
                            .padding(horizontal = 8.dp, vertical = if (isLandscapeLayout) 4.dp else 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            IconButton(onClick = handleBack, modifier = Modifier.testTag("video_player_back_button")) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                            }
                            Column {
                                Text(
                                    if (hasVideo) state.currentTrack?.title ?: "Video player" else "Video player",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (hasVideo) {
                                    Text(
                                        "${state.techInfo.summary}${if (state.queue.size > 1) " · ${state.currentIndex + 1}/${state.queue.size}" else ""}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFB8B8C8),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        if (isLocked) {
                            IconButton(onClick = { isLocked = false }) {
                                Icon(Icons.Default.Lock, contentDescription = "Unlock controls", tint = Color.White)
                            }
                        } else {
                            if (hasVideo) {
                                IconButton(onClick = { showQueueSheet = !showQueueSheet }) {
                                    Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = "Playback queue", tint = Color.White)
                                }
                            }
                            Box {
                                IconButton(onClick = { showTopMenu = true }) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "Player menu", tint = Color.White)
                                }
                                DropdownMenu(expanded = showTopMenu, onDismissRequest = { showTopMenu = false }) {
                                    DropdownMenuItem(text = { Text("Media library") }, onClick = { showTopMenu = false; onOpenLibrary() })
                                    DropdownMenuItem(text = { Text("Open video file") }, onClick = {
                                        showTopMenu = false
                                        videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                                    })
                                    DropdownMenuItem(text = { Text("Open network stream") }, onClick = { showTopMenu = false; showStreamDialog = true })
                                    if (hasVideo) {
                                        DropdownMenuItem(text = { Text("Media information") }, onClick = { showTopMenu = false; showInfoDialog = true })
                                        DropdownMenuItem(text = { Text("Lock controls") }, onClick = { showTopMenu = false; isLocked = true })
                                    }
                                }
                            }
                        }
                    }

                    // Center Transport
                    if (!isLocked && hasVideo) {
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalArrangement = Arrangement.spacedBy(if (isLandscapeLayout) 18.dp else 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { controller.previousTrack() }, enabled = state.queue.size > 1 || displayedPosMs > 3500L) {
                                Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(30.dp), tint = Color.White)
                            }
                            IconButton(enabled = state.techInfo.isSeekable, onClick = { controller.stepRelative(-(state.seekIntervalSec * 1000L)) }) {
                                if (state.seekIntervalSec == 10) Icon(Icons.Default.Replay10, contentDescription = "Back 10 seconds", modifier = Modifier.size(30.dp), tint = Color.White)
                                else Text("−${state.seekIntervalSec}s", color = Color.White, style = MaterialTheme.typography.labelLarge)
                            }
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(62.dp).clickable { controller.togglePlayPause() }.testTag("video_player_play_pause")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = if (state.isPlaying) "Pause" else "Play",
                                        modifier = Modifier.size(34.dp),
                                        tint = MaterialTheme.colorScheme.onPrimary
                                    )
                                }
                            }
                            IconButton(enabled = state.techInfo.isSeekable, onClick = { controller.stepRelative(state.seekIntervalSec * 1000L) }) {
                                if (state.seekIntervalSec == 10) Icon(Icons.Default.Forward10, contentDescription = "Forward 10 seconds", modifier = Modifier.size(30.dp), tint = Color.White)
                                else Text("+${state.seekIntervalSec}s", color = Color.White, style = MaterialTheme.typography.labelLarge)
                            }
                            IconButton(onClick = { controller.nextTrack() }, enabled = state.queue.size > 1) {
                                Icon(Icons.Default.SkipNext, contentDescription = "Next", modifier = Modifier.size(30.dp), tint = Color.White)
                            }
                        }
                    }

                    // Lower Control Cluster (independently optimized density for portrait vs landscape)
                    if (!isLocked && hasVideo) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.90f))))
                                .padding(horizontal = 14.dp, vertical = if (isLandscapeLayout) 6.dp else 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            // Timestamps
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    formatDurationShort(displayedPosMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (state.isScrubbing) MaterialTheme.colorScheme.primary else Color.White,
                                    fontFamily = FontFamily.Monospace
                                )
                                if (state.abLoopStartMs != null) {
                                    Text(
                                        "A–B ${formatDurationShort(state.abLoopStartMs!!)}${state.abLoopEndMs?.let { " → ${formatDurationShort(it)}" } ?: " …"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(
                                    if (showRemainingTime && state.durationMs > 0L)
                                        "−${formatDurationShort((state.durationMs - displayedPosMs).coerceAtLeast(0L))}"
                                    else formatDurationShort(state.durationMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.clickable { showRemainingTime = !showRemainingTime }
                                )
                            }

                            // Buffered Track + Coalesced Seekbar (commits ONLY on drag release!)
                            val durFloat = state.durationMs.coerceAtLeast(1L).toFloat()
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                LinearProgressIndicator(
                                    progress = { (state.bufferedPositionMs / durFloat).coerceIn(0f, 1f) },
                                    color = Color.White.copy(alpha = 0.35f),
                                    trackColor = Color.White.copy(alpha = 0.14f),
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(3.dp)
                                )
                                Slider(
                                    value = displayedPosMs.toFloat().coerceIn(0f, durFloat),
                                    valueRange = 0f..durFloat,
                                    enabled = state.durationMs > 0L && state.techInfo.isSeekable,
                                    onValueChange = { v ->
                                        if (!state.isScrubbing) controller.beginScrub(v.toLong())
                                        else controller.updateScrubPreview(v.toLong())
                                    },
                                    onValueChangeFinished = {
                                        controller.commitScrubSeek()
                                    },
                                    colors = SliderDefaults.colors(
                                        thumbColor = MaterialTheme.colorScheme.primary,
                                        activeTrackColor = MaterialTheme.colorScheme.primary,
                                        inactiveTrackColor = Color.Transparent
                                    ),
                                    modifier = Modifier.testTag("video_player_seekbar")
                                )
                            }

                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                                Box {
                                    TextButton(onClick = { showSpeedMenu = true }) { Text("${state.speed}×", color = Color.White) }
                                    DropdownMenu(expanded = showSpeedMenu, onDismissRequest = { showSpeedMenu = false }) {
                                        listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 2.5f, 3f, 4f).forEach { speed ->
                                            DropdownMenuItem(text = { Text(if (speed == state.speed) "${speed}× · Selected" else "${speed}×") },
                                                onClick = { controller.setSpeedAndPitch(speed); showSpeedMenu = false })
                                        }
                                    }
                                }
                                Box {
                                    IconButton(onClick = { showAspectMenu = true }) {
                                        Icon(Icons.Default.AspectRatio, contentDescription = "Aspect ratio: ${aspectMode.label}", tint = Color.White)
                                    }
                                    DropdownMenu(expanded = showAspectMenu, onDismissRequest = { showAspectMenu = false }) {
                                        PlayerAspectMode.entries.forEach { aspect ->
                                            DropdownMenuItem(text = { Text(if (aspect == aspectMode) "${aspect.label} · Selected" else aspect.label) },
                                                onClick = { aspectMode = aspect; videoZoom = 1f; videoPan = Offset.Zero; showAspectMenu = false })
                                        }
                                    }
                                }
                                Box {
                                    IconButton(onClick = { showOrientationMenu = true }) {
                                        Icon(Icons.Default.ScreenRotation, contentDescription = "Orientation: ${state.orientationMode.label}", tint = Color.White)
                                    }
                                    DropdownMenu(expanded = showOrientationMenu, onDismissRequest = { showOrientationMenu = false }) {
                                        PlayerOrientationMode.entries.forEach { mode ->
                                            DropdownMenuItem(text = { Text(if (mode == state.orientationMode) "${mode.label} · Selected" else mode.label) },
                                                onClick = { controller.setOrientationMode(mode); showOrientationMenu = false })
                                        }
                                    }
                                }
                                IconButton(onClick = { showSubDialog = true }) {
                                    Icon(Icons.Default.ClosedCaption, contentDescription = "Subtitles", tint = if (state.subtitleCues.isNotEmpty()) MaterialTheme.colorScheme.primary else Color.White)
                                }
                                Box {
                                    IconButton(onClick = { showToolsMenu = true }) {
                                        Icon(Icons.Default.Tune, contentDescription = "Playback tools", tint = Color.White)
                                    }
                                    DropdownMenu(expanded = showToolsMenu, onDismissRequest = { showToolsMenu = false }) {
                                        DropdownMenuItem(text = { Text("Play as audio") }, onClick = {
                                            showToolsMenu = false; controller.switchMode(PlaybackMode.AUDIO_ONLY); onSwitchToAudioPlayer()
                                        })
                                        DropdownMenuItem(text = { Text("Audio tracks (${state.audioTracks.size})") },
                                            onClick = { showToolsMenu = false; showAudioTrackDialog = true })
                                        DropdownMenuItem(text = { Text("Step back ~1 frame") }, enabled = state.techInfo.isSeekable,
                                            onClick = { showToolsMenu = false; controller.frameStep(false) })
                                        DropdownMenuItem(text = { Text("Step forward ~1 frame") }, enabled = state.techInfo.isSeekable,
                                            onClick = { showToolsMenu = false; controller.frameStep(true) })
                                        DropdownMenuItem(text = { Text(when {
                                            state.abLoopStartMs == null -> "Set loop start (A)"
                                            state.abLoopEndMs == null -> "Set loop end (B)"
                                            else -> "Clear A–B loop"
                                        }) }, enabled = state.techInfo.isSeekable,
                                            onClick = { showToolsMenu = false; controller.toggleAbLoopPoint() })
                                        DropdownMenuItem(text = { Text("Add bookmark") }, onClick = {
                                            showToolsMenu = false; controller.addBookmarkAtCurrentPosition()
                                            onMessage("Bookmarked ${formatDurationShort(displayedPosMs)}")
                                        })
                                        state.currentTrack?.bookmarksMs?.forEach { bookmark ->
                                            DropdownMenuItem(text = { Text("Go to ${formatDurationShort(bookmark)}") },
                                                onClick = { showToolsMenu = false; controller.seekTo(bookmark) })
                                        }
                                        DropdownMenuItem(text = { Text("Save frame") }, onClick = {
                                            showToolsMenu = false
                                            val tr = state.currentTrack
                                            if (tr != null) scope.launch {
                                                val out = withContext(Dispatchers.IO) {
                                                    MediaExportManager.exportFrameSnapshot(context, tr.title, tr.uri, tr.sampleDrawableName, displayedPosMs)
                                                }
                                                onMessage(out.message)
                                            }
                                        })
                                        DropdownMenuItem(text = { Text("Seek and playback settings") },
                                            onClick = { showToolsMenu = false; showAdvancedDialog = true })
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null) {
                                            DropdownMenuItem(text = { Text("Picture-in-picture") }, onClick = {
                                                showToolsMenu = false
                                                try {
                                                    val ratio = displayAspect.takeIf { it > 0f }?.coerceIn(0.5f, 2.3f) ?: 16f / 9f
                                                    showControls = false
                                                    activity.enterPictureInPictureMode(PictureInPictureParams.Builder()
                                                        .setAspectRatio(Rational((ratio * 100).toInt(), 100)).build())
                                                } catch (e: Exception) {
                                                    showControls = true
                                                    DiagnosticLogger.warn("Playback", "pip", "PiP unavailable: " + e.javaClass.simpleName)
                                                    onMessage("Picture-in-picture is not available in this window.")
                                                }
                                            })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Expandable Playback Queue Panel
            if (showQueueSheet) {
                Surface(
                    shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Playback Queue (${state.queue.size})", style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = { showQueueSheet = false }) { Text("Close") }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        LazyColumn(modifier = Modifier.fillMaxWidth()) {
                            itemsIndexed(state.queue, key = { idx, t -> "${t.id}_$idx" }) { idx, track ->
                                val active = idx == state.currentIndex
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            controller.jumpToQueueIndex(idx)
                                            showQueueSheet = false
                                        }
                                        .padding(vertical = 10.dp, horizontal = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text("${idx + 1}", style = MaterialTheme.typography.labelSmall, color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(track.title, style = MaterialTheme.typography.bodyMedium, color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(track.folderLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (track.durationMs > 0L) {
                                        Text(formatDurationShort(track.durationMs), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                                    }
                                }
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
            title = { Text("Subtitles & Sync") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = srtDraft,
                        onValueChange = { srtDraft = it },
                        placeholder = { Text("Paste SRT cues here…") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Sync Offset: ${state.subtitleOffsetMs} ms", style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = state.subtitleOffsetMs.toFloat(),
                        valueRange = -5000f..5000f,
                        onValueChange = { controller.setSubtitleOffsetMs(it.toLong()) }
                    )
                    Text("Text Size: ${(state.subtitleFontScale * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = state.subtitleFontScale,
                        valueRange = 0.75f..1.8f,
                        onValueChange = { controller.setSubtitleFontScale(it) }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (srtDraft.isNotBlank()) {
                        val cues = SrtCodec.parse(srtDraft)
                        controller.loadSubtitleCues(cues)
                        onMessage("Loaded ${cues.size} subtitle cues.")
                    }
                    showSubDialog = false
                }) { Text("Apply") }
            },
            dismissButton = { TextButton(onClick = { showSubDialog = false }) { Text("Close") } }
        )
    }

    if (showAudioTrackDialog) {
        AlertDialog(
            onDismissRequest = { showAudioTrackDialog = false },
            title = { Text("Audio Track Selection") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (state.audioTracks.isEmpty()) {
                        Text("No alternate embedded audio tracks detected.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        state.audioTracks.forEach { opt ->
                            FilterChip(
                                selected = opt.selected,
                                onClick = {
                                    controller.selectAudioTrack(opt)
                                    showAudioTrackDialog = false
                                },
                                label = { Text(opt.label) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAudioTrackDialog = false }) { Text("Close") } }
        )
    }

    if (showAdvancedDialog) {
        AlertDialog(
            onDismissRequest = { showAdvancedDialog = false },
            title = { Text("Seek & Playback Options") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Precise seeking", style = MaterialTheme.typography.bodyMedium)
                            Text("Requests precise positioning; actual accuracy depends on the file and decoder.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = state.exactSeekEnabled, onCheckedChange = { controller.setExactSeekEnabled(it) })
                    }
                    Text("Double-tap skip interval", style = MaterialTheme.typography.bodyMedium)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(5, 10, 15, 30).forEach { s ->
                            FilterChip(selected = state.seekIntervalSec == s, onClick = { controller.setSeekIntervalSec(s) }, label = { Text("${s}s") })
                        }
                    }
                    Text("Pitch: ${"%.2f".format(state.pitch)}×", style = MaterialTheme.typography.labelSmall)
                    Slider(value = state.pitch, valueRange = 0.5f..2f, onValueChange = { controller.setSpeedAndPitch(state.speed, it) })
                }
            },
            confirmButton = { TextButton(onClick = { showAdvancedDialog = false }) { Text("Done") } }
        )
    }

    if (showInfoDialog) {
        val ti = state.techInfo
        AlertDialog(
            onDismissRequest = { showInfoDialog = false },
            title = { Text("Media & Decoder Info") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Title: ${state.currentTrack?.title ?: "-"}", style = MaterialTheme.typography.bodySmall)
                    Text("Resolution: ${ti.width} × ${ti.height} (rot ${ti.rotationDeg}°)", style = MaterialTheme.typography.bodySmall)
                    Text("Video Codec: ${ti.videoCodec.ifBlank { "Unknown" }} @ ${"%.2f".format(ti.fps)} fps", style = MaterialTheme.typography.bodySmall)
                    Text("Audio Codec: ${ti.audioCodec.ifBlank { "Unknown" }}", style = MaterialTheme.typography.bodySmall)
                    Text("Container: ${ti.containerMime.ifBlank { "Auto" }}", style = MaterialTheme.typography.bodySmall)
                    Text("Bitrate: ${if (ti.bitrateKbps > 0) "${ti.bitrateKbps} kbps" else "Variable/Unknown"}", style = MaterialTheme.typography.bodySmall)
                    Text("Seekable: ${if (ti.isSeekable) "Yes" else "No (stream restriction)"}", style = MaterialTheme.typography.bodySmall)
                    Text("Duration: ${formatDurationShort(state.durationMs)}", style = MaterialTheme.typography.bodySmall)
                    Text("Decoder policy: hardware first; fallback depends on installed decoders.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = { showInfoDialog = false }) { Text("Close") } }
        )
    }
}
