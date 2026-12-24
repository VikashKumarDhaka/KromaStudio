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
    val exactSeekEnabled: Boolean = true,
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
 * - Hardware-first decoding with available decoder fallback (`setEnableDecoderFallback(true)`).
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
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .build()
        .apply {
            setSeekParameters(SeekParameters.EXACT)
        }

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private val positions = PlaybackPositionTracker()
    private val lastValidPositionMs: Long get() = positions.confirmedMs
    private val pendingSeekTargetMs: Long? get() = positions.pending?.targetMs
    private var activeTrack: MediaTrackItem? = null
    private var mediaGeneration = 0L
    private var resumeAfterSeek = false
    private var initialResume = false
    private var endedHandled = false
    private var recoveryAttempts = 0
    private var shuffleOrder = emptyList<String>()
    private var lastPersistedMs: Long? = null

    @Volatile private var onPositionPersisted: ((MediaTrackItem, Long) -> Unit)? = null

    fun setPositionPersistenceListener(listener: (MediaTrackItem, Long) -> Unit) {
        onPositionPersisted = listener
    }

    init {
        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isActiveMedia()) return
                _state.update { it.copy(isPlaying = isPlaying) }
                DiagnosticLogger.v("Playback", "isPlaying", "isPlaying=$isPlaying pos=$lastValidPositionMs")
                if (!isPlaying) persistCurrentPosition()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (!isActiveMedia()) return
                val validDur = getAuthoritativeDurationMs()
                val seekable = exoPlayer.isCurrentMediaItemSeekable
                _state.update {
                    it.copy(
                        durationMs = validDur,
                        isBuffering = playbackState == Player.STATE_BUFFERING || positions.pending != null,
                        techInfo = it.techInfo.copy(isSeekable = seekable)
                    )
                }
                if (playbackState != Player.STATE_ENDED) endedHandled = false
                if (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED) {
                    processPlayerPosition()
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (!isActiveMedia() || newPosition.mediaItem?.mediaId != positions.mediaKey) return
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
                if (!isActiveMedia()) return
                if (videoSize.width > 0 && videoSize.height > 0) {
                    _state.update {
                        it.copy(
                            techInfo = it.techInfo.copy(
                                displayWidth = videoSize.width,
                                displayHeight = videoSize.height,
                                displayAspectRatio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                            )
                        )
                    }
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                if (!isActiveMedia()) return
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
                if (!isActiveMedia()) return
                val resumePos = lastValidPositionMs.coerceAtLeast(0L)
                val shouldResume = if (positions.pending != null) resumeAfterSeek else exoPlayer.playWhenReady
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
                        resumeAfterSeek = shouldResume
                        initialResume = false
                        positions.request(resumePos, SystemClock.elapsedRealtime())
                        exoPlayer.playWhenReady = false
                        issuePendingSeek(forceExact = true)
                        exoPlayer.prepare()
                        DiagnosticLogger.info("Playback", "recovery", "Recovery attempt #$recoveryAttempts preserving ${resumePos}ms")
                        return
                    } catch (t: Throwable) {
                        DiagnosticLogger.error("Playback", "recoveryFailed", "Recovery threw: ${t.message}", throwable = t)
                    }
                }

                positions.fail()
                resumeAfterSeek = false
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
        val requested = queue.getOrNull(startIndex.coerceIn(0, queue.lastIndex.coerceAtLeast(0))) ?: return
        persistCurrentPosition()
        val unique = mergeKnownPositions(queue.distinctBy { it.uri })
        val index = unique.indexOfFirst { it.uri == requested.uri }
        if (index < 0) return
        shuffleOrder = PlaybackQueuePolicy.shuffleOrder(unique, requested.uri)
        selectTrack(unique, index, mode)
    }

    fun playTrack(track: MediaTrackItem, mode: PlaybackMode, replaceQueue: Boolean = false) {
        persistCurrentPosition()
        val previous = _state.value.queue
        val canonical = previous.firstOrNull { it.uri == track.uri } ?: track
        val queue = if (replaceQueue || previous.isEmpty()) listOf(canonical)
            else if (previous.any { it.uri == canonical.uri }) previous else previous + canonical
        val index = queue.indexOfFirst { it.uri == canonical.uri }
        if (index < 0) return
        if (activeTrack?.uri == canonical.uri && isActiveMedia() && exoPlayer.playbackState != Player.STATE_IDLE) {
            _state.update { it.copy(queue = queue, currentIndex = index, errorMessage = null) }
            shuffleOrder = PlaybackQueuePolicy.reconcileOrder(queue, shuffleOrder)
            switchMode(if (canonical.isVideo) mode else PlaybackMode.AUDIO_ONLY)
            resume()
        } else {
            selectTrack(queue, index, mode)
        }
    }

    private fun mergeKnownPositions(queue: List<MediaTrackItem>): List<MediaTrackItem> {
        val known = _state.value.queue.associateBy { it.uri }
        return queue.map { item -> known[item.uri]?.let { item.copy(lastPositionMs = it.lastPositionMs) } ?: item }
    }

    private fun isActiveMedia(): Boolean =
        positions.mediaKey != null && exoPlayer.currentMediaItem?.mediaId == positions.mediaKey

    /** Persist outgoing media before this function is called. Only this function loads a new item. */
    private fun selectTrack(queue: List<MediaTrackItem>, index: Int, requestedMode: PlaybackMode, autoPlay: Boolean = true) {
        val track = queue.getOrNull(index) ?: return
        val mode = if (track.isVideo) requestedMode else PlaybackMode.AUDIO_ONLY
        val saved = track.lastPositionMs.coerceAtLeast(0L)
        val resume = if (track.durationMs > 0L && saved >= track.durationMs - 250L) 0L else saved
        val mediaKey = "kroma-" + (++mediaGeneration)
        activeTrack = track
        positions.bind(mediaKey, resume, SystemClock.elapsedRealtime())
        initialResume = resume > 0L
        lastPersistedMs = null
        resumeAfterSeek = autoPlay
        recoveryAttempts = 0
        endedHandled = false
        shuffleOrder = PlaybackQueuePolicy.reconcileOrder(queue, shuffleOrder)
        _state.update {
            it.copy(
                queue = queue, currentIndex = index, mode = mode,
                positionMs = resume, bufferedPositionMs = 0L, durationMs = track.durationMs.coerceAtLeast(0L),
                isPlaying = false, isBuffering = true, isScrubbing = false, scrubPreviewMs = resume,
                abLoopStartMs = null, abLoopEndMs = null, audioTracks = emptyList(),
                subtitleCues = emptyList(), lyrics = emptyList(), techInfo = MediaTechnicalInfo(),
                recoveryAttemptCount = 0, errorMessage = null
            )
        }
        try {
            if (autoPlay) PlaybackRuntime.ensureService(appContext)
            exoPlayer.playWhenReady = false
            val item = MediaItem.Builder()
                .setUri(Uri.parse(track.uri))
                .setMediaId(mediaKey)
                .setMediaMetadata(MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist).build())
                .build()
            exoPlayer.setSeekParameters(preferredSeekParameters())
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, mode == PlaybackMode.AUDIO_ONLY)
                .build()
            exoPlayer.setMediaItem(item, resume)
            exoPlayer.prepare()
            exoPlayer.playbackParameters = PlaybackParameters(_state.value.speed, _state.value.pitch)
            if (positions.pending == null) exoPlayer.playWhenReady = autoPlay
            DiagnosticLogger.info("Playback", "loadTrack", "Loading media mode=" + mode.name + " resume=" + resume + "ms")
        } catch (t: Throwable) {
            positions.fail()
            resumeAfterSeek = false
            exoPlayer.pause()
            DiagnosticLogger.error("Playback", "loadTrackFailed", "Could not open media: " + t.message, throwable = t)
            _state.update { it.copy(errorMessage = "Could not open media: " + t.localizedMessage, isBuffering = false) }
        }
    }

    fun playNextInQueue(track: MediaTrackItem) {
        val st = _state.value
        val current = st.currentTrack
        if (current == null) {
            playTrack(track, if (track.isVideo) PlaybackMode.VIDEO else PlaybackMode.AUDIO_ONLY)
            return
        }
        if (track.uri == current.uri) return
        val list = st.queue.filterNot { it.uri == track.uri }.toMutableList()
        val canonical = st.queue.firstOrNull { it.uri == track.uri } ?: track
        val index = list.indexOfFirst { it.uri == current.uri }
        list.add(index + 1, canonical)
        _state.update { it.copy(queue = list, currentIndex = index) }
        shuffleOrder = PlaybackQueuePolicy.reconcileOrder(list, shuffleOrder)
        if (st.shuffleEnabled) {
            val order = shuffleOrder.filterNot { it == track.uri }.toMutableList()
            order.add(order.indexOf(current.uri) + 1, track.uri)
            shuffleOrder = order
        }
    }

    fun enqueue(track: MediaTrackItem) {
        val st = _state.value
        if (st.queue.any { it.uri == track.uri }) return
        if (st.currentIndex < 0) {
            playTrack(track, if (track.isVideo) PlaybackMode.VIDEO else PlaybackMode.AUDIO_ONLY)
        } else {
            val list = st.queue + track
            _state.update { it.copy(queue = list) }
            shuffleOrder = PlaybackQueuePolicy.reconcileOrder(list, shuffleOrder)
        }
    }

    fun removeFromQueue(trackId: String) {
        val st = _state.value
        val current = st.currentTrack
        if (current?.id == trackId) persistCurrentPosition()
        val updated = _state.value.queue.filterNot { it.id == trackId }
        if (updated.size == st.queue.size) return
        shuffleOrder = PlaybackQueuePolicy.reconcileOrder(updated, shuffleOrder)
        val currentIndex = updated.indexOfFirst { it.uri == current?.uri }
        if (currentIndex >= 0) {
            _state.update { it.copy(queue = updated, currentIndex = currentIndex) }
        } else if (updated.isEmpty()) {
            activeTrack = null
            positions.clear()
            resumeAfterSeek = false
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            _state.update {
                it.copy(queue = emptyList(), currentIndex = -1, positionMs = 0L, durationMs = 0L,
                    bufferedPositionMs = 0L, isPlaying = false, isBuffering = false, isScrubbing = false,
                    abLoopStartMs = null, abLoopEndMs = null, techInfo = MediaTechnicalInfo(),
                    audioTracks = emptyList(), subtitleCues = emptyList(), lyrics = emptyList(), errorMessage = null)
            }
        } else {
            val wasPlaying = if (positions.pending != null) resumeAfterSeek else exoPlayer.playWhenReady
            selectTrack(updated, st.currentIndex.coerceIn(0, updated.lastIndex), st.mode, wasPlaying)
        }
    }

    fun jumpToQueueIndex(index: Int) {
        if (_state.value.queue.getOrNull(index) == null) return
        persistCurrentPosition()
        val st = _state.value
        selectTrack(st.queue, index, st.mode)
    }

    fun toggleFavorite(trackId: String) {
        _state.update { st ->
            st.copy(queue = st.queue.map { if (it.id == trackId) it.copy(isFavorite = !it.isFavorite) else it })
        }
        _state.value.queue.firstOrNull { it.id == trackId }?.let { MediaLibraryEngine.updatePlaybackMetadata(appContext, it) }
    }

    fun addBookmarkAtCurrentPosition() {
        val cur = _state.value.currentTrack ?: return
        val pos = lastValidPositionMs.coerceAtLeast(0L)
        _state.update { st ->
            st.copy(queue = st.queue.map {
                if (it.id == cur.id) it.copy(bookmarksMs = (it.bookmarksMs + pos).distinct().sorted()) else it
            })
        }
        _state.value.currentTrack?.let { MediaLibraryEngine.updatePlaybackMetadata(appContext, it) }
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
        val pos = pendingSeekTargetMs ?: lastValidPositionMs
        _state.update { it.copy(mode = newMode, positionMs = pos) }
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, newMode == PlaybackMode.AUDIO_ONLY)
            .build()
        // Only seek if player actually drifted during track toggle
        if (positions.pending == null && !positions.blocked && abs(exoPlayer.currentPosition - pos) > 500L && pos > 0L) {
            seekTo(pos)
        }
        DiagnosticLogger.info("Playback", "switchMode", "Switched mode=${newMode.name} at ${pos}ms")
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
        if (!_state.value.isScrubbing) return
        val target = _state.value.scrubPreviewMs
        _state.update { it.copy(isScrubbing = false) }
        seekTo(target)
    }

    fun cancelScrub() {
        _state.update { it.copy(isScrubbing = false, scrubPreviewMs = lastValidPositionMs) }
    }

    private fun preferredSeekParameters(): SeekParameters =
        if (_state.value.exactSeekEnabled) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC

    private fun issuePendingSeek(forceExact: Boolean) {
        val pending = positions.pending ?: return
        exoPlayer.setSeekParameters(if (forceExact) SeekParameters.EXACT else preferredSeekParameters())
        exoPlayer.seekTo(pending.targetMs)
    }

    fun seekTo(ms: Long) = seekToInternal(ms, forceExact = false)

    private fun seekToInternal(ms: Long, forceExact: Boolean) {
        if (!isActiveMedia()) return
        val prev = lastValidPositionMs
        val dur = getAuthoritativeDurationMs()
        val safeTarget = SeekPolicy.resolveSafeTargetMs(ms, dur, exoPlayer.isCurrentMediaItemSeekable, prev)
        if (safeTarget == null) {
            DiagnosticLogger.warn("Playback", "seekBlocked", "Media is not currently seekable",
                errorCode = "MEDIA_NOT_SEEKABLE", seekTelemetry = "prev=" + prev + " req=" + ms + " dur=" + dur)
            _state.update { it.copy(isScrubbing = false, errorMessage = "This media is not currently seekable.") }
            return
        }
        if (positions.pending == null) resumeAfterSeek = exoPlayer.playWhenReady
        initialResume = false
        positions.request(safeTarget, SystemClock.elapsedRealtime())
        endedHandled = false
        // Do not let a bad seek audibly/visibly restart playback before it settles.
        exoPlayer.playWhenReady = false
        _state.update { it.copy(positionMs = safeTarget, isScrubbing = false, isBuffering = true, errorMessage = null) }
        try {
            issuePendingSeek(forceExact)
            DiagnosticLogger.d("Playback", "seekRequested", "Seek requested; awaiting READY sample",
                seekTelemetry = "prev=" + prev + " req=" + ms + " target=" + safeTarget)
        } catch (t: Exception) {
            positions.fail()
            resumeAfterSeek = false
            _state.update { it.copy(positionMs = prev, isBuffering = false, errorMessage = "Seeking failed. Playback paused.") }
            DiagnosticLogger.error("Playback", "seekFailed", "Seek command failed", throwable = t)
        }
    }

    fun stepRelative(deltaMs: Long) {
        seekTo((pendingSeekTargetMs ?: lastValidPositionMs) + deltaMs)
    }

    fun frameStep(forward: Boolean) {
        val fps = _state.value.techInfo.fps.takeIf { it in 10f..240f } ?: 30f
        val frameMs = (1000f / fps).toLong().coerceAtLeast(16L)
        pause()
        val delta = if (forward) frameMs else -frameMs
        seekToInternal((pendingSeekTargetMs ?: lastValidPositionMs) + delta, forceExact = true)
    }

    fun setExactSeekEnabled(enabled: Boolean) {
        _state.update { it.copy(exactSeekEnabled = enabled) }
        if (positions.pending == null) exoPlayer.setSeekParameters(preferredSeekParameters())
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
        if (!isActiveMedia()) return
        val wantsPlayback = if (positions.pending != null) resumeAfterSeek else
            exoPlayer.playWhenReady && exoPlayer.playbackState != Player.STATE_ENDED && !positions.blocked
        if (wantsPlayback) pause() else resume()
    }

    /** Idempotent play entry for UI and lock-screen/headset commands. */
    fun resume() {
        if (!isActiveMedia()) return
        PlaybackRuntime.ensureService(appContext)
        if (positions.pending != null) {
            resumeAfterSeek = true
        } else if (positions.blocked || exoPlayer.playbackState == Player.STATE_ENDED) {
            val target = if (exoPlayer.playbackState == Player.STATE_ENDED && !positions.blocked) 0L else lastValidPositionMs
            seekTo(target)
            if (positions.pending != null) resumeAfterSeek = true
        } else {
            exoPlayer.play()
        }
    }

    fun pause() {
        resumeAfterSeek = false
        exoPlayer.pause()
        persistCurrentPosition()
    }

    fun nextTrack() {
        val st = _state.value
        val index = PlaybackQueuePolicy.adjacentIndex(st.queue, st.currentIndex, true,
            st.repeatMode == RepeatModeOption.ALL, shuffleOrder.takeIf { st.shuffleEnabled }) ?: return
        if (index == st.currentIndex) {
            seekTo(0L)
            if (positions.pending != null) resumeAfterSeek = true
        } else jumpToQueueIndex(index)
    }

    fun previousTrack() {
        val st = _state.value
        if ((pendingSeekTargetMs ?: lastValidPositionMs) > 3500L) {
            seekTo(0L)
            return
        }
        val index = PlaybackQueuePolicy.adjacentIndex(st.queue, st.currentIndex, false,
            st.repeatMode == RepeatModeOption.ALL, shuffleOrder.takeIf { st.shuffleEnabled }) ?: return
        if (index != st.currentIndex) jumpToQueueIndex(index) else seekTo(0L)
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
            RepeatModeOption.ALL -> Player.REPEAT_MODE_OFF // app owns the queue; ExoPlayer has one item
        }
        _state.update { it.copy(repeatMode = next) }
    }

    fun toggleShuffle() {
        val st = _state.value
        if (!st.shuffleEnabled) shuffleOrder = PlaybackQueuePolicy.shuffleOrder(st.queue, st.currentTrack?.uri)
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

    private var sleepDeadlineMs: Long = 0L

    fun setSleepTimerMinutes(minutes: Int) {
        val seconds = minutes.coerceIn(0, 1440) * 60
        sleepDeadlineMs = if (seconds > 0) SystemClock.elapsedRealtime() + seconds * 1000L else 0L
        _state.update { it.copy(sleepTimerRemainingSec = seconds) }
    }

    fun tickSleepTimerOneSecond() {
        if (sleepDeadlineMs == 0L) return
        val next = ((sleepDeadlineMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L) + 999L).div(1000L).toInt()
        _state.update { it.copy(sleepTimerRemainingSec = next) }
        if (next == 0) {
            sleepDeadlineMs = 0L
            pause()
        }
    }

    private fun retryPendingSeek(): Boolean = try {
        issuePendingSeek(forceExact = true)
        true
    } catch (t: Exception) {
        positions.fail()
        resumeAfterSeek = false
        exoPlayer.pause()
        _state.update { it.copy(positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
            isBuffering = false, errorMessage = "Seek recovery failed. Playback paused.") }
        DiagnosticLogger.error("Playback", "seekRecoveryFailed", "Unable to issue recovery seek", throwable = t)
        false
    }

    private fun processPlayerPosition() {
        if (!isActiveMedia()) return
        val ready = exoPlayer.playbackState == Player.STATE_READY || exoPlayer.playbackState == Player.STATE_ENDED
        val actual = exoPlayer.currentPosition.coerceAtLeast(0L)
        val before = positions.pending
        if (initialResume && before != null && ready && !exoPlayer.isCurrentMediaItemSeekable) {
            // A live/non-seekable stream cannot restore a saved position. Explain the fallback.
            initialResume = false
            positions.acceptAvailableStart(actual)
            _state.update { it.copy(positionMs = actual, isBuffering = false,
                errorMessage = "This stream cannot resume at a saved position; using the available start.") }
            DiagnosticLogger.warn("Playback", "resumeUnavailable", "Non-seekable stream started at available position",
                errorCode = "RESUME_NOT_SEEKABLE")
            exoPlayer.playWhenReady = resumeAfterSeek
            return
        }
        val decision = positions.observe(exoPlayer.currentMediaItem?.mediaId, ready, actual, SystemClock.elapsedRealtime())
        when (decision) {
            PlaybackPositionTracker.Decision.RETRY_EXACT -> {
                DiagnosticLogger.warn("Playback", "seekRetry", "Requested seek did not settle; retrying exact",
                    errorCode = "SEEK_RETRY", seekTelemetry = "target=" + before?.targetMs + " actual=" + actual)
                retryPendingSeek()
            }
            PlaybackPositionTracker.Decision.RESTORE -> {
                resumeAfterSeek = false
                exoPlayer.pause()
                DiagnosticLogger.warn("Playback", "seekRestore", "Restoring last confirmed position",
                    errorCode = "SEEK_RESTORE", seekTelemetry = "target=" + before?.targetMs + " actual=" + actual + " restore=" + lastValidPositionMs)
                if (retryPendingSeek()) _state.update { it.copy(positionMs = lastValidPositionMs) }
            }
            PlaybackPositionTracker.Decision.FAILED -> {
                resumeAfterSeek = false
                exoPlayer.pause()
                DiagnosticLogger.warn("Playback", "seekFailed", "Could not restore previous position; playback paused", errorCode = "SEEK_RESTORE_FAILED")
                _state.update { it.copy(positionMs = actual, isBuffering = false, errorMessage = "Seeking failed; playback paused. Choose a new position or reopen the file.") }
            }
            PlaybackPositionTracker.Decision.SETTLED -> {
                recoveryAttempts = 0
                initialResume = false
                exoPlayer.setSeekParameters(preferredSeekParameters())
                val restored = before?.phase == PlaybackPositionTracker.Phase.RESTORE
                DiagnosticLogger.d("Playback", "seekSettled", "Player position settled",
                    seekTelemetry = "target=" + before?.targetMs + " actual=" + actual)
                _state.update {
                    it.copy(positionMs = actual, isBuffering = false, recoveryAttemptCount = 0,
                        errorMessage = if (restored) "Seek failed; restored previous position and paused." else null)
                }
                if (!restored && exoPlayer.playbackState != Player.STATE_ENDED) exoPlayer.playWhenReady = resumeAfterSeek
                if (restored || !resumeAfterSeek) persistCurrentPosition()
            }
            PlaybackPositionTracker.Decision.UPDATED -> {
                if (!_state.value.isScrubbing) _state.update { it.copy(positionMs = lastValidPositionMs) }
            }
            PlaybackPositionTracker.Decision.IGNORE -> Unit
        }
        if (exoPlayer.playbackState == Player.STATE_ENDED && positions.pending == null && !positions.blocked && !endedHandled) {
            endedHandled = true
            handleEnded()
        }
    }

    fun pollPositionAndAbLoop() {
        if (!isActiveMedia()) return
        processPlayerPosition()
        if (!isActiveMedia()) return
        val st = _state.value
        val dur = getAuthoritativeDurationMs()
        val buf = exoPlayer.bufferedPosition.coerceAtLeast(0L)
        if (!st.isScrubbing && positions.pending == null && !positions.blocked &&
            exoPlayer.playbackState == Player.STATE_READY && st.abLoopStartMs != null &&
            st.abLoopEndMs != null && lastValidPositionMs >= st.abLoopEndMs) {
            seekTo(st.abLoopStartMs)
        }
        _state.update {
            it.copy(bufferedPositionMs = if (dur > 0L) buf.coerceAtMost(dur) else buf,
                durationMs = if (dur > 0L) dur else it.durationMs,
                isPlaying = exoPlayer.isPlaying,
                isBuffering = exoPlayer.playbackState == Player.STATE_BUFFERING || positions.pending != null,
                techInfo = it.techInfo.copy(isSeekable = exoPlayer.isCurrentMediaItemSeekable))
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
        val track = activeTrack ?: return
        if (!isActiveMedia() || !positions.hasObserved) return
        val pos = if (exoPlayer.playbackState == Player.STATE_ENDED && positions.pending == null && !positions.blocked) 0L else lastValidPositionMs.coerceAtLeast(0L)
        if (lastPersistedMs == pos) return
        lastPersistedMs = pos
        _state.update { it.copy(queue = PlaybackQueuePolicy.savePosition(it.queue, track.uri, pos)) }
        onPositionPersisted?.invoke(track.copy(lastPositionMs = pos), pos)
    }

    private fun handleEnded() {
        val st = _state.value
        persistCurrentPosition()
        if (st.repeatMode == RepeatModeOption.ONE) return // native single-item repeat
        if (!exoPlayer.playWhenReady && !resumeAfterSeek) return
        if (st.repeatMode == RepeatModeOption.ALL && st.queue.size == 1) {
            seekTo(0L)
            if (positions.pending != null) resumeAfterSeek = true
        } else {
            val next = PlaybackQueuePolicy.adjacentIndex(st.queue, st.currentIndex, true,
                st.repeatMode == RepeatModeOption.ALL, shuffleOrder.takeIf { st.shuffleEnabled })
            if (next != null && next != st.currentIndex) jumpToQueueIndex(next)
        }
    }

    fun checkpoint() { persistCurrentPosition() }

    fun release() {
        persistCurrentPosition()
        try { equalizer?.release() } catch (_: Throwable) {}
        try { bassBoost?.release() } catch (_: Throwable) {}
        try { exoPlayer.release() } catch (_: Throwable) {}
    }
}
