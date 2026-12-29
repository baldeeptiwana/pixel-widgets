package com.baldeep.pixelwidgets

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h1050dp-night-420dpi")
class SpeedTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()
    private val zone = ZoneId.of("America/New_York")
    private val noon = ZonedDateTime.of(2026, 12, 29, 12, 0, 0, 0, zone).toInstant().toEpochMilli()

    @Before
    fun host() = shadowOf(ctx.packageManager).addActivityIfNotPresent(ComponentName(ctx, ComponentActivity::class.java)).let { }

    private fun wifi(down: Long, up: Long = 0) = mapOf("wlan0" to Count(down, up, false))

    @Test
    fun speedsFitTheIcon() {
        assertEquals("0 KB/s", SpeedText.of(0, false).toString())
        assertEquals("84 KB/s", SpeedText.of(84_000, false).toString())
        assertEquals("999 KB/s", SpeedText.of(999_400, false).toString())
        assertEquals("1.0 MB/s", SpeedText.of(999_500, false).toString())
        assertEquals("10 MB/s", SpeedText.of(9_960_000, false).toString())
        assertEquals("9.6 Mbps", SpeedText.of(1_200_000, true).toString())
        assertEquals("1.0 Gbps", SpeedText.of(125_000_000, true).toString())
        assertEquals("99 KB/s", SpeedText.of(99_400, false, narrow = true).toString())
        assertEquals("0.8 MB/s", SpeedText.of(840_000, false, narrow = true).toString())
        assertEquals("120 Mbps", SpeedText.of(15_000_000, true, narrow = true).toString())
        for (n in generateSequence(1L) { it * 3 / 2 + 1 }.takeWhile { it < 100_000_000_000 }) listOf(true, false).forEach { assertTrue("$n", SpeedText.of(n, it).number.length <= 3) }
    }

    @Test
    fun speedIsWhatCameSinceTheLastStep() {
        val m = SpeedMeter(1, null, zone)
        m.add(wifi(5_000_000, 100), noon, 0)
        assertEquals(SpeedReading(0, 0, 0, 0), m.reading())
        m.add(wifi(7_000_000, 1_100), noon + 2000, 2000)
        assertEquals(SpeedReading(1_000_000, 500, 2_001_000, 0), m.reading())
        m.add(wifi(7_000_000, 1_100), noon + 4000, 4000)
        assertEquals(0, m.reading().down)
    }

    /** At one step a second, Android's counter may stand still in one and jump in the next. */
    @Test
    fun aCounterThatLagsIsSmoothed() {
        val m = SpeedMeter(1, null, zone)
        listOf(0L, 0L, 2_000_000L, 2_000_000L, 4_000_000L).forEachIndexed { i, n -> m.add(wifi(n), noon + i * 1000, i * 1000L); if (i > 1) assertEquals(1_000_000, m.reading().down) }
    }

    @Test
    fun aChangeOfConnectionMakesNoJump() {
        val m = SpeedMeter(1, null, zone)
        m.add(wifi(1000), noon, 0)
        m.add(mapOf("rmnet1" to Count(900_000_000, 0, true)), noon + 2000, 2000)
        assertEquals(SpeedReading(0, 0, 0, 0), m.reading())
        m.add(mapOf("rmnet1" to Count(900_004_000, 0, true)), noon + 4000, 4000)
        assertEquals(SpeedReading(2000, 0, 0, 4000), m.reading())
        m.add(wifi(3000), noon + 6000, 6000)
        assertEquals(2000, m.reading().wifi)
    }

    @Test
    fun aPauseCountsForTheDayAndNotAsSpeed() {
        val m = SpeedMeter(1, null, zone)
        m.add(wifi(0), noon, 0)
        m.rest()
        m.add(wifi(50_000_000), noon + 60_000, 60_000)
        assertEquals(SpeedReading(0, 0, 50_000_000, 0), m.reading())
    }

    @Test
    fun theDayStartsAtMidnight() {
        val m = SpeedMeter(1, null, zone)
        val midnight = noon + 12 * 3600_000L
        m.add(wifi(0), midnight - 7200_000, 0)
        m.add(wifi(500), midnight - 3600_000, 3600_000)
        assertEquals(500, m.reading().wifi)
        // Slept from 11 PM to 3 AM: three of the four hours are today's
        m.add(wifi(4500), midnight + 3 * 3600_000, 5 * 3600_000)
        assertEquals(3000, m.reading().wifi)
    }

    @Test
    fun theCountOutlivesTheServiceAndTheRestart() {
        val m = SpeedMeter(1, null, zone)
        m.add(wifi(10_000), noon, 0)
        m.add(wifi(12_000), noon + 2000, 2000)
        // The same start of the phone: what came in between counts
        val again = SpeedMeter(1, m.save(), zone)
        again.add(wifi(13_000), noon + 4000, 4000)
        assertEquals(3000, again.reading().wifi)
        // A new start: the counters began at zero
        val restarted = SpeedMeter(2, again.save(), zone)
        restarted.add(wifi(700), noon + 90_000, 100)
        assertEquals(3700, restarted.reading().wifi)
    }

    @Test
    fun smartModeFollowsTheHigherOneWithoutFlicker() {
        val t = SpeedTurn()
        fun see(down: Long, up: Long): Boolean { t.see(down, up); return t.up }
        assertFalse(see(0, 3_000))
        assertTrue("far higher turns at once", see(20_000, 900_000))
        assertTrue("about the same holds", see(1_000_000, 900_000))
        assertTrue("one spike holds", see(1_500_000, 900_000))
        assertTrue(see(900_000, 900_000))
        assertTrue(see(1_500_000, 900_000))
        assertFalse("twice clearly higher turns", see(1_500_000, 900_000))
        assertFalse("idle holds", see(0, 0))
    }

    @Test
    fun theFontIsKeptAndAutomaticIsThePhones() {
        assertNull(SpeedStyle.load(ctx).font)
        SpeedStyle.save(ctx, SpeedStyle(font = WidgetFont.OUTFIT))
        assertEquals(WidgetFont.OUTFIT, SpeedStyle.load(ctx).font)
        SpeedStyle.save(ctx, SpeedStyle())
        assertNull(SpeedStyle.load(ctx).font)
        // What Android's own resources say, which each maker fills in
        assertEquals("sans-serif-medium", PhoneFont.title)
        assertEquals("sans-serif", PhoneFont.body)
    }

    /** Closed, it is one line, and the line has room for the longest numbers. */
    @Test
    fun theClosedNotificationIsOneLine() {
        val a = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val d = a.resources.displayMetrics.density
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.DKGRAY) }
        listOf(SpeedReading(1_200_000, 84_000, 2_400_000_000, 310_000_000), SpeedReading(888_000, 888_000, 88_000_000_000, 0)).forEach { r ->
            val n = SpeedService.notification(ctx, r, SpeedSign(SpeedText.of(r.down, false, true), false), SpeedStyle())
            assertNull(n.extras.getCharSequence(Notification.EXTRA_TEXT))
            val v = Notification.Builder.recoverBuilder(a, n).createContentView().apply(a, box)
            box.addView(v, LinearLayout.LayoutParams((379 * d).toInt(), -2).apply { bottomMargin = (8 * d).toInt() })
        }
        a.setContentView(box, FrameLayout.LayoutParams((379 * d).toInt(), -2))
        shadowOf(Looper.getMainLooper()).idle()
        for (i in 0..1) {
            assertEquals(56f, box.getChildAt(i).height / d, 1f)
            val title = box.getChildAt(i).findViewById<TextView>(android.R.id.title)
            assertEquals("cut off", 0, title.layout.getEllipsisCount(0))
        }
        box.captureRoboImage("build/pictures/speed-closed.png")
    }

    private fun service() = Robolectric.buildService(SpeedService::class.java, Intent(ctx, SpeedService::class.java))
    @Test
    fun aBackupKeepsTheOptionsAndNotTheSwitch() {
        val mine = SpeedStyle(on = true, show = SpeedShow.UP, bits = true, idle = SpeedIdle.DOT, seconds = 5, font = WidgetFont.OUTFIT)
        SpeedStyle.save(ctx, mine)
        val file = Backup.make(ctx).toJson()
        SpeedStyle.save(ctx, SpeedStyle())
        Backup.read(file)!!.restore(ctx)
        assertEquals(mine.copy(on = false), SpeedStyle.load(ctx))
    }

    private fun allow() = shadowOf(ctx).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    @Test
    fun theServiceShowsANotificationUntilTurnedOff() {
        allow()
        SpeedStyle.save(ctx, SpeedStyle(on = true))
        val s = service().create().startCommand(0, 1)
        val n = shadowOf(s.get()).lastForegroundNotification
        assertTrue(n.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals(Notification.VISIBILITY_SECRET, n.visibility)
        val c = ctx.getSystemService(NotificationManager::class.java).getNotificationChannel(SpeedService.CHANNEL)
        assertEquals("a silent one can be left out of the status bar", NotificationManager.IMPORTANCE_DEFAULT, c.importance)
        assertNull("and it makes no sound", c.sound)
        assertFalse(c.shouldVibrate())
        assertEquals(listOf("Turn off", "Options"), n.actions.map { it.title.toString() })
        assertFalse(shadowOf(s.get()).isStoppedBySelf)

        s.get().onStartCommand(Intent(ctx, SpeedService::class.java).setAction(SpeedService.OFF), 0, 2)
        assertFalse(SpeedStyle.load(ctx).on)
        assertTrue(shadowOf(s.get()).isStoppedBySelf)
        s.destroy()
        assertFalse(SpeedService.running)
    }

    @Test
    fun aShortPauseHidesNothing() {
        val q = SpeedQuiet()
        assertFalse(q.see(900_000, 0))
        assertFalse(q.see(0, 2000))
        assertFalse(q.see(900_000, 4000))
        assertFalse(q.see(0, 6000))
        assertFalse("small chatter is nothing", q.see(2_000, 10_000))
        assertTrue(q.see(0, 12_000))
        assertFalse("back at once", q.see(20_000, 14_000))
    }

    @Test
    fun theOldSilentChannelMakesWay() {
        allow()
        val m = ctx.getSystemService(NotificationManager::class.java)
        m.createNotificationChannel(NotificationChannel(SpeedService.OLD, "x", NotificationManager.IMPORTANCE_LOW))
        SpeedService.channel(ctx)
        assertNull(m.getNotificationChannel(SpeedService.OLD))
        assertNull(SpeedService.block(ctx))
        m.deleteNotificationChannel(SpeedService.CHANNEL)
        m.createNotificationChannel(NotificationChannel(SpeedService.OLD, "x", NotificationManager.IMPORTANCE_NONE))
        SpeedService.channel(ctx)
        assertEquals("turned off by hand, it stays off", SpeedBlock.CHANNEL, SpeedService.block(ctx))
        shadowOf(m).setNotificationsEnabled(false)
        assertEquals(SpeedBlock.APP, SpeedService.block(ctx))
    }

    /** The number comes and goes, and Android may have given its channel a sound. */
    @Test
    fun itNeverMakesASound() {
        listOf(SpeedSign(SpeedText.of(84_000, false)), SpeedSign.DOT, SpeedSign.NOTHING).forEach { sign ->
            val n = SpeedService.notification(ctx, SpeedReading(84_000, 0, 0, 0), sign, SpeedStyle())
            // What Android asks before it plays a channel's sound
            assertTrue(Notification::class.java.getMethod("suppressAlertingDueToGrouping").invoke(n) as Boolean)
            assertTrue(n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
            assertNull(n.fullScreenIntent)
        }
    }

    /** While nothing is loading, the line is silent, and with the options open the number stays. */
    @Test
    fun theLineIsSilentWhileNothingLoads() {
        allow()
        val m = ctx.getSystemService(NotificationManager::class.java)
        SpeedStyle.save(ctx, SpeedStyle(on = true))
        val s = service().create().startCommand(0, 1)
        val hand = SpeedService::class.java.getDeclaredField("hand").apply { isAccessible = true }.get(s.get()) as Handler
        fun now() = m.activeNotifications.single().notification.channelId
        shadowOf(hand.looper).idle()
        assertEquals(SpeedService.CHANNEL, now())
        shadowOf(hand.looper).idleFor(Duration.ofSeconds(10))
        assertEquals(SpeedService.KEEP, now())
        SpeedService.watch(true)
        shadowOf(hand.looper).idle()
        assertEquals(SpeedService.CHANNEL, now())
        SpeedService.watch(false)
        shadowOf(hand.looper).idle()
        assertEquals(SpeedService.KEEP, now())
        s.destroy()
    }

    /** With the service's own channel turned off, the speed's notification can go away. */
    @Test
    fun nothingIsLeftOnceTheChannelIsOff() {
        allow()
        val m = ctx.getSystemService(NotificationManager::class.java)
        SpeedStyle.save(ctx, SpeedStyle(on = true))
        assertFalse(SpeedService.hidden(ctx))
        val first = service().create().startCommand(0, 1)
        assertEquals(SpeedService.CHANNEL, shadowOf(first.get()).lastForegroundNotification.channelId)
        first.destroy()
        (SpeedService::class.java.getDeclaredField("thread").apply { isAccessible = true }.get(first.get()) as Thread).join(5000)
        assertEquals("nothing stays behind", 0, m.activeNotifications.size)

        m.createNotificationChannel(NotificationChannel(SpeedService.KEEP, "x", NotificationManager.IMPORTANCE_NONE))
        assertTrue(SpeedService.hidden(ctx))
        val s = service().create().startCommand(0, 1)
        assertEquals(SpeedService.KEEP, shadowOf(s.get()).lastForegroundNotification.channelId)
        val hand = SpeedService::class.java.getDeclaredField("hand").apply { isAccessible = true }.get(s.get()) as Handler
        fun shown() = m.activeNotifications.filter { it.notification.channelId == SpeedService.CHANNEL }.size
        shadowOf(hand.looper).idle()
        assertEquals("first a 0", 1, shown())
        shadowOf(hand.looper).idleFor(Duration.ofSeconds(10))
        assertEquals("then nothing", 0, shown())
        s.destroy()
    }

    @Test
    fun itComesBackAfterARestartOnlyIfItWasOn() {
        val starter = SpeedStarter()
        starter.onReceive(ctx, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertNull(shadowOf(ctx).nextStartedService)
        SpeedStyle.save(ctx, SpeedStyle(on = true))
        starter.onReceive(ctx, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        assertEquals(SpeedService::class.java.name, shadowOf(ctx).nextStartedService.component?.className)
    }

    @Test
    fun pictures() {
        captureRoboImage("build/pictures/speed-options.png") { AppTheme { Surface { SpeedScreen(SpeedStyle(on = true), null, {}, {}) {} } } }
        captureRoboImage("build/pictures/speed-blocked.png") { AppTheme { Surface { SpeedScreen(SpeedStyle(show = SpeedShow.UP, bits = true, idle = SpeedIdle.DOT, seconds = 5, font = WidgetFont.FREDOKA), SpeedBlock.APP, {}, {}) {} } } }
        captureRoboImage("build/pictures/speed-icons.png") {
            val c = LocalContext.current
            Row(Modifier.background(androidx.compose.ui.graphics.Color(0xFF14303A)).padding(12.dp)) {
                listOf(84_000L, 1_200_000L).forEach { n -> listOf(null, false, true).forEach { up -> Image(SpeedIcon.draw(c, SpeedSign(SpeedText.of(n, false, up != null), up)).asImageBitmap(), null, Modifier.padding(2.dp).size(24.dp)) } }
                WidgetFont.entries.forEach { f -> Image(SpeedIcon.draw(c, SpeedSign(SpeedText.of(840_000, false, true), true), f).asImageBitmap(), null, Modifier.padding(2.dp).size(24.dp)) }
                Image(SpeedIcon.draw(c, SpeedSign.DOT).asImageBitmap(), null, Modifier.size(24.dp))
            }
        }
    }

    @Test
    fun theOpenNotificationHasAllNumbers() {
        val n = SpeedService.notification(ctx, SpeedReading(1_200_000, 84_000, 2_400_000_000, 310_000_000), SpeedSign(SpeedText.of(1_200_000, false), false), SpeedStyle())
        val v = n.bigContentView.apply(ctx, FrameLayout(ctx))
        fun text(id: Int) = v.findViewById<TextView>(id).text.toString()
        assertEquals(listOf("1.2 MB/s", "84 KB/s", "2.4 GB", "310 MB"), listOf(R.id.speed_down, R.id.speed_up, R.id.speed_wifi, R.id.speed_mobile).map(::text))
        val a = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val box = FrameLayout(a).apply { setBackgroundColor(Color.BLACK); setPadding(40, 40, 40, 40); addView(n.bigContentView.apply(a, this)) }
        a.setContentView(box, FrameLayout.LayoutParams(-1, -2))
        shadowOf(Looper.getMainLooper()).idle()
        box.captureRoboImage("build/pictures/speed-open.png")
    }
}
