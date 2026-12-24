package com.example.engine

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import com.example.model.LyricLine
import com.example.model.MediaTrackItem
import com.example.model.PlaybackMode
import com.example.model.RepeatModeOption
import com.example.model.SubtitleCue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class PlaybackUiState(
    val queue: List<MediaTrackItem> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val mode: PlaybackMode = PlaybackMode.AUDIO_ONLY,
    val speed: Float = 1f,
    val pitch: Float = 1f,
    val repeatMode: RepeatModeOption = RepeatModeOption.OFF,
    val shuffleEnabled: Boolean = false,
    val abLoopStartMs: Long? = null,
    val abLoopEndMs: Long? = null,
    val sleepTimerRemainingSec: Int = 0,
    val volume: Float = 1f,
    val bassBoostStrength: Int = 0, // 0..1000
    val eqBandsDb: List<Float> = listOf(0f, 0f, 0f, 0f, 0f),
    val subtitleCues: List<SubtitleCue> = emptyList(),
    val subtitleOffsetMs: Long = 0L,
    val lyrics: List<LyricLine> = emptyList(),
    val audioSessionId: Int = 0,
    val errorMessage: String? = null
) {
    val currentTrack: MediaTrackItem? get() = queue.getOrNull(currentIndex)
    val hasActiveMedia: Boolean get() = currentTrack != null
}

/**
 * Single coordinated Media3 ExoPlayer + MediaSession engine.
 * Guarantees no conflicting audio sessions across Video Player, Audio Player, and Play-as-Audio mode.
 * Disables C.TRACK_TYPE_VIDEO when playing video as audio to reduce decoding/GPU battery draw.
 */
@OptIn(UnstableApi::class)
class UnifiedPlaybackController(context: Context) {

    private val appContext = context.applicationContext
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null

    val exoPlayer: ExoPlayer = ExoPlayer.Builder(appContext)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            /* handleAudioFocus = */ true
        )
        .setHandleAudioBecomingNoisy(true)
        .build()

    private var mediaSession: MediaSession? = null

    private fun ensureMediaSession() {
        if (mediaSession == null) {
            try {
                mediaSession = MediaSession.Builder(appContext, exoPlayer).build()
            } catch (_: Throwable) {
                // Keep playback working even if the host device disallows MediaSession creation
            }
        }
    }

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    init {
        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val dur = exoPlayer.duration.coerceAtLeast(0L)
                _state.update { it.copy(durationMs = dur) }
                if (playbackState == Player.STATE_ENDED) {
                    handleEnded()
                }
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                _state.update { it.copy(audioSessionId = audioSessionId) }
                attachAudioEffects(audioSessionId)
            }

            override fun onPlayerError(error: PlaybackException) {
                _state.update { it.copy(errorMessage = "Playback error: ${error.errorCodeName}", isPlaying = false) }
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
        } catch (_: Throwable) {
            // Device may disallow global/software audio effects in test/sandbox environments
        }
    }

    fun playTrack(track: MediaTrackItem, mode: PlaybackMode, replaceQueue: Boolean = false) {
        val curQueue = _state.value.queue.toMutableList()
        val idx = if (replaceQueue || curQueue.isEmpty()) {
            curQueue.clear()
            curQueue.add(track)
            0
        } else {
            val found = curQueue.indexOfFirst { it.id == track.id }
            if (found >= 0) found else { curQueue.add(track); curQueue.lastIndex }
        }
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
        loadCurrentTrack(track, mode)
    }

    fun enqueue(track: MediaTrackItem) {
        val cur = _state.value.queue
        if (cur.none { it.id == track.id }) {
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

    fun toggleFavorite(trackId: String) {
        _state.update { st ->
            st.copy(queue = st.queue.map { if (it.id == trackId) it.copy(isFavorite = !it.isFavorite) else it })
        }
    }

    fun addBookmarkAtCurrentPosition() {
        val cur = _state.value.currentTrack ?: return
        val pos = _state.value.positionMs
        _state.update { st ->
            st.copy(queue = st.queue.map {
                if (it.id == cur.id) it.copy(bookmarksMs = (it.bookmarksMs + pos).distinct().sorted()) else it
            })
        }
    }

    fun switchMode(newMode: PlaybackMode) {
        val track = _state.value.currentTrack ?: return
        if (!track.isVideo && newMode == PlaybackMode.VIDEO) return
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        _state.update { it.copy(mode = newMode, positionMs = pos) }
        // Disable video decoding/rendering completely in AUDIO_ONLY mode to save battery
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, newMode == PlaybackMode.AUDIO_ONLY)
            .build()
        exoPlayer.seekTo(pos)
    }

    private fun loadCurrentTrack(track: MediaTrackItem, mode: PlaybackMode) {
        try {
            ensureMediaSession()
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
            exoPlayer.setMediaItem(item)
            exoPlayer.prepare()
            if (track.lastPositionMs > 1000L) {
                exoPlayer.seekTo(track.lastPositionMs)
            }
            exoPlayer.playbackParameters = PlaybackParameters(_state.value.speed, _state.value.pitch)
            exoPlayer.playWhenReady = true
        } catch (t: Throwable) {
            _state.update { it.copy(errorMessage = "Could not open media: ${t.localizedMessage}") }
        }
    }

    fun togglePlayPause() {
        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
    }

    fun pause() {
        exoPlayer.pause()
    }

    fun seekTo(ms: Long) {
        val clamped = ms.coerceIn(0L, _state.value.durationMs.coerceAtLeast(1L))
        exoPlayer.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
    }

    fun stepRelative(deltaMs: Long) {
        seekTo(exoPlayer.currentPosition + deltaMs)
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
        loadCurrentTrack(track, if (track.isVideo) st.mode else PlaybackMode.AUDIO_ONLY)
    }

    fun previousTrack() {
        val st = _state.value
        if (st.queue.isEmpty()) return
        if (exoPlayer.currentPosition > 3500L) {
            seekTo(0L)
            return
        }
        val prevIdx = if (st.currentIndex <= 0) st.queue.lastIndex else st.currentIndex - 1
        val track = st.queue[prevIdx]
        _state.update { it.copy(currentIndex = prevIdx) }
        loadCurrentTrack(track, if (track.isVideo) st.mode else PlaybackMode.AUDIO_ONLY)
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
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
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
        if (next == 0) {
            exoPlayer.pause()
        }
    }

    fun pollPositionAndAbLoop() {
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val dur = exoPlayer.duration.coerceAtLeast(0L)
        val st = _state.value
        if (st.abLoopStartMs != null && st.abLoopEndMs != null && pos >= st.abLoopEndMs) {
            exoPlayer.seekTo(st.abLoopStartMs)
        }
        _state.update {
            it.copy(
                positionMs = pos,
                durationMs = if (dur > 0) dur else it.durationMs,
                isPlaying = exoPlayer.isPlaying
            )
        }
    }

    fun setVolume(vol: Float) {
        val v = vol.coerceIn(0f, 1f)
        exoPlayer.volume = v
        _state.update { it.copy(volume = v) }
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

    fun loadLyrics(lrcText: String) {
        _state.update { it.copy(lyrics = LrcCodec.parse(lrcText)) }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    private fun handleEnded() {
        val st = _state.value
        if (st.repeatMode == RepeatModeOption.ALL && st.queue.size > 1) {
            nextTrack()
        }
    }

    fun release() {
        try { equalizer?.release() } catch (_: Throwable) {}
        try { bassBoost?.release() } catch (_: Throwable) {}
        try { mediaSession?.release() } catch (_: Throwable) {}
        mediaSession = null
        try { exoPlayer.release() } catch (_: Throwable) {}
    }
}
