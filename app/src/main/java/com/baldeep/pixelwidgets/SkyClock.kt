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
        panels.forEachIndexed { i, p -> panel(p, i, c) }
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

    private fun panel(p: Panel, index: Int, c: Canvas) {
        val k = p.colors
        val ink = inkOver(p) ?: k.ink
        val soft = inkOver(p)?.let { alpha(it, 0.92f) } ?: k.soft
        val pad = if (min(p.r.width(), p.r.height()) < 110) 12f else 18f
        val padV = if (p.r.height() < 80) 6f else if (p.r.height() < 110) 8f else 16f
        val x = p.r.left + pad
        val iw = p.r.width() - 2 * pad
        val ih = p.r.height() - 2 * padV
        val low = ih < 112
        // Too low for a third line: AM or PM joins the name
        val flat = ih < 58
        val zone = p.city.zone

        val at = Pen.local(zone, now)
        fun text(t: String, x: Float, base: Float, size: Float, color: Int, weight: Int) = pen.text(c, t, x, base, size, color, weight)

        // The row on top: the name, with the temperature and a small picture at the right end
        val nameSize = (ih * 0.18f).coerceIn(12f, 17f)
        val temp = p.sky.reading?.takeIf { s.tempPlace != Place.HIDDEN }?.let(::degrees)
        val top = temp != null && (s.tempPlace == Place.TOP || low)
        val name = if (s.showNames) p.city.name else ""
        // A sky with a sun or moon to see has the large one
        val picture = s.drawing && p.sky.reading != null && !(p.sky.open && s.effects)
        val smallPicture = picture && low
        val iconW = if (smallPicture) nameSize * 1.45f + 5f else 0f
        var topSize = 0f
        // One size for both cities, as far as the longer pair of words allows
        if (top) topSize = panels.filter { it.r.width() == p.r.width() }.minOf { q ->
            val other = q.sky.reading?.let(::degrees) ?: temp!!
            val otherName = if (s.showNames) width(q.city.name, plain, nameSize) else 0f
            min(min(s.tempSize.toFloat(), if (low) nameSize * 1.3f else 56f), max(10f, (iw - min(otherName, iw * 0.6f) - iconW - 8f) / width(other, bold, 1f)))
        }
        val nameFit = if (name.isEmpty()) 0f else fit(name, plain, nameSize, iw - (if (top) width(temp!!, bold, topSize) + 8f else 0f) - iconW)
        val rowH = max(if (name.isEmpty()) 0f else tall(plain, nameSize), if (topSize > 0) topSize * 0.95f else 0f)
        val base = p.r.top + padV + rowH - descent(plain, nameSize)
        if (name.isNotEmpty()) text(name + if (flat && !is24) " · " + Pen.format("a", at) else "", x, base, nameFit, ink, plain)
        if (top) text(temp!!, p.r.right - pad - width(temp, bold, topSize), base, topSize, ink, bold)
        if (smallPicture) SkyArt.picture(c, p.r.right - pad - (if (top) width(temp!!, bold, topSize) + 5f else 0f) - iconW + 5f, base - nameSize * 1.12f, nameSize * 1.45f, p.sky, k, inkOver(p))

        // The line under the time
        val parts = mutableListOf<String>()
        if (!is24 && !flat) parts += Pen.format("a", at)
        if (s.showDate && !flat) parts += Pen.format("EEE d", at)
        // Words and details: for each, this city's own text and the longest of the two cities, so that both break alike
        val peers = panels.filter { it.r.width() == p.r.width() }
        val more = if (flat) emptyList() else (listOf(::weatherWords.takeIf { s.words }).filterNotNull() + s.details.map { d -> { q: Panel -> detail(q, d) } })
            .mapNotNull { of -> peers.mapNotNull(of).maxByOrNull { width(it, plain, 10f) }?.let { of(p) to it } }
        fun wide(all: List<String>, size: Float) = width(all.joinToString(" · "), plain, size)
        val ahead = listOf(ahead()).filter { s.difference && !flat && s.layout != ClockLayout.SOLO }
        val sampleDate = listOfNotNull("PM".takeIf { !is24 && !flat }, "Wed 28".takeIf { s.showDate && !flat })
        // In a low panel, the line under the time takes as many as can still be read
        val fits = if (!low) 0 else more.indices.lastOrNull { n -> wide(sampleDate + more.take(n + 1).map { it.second } + ahead, max(10f, nameSize * 0.76f)) <= iw }?.plus(1) ?: min(1, more.size)
        val shown = parts + more.take(fits).mapNotNull { it.first } + ahead.filter { index == 1 }
        val sample = (sampleDate + more.take(fits).map { it.second } + ahead).joinToString(" · ")
        val dateSize = if (shown.isEmpty()) 0f else fit(sample, plain, nameSize * 0.95f, iw)
        // The full height even for smaller words, so that the time has one size in both cities
        val dateH = if (shown.isEmpty()) 0f else tall(plain, nameSize * 0.95f)

        // What stands at the foot of a high panel
        val lines = mutableListOf<String>()
        val lineSize = nameSize * if (more.size > 1) 0.74f else 0.85f
        val lineH = tall(plain, lineSize)
        // The city's day from midnight to midnight, thinner in a low panel
        val lane = s.dayBar && p.sky.rise != null && !flat
        val laneH = if (!lane) 0f else if (low) LANE_LOW else LANE
        val foot = temp != null && !top
        var tempSize = if (foot) min(s.tempSize.toFloat(), min(ih * (if (more.size > 1) 0.22f else 0.30f), iw * 0.5f / width(temp!!, bold, 1f))) else 0f
        val tempH = if (foot) tempSize * 0.95f + 4f else 0f
        val digitRows = if (p.stacked) 2 else 1
        if (!low && more.isNotEmpty()) {
            val free = ih - rowH - dateH - laneH - tempH - digitRows * (26f + 2 * EDGE)
            val rows = mutableListOf(mutableListOf(more[0]))
            more.drop(1).forEach { one ->
                val home = rows.firstOrNull { row -> wide((row + one).map { it.second }, lineSize) <= iw }
                if (home != null) home += one else rows += mutableListOf(one)
            }
            rows.take(max(1, (free / lineH).toInt())).forEach { row -> lines += row.mapNotNull { it.first }.joinToString(" · ") }
        }
        val linesH = lines.size * lineH + laneH

        // The time takes what is left
        val room = ih - rowH - dateH - linesH - tempH - 2f
        val sampleTime = if (p.stacked) "00" else pen.widest
        val rows = digitRows
        val size = pen.digitSize(sampleTime, iw, room / rows - 2 * EDGE)
        val formats = if (p.stacked) listOf(if (is24) "HH" else "hh", "mm") else listOf(if (is24) "HH:mm" else "h:mm")
        val rowTall = pen.digitHeight(size) + 2 * EDGE
        formats.forEachIndexed { i, fm ->
            pen.digits(c, Pen.format(fm, at), x, p.r.top + padV + rowH + i * rowTall + EDGE, size, ink)
        }
        if (shown.isNotEmpty()) text(shown.joinToString(" · "), x, p.r.top + padV + rowH + rows * rowTall + dateH - descent(plain, dateSize), dateSize, soft, plain)
        val timeH = rows * rowTall
        val headEnd = p.r.top + padV + rowH + timeH + dateH

        var bottom = p.r.bottom - padV
        lines.asReversed().forEach { l ->
            if (l.isNotEmpty()) text(l, x, bottom - descent(plain, lineSize), fit(l, plain, lineSize, iw), soft, plain)
            bottom -= lineH
        }
        if (lane && low) {
            // Close to the edge, so it keeps clear of the round corners
            val up = 8f
            val round = min(s.corner.toFloat(), h / 2)
            val inset = max(pad, if (round <= up) 0f else round - sqrt(round * round - (round - up) * (round - up)) + 4f)
            lane(c, p, p.r.left + inset, p.r.bottom - up, p.r.width() - 2 * inset, 4f, ink)
        } else if (lane) lane(c, p, x, bottom - LANE + 4f, iw, 6f, ink)
        bottom -= laneH
        var tempLeft = p.r.right
        if (foot) {
            val tw = width(temp!!, bold, tempSize)
            val y = if (s.tempPlace == Place.UNDER) headEnd + tempSize * 0.92f else bottom - tempSize * 0.08f
            val tx = if (s.tempPlace == Place.BOTTOM_RIGHT) p.r.right - pad - tw else x
            tempLeft = tx
            text(temp, tx, y, tempSize, ink, bold)
        }
        if (picture && !low) {
            val leftTaken = if (foot && s.tempPlace != Place.BOTTOM_RIGHT) width(temp!!, bold, tempSize) + 12f else 0f
            val rightTaken = if (foot && s.tempPlace == Place.BOTTOM_RIGHT) width(temp!!, bold, tempSize) + 12f else 0f
            val size2 = min(min(bottom - headEnd - 4f, iw - leftTaken - rightTaken), 110f)
            if (size2 >= 26f) SkyArt.picture(c, if (rightTaken > 0) x else p.r.right - pad - size2, bottom - size2, size2, p.sky, k, inkOver(p))
        }
        // The sun or moon takes the largest round place that the words leave
        val timeEnd = x + width(sampleTime, s.weight, size)
        val tempBox = temp?.let { t ->
            if (top) RectF(p.r.right - pad - width(t, bold, topSize) - 3f, p.r.top, p.r.right, base + 3f)
            else RectF(tempLeft - 3f, bottom - tempSize, tempLeft + width(t, bold, tempSize) + 3f, bottom + 3f)
        }
        val under = p.r.top + padV + rowH
        val dateEnd = if (shown.isEmpty()) x else x + width(shown.joinToString(" · "), plain, dateSize)
        val edge = p.r.right - 8f
        val beside = listOf(
            RectF(max(timeEnd, dateEnd) + 8f, under + 2f, edge, if (low) p.r.bottom - (if (lane) 12f else 3f) else headEnd),
            RectF(timeEnd + 8f, under + 2f, edge, under + rows * rowTall),
        )
        // Beside the date and down to the edge, where nothing stands at the foot
        val besideDate = if (low || foot || lines.isNotEmpty()) emptyList() else listOf(RectF(dateEnd + 8f, under + timeH, edge, if (lane) bottom else p.r.bottom - 6f))
        val places = if (low) beside else beside + besideDate + listOf(RectF(if (foot && s.tempPlace != Place.BOTTOM_RIGHT) x + width(temp!!, bold, tempSize) + 10f else x, headEnd + 4f, edge, if (foot && s.tempPlace == Place.BOTTOM_RIGHT) bottom - tempSize - 4f else bottom))
        val most = if (low) 50f else 84f
        val spot = places.maxBy { min(it.width(), it.height()) }
        val d = min(most, min(spot.width(), spot.height()))
        val orb = if (d < 20f || picture) null else RectF(spot.right - d, spot.bottom - d, spot.right, spot.bottom)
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

    private fun weatherWords(p: Panel): String? = p.sky.words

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
