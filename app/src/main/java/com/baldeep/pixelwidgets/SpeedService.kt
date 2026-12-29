package com.baldeep.pixelwidgets

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.TrafficStats
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.text.SpannableString
import android.text.Spanned
import android.text.style.TypefaceSpan
import android.util.Log
import android.widget.RemoteViews

/**
 * The font that this phone writes its notification titles in. Each maker sets it in Android's own resources, under a name
 * that is not promised to apps, so where it is missing the plain system font stands in.
 */
object PhoneFont {
    @SuppressLint("DiscouragedApi")
    private fun name(key: String, plain: String): String {
        val r = Resources.getSystem()
        val id = r.getIdentifier(key, "string", "android")
        return (if (id == 0) "" else r.getString(id)).ifEmpty { plain }
    }

    val title get() = name("config_headlineFontFamilyMedium", "sans-serif-medium")
    val body get() = name("config_bodyFontFamily", "sans-serif")

    fun typeface(): Typeface = Typeface.create(title, Typeface.NORMAL)
}

/** The number as an icon. Android shows only its shape, in white or black as the status bar needs. */
object SpeedIcon {
    fun draw(ctx: Context, sign: SpeedSign, font: WidgetFont? = null): Bitmap {
        // Android gives an icon 24 dp
        val size = (24 * ctx.resources.displayMetrics.density).toInt().coerceAtLeast(24)
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        if (sign == SpeedSign.NOTHING) return b
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = font?.let { ctx.resources.getFont(it.fonts[2]) } ?: PhoneFont.typeface() }
        if (sign == SpeedSign.DOT) {
            c.drawCircle(size / 2f, size / 2f, size * 0.14f, p)
            return b
        }
        val bounds = Rect()
        val arrow = if (sign.up == null) 0f else size * 0.27f
        fun line(text: String, height: Float, bottom: Float, left: Float) {
            // Fonts differ in how much of the text size a digit fills
            p.textScaleX = 1f
            p.textSize = 100f
            p.getTextBounds("0", 0, 1, bounds)
            p.textSize = 100f * height / bounds.height().coerceAtLeast(1)
            p.textScaleX = ((size - left) * 0.98f / p.measureText(text)).coerceAtMost(1f)
            c.drawText(text, left + (size - left) / 2, bottom, p)
        }
        line(sign.text.number, size * 0.50f, size * 0.55f, arrow)
        line(sign.text.unit, size * 0.29f, size * 0.94f, 0f)
        if (sign.up != null) {
            // Beside the number, as high as it is
            val top = size * 0.05f
            val low = size * 0.55f
            val mid = arrow * 0.46f
            val head = arrow * 0.46f
            val tip = if (sign.up) top else low
            val back = if (sign.up) top + head * 1.25f else low - head * 1.25f
            c.drawPath(Path().apply { moveTo(mid, tip); lineTo(mid - head, back); lineTo(mid + head, back); close() }, p)
            val w = size * 0.045f
            c.drawRect(mid - w, minOf(back, if (sign.up) low else top), mid + w, maxOf(back, if (sign.up) low else top), p)
        }
        return b
    }
}

enum class SpeedBlock(val title: String, val words: String, val short: String) {
    APP("Notifications are off", "The speed is a notification, so Android hides it until you allow notifications for this app.", "Notifications are off for this app"),
    CHANNEL("The number is switched off", "In this app's notification settings, \"Network speed\" is off. Turn it on to see the number.", "Switched off in the notification settings"),
    SILENT("The number is set to silent", "Android can leave silent notifications out of the status bar. Set \"Network speed\" to Default. It still makes no sound.", "Set to silent, so it may not show"),
}

/** Reads the speed while the screen is on, and shows it as a notification that stays. */
class SpeedService : Service() {
    private val thread = HandlerThread("speed")
    private lateinit var hand: Handler
    private lateinit var meter: SpeedMeter
    private val nets = HashMap<Network, Net>()
    private var style = SpeedStyle()
    private var shown: Any? = null
    private val turn = SpeedTurn()
    private val quiet = SpeedQuiet()
    private var sign = SpeedSign.NOTHING
    /** Whether the service stands on a notification of its own, so that the speed's can go away. */
    private var split = false
    private var savedAt = 0L

    private class Net(var name: String? = null, var mobile: Boolean = false)

    private val tick = object : Runnable {
        override fun run() {
            measure()
            meter.reading().let { turn.see(it.down, it.up) }
            look()
            post(false)
            hand.postDelayed(this, style.seconds * 1000L)
        }
    }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) = when (intent.action) {
            Intent.ACTION_SCREEN_ON -> wake()
            Intent.ACTION_SCREEN_OFF -> sleep()
            else -> {
                stand(hidden(ctx))
                // Android took it away while notifications were off
                post(true)
            }
        }
    }

    private val watch = object : ConnectivityManager.NetworkCallback() {
        override fun onLinkPropertiesChanged(n: Network, p: LinkProperties) { nets.getOrPut(n) { Net() }.name = p.interfaceName }
        override fun onCapabilitiesChanged(n: Network, c: NetworkCapabilities) { nets.getOrPut(n) { Net() }.mobile = c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) }
        override fun onLost(n: Network) {
            measure() // its last bytes
            nets.remove(n)
        }
    }

    // Kept here, because the settings hold on to it only weakly
    private val changed = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key != COUNT) hand.post {
            val old = style.seconds
            style = SpeedStyle.load(this)
            look()
            post(false)
            if (style.seconds != old && hand.hasCallbacks(tick)) wake()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        style = SpeedStyle.load(this)
        meter = SpeedMeter(Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, 0), SpeedStyle.prefs(this).getString(COUNT, null))
        thread.start()
        hand = Handler(thread.looper)
        channel(this)
        try {
            split = hidden(this)
            look()
            front()
        } catch (e: IllegalStateException) {
            // Android may refuse a start from the background. The next look into the app starts it again.
            Log.w("Speed", "not allowed to start now", e)
            stopSelf()
            return
        }
        // The default request leaves out a VPN, whose bytes also go through Wi-Fi or mobile data
        getSystemService(ConnectivityManager::class.java).registerNetworkCallback(NetworkRequest.Builder().build(), watch, hand)
        registerReceiver(screen, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(NotificationManager.ACTION_NOTIFICATION_CHANNEL_BLOCK_STATE_CHANGED); addAction(NotificationManager.ACTION_APP_BLOCK_STATE_CHANGED) }, null, hand, Context.RECEIVER_NOT_EXPORTED)
        SpeedStyle.prefs(this).registerOnSharedPreferenceChangeListener(changed)
        live = this
        hand.post { if (getSystemService(PowerManager::class.java).isInteractive) wake() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == OFF) SpeedStyle.save(this, SpeedStyle.load(this).copy(on = false))
        if (!SpeedStyle.load(this).on) stopSelf()
        return START_STICKY
    }

    override fun onDestroy() {
        if (live === this) {
            live = null
            SpeedStyle.prefs(this).unregisterOnSharedPreferenceChangeListener(changed)
            unregisterReceiver(screen)
            getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(watch)
            hand.removeCallbacksAndMessages(null)
            hand.post {
                // Here, after the last step, which may have shown it anew while Android was taking it away
                getSystemService(NotificationManager::class.java).let { it.cancel(ID); it.cancel(APART) }
                measure()
                // Turned off, the bytes until it is turned on again are not counted
                if (SpeedStyle.load(this).on) keep() else SpeedStyle.prefs(this).edit().remove(COUNT).apply()
            }
        }
        thread.quitSafely()
        super.onDestroy()
    }

    private fun wake() {
        hand.removeCallbacks(tick)
        meter.rest()
        tick.run()
    }

    private fun sleep() {
        hand.removeCallbacks(tick)
        measure()
        keep()
        // The switch was offered, but not turned
        if (split) stand(hidden(this))
    }

    private fun keep() {
        savedAt = SystemClock.elapsedRealtime()
        SpeedStyle.prefs(this).edit().putString(COUNT, meter.save()).apply()
    }

    private fun measure() {
        val counts = HashMap<String, Count>()
        nets.values.forEach { n ->
            val name = n.name ?: return@forEach
            val down = TrafficStats.getRxBytes(name)
            val up = TrafficStats.getTxBytes(name)
            if (down >= 0 && up >= 0) counts[name] = Count(down, up, n.mobile)
        }
        meter.add(counts, System.currentTimeMillis(), SystemClock.elapsedRealtime())
        if (SystemClock.elapsedRealtime() - savedAt > 60_000) keep()
    }

    private fun post(always: Boolean) {
        val r = meter.reading()
        // To draw the same again would only cost battery
        val now = listOf(sign, style.font, SpeedText.of(r.down, style.bits), SpeedText.of(r.up, style.bits), SpeedText.size(r.wifi), SpeedText.size(r.mobile))
        if (!always && now == shown) return
        shown = now
        getSystemService(NotificationManager::class.java).let {
            if (!split) it.notify(ID, build(r))
            else if (sign == SpeedSign.NOTHING) it.cancel(APART)
            else it.notify(APART, build(r))
        }
    }

    private fun front() = if (split) startForeground(KEEP_ID, keeper(this), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    else startForeground(ID, build(meter.reading()), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)

    /** Moves the service to a notification of its own, or back to the speed's. */
    private fun stand(apart: Boolean) {
        if (split == apart) return
        split = apart
        try {
            front()
        } catch (e: IllegalStateException) {
            Log.w("Speed", "not allowed to change now", e)
            split = !apart
            return
        }
        getSystemService(NotificationManager::class.java).cancel(if (split) ID else APART)
        post(true)
    }

    /** Decides what the icon says. */
    private fun look() {
        val r = meter.reading()
        val smart = style.show == SpeedShow.SMART
        val n = when (style.show) {
            SpeedShow.SMART -> if (turn.up) r.up else r.down
            SpeedShow.DOWN -> r.down
            SpeedShow.UP -> r.up
            SpeedShow.TOTAL -> r.down + r.up
        }
        val still = quiet.see(n, SystemClock.elapsedRealtime()) && !watched
        sign = when {
            still && style.idle == SpeedIdle.HIDE -> SpeedSign.NOTHING
            still && style.idle == SpeedIdle.DOT -> SpeedSign.DOT
            else -> SpeedSign(SpeedText.of(n, style.bits, smart), turn.up.takeIf { smart })
        }
    }

    private fun build(r: SpeedReading) = notification(this, r, sign, style)

    companion object {
        /**
         * Of normal importance, without a sound. Android can keep the icons of silent notifications out of the status bar,
         * and from Android 17 QPR2 that is said to be how a Pixel starts out.
         */
        const val CHANNEL = "speed-shown"
        /** Until 1.27, silent. An app can't raise a channel that exists. */
        const val OLD = "speed"
        const val OFF = "off"
        const val COUNT = "count"
        /** The speed's notification while the service stands on it, the service's own, and the speed's beside that. */
        private const val ID = 41
        private const val KEEP_ID = 43
        private const val APART = 44
        /**
         * Android ties a running service to a notification that the app can't take away, so while nothing is loading an
         * empty space stays in the status bar. Only the person can turn that notification off, in Android's settings. So
         * the service gets one of its own, in this channel, and the speed's is then free to come and go.
         *
         * Until then the speed's own moves here while nothing is loading. This channel is silent, so where Android hides
         * silent icons, no empty space is left either.
         */
        const val KEEP = "keep"
        const val KEEP_NAME = "When nothing is loading"
        @Volatile private var live: SpeedService? = null
        val running get() = live != null
        /** While its options are open, the number stays, so that it can be looked for. */
        @Volatile private var watched = false

        fun watch(yes: Boolean) {
            watched = yes
            live?.let { s -> s.hand.post { s.look(); s.post(false) } }
        }

        fun hidden(ctx: Context) =
            ctx.getSystemService(NotificationManager::class.java).getNotificationChannel(KEEP)?.importance == NotificationManager.IMPORTANCE_NONE

        /** Android turns the channel on again unless it was turned off after its notification was shown, so that comes first. */
        fun offer(ctx: Context) {
            channel(ctx)
            live?.let { s -> s.hand.post { s.stand(true) } }
        }

        private fun keeper(ctx: Context) = Notification.Builder(ctx, KEEP)
            .setSmallIcon(Icon.createWithBitmap(SpeedIcon.draw(ctx, SpeedSign.NOTHING)))
            .setContentTitle("Turn off \"$KEEP_NAME\"")
            .setContentIntent(PendingIntent.getActivity(ctx, 43, settings(ctx), PendingIntent.FLAG_IMMUTABLE))
            .setOngoing(true).setShowWhen(false).setVisibility(Notification.VISIBILITY_SECRET)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .build()

        fun settings(ctx: Context, channel: String = KEEP): Intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).putExtra(Settings.EXTRA_CHANNEL_ID, channel)

        fun channel(ctx: Context) {
            val m = ctx.getSystemService(NotificationManager::class.java)
            val old = m.getNotificationChannel(OLD)
            // Turned off by hand, it stays off, and the options say so
            val level = if (old?.importance == NotificationManager.IMPORTANCE_NONE) NotificationManager.IMPORTANCE_NONE else NotificationManager.IMPORTANCE_DEFAULT
            m.createNotificationChannel(
                NotificationChannel(CHANNEL, "Network speed", level).apply {
                    description = "The speed in the status bar. It makes no sound."
                    setSound(null, null)
                    enableVibration(false)
                    enableLights(false)
                    setShowBadge(false)
                },
            )
            m.createNotificationChannel(
                NotificationChannel(KEEP, KEEP_NAME, NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Turn this off, and the speed leaves nothing behind while nothing is loading. It keeps working."
                    setShowBadge(false)
                },
            )
            // Android refuses while a running service still stands on it
            if (old != null) try { m.deleteNotificationChannel(OLD) } catch (e: SecurityException) { Log.w("Speed", "the old channel is in use", e) }
        }

        /** Starts or ends it, as the settings say. */
        fun match(ctx: Context) {
            val i = Intent(ctx, SpeedService::class.java)
            if (!SpeedStyle.load(ctx).on) ctx.stopService(i)
            else live?.let { s -> s.hand.post { s.stand(hidden(ctx)); s.post(true) } } ?: try {
                ctx.startForegroundService(i)
            } catch (e: IllegalStateException) {
                Log.w("Speed", "not allowed to start now", e)
            }
        }

        /** What keeps the number out of the status bar, as far as an app can tell. */
        fun block(ctx: Context): SpeedBlock? {
            val m = ctx.getSystemService(NotificationManager::class.java)
            if (m.getNotificationChannel(OLD) != null) channel(ctx)
            val level = m.getNotificationChannel(CHANNEL)?.importance ?: NotificationManager.IMPORTANCE_DEFAULT
            return when {
                !m.areNotificationsEnabled() -> SpeedBlock.APP
                level == NotificationManager.IMPORTANCE_NONE -> SpeedBlock.CHANNEL
                level < NotificationManager.IMPORTANCE_DEFAULT -> SpeedBlock.SILENT
                else -> null
            }
        }

        fun notification(ctx: Context, r: SpeedReading, icon: SpeedSign, style: SpeedStyle): Notification {
            val bits = style.bits
            val down = SpeedText.of(r.down, bits).toString()
            val up = SpeedText.of(r.up, bits).toString()
            // Android lets a notification use only the phone's fonts, and not the app's
            val title = PhoneFont.title
            val body = PhoneFont.body
            val big = RemoteViews(ctx.packageName, R.layout.speed_big).apply {
                fun say(id: Int, words: String, family: String) =
                    setTextViewText(id, SpannableString(words).apply { setSpan(TypefaceSpan(family), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) })
                say(R.id.speed_down, down, title)
                say(R.id.speed_up, up, title)
                say(R.id.speed_wifi, SpeedText.size(r.wifi), body)
                say(R.id.speed_mobile, SpeedText.size(r.mobile), body)
                say(R.id.speed_down_name, "Download", body)
                say(R.id.speed_up_name, "Upload", body)
                say(R.id.speed_today, "Used today", title)
                say(R.id.speed_wifi_name, "Wi-Fi", body)
                say(R.id.speed_mobile_name, "Mobile data", body)
            }
            val open = PendingIntent.getActivity(ctx, 41, Intent(ctx, SpeedActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val off = PendingIntent.getService(ctx, 42, Intent(ctx, SpeedService::class.java).setAction(OFF), PendingIntent.FLAG_IMMUTABLE)
            return Notification.Builder(ctx, if (icon == SpeedSign.NOTHING) KEEP else CHANNEL)
                .setSmallIcon(Icon.createWithBitmap(SpeedIcon.draw(ctx, icon, style.font)))
                // A title and no text: Android then gives it a single line, and leaves out the app's name
                .setContentTitle("↓ $down  ↑ $up")
                .setSubText("${SpeedText.size(r.wifi + r.mobile)} today")
                .setStyle(Notification.DecoratedCustomViewStyle())
                .setCustomBigContentView(big)
                .setContentIntent(open)
                .addAction(Notification.Action.Builder(null, "Turn off", off).build())
                .addAction(Notification.Action.Builder(null, "Options", open).build())
                .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false).setLocalOnly(true)
                // Never a sound or a buzz, whatever its channel says: Android's settings give a channel the phone's usual sound
                // when it is changed from Silent to Default, and an app can't take that back. This says that a summary
                // of its group would sound instead, and there is none.
                .setGroup("speed").setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY)
                // Not on the lock screen
                .setVisibility(Notification.VISIBILITY_SECRET)
                .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                .build()
        }
    }
}

/** After the phone starts, and after the app updates itself: both end the service. */
class SpeedStarter : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) SpeedService.match(ctx)
    }
}
