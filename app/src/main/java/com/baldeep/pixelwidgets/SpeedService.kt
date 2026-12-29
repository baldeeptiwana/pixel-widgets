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
    /** [sign] is null for the dot. */
    fun draw(ctx: Context, sign: SpeedSign?, font: WidgetFont? = null): Bitmap {
        // Android gives an icon 24 dp
        val size = (24 * ctx.resources.displayMetrics.density).toInt().coerceAtLeast(24)
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = font?.let { ctx.resources.getFont(it.fonts[2]) } ?: PhoneFont.typeface() }
        if (sign == null) {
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

/** Reads the speed while the screen is on, and shows it as a notification that stays. */
class SpeedService : Service() {
    private val thread = HandlerThread("speed")
    private lateinit var hand: Handler
    private lateinit var meter: SpeedMeter
    private val nets = HashMap<Network, Net>()
    private var style = SpeedStyle()
    private var shown: Any? = null
    private val turn = SpeedTurn()
    private var savedAt = 0L

    private class Net(var name: String? = null, var mobile: Boolean = false)

    private val tick = object : Runnable {
        override fun run() {
            measure()
            meter.reading().let { turn.see(it.down, it.up) }
            post(false)
            hand.postDelayed(this, style.seconds * 1000L)
        }
    }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) = if (intent.action == Intent.ACTION_SCREEN_ON) wake() else sleep()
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
            startForeground(ID, build(meter.reading()), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } catch (e: IllegalStateException) {
            // Android may refuse a start from the background. The next look into the app starts it again.
            Log.w("Speed", "not allowed to start now", e)
            stopSelf()
            return
        }
        // The default request leaves out a VPN, whose bytes also go through Wi-Fi or mobile data
        getSystemService(ConnectivityManager::class.java).registerNetworkCallback(NetworkRequest.Builder().build(), watch, hand)
        registerReceiver(screen, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) }, null, hand, Context.RECEIVER_NOT_EXPORTED)
        SpeedStyle.prefs(this).registerOnSharedPreferenceChangeListener(changed)
        running = true
        hand.post { if (getSystemService(PowerManager::class.java).isInteractive) wake() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == OFF) SpeedStyle.save(this, SpeedStyle.load(this).copy(on = false))
        if (!SpeedStyle.load(this).on) stopSelf()
        return START_STICKY
    }

    override fun onDestroy() {
        if (running) {
            running = false
            SpeedStyle.prefs(this).unregisterOnSharedPreferenceChangeListener(changed)
            unregisterReceiver(screen)
            getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(watch)
            hand.removeCallbacksAndMessages(null)
            hand.post {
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
        val now = listOf(icon(r), style.font, SpeedText.of(r.down, style.bits), SpeedText.of(r.up, style.bits), SpeedText.size(r.wifi), SpeedText.size(r.mobile))
        if (!always && now == shown) return
        shown = now
        getSystemService(NotificationManager::class.java).notify(ID, build(r))
    }

    /** Null for the dot. */
    private fun icon(r: SpeedReading): SpeedSign? {
        val n = when (style.show) {
            SpeedShow.SMART -> if (turn.up) r.up else r.down
            SpeedShow.DOWN -> r.down
            SpeedShow.UP -> r.up
            SpeedShow.TOTAL -> r.down + r.up
        }
        val smart = style.show == SpeedShow.SMART
        return if (style.dot && n < QUIET) null else SpeedSign(SpeedText.of(n, style.bits, smart), turn.up.takeIf { smart })
    }

    private fun build(r: SpeedReading) = notification(this, r, icon(r), style)

    companion object {
        const val CHANNEL = "speed"
        const val OFF = "off"
        const val COUNT = "count"
        private const val ID = 41
        /** Phones chat a little all the time. */
        const val QUIET = 5_000L
        @Volatile var running = false
            private set

        fun channel(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(
            // Low makes no sound, and still has an icon in the status bar
            NotificationChannel(CHANNEL, "Network speed", NotificationManager.IMPORTANCE_LOW).apply {
                description = "The speed in the status bar"
                setShowBadge(false)
            },
        )

        /** Starts or ends it, as the settings say. */
        fun match(ctx: Context) {
            val i = Intent(ctx, SpeedService::class.java)
            if (!SpeedStyle.load(ctx).on) ctx.stopService(i)
            else if (!running) try {
                ctx.startForegroundService(i)
            } catch (e: IllegalStateException) {
                Log.w("Speed", "not allowed to start now", e)
            }
        }

        /** Whether Android would show it at all. */
        fun visible(ctx: Context): Boolean {
            val m = ctx.getSystemService(NotificationManager::class.java)
            return m.areNotificationsEnabled() && m.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
        }

        fun notification(ctx: Context, r: SpeedReading, icon: SpeedSign?, style: SpeedStyle): Notification {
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
            return Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(Icon.createWithBitmap(SpeedIcon.draw(ctx, icon, style.font)))
                .setContentTitle("Network speed")
                .setContentText("Down $down · Up $up")
                .setStyle(Notification.DecoratedCustomViewStyle())
                .setCustomBigContentView(big)
                .setContentIntent(open)
                .addAction(Notification.Action.Builder(null, "Turn off", off).build())
                .addAction(Notification.Action.Builder(null, "Options", open).build())
                .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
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
