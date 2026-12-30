package com.baldeep.pixelwidgets

import android.app.Application
import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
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
@Config(sdk = [35], qualifiers = "w411dp-h917dp-420dpi")
class MusicEditorTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    @get:Rule(order = 0)
    val host = object : ExternalResource() {
        override fun before() { shadowOf(ctx.packageManager).addActivityIfNotPresent(ComponentName(ctx, ComponentActivity::class.java)) }
    }

    @get:Rule(order = 1)
    val ui = createComposeRule()

    @Test
    fun slidersAndColorsChoose() {
        var s by mutableStateOf(musicPresets[0].apply(Style.music))
        var times = 0
        ui.setContent { AppTheme { Surface { Column(Modifier.verticalScroll(rememberScrollState())) { MusicTiles(s, 186f to 186f) { s = it; times++ }; MusicLookSections(s, 186f to 186f) { s = it; times++ } } } } }
        ui.waitForIdle()
        assertEquals(0, times) // opening them changes nothing
        ui.onNodeWithContentDescription("Next: Cover design").performScrollTo().performClick()
        ui.waitForIdle()
        assertEquals(Form.SQUARE, s.coverShape)
        ui.onNodeWithContentDescription("Cover design").performTouchInput { swipeLeft() }
        ui.waitForIdle()
        assertEquals(Form.CLOVER, s.coverShape)
        assertEquals(MusicLayout.CORNERS, s.musicLayout)
        ui.onNodeWithContentDescription("Next: Button placement").performScrollTo().performClick()
        ui.waitForIdle()
        assertEquals(MusicLayout.OVER, s.musicLayout)
        // Through all of the placements, the cover stays
        repeat(5) {
            ui.onNodeWithContentDescription("Next: Button placement").performClick()
            ui.waitForIdle()
            assertEquals(Form.CLOVER, s.coverShape)
        }
        assertEquals(MusicLayout.BUTTONS, s.musicLayout)
        ui.onNodeWithText("Purple").performScrollTo().performClick()
        assertEquals(MusicReady.PURPLE.on(s), s)
        // A ready-made look moves the sliders with it, and they don't move it back
        ui.onNodeWithText("Buttons only").performScrollTo().performClick()
        ui.waitForIdle()
        assertEquals(musicPresets[6].apply(s), s)
        assertEquals(Form.NONE, s.coverShape)
        assertEquals(10, times)
    }
}
