package com.example.ui.components

import android.graphics.Color as AndroidColor
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.transformer.CompositionPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.engine.DiagnosticLogger
import com.example.engine.VideoTimelineEngine
import com.example.engine.VideoTimelinePolicy
import com.example.model.VideoProjectState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** The editor uses real decoded frames and audio, not a synthetic playhead clock. */
@OptIn(UnstableApi::class, ExperimentalApi::class)
@Composable
internal fun TimelinePreview(
    state: VideoProjectState,
    playheadMs: Long,
    seekRevision: Long,
    playing: Boolean,
    enabled: Boolean,
    onPosition: (Long) -> Unit,
    onStopped: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestTime by rememberUpdatedState(playheadMs)
    val latestSeek by rememberUpdatedState(seekRevision)
    val latestPlaying by rememberUpdatedState(playing)
    val reportPosition by rememberUpdatedState(onPosition)
    val reportStopped by rememberUpdatedState(onStopped)
    var foreground by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    var player by remember { mutableStateOf<CompositionPlayer?>(null) }
    var appliedSeek by remember { mutableLongStateOf(-1L) }
    var failure by remember { mutableStateOf<String?>(null) }
    var preparing by remember { mutableStateOf(false) }
    var waiting by remember { mutableStateOf(false) }
    var generation by remember { mutableLongStateOf(0L) }

    val view = remember(context) {
        PlayerView(context).apply {
            useController = false
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            setShutterBackgroundColor(AndroidColor.BLACK)
            setKeepContentOnPlayerReset(false)
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) foreground = true
            if (event == Lifecycle.Event.ON_STOP) { foreground = false; reportStopped() }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state, enabled, foreground) {
        generation += 1L
        val token = generation
        failure = null
        waiting = false
        if (!enabled || !foreground || state.clips.isEmpty()) {
            preparing = false
            return@LaunchedEffect
        }
        preparing = true
        var prepared: VideoTimelineEngine.Prepared? = null
        var local: CompositionPlayer? = null
        try {
            // Coalesce continuous editing changes before opening decoders.
            delay(180L)
            withContext(Dispatchers.IO) {
                val dimensions = VideoTimelinePolicy.dimensions(1280, 720, state.aspectRatio.ratio)
                prepared = VideoTimelineEngine.prepare(context.applicationContext, state, dimensions, state.targetFps.coerceIn(1, 60))
            }
            val composition = requireNotNull(prepared).composition
            val instance = CompositionPlayer.Builder(context.applicationContext).build()
            local = instance
            instance.addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    if (generation != token) return
                    failure = "Preview could not play: ${error.errorCodeName}"
                    waiting = false
                    reportStopped()
                    DiagnosticLogger.warn("Editor", "preview", "Composition playback: ${error.errorCodeName}")
                }
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (generation != token) return
                    waiting = playbackState == Player.STATE_BUFFERING
                    if (playbackState == Player.STATE_ENDED) {
                        reportPosition(instance.currentPosition)
                        reportStopped()
                    }
                }
            })
            instance.setComposition(composition)
            instance.prepare()
            instance.seekTo(latestTime.coerceAtLeast(0L))
            appliedSeek = latestSeek
            player = instance
            view.player = instance
            instance.playWhenReady = latestPlaying
            preparing = false
            while (isActive) {
                // Do not replace an un-applied user scrub with a stale decoder time.
                if (latestSeek == appliedSeek && instance.playbackState == Player.STATE_READY && instance.isPlaying) {
                    reportPosition(instance.currentPosition)
                }
                delay(80L)
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            if (generation == token) {
                failure = e.localizedMessage ?: "Unsupported preview composition"
                reportStopped()
            }
            DiagnosticLogger.warn("Editor", "prepare", "Preview failed: " + e.javaClass.simpleName)
        } finally {
            if (view.player === local) view.player = null
            if (player === local) player = null
            local?.release()
            prepared?.close()
            if (generation == token) preparing = false
        }
    }

    LaunchedEffect(player, playing) {
        val p = player ?: return@LaunchedEffect
        if (playing && p.playbackState == Player.STATE_ENDED) p.seekTo(0L)
        p.playWhenReady = playing
    }
    LaunchedEffect(player, seekRevision) {
        val p = player ?: return@LaunchedEffect
        if (appliedSeek != seekRevision) {
            delay(65L)
            p.seekTo(latestTime.coerceAtLeast(0L))
            appliedSeek = seekRevision
        }
    }

    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        AndroidView(factory = { view }, modifier = Modifier.fillMaxSize(), update = { it.player = player })
        when {
            state.clips.isEmpty() -> Text("Add a clip", color = Color.White)
            !enabled -> Text("Preview paused during export", color = Color.White)
            failure != null -> Text(failure.orEmpty(), color = Color.White,
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(18.dp))
            preparing || waiting -> CircularProgressIndicator(Modifier.size(28.dp), color = Color.White)
        }
    }
}
