package com.baldeep.pixelwidgets

import android.app.Application
import android.content.ComponentName
import androidx.activity.ComponentActivity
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

    private fun page(kind: Kind) {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val style = if (kind == Kind.BATTERY) Style.default(kind).copy(batteryLook = BatteryLook.SUN) else Style.default(kind)
        ui.setContent { AppTheme { Scene { Editor(kind, style, FitData.sample, if (kind == Kind.MUSIC) 186f else 374f, if (kind == Kind.MUSIC) 186f else 120f, kind != Kind.FIT, 0, {}, {}, sample = true) } } }
        ui.onNodeWithText("Undo").assertDoesNotExist()
        ui.onNodeWithText("Backdrop").assertDoesNotExist()
        ui.onRoot().captureRoboImage("build/pictures/page-${kind.name.lowercase()}-${if (ctx.resources.configuration.isNightModeActive) "dark" else "light"}.png")
    }

    @Test fun clockPage() = page(Kind.CLOCK)
    @Test fun fitPage() = page(Kind.FIT)
    @Test fun folderPage() = page(Kind.FOLDER)
    @Test fun batteryPage() = page(Kind.BATTERY)
    @Test fun musicPage() = page(Kind.MUSIC)

    @Test @Config(qualifiers = "w411dp-h917dp-notnight-420dpi") fun clockPageByDay() = page(Kind.CLOCK)
    @Test @Config(qualifiers = "w411dp-h917dp-notnight-420dpi") fun fitPageByDay() = page(Kind.FIT)
    @Test @Config(qualifiers = "w411dp-h917dp-notnight-420dpi") fun batteryPageByDay() = page(Kind.BATTERY)

    /** The window asks Android for the wallpaper only while the button is on, and the scene makes way for it. */
    @Test
    fun theOwnWallpaperComesAndGoes() {
        var scene: SceneState? = null
        var window: android.view.Window? = null
        ui.setContent {
            window = (androidx.compose.ui.platform.LocalContext.current as android.app.Activity).window
            AppTheme { Scene { scene = LocalScene.current; Editor(Kind.BATTERY, Style.default(Kind.BATTERY), null, 374f, 120f, true, 0, {}, {}) } }
        }
        fun asks() = window!!.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER != 0
        assertEquals(false to false, asks() to scene!!.clear)
        ui.onNodeWithText("On my wallpaper").performClick()
        ui.waitForIdle()
        assertEquals(true to true, asks() to scene!!.clear)
        ui.onRoot().captureRoboImage("build/pictures/page-wallpaper.png")
        ui.onNodeWithText("On my wallpaper").performClick()
        ui.waitForIdle()
        assertEquals(false to false, asks() to scene!!.clear)
    }
}
