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
        val s = Style.clock.copy(name2 = "Patiala's \"home\"", stats = listOf(Stat.FLOORS), goal = 7500, font = WidgetFont.ANTON, pillColor = FROM_WALLPAPER, accent = 0xFFCFC88A.toInt(), tapClock = "com.example.app", showTime = false)
        assertEquals(s, Style.fromJson(s.toJson(), Style()))
        assertEquals(day, FitData.fromJson(day.toJson()))
        assertEquals(emptyList<Stat>(), Style.fromJson(Style(stats = emptyList()).toJson(), Style()).stats)
    }

    @Test
    fun oldStartingNumbersAreReplacedButAChoiceStays() {
        assertEquals(Style.fit.stats, Style.fromJson("""{"stats":"DISTANCE,ACTIVE,TOTAL"}""", Style.fit).stats)
        assertEquals(listOf(Stat.ACTIVE, Stat.FLOORS), Style.fromJson("""{"stats":"ACTIVE,FLOORS"}""", Style.fit).stats)
        val chosen = Style.fit.copy(stats = listOf(Stat.DISTANCE, Stat.ACTIVE, Stat.TOTAL))
        assertEquals(chosen, Style.fromJson(chosen.toJson(), Style.fit))
    }

    @Test
    fun aLookLeavesTheRestAlone() {
        val from = Style.fit.copy(font = WidgetFont.BEBAS, scheme = Scheme.ROSE, accent = 0xFF112233.toInt(), goal = 1234)
        val to = Style.clock.withLook(from)
        assertEquals(WidgetFont.BEBAS, to.font)
        assertEquals(Scheme.ROSE, to.scheme)
        assertEquals(from.accent, to.accent)
        assertEquals(Style.clock.goal, to.goal)
        assertEquals(Style.clock.name2, to.name2)
    }

    @Test
    fun fit() = captureRoboImage("build/pictures/fit.png") {
        AppTheme { Surface { Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WidgetPreview(Kind.FIT, Style.fit, day, 360f, 92f)
            WidgetPreview(Kind.FIT, Style.fit, day, 360f, 190f)
            WidgetPreview(Kind.FIT, presets(Kind.FIT)[1].apply(Style.fit), day, 360f, 92f)
            WidgetPreview(Kind.FIT, presets(Kind.FIT)[3].apply(Style.fit).copy(font = WidgetFont.FREDOKA), day.copy(steps = 12345, totalKcal = 12876.0), 360f, 60f)
            WidgetPreview(Kind.FIT, presets(Kind.FIT)[5].apply(Style.fit).copy(stats = Stat.entries), FitData(day.day, 0), 300f, 92f, 1)
            WidgetPreview(Kind.FIT, Style.fit.copy(stats = Stat.entries), day, 360f, 200f)
            WidgetPreview(Kind.FIT, Style.fit.copy(stats = listOf(Stat.DISTANCE, Stat.SLEEP, Stat.RESTING)), day, 360f, 92f)
            WidgetPreview(Kind.FIT, Style.fit.copy(showHeart = false), null, 170f, 92f, 2)
        } } }
    }

    private fun colors(name: String) = captureRoboImage("build/pictures/$name.png") {
        val olive = Style.fit.copy(scheme = Scheme.CUSTOM, customColor = 0xFF353004.toInt())
        AppTheme { Surface { Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WidgetPreview(Kind.FIT, presets(Kind.FIT)[4].apply(Style.fit), day, 374f, 96f, 1)
            WidgetPreview(Kind.FIT, presets(Kind.FIT)[4].apply(Style.fit), day, 374f, 195f, 1)
            WidgetPreview(Kind.FIT, Style.fit.copy(accent = FROM_WALLPAPER, pillColor = FROM_WALLPAPER, pillOpacity = 100), day, 374f, 96f, 1)
            WidgetPreview(Kind.FIT, olive.copy(pillColor = 0xFF5B5524.toInt(), pillOpacity = 100, accent = 0xFFF5CF23.toInt()), day, 374f, 195f, 1)
            WidgetPreview(Kind.FIT, olive.copy(pillColor = 0xFFCFC88A.toInt(), pillOpacity = 100), day, 374f, 195f, 1)
            WidgetPreview(Kind.FIT, Style.fit.copy(cardOpacity = 0, pillColor = 0xFF000000.toInt(), pillOpacity = 100, accent = 0xFFF5EEDC.toInt()), day, 374f, 96f, 1)
        } } }
    }

    @Test
    fun colorsByDay() = colors("fit-colors-day")

    @Test
    @Config(qualifiers = "+night")
    fun colorsByNight() = colors("fit-colors-night")

    @Test
    fun clock() = captureRoboImage("build/pictures/clock.png") {
        AppTheme { Surface { Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WidgetPreview(Kind.CLOCK, Style.clock, day, 360f, 92f)
            WidgetPreview(Kind.CLOCK, Style.clock.copy(layout = ClockLayout.BIG, font = WidgetFont.ANTON), day, 360f, 92f, 1)
            WidgetPreview(Kind.CLOCK, presets(Kind.CLOCK)[2].apply(Style.clock).copy(font = WidgetFont.FREDOKA), day, 360f, 92f)
            WidgetPreview(Kind.CLOCK, Style.clock.copy(layout = ClockLayout.STACK, font = WidgetFont.GOOGLE, hours = 24), day, 360f, 190f)
            WidgetPreview(Kind.CLOCK, Style.clock.copy(layout = ClockLayout.SOLO, font = WidgetFont.SERIF), day, 360f, 92f)
            WidgetPreview(Kind.CLOCK, Style.clock.copy(font = WidgetFont.BEBAS), day, 360f, 60f, 1)
        } } }
    }

    private fun <T> under(one: Int, two: Int, wind: Double = 6.0, draw: () -> T): T {
        Weather.sample = { if (it.name == "Patiala") Reading(two, 12.4, wind) else Reading(one, 21.6, wind) }
        try { return draw() } finally { Weather.sample = null }
    }

    @Test
    fun sunIsRight() {
        // Gainesville on 28 December 2026: about 7:22 and 17:38 in New York time
        val (rise, set) = Sky.sun(java.time.LocalDate.of(2026, 12, 28).toEpochDay(), 29.65, -82.32)!!
        val zone = java.time.ZoneId.of("America/New_York")
        fun minutes(t: Long) = java.time.Instant.ofEpochMilli(t).atZone(zone).toLocalTime().toSecondOfDay() / 60
        org.junit.Assert.assertTrue(kotlin.math.abs(minutes(rise) - (7 * 60 + 22)) <= 4)
        org.junit.Assert.assertTrue(kotlin.math.abs(minutes(set) - (17 * 60 + 38)) <= 4)
    }

    @Test
    fun oldClockKeepsItsCity() {
        val old = Style.fromJson("""{"zone1":"Europe/London","name1":"London"}""", Style.clock)
        assertEquals(null, old.lat1)
        assertEquals(30.34, old.lat2!!, 0.0)
    }

    @Test
    fun sky() {
        val s = Style.clock.withSky()
        val shots = listOf(
            listOf(Triple(s, 0 to 0, 92f), Triple(s.copy(words = true, drawing = true), 2 to 61, 92f), Triple(s.copy(font = WidgetFont.ANTON, difference = true), 65 to 75, 92f),
                Triple(s.copy(drawing = true, tempPlace = Place.BOTTOM_LEFT, tempSize = 40, words = true, sunTimes = true, difference = true), 95 to 3, 190f),
                Triple(s.copy(cardOpacity = 0, shadow = true, layout = ClockLayout.BIG), 1 to 0, 92f), Triple(s.copy(layout = ClockLayout.SOLO, font = WidgetFont.SERIF, words = true), 45 to 0, 92f)),
            listOf(Triple(s.copy(tempPlace = Place.BOTTOM_RIGHT, drawing = true, tempSize = 40), 0 to 71, 300f), Triple(s.copy(layout = ClockLayout.STACK, tempPlace = Place.UNDER), 63 to 0, 190f),
                Triple(s.copy(hours = 24, weather = false), 0 to 0, 60f)),
        )
        shots.forEachIndexed { n, list ->
            captureRoboImage("build/pictures/sky-$n.png") {
                AppTheme { Surface { Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    list.forEach { (style, codes, h) ->
                        // Kept apart by the city, as all of them are drawn after this loop
                        Weather.sample = null
                        androidx.compose.runtime.key(codes) { SkyShot(style, codes, h) }
                    }
                } } }
            }
        }
        Weather.sample = null
    }

    @androidx.compose.runtime.Composable
    private fun SkyShot(style: Style, codes: Pair<Int, Int>, h: Float) {
        // The name carries the code, so that each picture has its own weather
        Weather.sample = { c -> Reading(c.lat!!.toInt(), if (c.name == "Patiala") 12.4 else 21.6, c.lon!!) }
        val wind = if (codes.first == 2) 34.0 else 14.0
        WidgetPreview(Kind.CLOCK, style.copy(lat1 = codes.first + 0.5, lon1 = wind, lat2 = codes.second + 0.5, lon2 = wind), day, 360f, h)
    }

    @Test
    fun fitUnderTheSky() = under(0, 0) {
        captureRoboImage("build/pictures/fit-sky.png") { AppTheme { Surface { WidgetPreview(Kind.FIT, Style.fit.withSky(), day, 360f, 92f, 1) } } }
    }

    @Test
    fun oneByDay() = under(2, 0, 14.0) {
        // One of these two cities, half the world apart, has day whenever this runs
        val s = Style.clock.withSky().copy(lat1 = 0.0, lon1 = 0.0, lat2 = 0.0, lon2 = 180.0)
        captureRoboImage("build/pictures/sky-day.png") { AppTheme { Surface { Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WidgetPreview(Kind.CLOCK, s, day, 360f, 92f)
            WidgetPreview(Kind.CLOCK, s.copy(drawing = true, words = true, tempPlace = Place.BOTTOM_LEFT, tempSize = 44), day, 360f, 190f, 1)
            WidgetPreview(Kind.CLOCK, s.copy(font = WidgetFont.ANTON), day, 360f, 92f, 2)
        } } } }
    }

    @Test
    fun editorWeather() = under(2, 0) {
        captureRoboImage("build/pictures/editor-weather.png") { AppTheme { Surface { Editor(Kind.CLOCK, Style.clock.withSky(), day, 360f, 92f, true, 2, {}, {}) } } }
    }

    /** The case from the phone: Fredoka, medium, 84%, on a 374 x 96 widget. */
    @Test
    fun everyFont() = captureRoboImage("build/pictures/fonts.png") {
        AppTheme { Surface { Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WidgetPreview(Kind.CLOCK, presets(Kind.CLOCK)[5].apply(Style.clock).copy(font = WidgetFont.FREDOKA, weight = 1, scale = 84), day, 374f, 96f)
            WidgetFont.entries.forEach { WidgetPreview(Kind.CLOCK, presets(Kind.CLOCK)[5].apply(Style.clock).copy(font = it), day, 374f, 96f, 1) }
        } } }
    }

    /** The Home screen ignores an app's fonts in text views, so no widget layout may hold any text view. */
    @Test
    fun noTextViewsInWidgets() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        fun all(v: android.view.View): List<android.view.View> =
            listOf(v) + if (v is android.view.ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
        for (s in listOf(Style.clock, Style.clock.withSky())) {
            val v = ClockViews.build(ctx, s, 374f, 96f).apply(ctx, android.widget.FrameLayout(ctx))
            org.junit.Assert.assertTrue(all(v).none { it is android.widget.TextView })
        }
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
        AppTheme { Surface { Editor(Kind.FIT, Style.fit, day, 360f, 92f, true, 1, {}, {}, sample = true) } }
    }

    @Test
    fun editorClocks() = captureRoboImage("build/pictures/editor-clocks.png") {
        AppTheme { Surface { Editor(Kind.CLOCK, Style.clock, day, 360f, 92f, true, 1, {}, {}) } }
    }
}
