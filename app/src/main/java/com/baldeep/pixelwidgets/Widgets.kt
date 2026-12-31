package com.baldeep.pixelwidgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.os.Bundle
import android.text.format.DateFormat
import android.widget.RemoteViews
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Date
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.min

object ClockViews {
    fun build(ctx: Context, s: Style, w: Float, h: Float): RemoteViews {
        if (s.scheme == Scheme.SKY) return SkyClock(ctx, s, w, h).build()
        val root = RemoteViews(ctx.packageName, R.layout.clock_root)
        root.setImageViewBitmap(R.id.bg, card(ctx, s, w, h))
        putTime(ctx, root, s, time(ctx, s, w, h))
        root.setOnClickPendingIntent(android.R.id.background, Tap.intent(ctx, s.tapClock))
        return root
    }

    /** The part that changes each minute, alone. */
    fun onlyTime(ctx: Context, s: Style, w: Float, h: Float): RemoteViews {
        val sky = s.scheme == Scheme.SKY
        val root = RemoteViews(ctx.packageName, if (sky) SkyClock.root(s, w, h) else R.layout.clock_root)
        putTime(ctx, root, s, if (sky) SkyClock(ctx, s, w, h).time() else time(ctx, s, w, h))
        return root
    }

    fun putTime(ctx: Context, root: RemoteViews, s: Style, picture: Bitmap) {
        root.setImageViewBitmap(R.id.time, picture)
        val now = System.currentTimeMillis()
        val pen = if (s.hours == 24 || s.hours == 0 && DateFormat.is24HourFormat(ctx)) "HH:mm" else "h:mm a"
        val cities = if (s.layout == ClockLayout.SOLO) listOf(s.city1) else listOf(s.city1, s.city2)
        root.setContentDescription(R.id.time, cities.joinToString(", ") { it.name + " " + Pen.format(pen, Pen.local(it.zone, now)) })
    }

    private fun time(ctx: Context, s: Style, w: Float, h: Float): Bitmap {
        val pen = Pen(ctx, s)
        val pal = palette(ctx, s)
        val out = pen.bitmap(w, h)
        val c = pen.canvas(out)
        val now = System.currentTimeMillis()
        val pad = if (s.cardOpacity == 0) 4f else 14f
        val inW = w - 2 * pad
        val inH = h - if (h < 70) 10f else 16f
        val plain = min(s.weight, 1)
        val soft = if (s.shadow) alpha(pal.ink, 0.94f) else pal.soft
        val gap = 5f
        // Both captions take the size that the longer name needs
        val longest = if (s.layout == ClockLayout.SOLO) s.name1 else listOf(s.name1, s.name2).maxBy { pen.width(it, plain, 10f) }

        /** One clock, its caption over its time, in the middle of the height. [stack]: hours over minutes, with no caption. */
        fun column(x: Float, room: Float, centered: Boolean, name: String, zone: String, share: Float = 1f, stack: Boolean = false) {
            val at = Pen.local(zone, now)
            val parts = mutableListOf<String>()
            val sample = mutableListOf<String>()
            if (!stack) {
                if (s.showNames && name.isNotBlank()) { parts += name; sample += longest }
                if (s.showDate) { parts += Pen.format("EEE d", at); sample += "Wed 28" }
                if (!pen.is24) { parts += Pen.format("a", at); sample += "PM" }
            }
            val cap = parts.joinToString(" · ")
            val capSize = if (cap.isEmpty()) 0f else pen.fit(sample.joinToString(" · "), plain, (inH * 0.19f * share).coerceIn(11f, 18f), room)
            val capH = if (cap.isEmpty()) 0f else capSize * 0.75f + gap + pen.descent(plain, capSize) * 0.6f
            fun put(t: String, size: Float, draw: (Float) -> Unit, weight: Int) =
                draw(if (centered) x + (room - pen.width(t, weight, size)) / 2 else x)

            val lines = if (stack) listOf(Pen.format(if (pen.is24) "HH" else "hh", at), Pen.format("mm", at)) else listOf(Pen.format(if (pen.is24) "HH:mm" else "h:mm", at))
            val between = if (stack) 8f else 0f
            val size = pen.digitSize(if (stack) "00" else pen.widest, room, ((inH - capH) * share - between) / lines.size)
            val dh = pen.digitHeight(size)
            var y = (h - capH - dh * lines.size - between) / 2
            if (cap.isNotEmpty()) put(cap, capSize, { pen.text(c, cap, it, y + capSize * 0.75f, capSize, soft, plain) }, plain)
            y += capH
            lines.forEachIndexed { i, t ->
                put(t, size, { pen.digits(c, t, it, y, size, if (i == 1) pal.soft else pal.ink) }, s.weight)
                y += dh + between
            }
        }

        when (s.layout) {
            ClockLayout.DUO -> {
                val each = (inW - 12f) / 2
                column(pad, each, true, s.name1, s.zone1)
                column(pad + each + 12f, each, true, s.name2, s.zone2)
            }
            ClockLayout.SOLO -> column(pad, inW, true, s.name1, s.zone1)
            ClockLayout.BIG -> {
                val side = inW * 0.36f
                column(pad, inW - side - 14f, false, s.name1, s.zone1)
                column(pad + inW - side, side, false, s.name2, s.zone2, 0.66f)
            }
            ClockLayout.STACK -> {
                val side = if (inW > 180f) inW * 0.45f else 0f
                column(pad, inW - side - 8f, false, s.name1, s.zone1, stack = true)
                if (side > 0) column(pad + inW - side, side, false, s.name2, s.zone2, 0.5f)
            }
        }
        return out
    }

    private fun card(ctx: Context, s: Style, w: Float, h: Float): Bitmap {
        if (s.cardOpacity == 0) return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val pen = Pen(ctx, s)
        val q = min(s.corner.toFloat(), h / 2)
        return pen.bitmap(w, h).also {
            pen.canvas(it).drawRoundRect(0f, 0f, w, h, q, q, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette(ctx, s).card })
        }
    }
}

object FitViews {
    fun build(ctx: Context, s: Style, data: FitData?, problem: String?, w: Float, h: Float, note: String? = null): RemoteViews {
        val tall = h >= FitRenderer.TALL
        val blocks = tall && s.fitLayout == FitLayout.BLOCKS
        val root = RemoteViews(ctx.packageName, if (blocks) R.layout.fit_root_blocks else if (tall) R.layout.fit_root_tall else R.layout.fit_root)
        root.setImageViewBitmap(R.id.img, FitRenderer(ctx, s, data, problem, note).draw(w, h))
        root.setContentDescription(R.id.img, problem ?: note ?: FitRenderer.describe(s, data))
        root.setOnClickPendingIntent(R.id.tap_steps, Tap.intent(ctx, if (problem == null) s.tapSteps else Tap.SETTINGS))
        val rest = Tap.intent(ctx, if (problem == null) s.tapRest else Tap.SETTINGS)
        root.setOnClickPendingIntent(R.id.tap_rest, rest)
        if (tall) root.setOnClickPendingIntent(R.id.tap_rest2, rest)
        return root
    }
}

object Widgets {
    fun provider(kind: Kind) = when (kind) {
        Kind.CLOCK -> ClockProvider::class.java
        Kind.FIT -> FitProvider::class.java
        Kind.FOLDER -> FolderProvider::class.java
        Kind.BATTERY -> BatteryProvider::class.java
        Kind.MUSIC -> MusicProvider::class.java
    }

    /** The one that adds a widget with these settings. */
    fun provider(kind: Kind, s: Style): Class<out BaseProvider> = when (kind) {
        Kind.MUSIC -> s.musicSize.provider
        Kind.FOLDER -> s.folderSize.provider
        Kind.CLOCK -> s.clockSize.provider
        else -> provider(kind)
    }

    fun ids(ctx: Context, kind: Kind): IntArray = AppWidgetManager.getInstance(ctx).let { m ->
        val all = when (kind) {
            Kind.MUSIC -> MusicSize.entries.map { it.provider }
            Kind.FOLDER -> FolderSize.entries.map { it.provider }
            Kind.CLOCK -> ClockSize.entries.map { it.provider }
            else -> listOf(provider(kind))
        }
        all.flatMap { m.getAppWidgetIds(ComponentName(ctx, it)).toList() }.toIntArray()
    }

    fun kindOf(ctx: Context, id: Int): Kind? =
        when (AppWidgetManager.getInstance(ctx).getAppWidgetInfo(id)?.provider?.className) {
            in ClockSize.entries.map { it.provider.name } -> Kind.CLOCK
            FitProvider::class.java.name -> Kind.FIT
            in FolderSize.entries.map { it.provider.name } -> Kind.FOLDER
            BatteryProvider::class.java.name -> Kind.BATTERY
            in MusicSize.entries.map { it.provider.name } -> Kind.MUSIC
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
        if (kind == Kind.BATTERY) return BatteryViews.update(ctx, id, s, w, h)
        val views = when (kind) {
            Kind.CLOCK -> ClockViews.build(ctx, s, w, h)
            Kind.FIT -> FitViews.build(ctx, s, Health.saved(ctx), Health.problem(ctx), w, h)
            Kind.MUSIC -> MusicViews.build(ctx, s, w, h)
            else -> FolderViews.build(ctx, id, s, w, h)
        }
        AppWidgetManager.getInstance(ctx).updateAppWidget(id, views)
        if (kind == Kind.CLOCK) Ticker.drawnWhole(ctx, id)
        if (kind == Kind.MUSIC) MusicViews.drawnWhole(id)
        if (kind == Kind.FOLDER) FolderViews.drawn(ctx, id, FolderViews.state(ctx, s, w, h))
    }

    /** The Fitbit widgets alone. [note]: a few words in place of "Steps", which tell what a tap did. */
    fun updateFit(ctx: Context, note: String? = null) = ids(ctx, Kind.FIT).forEach { id ->
        val (w, h) = size(ctx, id)
        AppWidgetManager.getInstance(ctx)
            .updateAppWidget(id, FitViews.build(ctx, Styles.load(ctx, Kind.FIT, id), Health.saved(ctx), Health.problem(ctx), w, h, note))
    }

    fun updateAll(ctx: Context) = Kind.entries.forEach { kind -> ids(ctx, kind).forEach { if (kind != Kind.FOLDER || !folderIsFresh(ctx, it)) update(ctx, kind, it) } }

    private fun folderIsFresh(ctx: Context, id: Int): Boolean {
        val (w, h) = size(ctx, id)
        return FolderViews.isDrawn(ctx, id, FolderViews.state(ctx, Styles.load(ctx, Kind.FOLDER, id), w, h))
    }

    /** Every 15 minutes, the shortest that Android allows: new numbers, a new day, new wallpaper colors. */
    fun schedule(ctx: Context) {
        Ticker.schedule(ctx)
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
            "refresh", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RefreshWorker>(15, TimeUnit.MINUTES).build(),
        )
    }

    /** [weatherAge]: how old, in minutes, the weather may be before it is fetched anew. */
    suspend fun refresh(ctx: Context, weatherAge: Int = 25) {
        Health.refresh(ctx)
        updateAll(ctx)
        refreshWeather(ctx, weatherAge)
    }

    suspend fun refreshWeather(ctx: Context, weatherAge: Int) {
        val skies = (Kind.entries - Kind.MUSIC).flatMap { k -> ids(ctx, k).map { k to Styles.load(ctx, k, it) } }
            .filter { (_, s) -> s.scheme == Scheme.SKY && s.weather }
        val cities = skies.flatMap { (k, s) -> if (k != Kind.CLOCK || s.layout == ClockLayout.SOLO) listOf(s.city1) else listOf(s.city1, s.city2) }
        if (cities.isEmpty()) return
        Weather.refresh(ctx, cities, weatherAge * 60_000L)
        updateAll(ctx)
    }
}

class RefreshWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Widgets.refresh(applicationContext)
        Ticker.schedule(applicationContext)
        return Result.success()
    }
}

/** A tap that asks for new numbers. The widget says at once that it looks, and then what it found. */
class RefreshReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val app = ctx.applicationContext
        val tap = taps.incrementAndGet()
        Battery.updateAll(app)
        // Android allows ten seconds in all
        inBackground(9500) {
            Widgets.updateFit(app, "Checking…")
            try {
                coroutineScope {
                    launch { withTimeoutOrNull(7000) { Widgets.refreshWeather(app, 1) } }
                    val read = withTimeoutOrNull(6000) { Health.refresh(app) } ?: Read.FAILED
                    if (taps.get() == tap) Widgets.updateFit(app, said(app, read))
                    delay(2800)
                }
            } finally {
                if (taps.get() == tap) Widgets.updateFit(app)
            }
        }
    }

    companion object {
        private val taps = AtomicInteger()

        /** The time tells how far Google Health has shared, which can be behind its own screen. */
        fun said(ctx: Context, read: Read): String {
            val time = Health.saved(ctx)?.asOf?.let { DateFormat.getTimeFormat(ctx).format(Date(it)) }
            return when (read) {
                Read.NEWER -> "Updated"
                Read.SAME -> if (time == null) "Nothing newer" else "Newest: $time"
                Read.FAILED -> "Couldn't read"
            }
        }
    }
}

fun BroadcastReceiver.inBackground(limit: Long = 8000, work: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(Dispatchers.Default).launch {
        try {
            withTimeoutOrNull(limit) { work() }
        } finally {
            pending?.finish()
        }
    }
}

abstract class BaseProvider(private val kind: Kind) : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { Widgets.update(ctx, kind, it) }
        Widgets.schedule(ctx)
        inBackground { Widgets.refresh(ctx.applicationContext) }
    }

    override fun onAppWidgetOptionsChanged(ctx: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        Widgets.update(ctx, kind, id)

    override fun onDeleted(ctx: Context, ids: IntArray) {
        Styles.forget(ctx, ids)
        Names.forget(ctx, ids)
        Battery.forget(ctx, ids)
        Ticker.schedule(ctx)
        if (Kind.entries.all { Widgets.ids(ctx, it).isEmpty() }) WorkManager.getInstance(ctx).cancelUniqueWork("refresh")
    }
}

open class ClockProvider : BaseProvider(Kind.CLOCK)
class FitProvider : BaseProvider(Kind.FIT)
open class FolderProvider : BaseProvider(Kind.FOLDER)
class BatteryProvider : BaseProvider(Kind.BATTERY)

/** The same widgets, added in other sizes. */
class Clock2x1Provider : ClockProvider()
class Clock3x1Provider : ClockProvider()
class Clock2x2Provider : ClockProvider()
class Clock3x2Provider : ClockProvider()
class Clock4x2Provider : ClockProvider()
class Clock3x3Provider : ClockProvider()
class Clock4x3Provider : ClockProvider()
class FolderSlim2Provider : FolderProvider()
class FolderSlim3Provider : FolderProvider()
class FolderSquareProvider : FolderProvider()
class FolderTallProvider : FolderProvider()
class FolderBigProvider : FolderProvider()
class FolderRowProvider : FolderProvider()
class FolderWideProvider : FolderProvider()
class MusicWideProvider : MusicProvider()
class MusicStripProvider : MusicProvider()
class MusicShortProvider : MusicProvider()

open class MusicProvider : BaseProvider(Kind.MUSIC) {
    override fun onUpdate(ctx: Context, manager: AppWidgetManager, ids: IntArray) {
        super.onUpdate(ctx, manager, ids)
        MusicService.check(ctx)
    }

    override fun onDeleted(ctx: Context, ids: IntArray) {
        super.onDeleted(ctx, ids)
        MusicService.check(ctx)
    }
}
