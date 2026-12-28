package com.baldeep.pixelwidgets

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * Draws the time anew at each full minute. The alarm does not wake the phone: while the screen is off nothing
 * runs, and Android delivers the waiting alarm as soon as the phone is in use again.
 */
object Ticker {
    private fun intent(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 9, Intent(ctx, TickReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun schedule(ctx: Context) {
        val alarms = ctx.getSystemService(AlarmManager::class.java)
        if (Widgets.ids(ctx, Kind.CLOCK).isEmpty()) return alarms.cancel(intent(ctx))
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
            val views = RemoteViews(ctx.packageName, if (s.scheme == Scheme.SKY) R.layout.sky_root else R.layout.clock_root)
            ClockViews.putTime(ctx, views, s, w, h)
            AppWidgetManager.getInstance(ctx).partiallyUpdateAppWidget(id, views)
        }
    }
}

/** Each minute, and when the phone's time or time zone is changed. */
class TickReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        try {
            Ticker.tick(ctx)
        } finally {
            Ticker.schedule(ctx)
        }
    }
}
