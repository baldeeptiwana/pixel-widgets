package com.baldeep.pixelwidgets

import android.app.AlarmManager
import android.app.Application
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.os.BatteryManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.TimeZone

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h1700dp-420dpi")
class BatteryTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()
    private val zone = ZoneId.of("America/New_York")
    private val min = 60_000L
    private val now: Long

    init {
        TimeZone.setDefault(TimeZone.getTimeZone(zone))
        now = ZonedDateTime.of(2026, 12, 29, 18, 10, 0, 0, zone).toInstant().toEpochMilli()
    }

    private val good = Power(89, empty = now + 1205 * min, now = now, past = listOf(now - 300 * min to 100, now - 200 * min to 97, now - 60 * min to 92))
    private val half = Power(46, empty = now + 640 * min, now = now, past = listOf(now - 660 * min to 100, now - 600 * min to 96, now - 420 * min to 90, now - 330 * min to 72, now - 200 * min to 68, now - 90 * min to 50))
    private val poor = Power(12, empty = now + 160 * min, now = now, past = listOf(now - 1300 * min to 100, now - 900 * min to 80, now - 500 * min to 72, now - 300 * min to 40, now - 100 * min to 20, now - 30 * min to 14))
    private val filling = Power(64, plugged = true, charging = true, full = now + 50 * min, now = now, past = listOf(now - 800 * min to 100, now - 300 * min to 60, now - 30 * min to 35, now - 10 * min to 55))
    private val s = Style.battery

    @After
    fun back() { Battery.sample = null }

    private fun words(p: Power) = BatteryRenderer(ctx, s, p).whenWords

    @Test
    fun saysWhen() {
        assertEquals("Until Wed 2:15 PM", words(good))
        assertEquals("Until 8:50 PM", words(poor))
        assertEquals("Full at 7:00 PM", words(filling))
        assertEquals("Fully charged", words(Power(100, plugged = true, now = now)))
        assertEquals("Plugged in", words(Power(80, plugged = true, now = now)))
        assertEquals("No estimate yet", words(Power(80, now = now)))
        assertEquals("Until 20:50", BatteryRenderer(ctx, s.copy(hours = 24), poor).whenWords)
    }

    @Test
    fun anEstimateStandsStill() {
        val at = now + 1205 * min
        assertEquals(at, Battery.round(now, at + 6 * min))
        assertEquals(at, Battery.round(now, at - 7 * min))
        assertEquals(now + 5 * min, Battery.round(now, now + min))
        // A minute later nothing that is shown has changed, five minutes later it has
        val one = good.copy(now = now + 1000)
        assertEquals(one.face(BatteryLook.WORDS), good.copy(now = now + 2 * min).face(BatteryLook.WORDS))
        assertNotEquals(one.face(BatteryLook.WORDS), good.copy(now = now + 7 * min).face(BatteryLook.WORDS))
        assertNotEquals(one.face(BatteryLook.WORDS), one.copy(level = 88).face(BatteryLook.WORDS))
    }

    @Test
    fun keepsLevelsSinceTheLastFullCharge() {
        var past = Battery.add(emptyList(), now, 100)
        for (m in 1..3) past = Battery.add(past, now + m * min, 100)
        assertEquals("a level that stays has two points", listOf(now to 100, now + 3 * min to 100), past)
        past = Battery.add(past, now + 20 * min, 98)
        assertEquals(listOf(now + 3 * min to 100, now + 20 * min to 98), Battery.sinceFull(past, 0))
        // A short charge in between stays part of the line
        past = Battery.add(Battery.add(past, now + 90 * min, 60), now + 120 * min, 75)
        assertEquals(listOf(100, 98, 60, 75), Battery.sinceFull(past, now + 120 * min).map { it.second })
        // Never full: from when the charger was taken off, or all
        val part = listOf(now to 50, now + 10 * min to 80, now + 60 * min to 70)
        assertEquals(part.drop(1), Battery.sinceFull(part, now + 10 * min))
        assertEquals(part, Battery.sinceFull(part, 0))
        assertEquals(listOf(now + 73 * 60 * min to 40), Battery.add(part, now + 74 * 60 * min - 60 * min, 40).takeLast(1))
        assertEquals("back in time", listOf(now - min to 80), Battery.add(past, now - min, 80))
    }

    private fun at(hour: Int, minute: Int = 0, day: Int = 29) = ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun theSkyFollowsTheSun() {
        // Gainesville, 29 December: sunrise 7:24 AM, sunset 5:38 PM
        val noon = skyAt(ctx, s.city1, at(12, 31))
        assertTrue(noon.day && noon.part in 0.48f..0.52f && noon.height > 0.99f)
        assertTrue(skyAt(ctx, s.city1, at(7, 35)).let { it.day && it.part < 0.05f })
        assertTrue(skyAt(ctx, s.city1, at(17, 25)).let { it.day && it.part > 0.95f })
        assertTrue(skyAt(ctx, s.city1, at(17, 50)).let { !it.day && it.part < 0.03f })
        assertTrue("past midnight", skyAt(ctx, s.city1, at(0, 31, 30)).let { !it.day && it.part in 0.48f..0.52f && it.height < -0.99f })
        assertTrue(skyAt(ctx, s.city1, at(7, 10, 30)).let { !it.day && it.part > 0.95f })
        assertTrue("without a place", skyAt(ctx, City("Here", "", null, null), at(12)).day)
        // Full on 23 December 2026 at 8:28 PM
        assertTrue(skyAt(ctx, s.city1, at(20, 28, 23)).lit > 0.98f)
        val sun = s.batteryLook
        assertNotEquals(good.face(sun), good.copy(sky = now + 6 * min).face(sun))
    }

    @Test
    fun pictureSky() = captureRoboImage("build/pictures/battery-sky.png") {
        val times = listOf(7 to 25, 8 to 15, 10 to 0, 12 to 31, 15 to 0, 16 to 50, 17 to 36, 17 to 55, 19 to 30, 23 to 0)
        AppTheme { Surface { Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.width(260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { times.forEachIndexed { i, (h, m) -> WidgetPreview(Kind.BATTERY, s, null, 374f, 96f, 1, (if (i == 1) poor else if (i == 4) filling else good.copy(level = 95 - 7 * i)).copy(sky = at(h, m))) } }
            Column(Modifier.width(140.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { times.filterIndexed { i, _ -> i % 2 == 1 }.forEach { (h, m) -> WidgetPreview(Kind.BATTERY, s, null, 170f, 180f, 1, good.copy(sky = at(h, m))) } }
        } } }
    }

    @Test
    fun settingsSurviveSaving() {
        val mine = s.copy(batteryLook = BatteryLook.DOTS, lowLevel = 35, tapBattery = Tap.REFRESH)
        assertEquals(mine, Style.fromJson(mine.toJson(), Style()))
        assertEquals(s.batteryLook, Style.fromJson("{}", s).batteryLook)
    }

    @Test
    fun readsThePhoneAndRedrawsOnlyOnChange() {
        fun phone(level: Int, plug: Int, status: Int) = ctx.sendStickyBroadcast(
            Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_LEVEL, level).putExtra(BatteryManager.EXTRA_SCALE, 100)
                .putExtra(BatteryManager.EXTRA_PLUGGED, plug).putExtra(BatteryManager.EXTRA_STATUS, status),
        )
        phone(71, 0, BatteryManager.BATTERY_STATUS_DISCHARGING)
        Battery.read(ctx).let { assertEquals(71, it.level); assertTrue(!it.plugged && !it.charging) }
        phone(70, 0, BatteryManager.BATTERY_STATUS_DISCHARGING)
        assertEquals(listOf(71, 70), Battery.read(ctx).past.map { it.second }.distinct())
        phone(70, 1, BatteryManager.BATTERY_STATUS_CHARGING)
        Battery.read(ctx).let { assertTrue(it.plugged && it.charging); assertNull(it.empty); assertEquals(70, it.past.last().second) }

        val m = AppWidgetManager.getInstance(ctx)
        shadowOf(m).addBoundWidget(7, AppWidgetProviderInfo().apply { provider = ComponentName(ctx, BatteryProvider::class.java) })
        val drawn = { ctx.getSharedPreferences("battery", 0).getString("w7", null) }
        TickReceiver().onReceive(ctx, Intent())
        val first = drawn()
        assertNotNull(first)
        assertNotNull("the next minute is planned", shadowOf(ctx.getSystemService(AlarmManager::class.java)).peekNextScheduledAlarm())
        phone(75, 1, BatteryManager.BATTERY_STATUS_CHARGING)
        TickReceiver().onReceive(ctx, Intent())
        assertNotEquals(first, drawn())
        BatteryProvider().onDeleted(ctx, intArrayOf(7))
        assertNull(drawn())
    }

    @Test
    fun drawsAtAnySizeAndLevel() {
        val sizes = listOf(374f to 96f, 180f to 96f, 110f to 40f, 374f to 40f, 80f to 260f, 180f to 200f, 374f to 420f)
        val all = listOf(good, poor, filling, Power(0, now = now), Power(100, plugged = true, now = now), Power(50, now = now), Power(100, empty = now + 80 * 60 * min, now = now), Power(1, empty = now, now = now))
        for (look in BatteryLook.entries) for ((w, h) in sizes) for (p in all) BatteryRenderer(ctx, s.copy(batteryLook = look), p).draw(w, h)
    }

    private fun sheet(name: String, p: Power, style: Style, ground: Int, w: Float, h: Float, across: Int = 1) = captureRoboImage("build/pictures/battery-$name.png") {
        AppTheme { Surface { Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BatteryLook.entries.chunked(across).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { Column(Modifier.width((395 / across - 6).dp)) { WidgetPreview(Kind.BATTERY, style.copy(batteryLook = it), null, w, h, ground, p) } }
            } }
        } } }
    }

    @Test fun pictureWide() = sheet("wide", good.copy(sky = at(15, 30)), s, 1, 374f, 96f)
    @Test fun pictureLow() = sheet("low", poor, presets(Kind.BATTERY).first { it.label == "Cream on black" }.apply(s), 1, 374f, 96f)
    @Test fun pictureCharging() = sheet("charging", filling, presets(Kind.BATTERY).first { it.label == "Yellow" }.apply(s), 2, 374f, 96f)
    @Test fun pictureClear() = sheet("clear", half, presets(Kind.BATTERY).first { it.label == "Invisible" }.apply(s), 0, 374f, 96f)
    @Test fun pictureSquare() = sheet("square", good, s, 1, 170f, 180f, 3)
    @Test fun pictureNarrow() = sheet("narrow", half, s, 1, 180f, 96f, 2)
    @Test fun pictureBig() = sheet("big", poor.copy(level = 46), presets(Kind.BATTERY).first { it.label == "Wallpaper" }.apply(s), 1, 374f, 203f, 2)
    @Test fun pictureSlim() = sheet("slim", good, s, 1, 80f, 260f, 5)

    @Test
    fun pictureEditor() {
        Battery.sample = good
        captureRoboImage("build/pictures/battery-editor.png") { AppTheme { Surface { Editor(Kind.BATTERY, s, null, 374f, 96f, true, 0, {}, {}) } } }
        captureRoboImage("build/pictures/battery-editor-look.png") { AppTheme { Surface { Editor(Kind.BATTERY, s, null, 374f, 96f, true, 1, {}, {}) } } }
        val out = File("build/pictures/battery-sample.png").apply { parentFile!!.mkdirs() }
        out.outputStream().use { BatteryRenderer(ctx, s, good.copy(sky = at(15, 30))).draw(330f, 84f).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
