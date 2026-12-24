package com.example.engine

/** The UI and the service share one engine, but neither may release the other's player. */
internal class PlaybackOwners {
    private var uiOwners = 0
    private var serviceAttached = false
    private var serviceRequested = false

    val canRelease: Boolean get() = uiOwners == 0 && !serviceAttached && !serviceRequested
    val needsService: Boolean get() = !serviceAttached && !serviceRequested

    fun acquireUi() { uiOwners++ }
    fun releaseUi() { if (uiOwners > 0) uiOwners-- }
    fun requestService() { serviceRequested = true }
    fun serviceStartFailed() { serviceRequested = false }
    fun attachService() { serviceRequested = false; serviceAttached = true }
    fun detachService() { serviceRequested = false; serviceAttached = false }
}
