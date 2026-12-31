package com.baldeep.pixelwidgets

import android.app.Application
import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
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
        ui.setContent { AppTheme { Scene { Editor(Kind.CLOCK, Style.clock.withSky().copy(details = listOf(Detail.FEELS, Detail.RAIN)), FitData.sample, 374f, 203f, true, 2, {}, {}) } } }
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

    @androidx.compose.runtime.Composable
    private fun Behind(content: @androidx.compose.runtime.Composable () -> Unit) = AppTheme {
        // Something as busy as a wallpaper can be
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(0xFF3E6FA8, 0xFFE9B7A0, 0xFFF7E9D2).map { androidx.compose.ui.graphics.Color(it) }))) { Scene(clear = true) { content() } }
    }

    private fun page(kind: Kind, placed: Boolean = true) {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val style = if (kind == Kind.BATTERY) Style.default(kind).copy(batteryLook = BatteryLook.SUN) else Style.default(kind)
        ui.setContent { Behind { Editor(kind, style, FitData.sample, if (kind == Kind.MUSIC) 186f else if (placed) 374f else 360f, if (kind == Kind.MUSIC) 186f else if (placed) 120f else 92f, placed, 0, {}, {}, sample = true) } }
        ui.onNodeWithText("Undo").assertDoesNotExist()
        ui.onNodeWithText("Backdrop").assertDoesNotExist()
        ui.onRoot().captureRoboImage("build/pictures/${if (placed) "page" else "new"}-${kind.name.lowercase()}-${if (ctx.resources.configuration.isNightModeActive) "dark" else "light"}.png")
    }

    @Test fun clockPage() = page(Kind.CLOCK)
    @Test fun fitPage() = page(Kind.FIT)
    @Test fun folderPage() = page(Kind.FOLDER)
    @Test fun batteryPage() = page(Kind.BATTERY)
    @Test fun musicPage() = page(Kind.MUSIC)

    @Test @Config(qualifiers = "w411dp-h917dp-notnight-420dpi") fun clockPageByDay() = page(Kind.CLOCK)
    @Test @Config(qualifiers = "w411dp-h917dp-notnight-420dpi") fun fitPageByDay() = page(Kind.FIT)
    @Test @Config(qualifiers = "w411dp-h917dp-notnight-420dpi") fun batteryPageByDay() = page(Kind.BATTERY)

    /** A new widget's page, as the activity shows it: on the phone's own wallpaper, and with no buttons for it. */
    @Test
    fun theWallpaperIsAlwaysBehindTheSample() {
        for (kind in Kind.entries) {
            val ctx = ApplicationProvider.getApplicationContext<Application>()
            androidx.test.core.app.ActivityScenario.launch<EditActivity>(android.content.Intent(ctx, EditActivity::class.java).putExtra("kind", kind.name)).use { s ->
                s.onActivity { assertEquals(true, it.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER != 0) }
                listOf("On my wallpaper", "Two rows").forEach { ui.onNodeWithText(it).assertDoesNotExist() }
            }
        }
    }

    @Test fun newFitPage() = page(Kind.FIT, false)
    @Test fun newBatteryPage() = page(Kind.BATTERY, false)
    @Test fun newClockPages() {
        var size by androidx.compose.runtime.mutableStateOf(ClockSize.STRIP)
        ui.setContent { Behind { Editor(Kind.CLOCK, Style.clock.withSky().copy(clockSize = size), null, 360f, 92f, false, 0, {}, {}) } }
        ClockSize.entries.forEach {
            size = it
            ui.waitForIdle()
            ui.onRoot().captureRoboImage("build/pictures/new-clock-${it.columns}x${it.rows}.png")
        }
    }
}
