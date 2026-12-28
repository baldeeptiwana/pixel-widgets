package com.baldeep.pixelwidgets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Surface
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws the widgets and the settings to build/pictures, so that a look at them needs no phone. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h1500dp-420dpi")
class PicturesTest {
    private val day = FitData.sample

    @Test
    fun styleSurvivesSaving() {
        val s = Style.clock.copy(name2 = "Patiala's \"home\"", stats = listOf(Stat.FLOORS), goal = 7500, font = WidgetFont.ANTON, tapClock = "com.example.app", showTime = false)
        assertEquals(s, Style.fromJson(s.toJson(), Style()))
        assertEquals(day, FitData.fromJson(day.toJson()))
        assertEquals(emptyList<Stat>(), Style.fromJson(Style(stats = emptyList()).toJson(), Style()).stats)
    }

    @Test
    fun aLookLeavesTheRestAlone() {
        val from = Style.fit.copy(font = WidgetFont.BEBAS, scheme = Scheme.ROSE, goal = 1234)
        val to = Style.clock.withLook(from)
        assertEquals(WidgetFont.BEBAS, to.font)
        assertEquals(Scheme.ROSE, to.scheme)
        assertEquals(Style.clock.goal, to.goal)
        assertEquals(Style.clock.name2, to.name2)
    }

    @Test
    fun fit() = captureRoboImage("build/pictures/fit.png") {
        AppTheme { Surface { Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WidgetPreview(Kind.FIT, Style.fit, day, 360f, 92f)
            WidgetPreview(Kind.FIT, Style.fit, day, 360f, 190f)
            WidgetPreview(Kind.FIT, presets(Kind.FIT)[0].apply(Style.fit), day, 360f, 92f)
            WidgetPreview(Kind.FIT, presets(Kind.FIT)[2].apply(Style.fit).copy(font = WidgetFont.FREDOKA), day.copy(steps = 12345, totalKcal = 12876.0), 360f, 60f)
            WidgetPreview(Kind.FIT, presets(Kind.FIT)[4].apply(Style.fit).copy(stats = Stat.entries), FitData(day.day, 0), 300f, 92f, 1)
            WidgetPreview(Kind.FIT, Style.fit.copy(stats = Stat.entries), day, 360f, 200f)
            WidgetPreview(Kind.FIT, Style.fit.copy(stats = listOf(Stat.DISTANCE, Stat.SLEEP, Stat.RESTING)), day, 360f, 92f)
            WidgetPreview(Kind.FIT, Style.fit.copy(showHeart = false), null, 170f, 92f, 2)
        } } }
    }

    @Test
    fun clock() = captureRoboImage("build/pictures/clock.png") {
        AppTheme { Surface { Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WidgetPreview(Kind.CLOCK, Style.clock, day, 360f, 92f)
            WidgetPreview(Kind.CLOCK, Style.clock.copy(layout = ClockLayout.BIG, font = WidgetFont.ANTON), day, 360f, 92f, 1)
            WidgetPreview(Kind.CLOCK, presets(Kind.CLOCK)[1].apply(Style.clock).copy(font = WidgetFont.FREDOKA), day, 360f, 92f)
            WidgetPreview(Kind.CLOCK, Style.clock.copy(layout = ClockLayout.STACK, font = WidgetFont.GOOGLE, hours = 24), day, 360f, 190f)
            WidgetPreview(Kind.CLOCK, Style.clock.copy(layout = ClockLayout.SOLO, font = WidgetFont.SERIF), day, 360f, 92f)
            WidgetPreview(Kind.CLOCK, Style.clock.copy(font = WidgetFont.BEBAS), day, 360f, 60f, 1)
        } } }
    }

    @Test
    fun home() = captureRoboImage("build/pictures/home.png") {
        AppTheme { Surface { HomeContent(emptySet(), null, emptyList(), {}, {}) } }
    }

    @Test
    fun editorLook() = captureRoboImage("build/pictures/editor-look.png") {
        AppTheme { Surface { Editor(Kind.FIT, Style.fit, day, 360f, 92f, false, 0, {}, {}) } }
    }

    @Test
    fun editorNumbers() = captureRoboImage("build/pictures/editor-numbers.png") {
        AppTheme { Surface { Editor(Kind.FIT, Style.fit, day, 360f, 92f, true, 1, {}, {}) } }
    }

    @Test
    fun editorClocks() = captureRoboImage("build/pictures/editor-clocks.png") {
        AppTheme { Surface { Editor(Kind.CLOCK, Style.clock, day, 360f, 92f, true, 1, {}, {}) } }
    }
}
