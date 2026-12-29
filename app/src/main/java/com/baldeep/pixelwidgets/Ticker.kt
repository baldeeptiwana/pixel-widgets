package com.baldeep.pixelwidgets

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Draws the time anew at each full minute, and the battery if it changed. The alarm does not wake the phone: while the screen is off nothing
 * runs, and Android delivers the waiting alarm as soon as the phone is in use again.
 */
object Ticker {
    private fun intent(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 9, Intent(ctx, TickReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun schedule(ctx: Context) {
        val alarms = ctx.getSystemService(AlarmManager::class.java)
        if (Widgets.ids(ctx, Kind.CLOCK).isEmpty() && Widgets.ids(ctx, Kind.BATTERY).isEmpty()) return alarms.cancel(intent(ctx))
        val next = (System.currentTimeMillis() / 60_000 + 1) * 60_000 + 20
        if (alarms.canScheduleExactAlarms()) alarms.setExact(AlarmManager.RTC, next, intent(ctx))
        else alarms.setWindow(AlarmManager.RTC, next, 10_000, intent(ctx))
    }

    /** Which panels have day: when this changes, the whole clock is drawn anew. */
    private fun light(ctx: Context, s: Style) =
        if (s.scheme != Scheme.SKY) "" else listOf(s.city1, s.city2).joinToString { Sky.over(ctx, it, false).up.toString() }

    fun tick(ctx: Context) {
        val prefs = ctx.getSharedPreferences("ticker", Context.MODE_PRIVATE)
        Widgets.ids(ctx, Kind.CLOCK).forEach { id ->
            val s = Styles.load(ctx, Kind.CLOCK, id)
            val light = light(ctx, s)
            if (prefs.getString("w$id", "") != light) {
                prefs.edit().putString("w$id", light).apply()
                return@forEach Widgets.update(ctx, Kind.CLOCK, id)
            }
            val (w, h) = Widgets.size(ctx, id)
            val since = prefs.getInt("n$id", 0) + 1
            if (since > most(ctx, s, w, h)) return@forEach Widgets.update(ctx, Kind.CLOCK, id)
            prefs.edit().putInt("n$id", since).apply()
            AppWidgetManager.getInstance(ctx).partiallyUpdateAppWidget(id, ClockViews.onlyTime(ctx, s, w, h))
        }
    }

    fun drawnWhole(ctx: Context, id: Int) = ctx.getSharedPreferences("ticker", Context.MODE_PRIVATE).edit().putInt("n$id", 0).apply()

    /** How many bytes of pictures Android lets one widget hold: one and a half screens. Above that it drops the widget. */
    fun room(ctx: Context): Long = ctx.resources.displayMetrics.let { 6L * it.widthPixels * it.heightPixels }

    /**
     * How often the time alone may be replaced. From Android 17 on, each replaced picture still counts until the whole
     * widget is sent anew, so the whole is sent before they take up the room.
     */
    fun most(ctx: Context, s: Style, w: Float, h: Float): Int {
        val density = ctx.resources.displayMetrics.density
        val one = (w * h * density * density * 4).toLong().coerceAtLeast(1)
        // The time, and the card or the sky's layers
        val whole = one + if (s.scheme == Scheme.SKY) room(ctx) * 35 / 100 else one
        return ((room(ctx) * 8 / 10 - whole) / one).toInt().coerceIn(0, 15)
    }
}

/** Each minute, and when the phone's time or time zone is changed, or a charger comes or goes. */
class TickReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        try {
            Ticker.tick(ctx)
            Battery.tick(ctx)
        } finally {
            Ticker.schedule(ctx)
        }
        // The phone is in use now, so the Fitbit numbers need not wait for the 15 minutes
        val app = ctx.applicationContext
        if (System.currentTimeMillis() / 60_000 % 5 == 0L && Widgets.ids(app, Kind.FIT).isNotEmpty()) inBackground {
            val old = Health.saved(app)
            Health.refresh(app)
            if (Health.saved(app) != old) Widgets.updateFit(app)
        }
    }
}
