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
    private val half = Power(46, empty = now + 640 * min, now = now, past = listOf(now - 600 * min to 90, now - 200 * min to 70, now - 90 * min to 50))
    private val poor = Power(12, empty = now + 160 * min, now = now, past = listOf(now - 100 * min to 20, now - 30 * min to 14))
    private val filling = Power(64, plugged = true, charging = true, full = now + 50 * min, now = now, past = listOf(now - 30 * min to 35, now - 10 * min to 55))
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
        assertEquals(one.face(), good.copy(now = now + 2 * min).face())
        assertNotEquals(one.face(), good.copy(now = now + 7 * min).face())
        assertNotEquals(one.face(), one.copy(level = 88).face())
    }

    @Test
    fun keepsEarlierLevels() {
        var past = Battery.add(emptyList(), now, 90)
        past = Battery.add(past, now + min, 90)
        assertEquals(listOf(now to 90), past)
        past = Battery.add(past, now + 9 * min, 89)
        assertEquals(listOf(now to 90, now + 9 * min to 89), past)
        assertEquals(listOf(now + 25 * 60 * min to 40), Battery.add(past, now + 25 * 60 * min, 40))
        assertEquals("back in time", listOf(now - min to 80), Battery.add(past, now - min, 80))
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
        assertEquals(listOf(71, 70), Battery.read(ctx).past.map { it.second })
        phone(70, 1, BatteryManager.BATTERY_STATUS_CHARGING)
        Battery.read(ctx).let { assertTrue(it.plugged && it.charging); assertNull(it.empty); assertEquals(1, it.past.size) }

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

    @Test fun pictureWide() = sheet("wide", good, s, 1, 374f, 96f)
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
        out.outputStream().use { BatteryRenderer(ctx, s, good).draw(330f, 84f).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
