package com.example.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackOwnersTest {
    @Test fun serviceKeepsEngineAliveAfterUiCloses() {
        val owners = PlaybackOwners()
        owners.acquireUi()
        owners.requestService()
        owners.releaseUi()
        assertFalse(owners.canRelease)
        owners.attachService()
        assertFalse(owners.canRelease)
        owners.detachService()
        assertTrue(owners.canRelease)
    }

    @Test fun serviceStopDoesNotReleaseEngineWhileUiStillOwnsIt() {
        val owners = PlaybackOwners()
        owners.acquireUi()
        owners.attachService()
        owners.detachService()
        assertFalse(owners.canRelease)
        assertTrue(owners.needsService)
        owners.releaseUi()
        assertTrue(owners.canRelease)
    }

    @Test fun failedStartAllowsRetryAndRelease() {
        val owners = PlaybackOwners()
        owners.acquireUi()
        owners.requestService()
        assertFalse(owners.needsService)
        owners.serviceStartFailed()
        assertTrue(owners.needsService)
        owners.releaseUi()
        assertTrue(owners.canRelease)
    }
}
