package com.baldeep.pixelwidgets

import android.app.Application
import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h917dp-night-420dpi")
class EditorTest {
    /** The empty activity that the rule below draws in. */
    @get:Rule(order = 0)
    val host = object : ExternalResource() {
        override fun before() {
            val ctx = ApplicationProvider.getApplicationContext<Application>()
            shadowOf(ctx.packageManager).addActivityIfNotPresent(ComponentName(ctx, ComponentActivity::class.java))
        }
    }

    @get:Rule(order = 1)
    val ui = createComposeRule()

    /** The settings as on a phone, with a section opened by a tap. */
    @Test
    fun sectionsOpenAndClose() {
        Weather.sample = { Reading(0, 14.0, 9.0, 11.0, 63.0, 0.0, 16.0, 3.0) }
        ui.setContent { AppTheme { Surface { Editor(Kind.CLOCK, Style.clock.withSky().copy(details = listOf(Detail.FEELS, Detail.RAIN)), FitData.sample, 374f, 203f, true, 2, {}, {}, onUndo = {}) } } }
        ui.onNodeWithText("Temperature size").assertExists()
        ui.onNodeWithText("Temperature").performClick()
        ui.onNodeWithText("Temperature size").assertDoesNotExist()
        ui.onNodeWithText("VPD").assertDoesNotExist()
        ui.onNodeWithText("Feels like · Rain chance").assertExists()
        ui.onRoot().captureRoboImage("build/pictures/sections-closed.png")
        ui.onNodeWithText("Details").performClick()
        ui.onNodeWithText("VPD").assertExists()
        ui.onRoot().captureRoboImage("build/pictures/sections-open.png")
        Weather.sample = null
    }
}
