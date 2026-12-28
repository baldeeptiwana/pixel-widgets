package com.baldeep.pixelwidgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Bundle
import android.text.format.DateFormat
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object ClockViews {
    fun build(ctx: Context, s: Style, w: Float, h: Float): RemoteViews {
        if (s.scheme == Scheme.SKY) return SkyClock(ctx, s, w, h).build()
        val pal = palette(ctx, s)
        val root = RemoteViews(ctx.packageName, R.layout.clock_root)
        root.setImageViewBitmap(R.id.bg, card(ctx, s, pal, w, h))
        root.removeAllViews(R.id.row)
        val pad = if (s.cardOpacity == 0) 4f else 14f
        root.setViewPadding(R.id.row, px(ctx, pad), px(ctx, 4f), px(ctx, pad), px(ctx, 4f))
        val inW = w - 2 * pad
        val inH = h - 8f
        val is24 = when (s.hours) { 12 -> false; 24 -> true; else -> DateFormat.is24HourFormat(ctx) }
        val time = if (is24) "HH:mm" else "h:mm"

        fun piece(format: String, zone: String, size: Float, color: Int, weight: Int): RemoteViews {
            val layouts = if (s.shadow) s.font.shadowLayouts else s.font.layouts
            return RemoteViews(ctx.packageName, layouts[weight]).apply {
                setCharSequence(R.id.tc, "setFormat12Hour", format)
                setCharSequence(R.id.tc, "setFormat24Hour", format)
                if (zone.isNotEmpty()) setString(R.id.tc, "setTimeZone", zone)
                setTextViewTextSize(R.id.tc, TypedValue.COMPLEX_UNIT_DIP, size)
                setTextColor(R.id.tc, color)
            }
        }

        /** Digits without the empty room that a font keeps above and below them, so that they can be larger. */
        fun digits(format: String, zone: String, size: Float, color: Int): RemoteViews {
            val f = face(ctx, s, s.weight)
            return piece(format, zone, size, color, s.weight).apply {
                setViewPadding(R.id.tc, 0, px(ctx, EDGE - f.above * size), 0, px(ctx, EDGE - f.below * size))
            }
        }

        fun digitSize(sample: String, roomW: Float, roomH: Float): Float {
            val f = face(ctx, s, s.weight)
            return min(roomW * 0.97f / f.paint.measureText(sample) * 100f, (roomH - 2 * EDGE) / f.digit).coerceAtLeast(8f) * s.scale / 100f
        }

        fun caption(name: String): String {
            val parts = mutableListOf<String>()
            if (s.showNames && name.isNotBlank()) parts += "'" + name.replace("'", "''") + "'"
            if (s.showDate) parts += "EEE d"
            if (!is24) parts += "a"
            return parts.joinToString(" '·' ")
        }

        /** One clock: its caption over its time, as large as the room allows. */
        fun column(layout: Int, name: String, zone: String, roomW: Float, roomH: Float, share: Float = 1f): RemoteViews {
            val col = RemoteViews(ctx.packageName, layout)
            col.removeAllViews(R.id.col)
            val cap = caption(name)
            val capSize = if (cap.isEmpty()) 0f else fit(ctx, s, "$name · Wed 28 · PM", min(s.weight, 1), (roomH * 0.17f * share).coerceIn(11f, 18f), roomW, 99f)
            if (cap.isNotEmpty()) col.addView(R.id.col, piece(cap, zone, capSize, if (s.shadow) alpha(pal.ink, 0.94f) else pal.soft, min(s.weight, 1)))
            val size = digitSize(if (is24) "00:00" else "10:00", roomW, (roomH - capSize * 1.35f) * share)
            col.addView(R.id.col, digits(time, zone, size, pal.ink))
            return col
        }

        when (s.layout) {
            ClockLayout.DUO -> {
                val each = (inW - 12f) / 2
                root.addView(R.id.row, column(R.layout.col_center, s.name1, s.zone1, each, inH))
                root.addView(R.id.row, column(R.layout.col_center, s.name2, s.zone2, each, inH))
            }
            ClockLayout.SOLO -> root.addView(R.id.row, column(R.layout.col_center, s.name1, s.zone1, inW, inH))
            ClockLayout.BIG -> {
                val side = inW * 0.36f
                root.addView(R.id.row, column(R.layout.col_start, s.name1, s.zone1, inW - side - 14f, inH))
                root.addView(R.id.row, column(R.layout.col_side, s.name2, s.zone2, side, inH, 0.62f))
            }
            ClockLayout.STACK -> {
                val col = RemoteViews(ctx.packageName, R.layout.col_start)
                col.removeAllViews(R.id.col)
                val side = if (inW > 180f) inW * 0.45f else 0f
                val size = digitSize("00", inW - side - 8f, inH / 2)
                col.addView(R.id.col, digits(if (is24) "HH" else "hh", s.zone1, size, pal.ink))
                col.addView(R.id.col, digits("mm", s.zone1, size, pal.soft))
                root.addView(R.id.row, col)
                if (side > 0) root.addView(R.id.row, column(R.layout.col_side, s.name2, s.zone2, side, inH, 0.5f))
            }
        }
        root.setOnClickPendingIntent(android.R.id.background, Tap.intent(ctx, s.tapClock))
        return root
    }

    private fun px(ctx: Context, dp: Float) = (dp * ctx.resources.displayMetrics.density).roundToInt()

    /** Room round the digits for their shadow, in dp. */
    const val EDGE = 3f

    /** For a text size of 1: the height of a digit, and the font's empty room above and below it. */
    class Face(val paint: Paint, val digit: Float, val above: Float, val below: Float)

    fun face(ctx: Context, s: Style, weight: Int): Face {
        val p = Paint().apply {
            typeface = ctx.resources.getFont(s.font.fonts[weight])
            fontFeatureSettings = "tnum"
            textSize = 100f
        }
        val box = Rect().also { p.getTextBounds("0123456789", 0, 10, it) }
        val m = p.fontMetrics
        return Face(p, box.height() / 100f, (box.top - m.ascent) / 100f, (m.descent - box.bottom) / 100f)
    }

    /** The largest size, up to [size], at which [sample] fits the room. */
    private fun fit(ctx: Context, s: Style, sample: String, weight: Int, size: Float, w: Float, h: Float): Float {
        val p = face(ctx, s, weight).paint
        val m = p.fontMetrics
        return min(size, min(w * 0.97f / p.measureText(sample) * 100f, h / (m.descent - m.ascent) * 100f)).coerceAtLeast(8f)
    }

    private fun card(ctx: Context, s: Style, pal: Palette, w: Float, h: Float): Bitmap {
        if (s.cardOpacity == 0) return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val d = ctx.resources.displayMetrics.density
        val bmp = Bitmap.createBitmap(max(1, (w * d).roundToInt()), max(1, (h * d).roundToInt()), Bitmap.Config.ARGB_8888)
        val q = min(s.corner.toFloat(), h / 2) * d
        Canvas(bmp).drawRoundRect(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat(), q, q, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.card })
        return bmp
    }
}

object FitViews {
    fun build(ctx: Context, s: Style, data: FitData?, connected: Boolean, w: Float, h: Float): RemoteViews {
        val root = RemoteViews(ctx.packageName, if (h >= FitRenderer.TALL) R.layout.fit_root_tall else R.layout.fit_root)
        root.setImageViewBitmap(R.id.img, FitRenderer(ctx, s, data, connected).draw(w, h))
        root.setContentDescription(R.id.img, if (connected) FitRenderer.describe(s, data) else "Connect Health Connect")
        root.setOnClickPendingIntent(R.id.tap_steps, Tap.intent(ctx, if (connected) s.tapSteps else Tap.SETTINGS))
        val rest = Tap.intent(ctx, if (connected) s.tapRest else Tap.SETTINGS)
        root.setOnClickPendingIntent(R.id.tap_rest, rest)
        if (h >= FitRenderer.TALL) root.setOnClickPendingIntent(R.id.tap_rest2, rest)
        return root
    }
}

object Widgets {
    fun provider(kind: Kind) = if (kind == Kind.CLOCK) ClockProvider::class.java else FitProvider::class.java

    fun ids(ctx: Context, kind: Kind): IntArray =
        AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, provider(kind)))

    fun kindOf(ctx: Context, id: Int): Kind? =
        when (AppWidgetManager.getInstance(ctx).getAppWidgetInfo(id)?.provider?.className) {
            ClockProvider::class.java.name -> Kind.CLOCK
            FitProvider::class.java.name -> Kind.FIT
            else -> null
        }

    /** The widget's size on an upright phone, in dp. */
    fun size(ctx: Context, id: Int): Pair<Float, Float> {
        val o = AppWidgetManager.getInstance(ctx).getAppWidgetOptions(id)
        val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        return Pair(if (w > 0) w.toFloat() else 360f, if (h > 0) h.toFloat() else 90f)
    }

    fun update(ctx: Context, kind: Kind, id: Int) {
        val (w, h) = size(ctx, id)
        val s = Styles.load(ctx, kind, id)
        val views = if (kind == Kind.CLOCK) ClockViews.build(ctx, s, w, h)
        else FitViews.build(ctx, s, Health.saved(ctx), Health.connected(ctx), w, h)
        AppWidgetManager.getInstance(ctx).updateAppWidget(id, views)
    }

    fun updateAll(ctx: Context) = Kind.entries.forEach { kind -> ids(ctx, kind).forEach { update(ctx, kind, it) } }

    /** Every 15 minutes, the shortest that Android allows: new numbers, a new day, new wallpaper colors. */
    fun schedule(ctx: Context) {
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
            "refresh", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RefreshWorker>(15, TimeUnit.MINUTES).build(),
        )
    }

    /** [weatherAge]: how old, in minutes, the weather may be before it is fetched anew. */
    suspend fun refresh(ctx: Context, weatherAge: Int = 25) {
        Health.refresh(ctx)
        val skies = Kind.entries.flatMap { k -> ids(ctx, k).map { k to Styles.load(ctx, k, it) } }
            .filter { (_, s) -> s.scheme == Scheme.SKY && s.weather }
        val cities = skies.flatMap { (k, s) -> if (k == Kind.FIT || s.layout == ClockLayout.SOLO) listOf(s.city1) else listOf(s.city1, s.city2) }
        updateAll(ctx)
        if (cities.isEmpty()) return
        Weather.refresh(ctx, cities, weatherAge * 60_000L)
        updateAll(ctx)
    }
}

class RefreshWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Widgets.refresh(applicationContext)
        return Result.success()
    }
}

/** A tap on the Fitbit widget. */
class RefreshReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) = inBackground(ctx.applicationContext, 1)
}

private fun BroadcastReceiver.inBackground(ctx: Context, weatherAge: Int = 25) {
    val pending = goAsync()
    CoroutineScope(Dispatchers.Default).launch {
        try {
            withTimeoutOrNull(8000) { Widgets.refresh(ctx, weatherAge) }
        } finally {
            pending?.finish()
        }
    }
}

abstract class BaseProvider(private val kind: Kind) : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { Widgets.update(ctx, kind, it) }
        Widgets.schedule(ctx)
        inBackground(ctx.applicationContext)
    }

    override fun onAppWidgetOptionsChanged(ctx: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        Widgets.update(ctx, kind, id)

    override fun onDeleted(ctx: Context, ids: IntArray) {
        Styles.forget(ctx, ids)
        if (Kind.entries.all { Widgets.ids(ctx, it).isEmpty() }) WorkManager.getInstance(ctx).cancelUniqueWork("refresh")
    }
}

class ClockProvider : BaseProvider(Kind.CLOCK)
class FitProvider : BaseProvider(Kind.FIT)
