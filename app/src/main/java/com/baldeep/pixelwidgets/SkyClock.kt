package com.baldeep.pixelwidgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.TypedValue
import android.widget.RemoteViews
import java.time.Instant
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The clock in the colors of the sky: a panel for each city, day or night, rain or shine. */
class SkyClock(private val ctx: Context, private val s: Style, private val w: Float, private val h: Float) {
    private val pen = Pen(ctx, s)
    private val bold = max(s.weight, 1)
    private val plain = min(s.weight, 1)
    private val is24 = pen.is24
    private val now = System.currentTimeMillis()

    private inner class Panel(val city: City, val sky: Sky, val r: RectF, val stacked: Boolean) {
        val colors = sky.colors(ctx, s.tone)
        var words = SkyLayers.Words(0f, null, null)
    }

    private val panels: List<Panel> = run {
        val split = if (uneven(s)) 0.58f else 0.5f
        val rects = when {
            s.layout == ClockLayout.SOLO -> listOf(RectF(0f, 0f, w, h))
            sideBySide(w, h) -> listOf(RectF(0f, 0f, w * split, h), RectF(w * split, 0f, w, h))
            else -> listOf(RectF(0f, 0f, w, h * split), RectF(0f, h * split, w, h))
        }
        val cities = listOf(s.city1, s.city2)
        rects.mapIndexed { i, r -> Panel(cities[i], Sky.over(ctx, cities[i], s.weather, now), r, i == 0 && s.layout == ClockLayout.STACK) }
    }

    /** All the words. They are drawn anew each minute, over the sky. */
    fun time(): Bitmap {
        val out = pen.bitmap(w, h)
        val c = pen.canvas(out)
        panels.groupBy { it.r.height() }.values.forEach { alike -> Plan(alike).let { m -> alike.forEach { panel(it, m, c) } } }
        return out
    }

    fun build(): RemoteViews {
        val root = RemoteViews(ctx.packageName, root(s, w, h))
        ClockViews.putTime(ctx, root, s, time())
        val ids = listOf(R.id.p0, R.id.p1)
        panels.forEachIndexed { i, p -> root.setInt(ids[i], "setBackgroundColor", alpha(if (i == 0) p.colors.a else p.colors.b, s.cardOpacity / 100f)) }
        val part = now / 1_800_000
        SkyLayers.put(ctx, pen, root, panels.mapIndexed { i, p ->
            ids[i] to if (!s.effects) emptyList() else
                SkyLayers(p.sky, p.colors, s.tone, inkOver(p), p.r.width(), p.r.height(), p.words, i == 1, s.moving, (part % 1000).toInt() * 7 + i * 131).all()
        }, Ticker.room(ctx) * 35 / 100, (now / 900_000 % 10_000).toInt())
        root.setViewOutlinePreferredRadius(R.id.sky, min(s.corner.toFloat(), h / 2), TypedValue.COMPLEX_UNIT_DIP)
        root.setContentDescription(R.id.sky, panels.joinToString(", ") { p ->
            listOfNotNull(p.city.name, p.sky.reading?.let(::degrees), p.sky.words, s.details.mapNotNull { detail(p, it) }.joinToString(" ")).joinToString(" ")
        })
        root.setOnClickPendingIntent(android.R.id.background, Tap.intent(ctx, s.tapClock))
        return root
    }

    // --- One panel

    /**
     * The sizes for panels of one height. They come from the widget's size and from what may stand in it, never from how
     * much weather text there is, so that a detail turned on or off moves nothing else, and both cities look alike.
     */
    private inner class Plan(private val all: List<Panel>) {
        private val high = all[0].r.height()
        val pad = if (min(high, all.minOf { it.r.width() }) < 110) 12f else 18f
        val padV = if (high < 80) 6f else if (high < 110) 8f else 16f
        private val ih = high - 2 * padV
        private val iw = all.minOf { room(it) }
        val low = ih < 112
        /** Too low for a third line: AM or PM joins the name. */
        val flat = ih < 58
        private val temps = all.mapNotNull(::temp)
        val top = temps.isNotEmpty() && (s.tempPlace == Place.TOP || low)
        val foot = temps.isNotEmpty() && !top
        val nameSize = (ih * 0.18f).coerceIn(12f, 17f)
        private val nameOf = { p: Panel -> if (s.showNames) p.city.name else "" }
        fun iconW(p: Panel) = if (low && picture(p)) nameSize * 1.45f + 5f else 0f
        val topSize = if (!top) 0f else all.filter { temp(it) != null }.minOf { q ->
            val name = nameOf(q)
            val nameW = if (name.isEmpty()) 0f else width(name, plain, nameSize)
            min(min(s.tempSize.toFloat(), if (low) nameSize * 1.3f else 56f), max(10f, (room(q) - min(nameW, room(q) * 0.6f) - iconW(q) - 8f) / width(temp(q)!!, bold, 1f)))
        }
        val rowH = max(if (s.showNames) tall(plain, nameSize) else 0f, topSize * 0.95f)

        // At the foot: the temperature, the bar of the day and the lines of details
        val lane = s.dayBar && !flat && all.any { it.sky.rise != null }
        val laneH = if (!lane) 0f else if (low) LANE_LOW else LANE
        /** One size for every line of details, from the panel's width: two details of the usual length fit side by side. */
        val lineSize = min(nameSize * 0.76f, max(10f, iw / width("Humidity 93%${DOT}Rain 20%", plain, 1f)))
        val lineH = tall(plain, lineSize)
        val tempSize = if (!foot) 0f else min(min(s.tempSize.toFloat(), ih * 0.22f), iw * 0.5f / temps.maxOf { width(it, bold, 1f) })
        private val tempH = if (foot) tempSize * 0.95f + 4f else 0f
        val digitRows = all.maxOf { if (it.stacked) 2 else 1 }
        /** Free height for the time and the lines of details, and how many lines are kept free whether there are details or not. */
        private val left = ih - rowH - (if (flat || is24 && !s.showDate && !s.difference) 0f else tall(plain, nameSize * 0.95f)) - laneH - tempH - 2f
        private val spare = if (low) 0 else (2 downTo 0).first { it == 0 || left - it * lineH >= 40f * digitRows }
        /** Where there is no room for lines of their own, the details join the date. */
        private val inline = low || spare == 0

        // The weather's words and details: for each, a city's own text, measured by the longer of the cities'
        private val texts: List<(Panel) -> String?> = if (flat) emptyList() else
            (if (s.words) listOf<(Panel) -> String?>({ it.sky.words }) else emptyList()) + s.details.map { d -> { q: Panel -> detail(q, d) } }
        private val more = texts.mapNotNull { of -> all.mapNotNull(of).maxByOrNull { width(it, plain, 10f) }?.let { of to it } }
        private fun wide(parts: List<String>, size: Float) = width(parts.joinToString(DOT), plain, size)

        // The line under the time
        private val date = if (flat) emptyList() else listOfNotNull("PM".takeIf { !is24 }, "Wed 28".takeIf { s.showDate }, ahead().takeIf { s.difference && panels.size > 1 })
        private val joined = if (!inline) 0 else more.indices.lastOrNull { n -> wide(date + more.take(n + 1).map { it.second }, max(10f, nameSize * 0.76f)) <= iw }?.plus(1) ?: min(1, more.size)
        val dateSize = (date + more.take(joined).map { it.second }).let { if (it.isEmpty()) 0f else fit(it.joinToString(DOT), plain, nameSize * 0.95f, iw) }
        val dateH = if (dateSize == 0f) 0f else tall(plain, nameSize * 0.95f)
        fun dateLine(p: Panel, at: java.time.ZonedDateTime): String = if (flat) "" else (
            listOfNotNull(Pen.format("a", at).takeIf { !is24 }, Pen.format("EEE d", at).takeIf { s.showDate }) +
                more.take(joined).mapNotNull { it.first(p) } + listOf(ahead()).filter { s.difference && p === panels.getOrNull(1) }
            ).joinToString(DOT)

        private val rows: List<List<Int>> = if (inline) emptyList() else mutableListOf<MutableList<Int>>().also { rows ->
            more.indices.forEach { n ->
                val home = rows.firstOrNull { row -> wide((row + n).map { more[it].second }, lineSize) <= iw }
                if (home != null) home += n else rows += mutableListOf(n)
            }
        }
        fun digits(p: Panel): Float {
            val n = if (p.stacked) 2 else 1
            return pen.digitSize(if (p.stacked) "00" else pen.widest, room(p), (left - spare * lineH) / n - 2 * EDGE)
        }
        fun timeH(p: Panel) = (if (p.stacked) 2 else 1) * (pen.digitHeight(digits(p)) + 2 * EDGE)
        /** The height that the time has in every panel, so that what stands under it stands level. */
        val slot = all.maxOf(::timeH)
        private val fitting = max(spare, ((left - slot) / lineH).toInt())
        val lines = min(rows.size, fitting)
        /** Only a single text that is too long by itself gets smaller, in both cities. */
        fun lineFit(n: Int) = fit(rows[n].joinToString(DOT) { more[it].second }, plain, lineSize, iw)
        fun line(p: Panel, n: Int) = rows[n].mapNotNull { more[it].first(p) }.joinToString(DOT)
        /** The height at the foot that the sun and moon stay clear of. */
        val below = max(spare, lines) * lineH + laneH

        fun room(p: Panel) = p.r.width() - 2 * pad
        fun tempW(p: Panel) = temp(p)?.let { width(it, bold, if (top) topSize else tempSize) } ?: 0f
        /** The longest among cities of one width, whose sun and moon then stand alike. */
        fun widest(p: Panel, of: (Panel) -> Float) = all.filter { it.r.width() == p.r.width() }.maxOf(of)
    }

    private fun temp(p: Panel): String? = p.sky.reading?.takeIf { s.tempPlace != Place.HIDDEN }?.let(::degrees)

    /** Whether the small picture shows. A sky with a sun or moon to see has the large one. */
    private fun picture(p: Panel) = s.drawing && p.sky.reading != null && !(p.sky.open && s.effects)

    private fun panel(p: Panel, m: Plan, c: Canvas) {
        val k = p.colors
        val ink = inkOver(p) ?: k.ink
        val soft = inkOver(p)?.let { alpha(it, 0.92f) } ?: k.soft
        val x = p.r.left + m.pad
        val end = p.r.right - m.pad
        val iw = m.room(p)
        val at = Pen.local(p.city.zone, now)
        fun text(t: String, x: Float, base: Float, size: Float, color: Int, weight: Int) = pen.text(c, t, x, base, size, color, weight)

        // The row on top: the name, with the temperature and a small picture at the right end
        val temp = temp(p)
        val tempW = m.tempW(p)
        val under = p.r.top + m.padV + m.rowH
        val base = under - descent(plain, m.nameSize)
        val iconW = m.iconW(p)
        if (s.showNames && p.city.name.isNotEmpty()) {
            val nameSize = fit(p.city.name, plain, m.nameSize, iw - (if (m.top) tempW + 8f else 0f) - iconW)
            text(p.city.name + if (m.flat && !is24) DOT + Pen.format("a", at) else "", x, base, nameSize, ink, plain)
        }
        if (m.top && temp != null) text(temp, end - tempW, base, m.topSize, ink, bold)
        if (iconW > 0f) SkyArt.picture(c, end - (if (m.top) tempW + 5f else 0f) - iconW + 5f, base - m.nameSize * 1.12f, m.nameSize * 1.45f, p.sky, k, inkOver(p))

        // The time, in the middle of its place, and the line under it
        val size = m.digits(p)
        val formats = if (p.stacked) listOf(if (is24) "HH" else "hh", "mm") else listOf(if (is24) "HH:mm" else "h:mm")
        val rowTall = pen.digitHeight(size) + 2 * EDGE
        val first = under + (m.slot - m.timeH(p)) / 2
        formats.forEachIndexed { i, fm -> pen.digits(c, Pen.format(fm, at), x, first + i * rowTall + EDGE, size, ink) }
        val date = m.dateLine(p, at)
        val headEnd = under + m.slot + m.dateH
        if (date.isNotEmpty()) text(date, x, headEnd - descent(plain, m.dateSize), m.dateSize, soft, plain)

        // The foot, from the bottom up
        var bottom = p.r.bottom - m.padV
        for (n in m.lines - 1 downTo 0) {
            val l = m.line(p, n)
            if (l.isNotEmpty()) text(l, x, bottom - descent(plain, m.lineSize), m.lineFit(n), soft, plain)
            bottom -= m.lineH
        }
        if (m.lane && p.sky.rise != null) {
            if (m.low) {
                // Close to the edge, so it keeps clear of the round corners
                val up = 8f
                val round = min(s.corner.toFloat(), h / 2)
                val inset = max(m.pad, if (round <= up) 0f else round - sqrt(round * round - (round - up) * (round - up)) + 4f)
                lane(c, p, p.r.left + inset, p.r.bottom - up, p.r.width() - 2 * inset, 4f, ink)
            } else lane(c, p, x, bottom - LANE + 4f, iw, 6f, ink)
        }
        bottom -= m.laneH
        val atRight = s.tempPlace == Place.BOTTOM_RIGHT
        var tempBox = if (m.top && temp != null) RectF(end - tempW - 3f, p.r.top, p.r.right, base + 3f) else null
        if (m.foot && temp != null) {
            val y = if (s.tempPlace == Place.UNDER) headEnd + m.tempSize * 0.92f else bottom - m.tempSize * 0.08f
            val tx = if (atRight) end - tempW else x
            text(temp, tx, y, m.tempSize, ink, bold)
            tempBox = RectF(tx - 3f, y - m.tempSize, tx + tempW + 3f, y + 3f)
        }

        // The large sun or moon. Its place does not depend on the details that are there today.
        val timeEnd = x + width(if (p.stacked) "00" else pen.widest, s.weight, size)
        val still = p.r.bottom - m.padV - m.below
        val tempEnd = if (m.foot && !atRight) x + m.widest(p, m::tempW) else x
        val tempTop = if (m.foot && atRight) still - m.tempSize - 4f else still
        if (picture(p) && !m.low) {
            val side = min(min(tempTop - headEnd - 4f, end - tempEnd - 12f), 110f).let { if (atRight) min(still - headEnd - 4f, iw - tempW - 12f) else it }
            if (side >= 26f) SkyArt.picture(c, if (m.foot && atRight) x else end - side, still - side, side, p.sky, k, inkOver(p))
        }
        val edge = p.r.right - 8f
        val dateEnd = x + m.widest(p) { width(m.dateLine(it, Pen.local(it.city.zone, now)), plain, m.dateSize) }
        val besideTime = RectF(timeEnd + 8f, under + 2f, edge, under + m.slot)
        val places = if (m.low) listOf(besideTime, RectF(max(timeEnd, dateEnd) + 8f, under + 2f, edge, p.r.bottom - if (m.lane) 12f else 3f))
        else listOf(
            RectF(tempEnd + 10f, headEnd + 4f, edge, tempTop),
            RectF(max(max(timeEnd, dateEnd), tempEnd) + 8f, under + 2f, edge, tempTop),
            RectF(max(dateEnd, tempEnd) + 8f, under + m.slot, edge, tempTop),
            besideTime,
        )
        fun RectF.side() = min(width(), height())
        // In a low panel the date line may grow, so the place beside the time comes first
        val spot = if (m.low && besideTime.side() >= 24f) besideTime else places.maxBy { it.side() }
        val d = min(if (m.low) 50f else 84f, spot.side())
        val orb = if (d < 20f || picture(p)) null else RectF(spot.right - d, spot.bottom - d, spot.right, spot.bottom)
        fun RectF.inPanel() = RectF(this).apply { offset(-p.r.left, -p.r.top) }
        p.words = SkyLayers.Words(timeEnd - p.r.left, orb?.inPanel(), tempBox?.inPanel())
    }

    /** Daylight on a bar that is the whole day, with a ring at the present time. */
    private fun lane(c: Canvas, p: Panel, x: Float, y: Float, wide: Float, high: Float, ink: Int) {
        val zone = if (p.city.zone.isEmpty()) ZoneId.systemDefault() else ZoneId.of(p.city.zone)
        val midnight = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        fun at(t: Long) = x + 5f + ((t - midnight) / 86_400_000f).coerceIn(0f, 1f) * (wide - 10f)
        fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        c.drawRoundRect(x, y, x + wide, y + high, high / 2, high / 2, fill(alpha(ink, 0.22f)))
        c.drawRoundRect(at(p.sky.rise!!), y, at(p.sky.set!!), y + high, high / 2, high / 2, fill(alpha(inkOver(p) ?: p.colors.orb, 0.8f)))
        c.drawCircle(at(now), y + high / 2, high * 0.92f, fill(ink))
        c.drawCircle(at(now), y + high / 2, high * 0.47f, fill(if (p === panels[0]) p.colors.a else p.colors.b))
    }

    private fun detail(p: Panel, one: Detail): String? {
        val r = p.sky.reading ?: return null
        fun deg(t: Double) = "${(if (s.fahrenheit) t * 1.8 + 32 else t).roundToInt()}°"
        return when (one) {
            Detail.FEELS -> r.feels?.let { "Feels " + deg(it) }
            Detail.HUMIDITY -> r.humidity?.let { "Humidity ${it.roundToInt()}%" }
            Detail.WIND -> if (s.fahrenheit) "Wind ${(r.wind / 1.609).roundToInt()} mph" else "Wind ${r.wind.roundToInt()} km/h"
            Detail.RAIN -> r.rain?.let { "Rain ${it.roundToInt()}%" }
            Detail.RANGE -> if (r.high == null || r.low == null) null else deg(r.high) + " / " + deg(r.low)
            Detail.VPD -> r.vpd?.let { String.format(java.util.Locale.getDefault(), "VPD %.2f kPa", it) }
        }
    }

    private fun inkOver(p: Panel): Int? = when {
        s.ink != 0 -> s.ink
        s.cardOpacity < 35 -> Color.WHITE
        else -> null
    }

    private fun degrees(r: Reading) = if (s.fahrenheit) "${(r.celsius * 1.8 + 32).roundToInt()}°F" else "${r.celsius.roundToInt()}°C"

    private fun ahead(): String {
        fun off(z: String) = (if (z.isEmpty()) ZoneId.systemDefault() else ZoneId.of(z)).rules.getOffset(Instant.ofEpochMilli(now)).totalSeconds
        val hours = (off(s.zone2) - off(s.zone1)) / 3600.0
        val n = if (hours % 1.0 == 0.0) hours.toInt().toString() else hours.toString()
        return (if (hours >= 0) "+" else "") + n + " h"
    }

    // --- Tools

    private fun width(t: String, weight: Int, size: Float) = pen.width(t, weight, size)
    private fun fit(t: String, weight: Int, size: Float, room: Float) = pen.fit(t, weight, size, room)
    private fun tall(weight: Int, size: Float) = pen.tall(weight, size)
    private fun descent(weight: Int, size: Float) = pen.descent(weight, size)

    companion object {
        private const val DOT = " · "
        /** Free room above and below the digits, in dp. */
        private const val EDGE = 3f
        /** The height of the day bar with its room. */
        private const val LANE = 18f
        private const val LANE_LOW = 6f

        private fun sideBySide(w: Float, h: Float) = w >= 250 && h < 280
        private fun uneven(s: Style) = s.layout == ClockLayout.BIG || s.layout == ClockLayout.STACK

        /** The layout with the right panels. An update of the time alone must name the same one. */
        fun root(s: Style, w: Float, h: Float): Int = when {
            s.layout == ClockLayout.SOLO -> R.layout.sky_root_one
            sideBySide(w, h) -> if (uneven(s)) R.layout.sky_root_row_big else R.layout.sky_root_row
            else -> if (uneven(s)) R.layout.sky_root_column_big else R.layout.sky_root_column
        }
    }
}
