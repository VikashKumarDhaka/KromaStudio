package com.example.engine

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.MainActivity

/**
 * A foreground Media3 session for user-initiated playback. It uses the same engine as the UI;
 * system commands enter the authoritative seek and play/pause pipeline rather than bypassing it.
 */
@OptIn(UnstableApi::class)
class KromaPlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val controller = PlaybackRuntime.attachService(this)
        val activity = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        try {
            session = MediaSession.Builder(this, SessionPlayer(controller))
                .setSessionActivity(activity)
                .setCallback(object : MediaSession.Callback {
                    override fun onConnect(
                        session: MediaSession,
                        controller: MediaSession.ControllerInfo
                    ): MediaSession.ConnectionResult {
                        // Do not expose arbitrary playlist replacement, track selection or raw
                        // repeat/shuffle commands: Kroma owns the real queue and its seek state.
                        val commands = Player.Commands.Builder().addAll(
                            Player.COMMAND_PLAY_PAUSE,
                            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                            Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
                            Player.COMMAND_SEEK_BACK,
                            Player.COMMAND_SEEK_FORWARD,
                            Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                            Player.COMMAND_GET_TIMELINE,
                            Player.COMMAND_GET_METADATA,
                            Player.COMMAND_GET_VOLUME,
                            Player.COMMAND_SET_VOLUME,
                            Player.COMMAND_SET_SPEED_AND_PITCH
                        ).build()
                        return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                            .setAvailablePlayerCommands(commands)
                            .build()
                    }
                }).build()
            session?.let { addSession(it) }
        } catch (e: Exception) {
            DiagnosticLogger.warn("Playback", "sessionCreate", "Media service session unavailable: " + e.javaClass.simpleName)
            stopSelf()
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        session?.let {
            removeSession(it)
            it.release()
        }
        session = null
        PlaybackRuntime.detachService()
        super.onDestroy()
    }

    private class SessionPlayer(private val controller: UnifiedPlaybackController) : ForwardingPlayer(controller.exoPlayer) {
        override fun play() = controller.resume()
        override fun pause() = controller.pause()
        override fun setPlayWhenReady(playWhenReady: Boolean) {
            if (playWhenReady) controller.resume() else controller.pause()
        }
        override fun seekTo(positionMs: Long) = controller.seekTo(positionMs)
        override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
            if (mediaItemIndex == 0) controller.seekTo(positionMs)
        }
        override fun seekToDefaultPosition() = controller.seekTo(0L)
        override fun seekToDefaultPosition(mediaItemIndex: Int) {
            if (mediaItemIndex == 0) controller.seekTo(0L)
        }
        override fun seekBack() = controller.stepRelative(-controller.state.value.seekIntervalSec * 1000L)
        override fun seekForward() = controller.stepRelative(controller.state.value.seekIntervalSec * 1000L)
        override fun setPlaybackSpeed(speed: Float) = controller.setSpeedAndPitch(speed)
        override fun setPlaybackParameters(playbackParameters: PlaybackParameters) =
            controller.setSpeedAndPitch(playbackParameters.speed, playbackParameters.pitch)
        override fun setVolume(volume: Float) = controller.setVolume(volume)
    }
}
