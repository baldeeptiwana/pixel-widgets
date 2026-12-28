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
    private val cards = Style.fit.copy(fitLayout = FitLayout.CARDS)

    @Test
    fun styleSurvivesSaving() {
        val s = Style.clock.copy(name2 = "Patiala's \"home\"", stats = listOf(Stat.FLOORS), goal = 7500, blockColors = mapOf(Block.SLEEP to 0xFF123456.toInt()), goalSleep = 450, fitLayout = FitLayout.CARDS, font = WidgetFont.ANTON, pillColor = FROM_WALLPAPER, accent = 0xFFCFC88A.toInt(), tapClock = "com.example.app", showTime = false)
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
            WidgetPreview(Kind.FIT, cards, day, 360f, 92f)
            WidgetPreview(Kind.FIT, cards, day, 360f, 190f)
            WidgetPreview(Kind.FIT, presets(Kind.FIT)[1].apply(cards), day, 360f, 92f)
            WidgetPreview(Kind.FIT, presets(Kind.FIT)[3].apply(cards).copy(font = WidgetFont.FREDOKA), day.copy(steps = 12345, totalKcal = 12876.0), 360f, 60f)
            WidgetPreview(Kind.FIT, presets(Kind.FIT)[5].apply(cards).copy(stats = Stat.entries), FitData(day.day, 0), 300f, 92f, 1)
            WidgetPreview(Kind.FIT, cards.copy(stats = Stat.entries), day, 360f, 200f)
            WidgetPreview(Kind.FIT, cards.copy(stats = listOf(Stat.DISTANCE, Stat.SLEEP, Stat.RESTING)), day, 360f, 92f)
            WidgetPreview(Kind.FIT, cards.copy(showHeart = false), null, 170f, 92f, 2)
        } } }
    }

    @Test
    fun onlyDashesCountAsEmpty() {
        val none = FitData(day.day, week = List(7) { 0L })
        assertEquals(true, none.isEmpty)
        assertEquals(true, FitData.fromJson(none.toJson())!!.isEmpty)
        assertEquals(false, none.copy(resting = 58).isEmpty)
        assertEquals(false, day.isEmpty)
    }

    /** What the phone showed: access was fine, but Google Health had written nothing. */
    @Test
    fun noNumbers() = captureRoboImage("build/pictures/fit-problem.png") {
        val none = FitData(day.day, week = List(7) { 0L })
        AppTheme { Surface { Column {
            listOf(96f, 195f).forEach { h ->
                val ctx = androidx.compose.ui.platform.LocalContext.current
                val style = Style.fit.copy(scheme = Scheme.CUSTOM, customColor = 0xFF353004.toInt())
                val picture = FitRenderer(ctx, style, none, "Google Health isn't sharing. Tap to fix").draw(374f, h)
                androidx.compose.ui.viewinterop.AndroidView({ android.widget.ImageView(it).apply { setImageBitmap(picture) } }, Modifier.padding(8.dp))
            }
            HomeContent(Health.permissions, none, emptyList(), {}, {}, Sharing.OFF, listOf("this phone's own counter"))
        } } }
    }

    @Test
    fun nothingYet() = captureRoboImage("build/pictures/fit-nothing-yet.png") {
        AppTheme { Surface { HomeContent(Health.permissions, FitData(day.day, week = List(7) { 0L }), emptyList(), {}, {}, Sharing.ON) } }
    }

    private val phone = FitData(day.day, 3001, 2250.0, null, 1479.0, 4.0, 81, listOf(5200, 8100, 10400, 3900, 7600, 11200, 3001), 432, 69, day.asOf, 64, 98, 270, 56.2, 17.1)

    @Test
    fun newNumbersAndWhatATapSays() = captureRoboImage("build/pictures/fit-new-numbers.png") {
        val s = Style.fit.copy(cardOpacity = 0, stats = listOf(Stat.SLEEP, Stat.STAGES, Stat.HRV, Stat.BREATHING))
        AppTheme { Surface { Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WidgetPreview(Kind.FIT, s, phone, 374f, 203f, 1)
            WidgetPreview(Kind.FIT, s, phone, 374f, 300f, 1)
            WidgetPreview(Kind.FIT, s.copy(cardOpacity = 100), phone, 374f, 203f)
            WidgetPreview(Kind.FIT, s.copy(cardOpacity = 100, stats = listOf(Stat.STAGES)), phone.copy(deep = null, rem = null, light = null), 374f, 96f)
            WidgetPreview(Kind.FIT, s.copy(cardOpacity = 100, fitLayout = FitLayout.CARDS), phone, 374f, 203f)
            val ctx = androidx.compose.ui.platform.LocalContext.current
            listOf("Checking…" to 203f, "Newest: 4:16 PM" to 203f, "Couldn't read" to 96f).forEach { (note, h) ->
                val picture = FitRenderer(ctx, s.copy(cardOpacity = 100), phone, null, note).draw(374f, h)
                androidx.compose.ui.viewinterop.AndroidView({ android.widget.ImageView(it).apply { setImageBitmap(picture) } })
            }
        } } }
    }

    @Test
    fun newNumbersSurviveSaving() = assertEquals(phone, FitData.fromJson(phone.toJson()))

    private fun blocks(name: String) = captureRoboImage("build/pictures/$name.png") {
        val olive = Style.fit.copy(scheme = Scheme.CUSTOM, customColor = 0xFF1B1A10.toInt(), miles = false, stats = listOf(Stat.DISTANCE, Stat.SLEEP, Stat.RESTING))
        AppTheme { Surface { Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WidgetPreview(Kind.FIT, olive, phone, 374f, 203f, 1)
            WidgetPreview(Kind.FIT, olive.copy(stats = listOf(Stat.TOTAL, Stat.SLEEP)), phone, 374f, 203f, 1)
            WidgetPreview(Kind.FIT, olive.copy(scheme = Scheme.WALLPAPER, accent = FROM_WALLPAPER), phone, 374f, 203f, 1)
            WidgetPreview(Kind.FIT, olive.copy(customColor = 0xFF353004.toInt(), accent = 0xFFCFC88A.toInt()), phone.copy(steps = 12345, bpm = null), 374f, 203f, 1)
            WidgetPreview(Kind.FIT, Style.fit, phone, 374f, 96f)
            WidgetPreview(Kind.FIT, Style.fit.copy(cardOpacity = 0, stats = Stat.entries), phone, 374f, 300f)
            WidgetPreview(Kind.FIT, Style.fit, phone, 180f, 96f, 2)
        } } }
    }

    @Test
    fun blocksByDay() = blocks("fit-blocks-day")

    @Test
    @Config(qualifiers = "+night")
    fun blocksByNight() = blocks("fit-blocks-night")

    @Test
    fun gapsAreNamed() = captureRoboImage("build/pictures/fit-gaps.png") {
        AppTheme { Surface { HomeContent(Health.permissions, phone.copy(bpm = null, resting = null), emptyList(), {}, {}, gaps = listOf("heart rate" to false, "resting heart rate" to true)) } }
    }

    @Test
    fun theArrowLeadsToTheFirstScreen() {
        val edit = org.robolectric.Robolectric.buildActivity(EditActivity::class.java).get()
        edit.toFirstScreen()
        assertEquals(MainActivity::class.java.name, org.robolectric.Shadows.shadowOf(edit).nextStartedActivity.component?.className)
        assertEquals(true, edit.isFinishing)
    }

    @Test
    fun allSettingsComeBack() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val fit = Style.fit.copy(goal = 7500, scale = 84, cardOpacity = 40, corner = 12, stats = listOf(Stat.SLEEP), blockColors = mapOf(Block.STEPS to 0xFF123456.toInt()), miles = false)
        val clock = Style.clock.copy(layout = ClockLayout.STACK, name2 = "Mumbai", hours = 24, tempSize = 40, weather = false, scale = 70)
        Setups.save(ctx, Kind.FIT, "Mine", fit)
        Setups.save(ctx, Kind.CLOCK, "Mine", clock)
        assertEquals(listOf(fit), Setups.all(ctx, Kind.FIT).map { it.style })
        assertEquals(listOf(clock), Setups.all(ctx, Kind.CLOCK).map { it.style })
        Setups.save(ctx, Kind.FIT, "Mine", Style.fit)
        assertEquals(listOf(Style.fit), Setups.all(ctx, Kind.FIT).map { it.style })
        repeat(8) { Setups.keep(ctx, Kind.FIT, Style.fit.copy(goal = 1000 + it), Style.fit) }
        assertEquals(listOf(null, 1007, 1006, 1005, 1004, 1003), Setups.all(ctx, Kind.FIT).map { s -> s.style.goal.takeIf { s.name == null } })
        Styles.save(ctx, Kind.CLOCK, 0, clock)
        Looks.useOnAll(ctx, Kind.FIT, Style.fit.copy(corner = 3))
        assertEquals(3, Styles.load(ctx, Kind.FIT, 0).corner)
        assertEquals(clock, Styles.load(ctx, Kind.CLOCK, 0))
        Looks.useOnAll(ctx, Kind.CLOCK, Style.fit.copy(corner = 3))
        assertEquals(clock, Setups.all(ctx, Kind.CLOCK).first { it.name == null }.style)
        captureRoboImage("build/pictures/editor-saved.png") { AppTheme { Surface { Editor(Kind.FIT, fit, phone, 374f, 203f, true, 2, {}, {}) } } }
    }

    /** Words on a block must be readable on both its filled and its empty part, whatever color is picked. */
    @Test
    fun everyBlockColorCanBeRead() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        fun ratio(a: Int, b: Int): Float {
            val (x, y) = listOf(android.graphics.Color.luminance(a), android.graphics.Color.luminance(b)).sorted()
            return (y + 0.05f) / (x + 0.05f)
        }
        val picks = listOf(-1, 0xFF000000.toInt(), 0xFFFFFF00.toInt(), 0xFF0000FF.toInt(), 0xFFFF0000.toInt(), 0xFFCFC88A.toInt(), 0xFF808080.toInt()) + Block.entries.map { it.color }
        for (card in listOf(Scheme.ICE, Scheme.NIGHT)) for (c in picks) {
            val p = blockPalette(ctx, Style.fit.copy(scheme = card, accent = c), Block.STEPS, false)
            val name = "$card ${Integer.toHexString(c)}"
            org.junit.Assert.assertTrue("$name on fill ${ratio(p.text, p.fill)}", ratio(p.text, p.fill) >= 4.5f)
            org.junit.Assert.assertTrue("$name on track ${ratio(p.text, p.track)}", ratio(p.text, p.track) >= 4.5f)
            org.junit.Assert.assertTrue("$name icon ${ratio(p.icon, p.chip)}", ratio(p.icon, p.chip) >= 3f)
            org.junit.Assert.assertTrue("$name fill on track ${ratio(p.fill, p.track)}", ratio(p.fill, p.track) >= 1.25f)
        }
    }

    private fun colors(name: String) = captureRoboImage("build/pictures/$name.png") {
        val olive = cards.copy(scheme = Scheme.CUSTOM, customColor = 0xFF353004.toInt())
        AppTheme { Surface { Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WidgetPreview(Kind.FIT, presets(Kind.FIT)[4].apply(cards), day, 374f, 96f, 1)
            WidgetPreview(Kind.FIT, presets(Kind.FIT)[4].apply(cards), day, 374f, 195f, 1)
            WidgetPreview(Kind.FIT, cards.copy(accent = FROM_WALLPAPER, pillColor = FROM_WALLPAPER, pillOpacity = 100), day, 374f, 96f, 1)
            WidgetPreview(Kind.FIT, olive.copy(pillColor = 0xFF5B5524.toInt(), pillOpacity = 100, accent = 0xFFF5CF23.toInt()), day, 374f, 195f, 1)
            WidgetPreview(Kind.FIT, olive.copy(pillColor = 0xFFCFC88A.toInt(), pillOpacity = 100), day, 374f, 195f, 1)
            WidgetPreview(Kind.FIT, cards.copy(cardOpacity = 0, pillColor = 0xFF000000.toInt(), pillOpacity = 100, accent = 0xFFF5EEDC.toInt()), day, 374f, 96f, 1)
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
                Triple(s.copy(drawing = true, tempPlace = Place.BOTTOM_LEFT, tempSize = 40, words = true, difference = true), 95 to 3, 190f),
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
        captureRoboImage("build/pictures/editor-weather.png") { AppTheme { Surface { Editor(Kind.CLOCK, Style.clock.withSky(), day, 360f, 92f, true, 2, {}, {}, onUndo = {}) } } }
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

    /** Every sky, by day and by night, each with its layers. */
    @Test
    fun everySky() {
        val s = Style.clock.withSky().copy(font = WidgetFont.FREDOKA, weight = 1, lat1 = 0.0, lon1 = 0.0, lat2 = 0.0, lon2 = 180.0)
        val codes = listOf(0, 2, 3, 45, 63, 73, 95)
        for (high in listOf(false, true)) under(0, 0) {
            captureRoboImage("build/pictures/skies-${if (high) "high" else "low"}.png") { AppTheme { Surface { Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                codes.forEach { code ->
                    // Longitudes a little apart, so that each picture finds its own weather
                    Weather.sample = { Reading(((it.lat ?: 0.0) * 1000).toInt(), 21.6, 16.0, 22.4, 61.0, 20.0, 24.0, 11.0) }
                    val at = code / 1000.0 + 0.0001
                    WidgetPreview(Kind.CLOCK, s.copy(lat1 = at, lat2 = at), day, 374f, if (high) 150f else 96f, 1)
                }
            } } } }
        }
    }

    @Test
    fun tonesAndDetails() = under(2, 61, 20.0) {
        val s = Style.clock.withSky().copy(font = WidgetFont.FREDOKA)
        Weather.sample = { Reading(if (it.name == "Patiala") 61 else 0, 21.6, 20.0, 22.4, 61.0, 20.0, 24.0, 11.0) }
        captureRoboImage("build/pictures/tones.png") { AppTheme { Surface { Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            WidgetPreview(Kind.CLOCK, s.copy(tone = Tone.DARK, details = listOf(Detail.VPD)), day, 374f, 96f)
            WidgetPreview(Kind.CLOCK, s.copy(tone = Tone.LIGHT, details = listOf(Detail.RANGE)), day, 374f, 96f, 1)
            WidgetPreview(Kind.CLOCK, s.copy(tone = Tone.WALLPAPER, details = listOf(Detail.FEELS)), day, 374f, 96f, 1)
            WidgetPreview(Kind.CLOCK, s.copy(tempPlace = Place.BOTTOM_LEFT, tempSize = 40, words = true, details = listOf(Detail.RAIN)), day, 374f, 200f, 1)
            WidgetPreview(Kind.CLOCK, s.copy(details = listOf(Detail.HUMIDITY)), day, 200f, 330f, 1)
            WidgetPreview(Kind.CLOCK, s.copy(cardOpacity = 0, shadow = true), day, 374f, 96f)
        } } } }
    }

    /** The size and the lines of the clock in the earlier World Clock widget. */
    @Test
    fun likeTheWorldClock() = under(0, 0) {
        val s = Style.clock.withSky().copy(fahrenheit = false, tempPlace = Place.BOTTOM_LEFT, tempSize = 40)
        captureRoboImage("build/pictures/world-clock.png") { AppTheme { Surface { Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            WidgetPreview(Kind.CLOCK, s, day, 374f, 203f, 1)
            WidgetPreview(Kind.CLOCK, s.copy(difference = true), day, 374f, 203f, 1)
            WidgetPreview(Kind.CLOCK, s.copy(tempPlace = Place.TOP), day, 374f, 203f, 1)
        } } } }
    }

    /** A clock two rows high, with none to all of the details. Only the lines at the foot may differ. */
    @Test
    fun detailsMoveNothingElse() {
        val s = Style.clock.withSky().copy(layout = ClockLayout.BIG, font = WidgetFont.FREDOKA, weight = 1, shadow = true, corner = 40, fahrenheit = false,
            tempPlace = Place.BOTTOM_LEFT, tempSize = 40, words = true, difference = true, drawing = true)
        Weather.sample = { if (it.name == "Patiala") Reading(0, 8.0, 5.0, 6.0, 93.0, 0.0, 17.0, 6.0) else Reading(0, 14.0, 9.0, 11.0, 63.0, 0.0, 16.0, 3.0) }
        val sets = listOf(emptyList(), listOf(Detail.FEELS), listOf(Detail.FEELS, Detail.HUMIDITY, Detail.RAIN), Detail.entries)
        captureRoboImage("build/pictures/steady.png") { AppTheme { Surface { Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            sets.forEach { WidgetPreview(Kind.CLOCK, s.copy(details = it), day, 374f, 203f, 1) }
            WidgetPreview(Kind.CLOCK, s.copy(details = sets[1], layout = ClockLayout.DUO), day, 374f, 203f, 1)
        } } } }
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val px = ctx.resources.displayMetrics.density
        // From the top down to the date, and the place of the sun
        fun head(style: Style, w: Float, h: Float): Pair<List<Int>, List<Int>> {
            val clock = SkyClock(ctx, style, w, h)
            val all = clock.time()
            val part = android.graphics.Bitmap.createBitmap(all, 0, 0, all.width, (all.height * 0.45f).toInt())
            val pixels = IntArray(part.width * part.height).also { part.getPixels(it, 0, part.width, 0, 0, part.width, part.height) }
            val v = clock.build().apply(ctx, android.widget.FrameLayout(ctx))
            val sun = v.findViewById<android.view.ViewGroup>(R.id.p0).getChildAt(0).findViewById<android.view.View>(R.id.art).layoutParams as android.view.ViewGroup.MarginLayoutParams
            return pixels.toList() to listOf(sun.width, sun.rightMargin, sun.bottomMargin, sun.marginEnd, (px * 10).toInt())
        }
        for (h in listOf(203f, 260f)) for (place in listOf(Place.BOTTOM_LEFT, Place.TOP)) {
            val all = sets.map { head(s.copy(details = it, tempPlace = place, lat1 = 0.0, lon1 = 0.0, lat2 = 0.0, lon2 = 180.0), 374f, h) }
            org.junit.Assert.assertTrue("$h $place", all.all { it == all[0] })
        }
        Weather.sample = null
    }

    @Test
    fun severalDetails() {
        val s = Style.clock.withSky().copy(details = Detail.entries, words = true)
        Weather.sample = { Reading(if (it.name == "Patiala") 61 else 1, 21.6, 20.0, 22.4, 61.0, 20.0, 24.0, 11.0) }
        captureRoboImage("build/pictures/details.png") { AppTheme { Surface { Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            WidgetPreview(Kind.CLOCK, s.copy(details = listOf(Detail.FEELS, Detail.HUMIDITY), words = false), day, 374f, 96f, 1)
            WidgetPreview(Kind.CLOCK, s.copy(details = listOf(Detail.FEELS, Detail.RAIN), words = false, tempPlace = Place.BOTTOM_LEFT, tempSize = 40, corner = 48), day, 374f, 203f, 1)
            WidgetPreview(Kind.CLOCK, s, day, 374f, 203f, 1)
            WidgetPreview(Kind.CLOCK, s.copy(difference = true, tempPlace = Place.BOTTOM_LEFT, tempSize = 40), day, 374f, 203f, 1)
            WidgetPreview(Kind.CLOCK, s.copy(), day, 374f, 270f, 1)
            WidgetPreview(Kind.CLOCK, s.copy(drawing = true, details = emptyList(), words = false, corner = 48), day, 374f, 96f, 1)
        } } } }
        Weather.sample = null
    }

    @Test
    fun oldClocksGetTheNewSettings() {
        val old = Style.fromJson("""{"version":2,"name1":"Home","name2":"Mum","zone2":"Asia/Kolkata","lat2":30.33982,"lon2":76.38688,"detail":"WIND"}""", Style.clock)
        assertEquals("Gainesville", old.name1)
        assertEquals("Patiala", old.name2)
        assertEquals(listOf(Detail.WIND), old.details)
        assertEquals(true, old.dayBar)
        assertEquals(emptyList<Detail>(), Style.fromJson("""{"detail":"NONE"}""", Style.clock).details)
        val new = Style.clock.copy(name2 = "New Delhi", lat2 = 28.6358, lon2 = 77.2245, details = listOf(Detail.FEELS, Detail.VPD), dayBar = false)
        assertEquals(new, Style.fromJson(new.toJson(), Style.clock))
    }

    @Test
    fun undoTakesBackOneChangeAtATime() {
        val h = History()
        var s = Style.clock
        var time = 0L
        fun set(new: Style, wait: Long) { time += wait; h.changed(s, new, time); s = new }
        val start = s
        set(s.copy(font = WidgetFont.ANTON), 5000)
        val before = s
        for (n in 41..60) set(s.copy(tempSize = n), 30) // one pull on a slider
        set(s.copy(shadow = !s.shadow), 100)
        set(s.copy(shadow = !s.shadow), 100)
        s = h.undo(s); assertEquals(before.copy(tempSize = 60, shadow = !before.shadow), s)
        s = h.undo(s); assertEquals(before.copy(tempSize = 60), s)
        s = h.undo(s); assertEquals(before, s)
        s = h.undo(s); assertEquals(start, s)
        assertEquals(true, h.isEmpty)
        assertEquals(start, h.undo(s))
    }

    /** Android drops a widget whose pictures take more than one and a half screens. */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h917dp-480dpi")
    fun picturesStayWithinAndroidsLimit() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        fun bytes(v: android.view.View): Long = when (v) {
            is android.view.ViewGroup -> (0 until v.childCount).sumOf { bytes(v.getChildAt(it)) }
            is android.widget.ImageView -> (v.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap?.allocationByteCount?.toLong() ?: 0L
            else -> 0L
        }
        org.junit.Assert.assertTrue(Ticker.room(ctx) > 0)
        under(95, 73) {
            for ((w, h) in listOf(374f to 96f, 374f to 200f, 374f to 420f, 180f to 96f)) for (s in listOf(Style.clock.copy(cardOpacity = 100), Style.clock.withSky())) {
                val v = ClockViews.build(ctx, s, w, h).apply(ctx, android.widget.FrameLayout(ctx))
                val one = (w * h * 4 * ctx.resources.displayMetrics.density.let { it * it }).toLong()
                val all = bytes(v) + one * Ticker.most(ctx, s, w, h)
                org.junit.Assert.assertTrue("$w x $h: $all of ${Ticker.room(ctx)}", all <= Ticker.room(ctx))
            }
        }
    }

    /** Each layer of the sky must have an animation that never ends. */
    @Test
    fun theSkyMoves() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        for (code in listOf(0, 2, 3, 45, 63, 73, 95)) under(code, code, 30.0) {
            val v = ClockViews.build(ctx, Style.clock.withSky(), 374f, 96f).apply(ctx, android.widget.FrameLayout(ctx))
            for (id in listOf(R.id.p0, R.id.p1)) {
                val layers = v.findViewById<android.view.ViewGroup>(id)
                val moving = (0 until layers.childCount).mapNotNull { (layers.getChildAt(it) as android.view.ViewGroup).layoutAnimation }
                org.junit.Assert.assertTrue("weather $code", moving.isNotEmpty())
                org.junit.Assert.assertTrue(moving.all { it.animation.repeatCount == android.view.animation.Animation.INFINITE })
            }
        }
    }

    @Test
    fun home() = captureRoboImage("build/pictures/home.png") {
        AppTheme { Surface { HomeContent(Health.permissions, day, listOf(Kind.CLOCK to 901, Kind.FIT to 902), {}, {}) } }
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

    private val newer = Release(25, "1.25", "", 26_426_712, "")

    @Test
    @Config(qualifiers = "+night")
    fun updateStates() = captureRoboImage("build/pictures/update-states.png") {
        val r = newer
        AppTheme { Surface { Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            listOf(
                UpdateState.Newest to true, UpdateState.Checking to true, UpdateState.Unknown(true) to true, UpdateState.Ready(r) to false,
                UpdateState.Ready(r) to true, UpdateState.Loading(r, 0.43f) to true, UpdateState.Installing(r, asked = true) to true,
            ).forEach { (s, ok) -> UpdateCard(s, "1.24", ok, {}, {}, {}) }
        } } }
    }

    @Test
    @Config(qualifiers = "+night")
    fun updateOnTheFirstScreen() = captureRoboImage("build/pictures/update-home.png") {
        AppTheme { Surface { HomeContent(Health.permissions, FitData.sample, listOf(Kind.CLOCK to 901), {}, {}, update = {
            UpdateCard(UpdateState.Ready(newer), "1.24", true, {}, {}, {})
        }) } }
    }
}
