package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.engine.PhotoRenderEngine
import com.example.model.PhotoEditState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun appNameMatchesKromaStudio() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Kroma Studio", context.getString(R.string.app_name))
    }

    @Test
    fun photoRenderEngine_appliesExposureAndComputesHistogram() {
        val bmp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(80, 100, 120))
        val out = PhotoRenderEngine.render(bmp, PhotoEditState(exposure = 1.0f), applyOverlays = false)
        assertNotNull(out)
        val center = out.getPixel(16, 16)
        assertTrue("Exposure +1 EV should brighten red channel", Color.red(center) > 130)
        val hist = PhotoRenderEngine.computeHistogram(out)
        assertEquals(64, hist.luma.size)
        assertTrue(hist.luma.maxOrNull()!! > 0.5f)
        out.recycle()
        bmp.recycle()
    }

    @Test
    fun studioViewModel_initializesCleanly() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = com.example.ui.StudioViewModel(app)
        assertNotNull(vm.uiState.value)

        val photoState = PhotoEditState(
            exposure = 0.5f,
            drawStrokes = listOf(
                com.example.model.DrawStroke(
                    id = "s1",
                    points = listOf(
                        com.example.model.StrokePoint(0.1f, 0.2f),
                        com.example.model.StrokePoint(0.8f, 0.9f)
                    ),
                    colorArgb = 0xFFE8A838L
                )
            )
        )
        val photoJson = vm.repository.encodePhotoState(photoState)
        val decodedPhoto = vm.repository.decodePhotoState(photoJson)
        assertEquals(photoState, decodedPhoto)

        val videoState = com.example.model.VideoProjectState()
        val videoJson = vm.repository.encodeVideoState(videoState)
        val decodedVideo = vm.repository.decodeVideoState(videoJson)
        assertEquals(videoState, decodedVideo)
    }
}
