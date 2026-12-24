package com.example.engine

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.session.MediaSession
import com.example.model.AudioTrackOption
import com.example.model.LyricLine
import com.example.model.MediaTechnicalInfo
import com.example.model.MediaTrackItem
import com.example.model.PlaybackMode
import com.example.model.PlayerOrientationMode
import com.example.model.RepeatModeOption
import com.example.model.SeekPolicy
import com.example.model.SubtitleCue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.abs

data class PlaybackUiState(
    val queue: List<MediaTrackItem> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val mode: PlaybackMode = PlaybackMode.AUDIO_ONLY,
    val orientationMode: PlayerOrientationMode = PlayerOrientationMode.AUTO_VIDEO,
    val seekIntervalSec: Int = 10,
    val exactSeekEnabled: Boolean = false,
    val speed: Float = 1f,
    val pitch: Float = 1f,
    val repeatMode: RepeatModeOption = RepeatModeOption.OFF,
    val shuffleEnabled: Boolean = false,
    val abLoopStartMs: Long? = null,
    val abLoopEndMs: Long? = null,
    val sleepTimerRemainingSec: Int = 0,
    val volume: Float = 1f,
    val audioDelayMs: Long = 0L,
    val bassBoostStrength: Int = 0,
    val eqBandsDb: List<Float> = listOf(0f, 0f, 0f, 0f, 0f),
    val subtitleCues: List<SubtitleCue> = emptyList(),
    val subtitleOffsetMs: Long = 0L,
    val subtitleFontScale: Float = 1f,
    val lyrics: List<LyricLine> = emptyList(),
    val audioTracks: List<AudioTrackOption> = emptyList(),
    val techInfo: MediaTechnicalInfo = MediaTechnicalInfo(),
    val audioSessionId: Int = 0,
    val isScrubbing: Boolean = false,
    val scrubPreviewMs: Long = 0L,
    val recoveryAttemptCount: Int = 0,
    val errorMessage: String? = null
) {
    val currentTrack: MediaTrackItem? get() = queue.getOrNull(currentIndex)
    val hasActiveMedia: Boolean get() = currentTrack != null
    val displayedPositionMs: Long get() = if (isScrubbing) scrubPreviewMs else positionMs
}

/**
 * Authoritative, persistent single-engine Media3 ExoPlayer controller.
 *
 * Key guarantees:
 * - Hardware-first decoding with automatic software decoder fallback (`setEnableDecoderFallback(true)`).
 * - Coalesced scrubbing: intermediate drag updates never flood ExoPlayer; seeks commit cleanly once finalized.
 * - Never clamps seeks to 0..1ms when duration is still probing or unset (`SeekPolicy`).
 * - Protects `lastValidPositionMs` against transient 0ms resets during seeks or recovery.
 * - Preserves position during error recovery and mode switching (Video <-> Play as Audio).
 * - Emits structured, privacy-safe seek/playback telemetry to `DiagnosticLogger`.
 */
@OptIn(UnstableApi::class)
class UnifiedPlaybackController(context: Context) {

    private val appContext = context.applicationContext
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null

    private val renderersFactory = DefaultRenderersFactory(appContext)
        .setEnableDecoderFallback(true)
        .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)

    val exoPlayer: ExoPlayer = ExoPlayer.Builder(appContext, renderersFactory)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            /* handleAudioFocus = */ true
        )
        .setHandleAudioBecomingNoisy(true)
        .build()
        .apply {
            setSeekParameters(SeekParameters.CLOSEST_SYNC)
        }

    private var mediaSession: MediaSession? = null

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    @Volatile private var lastValidPositionMs: Long = 0L
    @Volatile private var pendingSeekTargetMs: Long? = null
    @Volatile private var pendingSeekAtElapsedMs: Long = 0L
    @Volatile private var lastTrackUri: String? = null
    @Volatile private var recoveryAttempts: Int = 0
    @Volatile private var onPositionPersisted: ((MediaTrackItem, Long) -> Unit)? = null

    private fun ensureMediaSession() {
        if (mediaSession == null) {
            try {
                mediaSession = MediaSession.Builder(appContext, exoPlayer).build()
            } catch (t: Throwable) {
                DiagnosticLogger.warn("Playback", "mediaSession", "MediaSession unavailable on host: ${t.message}")
            }
        }
    }

    fun setPositionPersistenceListener(listener: (MediaTrackItem, Long) -> Unit) {
        onPositionPersisted = listener
    }

    init {
        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
                DiagnosticLogger.v("Playback", "isPlaying", "isPlaying=$isPlaying pos=$lastValidPositionMs")
                if (!isPlaying) persistCurrentPosition()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val rawDur = exoPlayer.duration
                val validDur = if (rawDur != C.TIME_UNSET && rawDur > 0L) rawDur else _state.value.durationMs
                val seekable = runCatching { exoPlayer.isCurrentMediaItemSeekable }.getOrDefault(true)
                val stateName = when (playbackState) {
                    Player.STATE_IDLE -> "IDLE"
                    Player.STATE_BUFFERING -> "BUFFERING"
                    Player.STATE_READY -> "READY"
                    Player.STATE_ENDED -> "ENDED"
                    else -> "UNKNOWN($playbackState)"
                }

                _state.update {
                    it.copy(
                        durationMs = validDur,
                        isBuffering = playbackState == Player.STATE_BUFFERING,
                        techInfo = it.techInfo.copy(isSeekable = seekable)
                    )
                }

                if (playbackState == Player.STATE_READY) {
                    recoveryAttempts = 0
                    val actual = exoPlayer.currentPosition.coerceAtLeast(0L)
                    pendingSeekTargetMs?.let { req ->
                        val drift = abs(actual - req)
                        DiagnosticLogger.d(
                            "Playback",
                            "seekSettled",
                            "Seek settled (drift=${drift}ms)",
                            seekTelemetry = "req=${req}ms actual=${actual}ms dur=${validDur}ms seekable=$seekable"
                        )
                        if (SeekPolicy.isTransientResetToZero(actual, lastValidPositionMs, req)) {
                            DiagnosticLogger.warn(
                                "Playback",
                                "seekResetDetected",
                                "Decoder transiently reported 0ms after seeking to ${req}ms; preserving target",
                                errorCode = "SEEK_TRANSIENT_ZERO",
                                seekTelemetry = "prev=${lastValidPositionMs}ms req=${req}ms actual=${actual}ms dur=${validDur}ms",
                                playbackState = stateName
                            )
                        } else {
                            lastValidPositionMs = actual
                            _state.update { it.copy(positionMs = actual) }
                            pendingSeekTargetMs = null
                        }
                    } ?: run {
                        if (actual > 0L || lastValidPositionMs == 0L) {
                            lastValidPositionMs = actual
                            if (!_state.value.isScrubbing) {
                                _state.update { it.copy(positionMs = actual) }
                            }
                        }
                    }
                    DiagnosticLogger.v("Playback", "state", "STATE_READY dur=${validDur}ms seekable=$seekable")
                } else if (playbackState == Player.STATE_ENDED) {
                    handleEnded()
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                val reasonName = when (reason) {
                    Player.DISCONTINUITY_REASON_SEEK -> "SEEK"
                    Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT -> "SEEK_ADJUST"
                    Player.DISCONTINUITY_REASON_AUTO_TRANSITION -> "AUTO_TRANSITION"
                    Player.DISCONTINUITY_REASON_SKIP -> "SKIP"
                    else -> "OTHER($reason)"
                }
                val newMs = newPosition.positionMs.coerceAtLeast(0L)
                DiagnosticLogger.v(
                    "Playback",
                    "discontinuity",
                    "reason=$reasonName old=${oldPosition.positionMs}ms new=${newMs}ms"
                )
                if (reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT && pendingSeekTargetMs != null && newMs == 0L && (pendingSeekTargetMs ?: 0L) > 1500L) {
                    DiagnosticLogger.warn(
                        "Playback",
                        "seekClampedToZero",
                        "Container/decoder adjusted seek to 0ms instead of ${pendingSeekTargetMs}ms",
                        errorCode = "SEEK_ADJUSTED_ZERO",
                        seekTelemetry = "old=${oldPosition.positionMs}ms req=${pendingSeekTargetMs}ms new=${newMs}ms"
                    )
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    _state.update {
                        it.copy(
                            techInfo = it.techInfo.copy(
                                width = videoSize.width,
                                height = videoSize.height
                            )
                        )
                    }
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val audioOptions = mutableListOf<AudioTrackOption>()
                var vCodec = _state.value.techInfo.videoCodec
                var aCodec = _state.value.techInfo.audioCodec
                var container = _state.value.techInfo.containerMime
                var fps = _state.value.techInfo.fps
                var bitrateKbps = _state.value.techInfo.bitrateKbps
                var rot = _state.value.techInfo.rotationDeg

                tracks.groups.forEachIndexed { gIdx, group ->
                    when (group.type) {
                        C.TRACK_TYPE_VIDEO -> {
                            for (tIdx in 0 until group.length) {
                                val fmt = group.getTrackFormat(tIdx)
                                if (group.isTrackSelected(tIdx) || vCodec.isBlank()) {
                                    vCodec = fmt.sampleMimeType?.substringAfter("/")?.uppercase() ?: vCodec
                                    if (fmt.frameRate > 0f) fps = fmt.frameRate
                                    if (fmt.bitrate > 0) bitrateKbps = fmt.bitrate / 1000
                                    if (fmt.containerMimeType != null) container = fmt.containerMimeType!!
                                    rot = fmt.rotationDegrees
                                }
                            }
                        }
                        C.TRACK_TYPE_AUDIO -> {
                            for (tIdx in 0 until group.length) {
                                val fmt = group.getTrackFormat(tIdx)
                                val lang = fmt.language?.uppercase() ?: "UND"
                                val ch = if (fmt.channelCount > 0) "${fmt.channelCount}ch" else ""
                                val lbl = fmt.label?.takeIf { it.isNotBlank() } ?: "$lang ${fmt.sampleMimeType?.substringAfter("/")?.uppercase() ?: "AUDIO"} $ch".trim()
                                audioOptions.add(
                                    AudioTrackOption(
                                        id = "a_${gIdx}_$tIdx",
                                        groupIndex = gIdx,
                                        trackIndex = tIdx,
                                        label = lbl,
                                        language = lang,
                                        channels = fmt.channelCount.coerceAtLeast(0),
                                        selected = group.isTrackSelected(tIdx)
                                    )
                                )
                                if (group.isTrackSelected(tIdx) || aCodec.isBlank()) {
                                    aCodec = fmt.sampleMimeType?.substringAfter("/")?.uppercase() ?: aCodec
                                }
                            }
                        }
                    }
                }

                _state.update {
                    it.copy(
                        audioTracks = audioOptions,
                        techInfo = it.techInfo.copy(
                            containerMime = container,
                            videoCodec = vCodec,
                            audioCodec = aCodec,
                            fps = fps,
                            bitrateKbps = bitrateKbps,
                            rotationDeg = rot
                        )
                    )
                }
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                _state.update { it.copy(audioSessionId = audioSessionId) }
                attachAudioEffects(audioSessionId)
            }

            override fun onPlayerError(error: PlaybackException) {
                val resumePos = lastValidPositionMs.coerceAtLeast(0L)
                DiagnosticLogger.error(
                    module = "Playback",
                    op = "onPlayerError",
                    msg = "Playback failed (${error.errorCodeName}) at ${resumePos}ms",
                    errorCode = error.errorCodeName,
                    throwable = error,
                    mediaInfo = _state.value.techInfo.summary,
                    seekTelemetry = "lastValid=${resumePos}ms pending=${pendingSeekTargetMs}",
                    decoderName = _state.value.techInfo.videoDecoder.ifBlank { "default" },
                    playbackState = "ERROR_RECOVERY_$recoveryAttempts"
                )

                // Controlled recovery preserving last valid position (never silent restart from 0!)
                if (recoveryAttempts < 2 && _state.value.currentTrack != null &&
                    (error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                        error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
                        error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
                ) {
                    recoveryAttempts++
                    _state.update {
                        it.copy(
                            recoveryAttemptCount = recoveryAttempts,
                            errorMessage = "Decoder hiccup (${error.errorCodeName}) — recovering at ${com.example.model.formatDurationShort(resumePos)}…"
                        )
                    }
                    try {
                        exoPlayer.prepare()
                        if (resumePos > 500L) exoPlayer.seekTo(resumePos)
                        exoPlayer.playWhenReady = true
                        DiagnosticLogger.info("Playback", "recovery", "Recovery attempt #$recoveryAttempts preserving ${resumePos}ms")
                        return
                    } catch (t: Throwable) {
                        DiagnosticLogger.error("Playback", "recoveryFailed", "Recovery threw: ${t.message}", throwable = t)
                    }
                }

                pendingSeekTargetMs = null
                _state.update {
                    it.copy(
                        errorMessage = "Playback error (${error.errorCodeName}): ${error.localizedMessage ?: "Unsupported or inaccessible media"}",
                        isPlaying = false,
                        isBuffering = false
                    )
                }
            }
        })
    }

    private fun attachAudioEffects(sessionId: Int) {
        if (sessionId <= 0) return
        try {
            equalizer?.release()
            bassBoost?.release()
            equalizer = Equalizer(0, sessionId).apply { enabled = true }
            bassBoost = BassBoost(0, sessionId).apply { enabled = true }
            applyEqToHardware(_state.value.eqBandsDb)
            bassBoost?.setStrength(_state.value.bassBoostStrength.toShort())
        } catch (t: Throwable) {
            DiagnosticLogger.v("AudioFX", "attach", "Hardware audio effects unavailable: ${t.message}")
        }
    }

    fun setQueueAndPlay(queue: List<MediaTrackItem>, startIndex: Int, mode: PlaybackMode) {
        if (queue.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, queue.lastIndex)
        val track = queue[safeIdx]
        _state.update {
            it.copy(
                queue = queue,
                currentIndex = safeIdx,
                mode = mode,
                abLoopStartMs = null,
                abLoopEndMs = null,
                errorMessage = null
            )
        }
        loadCurrentTrack(track, mode, forceReload = true)
    }

    fun playTrack(track: MediaTrackItem, mode: PlaybackMode, replaceQueue: Boolean = false) {
        val curQueue = _state.value.queue.toMutableList()
        val idx = if (replaceQueue || curQueue.isEmpty()) {
            curQueue.clear()
            curQueue.add(track)
            0
        } else {
            val found = curQueue.indexOfFirst { it.id == track.id || it.uri == track.uri }
            if (found >= 0) found else { curQueue.add(track); curQueue.lastIndex }
        }
        val sameMedia = lastTrackUri == track.uri && _state.value.currentIndex == idx
        _state.update {
            it.copy(
                queue = curQueue,
                currentIndex = idx,
                mode = mode,
                abLoopStartMs = null,
                abLoopEndMs = null,
                errorMessage = null
            )
        }
        if (sameMedia && exoPlayer.playbackState != Player.STATE_IDLE) {
            switchMode(mode)
        } else {
            loadCurrentTrack(track, mode, forceReload = true)
        }
    }

    fun playNextInQueue(track: MediaTrackItem) {
        val cur = _state.value.queue.toMutableList()
        if (cur.isEmpty()) {
            playTrack(track, if (track.isVideo) PlaybackMode.VIDEO else PlaybackMode.AUDIO_ONLY)
            return
        }
        val insertIdx = (_state.value.currentIndex + 1).coerceIn(0, cur.size)
        cur.add(insertIdx, track)
        _state.update { it.copy(queue = cur) }
    }

    fun enqueue(track: MediaTrackItem) {
        val cur = _state.value.queue
        if (cur.none { it.uri == track.uri }) {
            _state.update { it.copy(queue = cur + track) }
            if (_state.value.currentIndex < 0) {
                playTrack(track, if (track.isVideo) PlaybackMode.VIDEO else PlaybackMode.AUDIO_ONLY)
            }
        }
    }

    fun removeFromQueue(trackId: String) {
        val cur = _state.value.queue.filterNot { it.id == trackId }
        val newIdx = _state.value.currentIndex.coerceAtMost(cur.lastIndex)
        _state.update { it.copy(queue = cur, currentIndex = newIdx) }
    }

    fun jumpToQueueIndex(index: Int) {
        val st = _state.value
        val track = st.queue.getOrNull(index) ?: return
        _state.update { it.copy(currentIndex = index, errorMessage = null) }
        loadCurrentTrack(track, if (track.isVideo) st.mode else PlaybackMode.AUDIO_ONLY, forceReload = true)
    }

    fun toggleFavorite(trackId: String) {
        _state.update { st ->
            st.copy(queue = st.queue.map { if (it.id == trackId) it.copy(isFavorite = !it.isFavorite) else it })
        }
    }

    fun addBookmarkAtCurrentPosition() {
        val cur = _state.value.currentTrack ?: return
        val pos = lastValidPositionMs.coerceAtLeast(0L)
        _state.update { st ->
            st.copy(queue = st.queue.map {
                if (it.id == cur.id) it.copy(bookmarksMs = (it.bookmarksMs + pos).distinct().sorted()) else it
            })
        }
    }

    fun selectAudioTrack(option: AudioTrackOption) {
        val group = exoPlayer.currentTracks.groups.getOrNull(option.groupIndex) ?: return
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(option.trackIndex)))
            .build()
        DiagnosticLogger.info("Playback", "selectAudioTrack", "Switched audio track to ${option.label}")
    }

    fun switchMode(newMode: PlaybackMode) {
        val track = _state.value.currentTrack ?: return
        if (!track.isVideo && newMode == PlaybackMode.VIDEO) return
        val pos = maxOf(lastValidPositionMs, exoPlayer.currentPosition.coerceAtLeast(0L))
        _state.update { it.copy(mode = newMode, positionMs = pos) }
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, newMode == PlaybackMode.AUDIO_ONLY)
            .build()
        // Only seek if player actually drifted during track toggle
        if (abs(exoPlayer.currentPosition - pos) > 500L && pos > 0L) {
            seekTo(pos)
        }
        DiagnosticLogger.info("Playback", "switchMode", "Switched mode=${newMode.name} at ${pos}ms")
    }

    private fun loadCurrentTrack(track: MediaTrackItem, mode: PlaybackMode, forceReload: Boolean) {
        if (!forceReload && lastTrackUri == track.uri && exoPlayer.playbackState != Player.STATE_IDLE) {
            return
        }
        persistCurrentPosition()
        try {
            ensureMediaSession()
            lastTrackUri = track.uri
            recoveryAttempts = 0
            pendingSeekTargetMs = null
            lastValidPositionMs = track.lastPositionMs.coerceAtLeast(0L)

            val item = MediaItem.Builder()
                .setUri(Uri.parse(track.uri))
                .setMediaId(track.id)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(track.title)
                        .setArtist(track.artist)
                        .build()
                )
                .build()

            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, mode == PlaybackMode.AUDIO_ONLY)
                .build()

            _state.update {
                it.copy(
                    positionMs = lastValidPositionMs,
                    bufferedPositionMs = 0L,
                    durationMs = track.durationMs.coerceAtLeast(0L),
                    isBuffering = true,
                    audioTracks = emptyList(),
                    techInfo = MediaTechnicalInfo()
                )
            }

            exoPlayer.setMediaItem(item, if (track.lastPositionMs > 1500L) track.lastPositionMs else C.TIME_UNSET)
            exoPlayer.prepare()
            exoPlayer.playbackParameters = PlaybackParameters(_state.value.speed, _state.value.pitch)
            exoPlayer.playWhenReady = true

            DiagnosticLogger.info(
                "Playback",
                "loadTrack",
                "Loading '${track.title}' mode=${mode.name} resume=${track.lastPositionMs}ms",
                mediaInfo = track.uri
            )
        } catch (t: Throwable) {
            DiagnosticLogger.error("Playback", "loadTrackFailed", "Could not open media: ${t.message}", throwable = t, mediaInfo = track.uri)
            _state.update { it.copy(errorMessage = "Could not open media: ${t.localizedMessage}", isBuffering = false) }
        }
    }

    // --- Authoritative Scrubbing & Seek Pipeline ---

    fun beginScrub(initialMs: Long) {
        val safe = SeekPolicy.resolveSafeTargetMs(initialMs, _state.value.durationMs, true, lastValidPositionMs) ?: initialMs
        _state.update { it.copy(isScrubbing = true, scrubPreviewMs = safe) }
    }

    fun updateScrubPreview(targetMs: Long) {
        val dur = getAuthoritativeDurationMs()
        val clamped = if (dur > 0L) targetMs.coerceIn(0L, dur) else targetMs.coerceAtLeast(0L)
        _state.update { it.copy(isScrubbing = true, scrubPreviewMs = clamped) }
    }

    fun commitScrubSeek() {
        val target = _state.value.scrubPreviewMs
        _state.update { it.copy(isScrubbing = false) }
        seekTo(target)
    }

    fun cancelScrub() {
        _state.update { it.copy(isScrubbing = false, scrubPreviewMs = lastValidPositionMs) }
    }

    fun seekTo(ms: Long) {
        val prev = lastValidPositionMs
        val dur = getAuthoritativeDurationMs()
        val seekable = runCatching { exoPlayer.isCurrentMediaItemSeekable }.getOrDefault(true)
        val safeTarget = SeekPolicy.resolveSafeTargetMs(
            requestedMs = ms,
            knownDurationMs = dur,
            isSeekable = seekable,
            fallbackPositionMs = prev
        )

        if (safeTarget == null) {
            DiagnosticLogger.warn(
                "Playback",
                "seekBlocked",
                "Current media/stream reports non-seekable; preserving current position",
                errorCode = "MEDIA_NOT_SEEKABLE",
                seekTelemetry = "prev=${prev}ms req=${ms}ms dur=${dur}ms"
            )
            _state.update { it.copy(errorMessage = "This stream does not support seeking.") }
            return
        }

        pendingSeekTargetMs = safeTarget
        pendingSeekAtElapsedMs = SystemClock.elapsedRealtime()
        lastValidPositionMs = safeTarget

        exoPlayer.seekTo(safeTarget)
        _state.update {
            it.copy(
                positionMs = safeTarget,
                durationMs = if (dur > 0L) dur else it.durationMs
            )
        }

        DiagnosticLogger.d(
            "Playback",
            "seekTo",
            "Committed seek ${prev}ms -> ${safeTarget}ms",
            seekTelemetry = "prev=${prev}ms req=${ms}ms clamped=${safeTarget}ms dur=${dur}ms exact=${_state.value.exactSeekEnabled}"
        )
    }

    fun stepRelative(deltaMs: Long) {
        val base = pendingSeekTargetMs ?: lastValidPositionMs.takeIf { it > 0L } ?: exoPlayer.currentPosition.coerceAtLeast(0L)
        seekTo(base + deltaMs)
    }

    fun frameStep(forward: Boolean) {
        val fps = _state.value.techInfo.fps.takeIf { it in 10f..240f } ?: 30f
        val frameMs = (1000f / fps).toLong().coerceAtLeast(16L)
        exoPlayer.pause()
        val prev = exoPlayer.seekParameters
        exoPlayer.setSeekParameters(SeekParameters.EXACT)
        stepRelative(if (forward) frameMs else -frameMs)
        exoPlayer.setSeekParameters(if (_state.value.exactSeekEnabled) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC)
        if (!_state.value.exactSeekEnabled && prev == SeekParameters.EXACT) {
            exoPlayer.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        }
    }

    fun setExactSeekEnabled(enabled: Boolean) {
        exoPlayer.setSeekParameters(if (enabled) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC)
        _state.update { it.copy(exactSeekEnabled = enabled) }
    }

    fun setSeekIntervalSec(sec: Int) {
        _state.update { it.copy(seekIntervalSec = sec.coerceIn(5, 60)) }
    }

    fun setOrientationMode(mode: PlayerOrientationMode) {
        _state.update { it.copy(orientationMode = mode) }
    }

    private fun getAuthoritativeDurationMs(): Long {
        val raw = exoPlayer.duration
        return when {
            raw != C.TIME_UNSET && raw > 0L -> raw
            _state.value.durationMs > 0L -> _state.value.durationMs
            else -> 0L
        }
    }

    fun togglePlayPause() {
        if (exoPlayer.playbackState == Player.STATE_ENDED) {
            seekTo(0L)
            exoPlayer.play()
        } else if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            exoPlayer.play()
        }
    }

    fun pause() {
        exoPlayer.pause()
        persistCurrentPosition()
    }

    fun nextTrack() {
        val st = _state.value
        if (st.queue.isEmpty()) return
        val nextIdx = if (st.shuffleEnabled && st.queue.size > 1) {
            ((st.currentIndex + 1 + (System.currentTimeMillis() % (st.queue.size - 1)).toInt()) % st.queue.size)
        } else {
            (st.currentIndex + 1) % st.queue.size
        }
        val track = st.queue[nextIdx]
        _state.update { it.copy(currentIndex = nextIdx) }
        loadCurrentTrack(track, if (track.isVideo) st.mode else PlaybackMode.AUDIO_ONLY, forceReload = true)
    }

    fun previousTrack() {
        val st = _state.value
        if (st.queue.isEmpty()) return
        if (lastValidPositionMs > 3500L) {
            seekTo(0L)
            return
        }
        val prevIdx = if (st.currentIndex <= 0) st.queue.lastIndex else st.currentIndex - 1
        val track = st.queue[prevIdx]
        _state.update { it.copy(currentIndex = prevIdx) }
        loadCurrentTrack(track, if (track.isVideo) st.mode else PlaybackMode.AUDIO_ONLY, forceReload = true)
    }

    fun setSpeedAndPitch(speed: Float, pitch: Float = _state.value.pitch) {
        val s = speed.coerceIn(0.25f, 4f)
        val p = pitch.coerceIn(0.5f, 2f)
        exoPlayer.playbackParameters = PlaybackParameters(s, p)
        _state.update { it.copy(speed = s, pitch = p) }
    }

    fun cycleRepeatMode() {
        val next = when (_state.value.repeatMode) {
            RepeatModeOption.OFF -> RepeatModeOption.ALL
            RepeatModeOption.ALL -> RepeatModeOption.ONE
            RepeatModeOption.ONE -> RepeatModeOption.OFF
        }
        exoPlayer.repeatMode = when (next) {
            RepeatModeOption.OFF -> Player.REPEAT_MODE_OFF
            RepeatModeOption.ONE -> Player.REPEAT_MODE_ONE
            RepeatModeOption.ALL -> Player.REPEAT_MODE_ALL
        }
        _state.update { it.copy(repeatMode = next) }
    }

    fun toggleShuffle() {
        _state.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
    }

    fun toggleAbLoopPoint() {
        val pos = lastValidPositionMs.coerceAtLeast(0L)
        _state.update { st ->
            when {
                st.abLoopStartMs == null -> st.copy(abLoopStartMs = pos, abLoopEndMs = null)
                st.abLoopEndMs == null && pos > st.abLoopStartMs + 250L -> st.copy(abLoopEndMs = pos)
                else -> st.copy(abLoopStartMs = null, abLoopEndMs = null)
            }
        }
    }

    fun setSleepTimerMinutes(minutes: Int) {
        _state.update { it.copy(sleepTimerRemainingSec = (minutes * 60).coerceAtLeast(0)) }
    }

    fun tickSleepTimerOneSecond() {
        val rem = _state.value.sleepTimerRemainingSec
        if (rem <= 0) return
        val next = rem - 1
        _state.update { it.copy(sleepTimerRemainingSec = next) }
        if (next == 0) exoPlayer.pause()
    }

    fun pollPositionAndAbLoop() {
        val st = _state.value
        if (st.isScrubbing) return // Never overwrite slider while user is actively scrubbing!

        val dur = getAuthoritativeDurationMs()
        val buf = exoPlayer.bufferedPosition.coerceAtLeast(0L)
        val rawPos = exoPlayer.currentPosition.coerceAtLeast(0L)

        // Guard against stale/transient 0ms reads immediately after issuing a seek
        val pending = pendingSeekTargetMs
        val elapsedSinceSeek = SystemClock.elapsedRealtime() - pendingSeekAtElapsedMs
        val resolvedPos = if (pending != null && elapsedSinceSeek < 1200L && abs(rawPos - pending) > 900L) {
            pending
        } else {
            if (pending != null && elapsedSinceSeek >= 1200L) pendingSeekTargetMs = null
            if (!SeekPolicy.isTransientResetToZero(rawPos, lastValidPositionMs, pending)) {
                lastValidPositionMs = rawPos
            }
            lastValidPositionMs
        }

        if (st.abLoopStartMs != null && st.abLoopEndMs != null && resolvedPos >= st.abLoopEndMs) {
            seekTo(st.abLoopStartMs)
        }

        _state.update {
            it.copy(
                positionMs = resolvedPos,
                bufferedPositionMs = if (dur > 0L) buf.coerceAtMost(dur) else buf,
                durationMs = if (dur > 0L) dur else it.durationMs,
                isPlaying = exoPlayer.isPlaying
            )
        }
    }

    fun setVolume(vol: Float) {
        val v = vol.coerceIn(0f, 1f)
        exoPlayer.volume = v
        _state.update { it.copy(volume = v) }
    }

    fun setAudioDelayMs(delayMs: Long) {
        _state.update { it.copy(audioDelayMs = delayMs.coerceIn(-2000L, 2000L)) }
    }

    fun setEqBandsDb(bandsDb: List<Float>) {
        _state.update { it.copy(eqBandsDb = bandsDb) }
        applyEqToHardware(bandsDb)
    }

    fun setBassBoost(strength: Int) {
        val s = strength.coerceIn(0, 1000)
        _state.update { it.copy(bassBoostStrength = s) }
        try { bassBoost?.setStrength(s.toShort()) } catch (_: Throwable) {}
    }

    private fun applyEqToHardware(bandsDb: List<Float>) {
        val eq = equalizer ?: return
        try {
            val numBands = eq.numberOfBands.toInt()
            val minMb = eq.bandLevelRange[0].toInt()
            val maxMb = eq.bandLevelRange[1].toInt()
            for (i in 0 until numBands) {
                val srcIdx = ((i.toFloat() / numBands.coerceAtLeast(1)) * bandsDb.size).toInt().coerceIn(0, bandsDb.lastIndex)
                val mb = (bandsDb[srcIdx] * 100f).toInt().coerceIn(minMb, maxMb)
                eq.setBandLevel(i.toShort(), mb.toShort())
            }
        } catch (_: Throwable) {}
    }

    fun loadSubtitleCues(cues: List<SubtitleCue>) {
        _state.update { it.copy(subtitleCues = cues) }
    }

    fun setSubtitleOffsetMs(offsetMs: Long) {
        _state.update { it.copy(subtitleOffsetMs = offsetMs.coerceIn(-10_000L, 10_000L)) }
    }

    fun setSubtitleFontScale(scale: Float) {
        _state.update { it.copy(subtitleFontScale = scale.coerceIn(0.75f, 1.8f)) }
    }

    fun loadLyrics(lrcText: String) {
        _state.update { it.copy(lyrics = LrcCodec.parse(lrcText)) }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    private fun persistCurrentPosition() {
        val cur = _state.value.currentTrack ?: return
        val pos = lastValidPositionMs.coerceAtLeast(0L)
        if (pos > 0L) onPositionPersisted?.invoke(cur, pos)
    }

    private fun handleEnded() {
        val st = _state.value
        persistCurrentPosition()
        if (st.queue.size > 1 && st.repeatMode != RepeatModeOption.ONE) {
            if (st.currentIndex < st.queue.lastIndex || st.repeatMode == RepeatModeOption.ALL) {
                nextTrack()
            }
        }
    }

    fun release() {
        persistCurrentPosition()
        try { equalizer?.release() } catch (_: Throwable) {}
        try { bassBoost?.release() } catch (_: Throwable) {}
        try { mediaSession?.release() } catch (_: Throwable) {}
        mediaSession = null
        try { exoPlayer.release() } catch (_: Throwable) {}
    }
}
