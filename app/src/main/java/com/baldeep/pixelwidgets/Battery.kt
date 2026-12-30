package com.baldeep.pixelwidgets

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import android.widget.RemoteViews
import java.time.LocalDate

/** The ways to show the battery. */
enum class BatteryLook(val label: String) {
    SUN("Sun and moon"), HOURS("Hours left"), BLOCK("Filled block"), WAVE("Wavy line"), MOON("Moon"),
    LINE("Falling line"), WORDS("Plain words"), DOTS("Hundred dots"), DIAL("Clock dial")
}

/** The battery at the moment [now]. All times are in milliseconds. */
data class Power(
    val level: Int,
    /** On a charger, whether or not it is filling just now. */
    val plugged: Boolean = false,
    val charging: Boolean = false,
    /** When it runs out, by the phone's own estimate. Null on a charger, and while the phone has none. */
    val empty: Long? = null,
    /** When it is full. Null while Android does not know. */
    val full: Long? = null,
    val now: Long = System.currentTimeMillis(),
    /** The levels since the last full charge and their times, the oldest first. */
    val past: List<Pair<Long, Int>> = emptyList(),
    /** To try the sky of another moment. */
    val sky: Long? = null,
) {
    val isFull get() = plugged && level >= 100

    /** All that a widget with this [look] shows. When this stays, the widget need not be drawn anew. */
    fun face(look: BatteryLook): String =
        listOf(level, plugged, charging, empty, full, left()?.div(FIVE), LocalDate.now(), (sky ?: now).takeIf { look == BatteryLook.SUN }?.div(FIVE)).joinToString()

    /** What is left, in milliseconds. */
    fun left(): Long? = empty?.let { (it - now).coerceAtLeast(0) }
}

private const val MINUTE = 60_000L
private const val FIVE = 5 * MINUTE

object Battery {
    /** For pictures and tests: used in place of the phone's own battery. */
    var sample: Power? = null

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("battery", Context.MODE_PRIVATE)

    fun read(ctx: Context): Power {
        sample?.let { return it }
        val now = System.currentTimeMillis()
        // Android keeps the last of these, so nothing has to listen
        val i = ctx.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val most = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.takeIf { it > 0 } ?: 100
        val level = ((i?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0) * 100f / most).toInt().coerceIn(0, 100)
        val plugged = (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val charging = plugged && i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) == BatteryManager.BATTERY_STATUS_CHARGING
        val left = if (plugged) null else ctx.getSystemService(PowerManager::class.java).batteryDischargePrediction?.toMillis()?.takeIf { it > 0 }
        val toFull = if (!charging) null else ctx.getSystemService(BatteryManager::class.java).computeChargeTimeRemaining().takeIf { it > 0 }
        return Power(level, plugged, charging, left?.let { round(now, now + it) }, toFull?.let { round(now, now + it) }, now, keep(ctx, now, level, plugged))
    }

    /** An estimate moves a little each minute. To the quarter of an hour it stands still, near the end to five minutes. */
    fun round(now: Long, at: Long): Long {
        val step = if (at - now > 60 * MINUTE) 15 * MINUTE else FIVE
        val r = (at + step / 2) / step * step
        return if (r > now) r else r + step
    }

    /** Android keeps the earlier levels to itself, so the app notes each new one. Returns those since the last full charge. */
    private fun keep(ctx: Context, now: Long, level: Int, plugged: Boolean): List<Pair<Long, Int>> {
        val p = prefs(ctx)
        val new = add(parse(p.getString("past", "")!!), now, level)
        // When it was last taken off a charger
        val off = if (p.getBoolean("plugged", false) && !plugged) now else p.getLong("off", 0)
        p.edit().putString("past", new.joinToString(",") { "${it.first}:${it.second}" }).putBoolean("plugged", plugged).putLong("off", off).apply()
        return sinceFull(new, off)
    }

    fun add(old: List<Pair<Long, Int>>, now: Long, level: Int): List<Pair<Long, Int>> {
        // A clock that was set back would make the line run backwards
        val kept = old.filter { it.first in now - 72 * 60 * MINUTE..now }
        // While a level stays, its first and its newest time are enough
        val same = kept.size > 1 && kept.takeLast(2).all { it.second == level }
        return ((if (same) kept.dropLast(1) else kept) + (now to level)).takeLast(800)
    }

    /** From the last moment at 100%. Without one, from when it was last taken off a charger, or else all there is. */
    fun sinceFull(past: List<Pair<Long, Int>>, off: Long): List<Pair<Long, Int>> {
        val full = past.indexOfLast { it.second >= 100 }
        if (full >= 0) return past.drop(full)
        return past.filter { it.first >= off }.ifEmpty { past.takeLast(1) }
    }

    private fun parse(t: String) = t.split(",").mapNotNull { one ->
        val (a, b) = one.split(":").takeIf { it.size == 2 } ?: return@mapNotNull null
        (a.toLongOrNull() ?: return@mapNotNull null) to (b.toIntOrNull() ?: return@mapNotNull null)
    }

    /** Draws anew those whose battery now shows something else. */
    fun tick(ctx: Context) {
        val ids = Widgets.ids(ctx, Kind.BATTERY)
        if (ids.isEmpty()) return
        val power = read(ctx)
        val p = prefs(ctx)
        ids.forEach { if (p.getString("w$it", null) != power.face(Styles.load(ctx, Kind.BATTERY, it).batteryLook)) Widgets.update(ctx, Kind.BATTERY, it) }
    }

    fun drawn(ctx: Context, id: Int, power: Power, look: BatteryLook) = prefs(ctx).edit().putString("w$id", power.face(look)).apply()

    fun forget(ctx: Context, ids: IntArray) = prefs(ctx).edit().apply { ids.forEach { remove("w$it") } }.apply()

    fun updateAll(ctx: Context) = Widgets.ids(ctx, Kind.BATTERY).forEach { Widgets.update(ctx, Kind.BATTERY, it) }
}

object BatteryViews {
    fun build(ctx: Context, s: Style, power: Power, w: Float, h: Float): RemoteViews {
        val root = RemoteViews(ctx.packageName, R.layout.battery_root)
        val r = BatteryRenderer(ctx, s, power)
        root.setImageViewBitmap(R.id.img, r.draw(w, h))
        root.setContentDescription(R.id.img, "Battery ${power.level}%, ${r.whenWords}")
        root.setOnClickPendingIntent(android.R.id.background, Tap.intent(ctx, s.tapBattery))
        return root
    }

    fun update(ctx: Context, id: Int, s: Style, w: Float, h: Float) {
        val power = Battery.read(ctx)
        AppWidgetManager.getInstance(ctx).updateAppWidget(id, build(ctx, s, power, w, h))
        Battery.drawn(ctx, id, power, s.batteryLook)
    }
}
