package com.baldeep.pixelwidgets

import android.app.Application
import android.content.ComponentName
import android.graphics.Color as AColor
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
class ColorTest {
    @get:Rule(order = 0)
    val host = object : ExternalResource() {
        override fun before() { shadowOf(ctx.packageManager).addActivityIfNotPresent(ComponentName(ctx, ComponentActivity::class.java)) }
    }
    @get:Rule(order = 1) val rule = createComposeRule()
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()
    private val olive = 0xFFCFC88A.toInt()

    @Test
    fun readsColorCodes() {
        assertEquals(olive, parseColor("#CFC88A"))
        assertEquals(olive, parseColor(" cfc88a "))
        assertNull(parseColor("#CFC88"))
        assertNull(parseColor("#GGGGGG"))
        assertEquals("#CFC88A", colorCode(olive))
    }

    @Test
    fun everyColorHasItsPlaceOnTheHexagon() {
        for (hue in 0 until 360 step 7) for (sat in listOf(0.1f, 0.5f, 1f)) {
            val p = Hexagon.spot(hue.toFloat(), sat)
            val (h, s) = Hexagon.at(p.x, p.y)
            assertEquals(hue.toFloat(), if (hue == 0 && h > 359f) h - 360 else h, 0.1f)
            assertEquals(sat, s, 0.001f)
        }
    }

    @Test
    fun keepsTheLastSixColors() {
        for (c in 1..7) RecentColors.add(ctx, c)
        RecentColors.add(ctx, 4)
        assertEquals(listOf(4, 7, 6, 5, 3, 2), RecentColors.all(ctx))
    }

    private fun step() = repeat(5) {
        shadowOf(Looper.getMainLooper()).idle()
        rule.mainClock.advanceTimeByFrame()
    }

    @Test
    fun picksByTouchBarCodeAndBefore() {
        RecentColors.add(ctx, 0xFF336699.toInt())
        var got = olive
        rule.setContent { AppTheme { Surface { Box(Modifier.width(300.dp).padding(16.dp)) { ColorPicker(olive) { got = it } } } } }
        rule.onNodeWithContentDescription("White").performClick()
        rule.runOnIdle { assertEquals("white in one tap", AColor.WHITE, got) }
        rule.onNodeWithContentDescription("Recent color #336699").performClick()
        rule.runOnIdle { assertEquals(0xFF336699.toInt(), got) }
        rule.onNodeWithText("Palette").performClick()
        val palette = rule.onNodeWithTag("palette")
        fun hsv() = FloatArray(3).also { AColor.colorToHSV(got, it) }
        // Red is at the right corner, and a finger that leaves the palette stays on its edge
        palette.performTouchInput { down(center); moveTo(Offset(width * 0.7f, height / 2f)); moveTo(Offset(width + 90f, height / 2f)); up() }
        rule.runOnIdle { assertTrue(hsv().let { (it[0] < 1f || it[0] > 359f) && it[1] > 0.99f && it[2] in 0.59f..0.61f }) }
        rule.onNodeWithTag("brightness").performTouchInput { down(center); moveTo(Offset(width / 2f, -30f)); up() }
        rule.runOnIdle { assertEquals("full red", 1f, hsv()[2], 0.01f) }
        palette.performTouchInput { down(center); up() }
        rule.runOnIdle { assertTrue("the middle is white", hsv().let { it[1] < 0.02f && it[2] > 0.99f }) }
        rule.onNodeWithTag("brightness").performTouchInput { down(center); moveTo(Offset(width / 2f, height + 30f)); up() }
        rule.runOnIdle { assertEquals("the bottom is black", AColor.BLACK, got) }
        palette.performTouchInput { down(Offset(width * 0.02f, height / 2f)); up() }
        rule.runOnIdle { assertTrue("from black, a touch still gives a color", hsv().let { it[0] in 179f..181f && it[1] > 0.9f && it[2] > 0.99f }) }
        rule.onNodeWithText("Before").performClick()
        rule.runOnIdle { assertEquals("exactly the first color", olive, got) }
        // The cursor in a text field blinks for ever, so from here on the clock moves by hand
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText(colorCode(got)).performClick()
        step()
        rule.onNodeWithText("Color code").performTextReplacement("#ff8800")
        step()
        assertEquals(0xFFFF8800.toInt(), got)
    }

    @Test
    fun pictureColorPicker() {
        listOf(0xFF336699, 0xFFFF6B4A, 0xFFE8744C, 0xFFF6EFCF, 0xFF1E1B0A, 0xFF7CC466).forEach { RecentColors.add(ctx, it.toInt()) }
        rule.setContent { AppTheme { ColorDialog(olive, {}, {}) } }
        rule.onNodeWithContentDescription("White").performClick()
        rule.waitForIdle()
        rule.onNode(isDialog()).captureRoboImage("build/pictures/color-picker.png")
        rule.onNodeWithText("Palette").performClick()
        rule.onNodeWithTag("palette").performTouchInput { down(Offset(width * 0.7f, height * 0.3f)); up() }
        rule.waitForIdle()
        rule.onNode(isDialog()).captureRoboImage("build/pictures/color-picker-palette.png")
    }
}
