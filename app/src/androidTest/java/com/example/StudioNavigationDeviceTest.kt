package com.example

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import java.io.File
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StudioNavigationDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun capture(name: String) {
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val file = File(compose.activity.cacheDir, name + ".png")
        file.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    @Test fun rootNavigationAndPrintActionsSurviveOrientationChange() {
        compose.onNodeWithTag("nav_media_library").assertIsDisplayed().performClick()
        compose.onNodeWithTag("media_add_folder_button").assertIsDisplayed()
        compose.runOnIdle { compose.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        compose.waitUntil(5000L) { compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
        compose.waitForIdle()
        compose.onNodeWithTag("nav_home").assertIsDisplayed().performClick()
        compose.onNodeWithTag("home_scroll").performScrollToNode(hasTestTag("home_print_tile"))
        compose.onNodeWithTag("home_print_tile").performClick()
        compose.onNodeWithTag("print_back_button").assertIsDisplayed()
        compose.onNodeWithTag("print_export_pdf_button").assertIsDisplayed()
        compose.onNodeWithTag("print_native_button").assertIsDisplayed()
        capture("review_print_landscape")
        compose.onNodeWithTag("print_back_button").performClick()
        compose.runOnIdle { compose.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        compose.waitUntil(5000L) { compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT }
        compose.waitForIdle()
        capture("review_home_portrait")
        compose.onNodeWithTag("nav_settings").assertIsDisplayed().performClick()
        compose.onNodeWithTag("settings_scroll").performScrollToNode(hasTestTag("settings_open_diagnostics_card"))
        compose.onNodeWithTag("settings_open_diagnostics_card").performClick()
        compose.onNodeWithTag("diagnostics_back_button").assertIsDisplayed()
        capture("review_diagnostics_portrait")
    }
}
