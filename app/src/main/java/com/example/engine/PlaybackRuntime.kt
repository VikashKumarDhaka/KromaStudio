package com.example.engine

import android.content.Context
import android.content.Intent
import androidx.annotation.MainThread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Process-local ownership for the single Media3 engine, shared by the UI and media service.
 * All calls (including creation, player access and polling) run on the main thread.
 */
@MainThread
internal object PlaybackRuntime {
    private val owners = PlaybackOwners()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: UnifiedPlaybackController? = null
    private var poller: Job? = null

    private fun engine(context: Context): UnifiedPlaybackController {
        controller?.let { return it }
        val app = context.applicationContext
        val created = UnifiedPlaybackController(app)
        controller = created
        created.setPositionPersistenceListener { track, position ->
            MediaLibraryEngine.recordPlaybackPosition(app, track, position)
        }
        poller = scope.launch {
            var iterations = 0
            while (true) {
                delay(200L)
                created.pollPositionAndAbLoop()
                if (++iterations % 5 == 0) created.tickSleepTimerOneSecond()
                if (iterations % 25 == 0) created.checkpoint()
            }
        }
        return created
    }

    fun acquireUi(context: Context): UnifiedPlaybackController {
        owners.acquireUi()
        return engine(context)
    }

    fun releaseUi() {
        owners.releaseUi()
        releaseIfUnused()
    }

    fun attachService(context: Context): UnifiedPlaybackController {
        owners.attachService()
        return engine(context)
    }

    fun detachService() {
        owners.detachService()
        controller?.pause()
        releaseIfUnused()
    }

    fun ensureService(context: Context) {
        if (!owners.needsService) return
        owners.requestService()
        try {
            // A user-initiated playback command while the activity is visible starts this service.
            // MediaSessionService promotes it to foreground when playback becomes ongoing.
            checkNotNull(context.startService(Intent(context, KromaPlaybackService::class.java)))
        } catch (e: Exception) {
            owners.serviceStartFailed()
            DiagnosticLogger.warn("Playback", "serviceStart", "Background playback unavailable: " + e.javaClass.simpleName)
        }
    }

    private fun releaseIfUnused() {
        if (!owners.canRelease) return
        poller?.cancel()
        poller = null
        controller?.release()
        controller = null
    }
}
