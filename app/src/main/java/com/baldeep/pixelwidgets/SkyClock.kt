package com.baldeep.pixelwidgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.format.DateFormat
import android.util.TypedValue
import android.widget.RemoteViews
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.TimeZone
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The clock in the colors of the sky: a panel for each city, day or night, rain or shine. */
class SkyClock(private val ctx: Context, private val s: Style, private val w: Float, private val h: Float) {
    private val density = ctx.resources.displayMetrics.density
    private val bold = max(s.weight, 1)
    private val plain = min(s.weight, 1)
    private val is24 = when (s.hours) { 12 -> false; 24 -> true; else -> DateFormat.is24HourFormat(ctx) }
    private val now = System.currentTimeMillis()

    private class Panel(val city: City, val sky: Sky, val r: RectF, val stacked: Boolean) { var free: RectF? = null }

    fun build(): RemoteViews {
        val skies = listOf(s.city1, s.city2).map { it to Sky.over(ctx, it, s.weather, now) }
        val sideBySide = w >= 250 && h < 280
        val split = if (s.layout == ClockLayout.BIG || s.layout == ClockLayout.STACK) 0.58f else 0.5f
        val rects = when {
            s.layout == ClockLayout.SOLO -> listOf(RectF(0f, 0f, w, h))
            sideBySide -> listOf(RectF(0f, 0f, w * split, h), RectF(w * split, 0f, w, h))
            else -> listOf(RectF(0f, 0f, w, h * split), RectF(0f, h * split, w, h))
        }
        val panels = rects.mapIndexed { i, r -> Panel(skies[i].first, skies[i].second, r, i == 0 && s.layout == ClockLayout.STACK) }

        val root = RemoteViews(ctx.packageName, if (sideBySide || panels.size == 1) R.layout.sky_root else R.layout.sky_root_tall)
        root.removeAllViews(R.id.row)
        val ground = bitmap(1f)
        val c = canvas(ground, 1f)
        panels.forEachIndexed { i, p ->
            c.drawRect(p.r, Paint().apply { color = alpha(if (i == 0) p.sky.colors.a else p.sky.colors.b, s.cardOpacity / 100f) })
        }
        panels.forEachIndexed { i, p ->
            root.addView(R.id.row, panel(p, i, c, sideBySide || panels.size == 1))
        }
        root.setImageViewBitmap(R.id.bg, ground)

        val seen = if (!s.effects) 0 else if (s.moving) SkyArt.FRAMES else 1
        val holders = listOf(R.id.f0, R.id.f1, R.id.f2, R.id.f3)
        // Half as sharp when large: Android limits how many pixels a widget may hold
        val sharp = if (w * h > 50_000) 0.5f else 0.75f
        holders.forEachIndexed { n, id ->
            // Not moving: the four steps are the same picture
            val b = if (n < seen) bitmap(sharp).also { b ->
                val fc = canvas(b, sharp)
                panels.forEachIndexed { i, p -> SkyArt.drift(fc, p.r, p.free, p.sky, inkOver(p), (now / 1_800_000).toInt() * 7 + i * 131, n) }
            } else null
            frames.add(b ?: frames.firstOrNull() ?: Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888))
            root.setImageViewBitmap(id, frames[n])
        }
        val falling = panels.any { it.sky.sort == Sort.RAIN || it.sky.sort == Sort.STORM }
        root.setInt(R.id.flip, "setFlipInterval", if (seen < 2) 3_600_000 else if (falling) 450 else 1300)
        root.setContentDescription(R.id.bg, panels.joinToString(", ") { p ->
            listOfNotNull(p.city.name, p.sky.reading?.let(::degrees), p.sky.words).joinToString(" ")
        })
        root.setOnClickPendingIntent(android.R.id.background, Tap.intent(ctx, s.tapClock))
        return root
    }

    private val frames = mutableListOf<Bitmap>()

    // --- One panel: words that tick are clocks, the rest is painted

    private fun panel(p: Panel, index: Int, c: Canvas, beside: Boolean): RemoteViews {
        val k = p.sky.colors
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

        val col = RemoteViews(ctx.packageName, if (beside) R.layout.sky_col else R.layout.sky_col_tall)
        col.removeAllViews(R.id.col)
        if (beside && w > 0) col.setViewLayoutWidth(R.id.col, p.r.width(), TypedValue.COMPLEX_UNIT_DIP)
        if (!beside) col.setViewLayoutHeight(R.id.col, p.r.height(), TypedValue.COMPLEX_UNIT_DIP)
        col.setViewPadding(R.id.col, px(pad), px(padV), px(4f), 0)

        // The row on top: the name, with the temperature and a small picture at the right end
        val nameSize = (ih * 0.18f).coerceIn(12f, 17f)
        val temp = p.sky.reading?.takeIf { s.tempPlace != Place.HIDDEN }?.let(::degrees)
        val top = temp != null && (s.tempPlace == Place.TOP || low)
        val name = if (s.showNames) p.city.name else ""
        val nameW = if (name.isEmpty()) 0f else width(name, plain, nameSize)
        val smallPicture = s.drawing && p.sky.reading != null && low
        val iconW = if (smallPicture) nameSize * 1.45f + 5f else 0f
        var topSize = 0f
        if (top) topSize = min(min(s.tempSize.toFloat(), if (low) nameSize * 1.3f else 56f), max(10f, (iw - min(nameW, iw * 0.6f) - iconW - 8f) / width(temp!!, bold, 1f)))
        val nameFit = if (name.isEmpty()) 0f else fit(name, plain, nameSize, iw - (if (top) width(temp!!, bold, topSize) + 8f else 0f) - iconW)
        val rowH = max(if (name.isEmpty()) 0f else tall(plain, nameSize), if (topSize > 0) topSize * 0.95f else 0f)
        if (rowH > 0) col.addView(R.id.col, piece("'" + name.replace("'", "''") + "'" + if (flat && !is24) " a" else "", zone, max(nameFit, 1f), ink, plain).also {
            it.setViewPadding(R.id.tc, 0, px(rowH - tall(plain, max(nameFit, 1f))), 0, 0)
        })
        val base = p.r.top + padV + rowH - descent(plain, nameSize)
        if (top) text(c, temp!!, p.r.right - pad - width(temp, bold, topSize), base, topSize, ink, bold)
        if (smallPicture) SkyArt.picture(c, p.r.right - pad - (if (top) width(temp!!, bold, topSize) + 5f else 0f) - iconW + 5f, base - nameSize * 1.12f, nameSize * 1.45f, p.sky, inkOver(p))

        // The line under the time
        val parts = mutableListOf<String>()
        if (!is24 && !flat) parts += "a"
        if (s.showDate && !flat) parts += "EEE d"
        val quoted = mutableListOf<String>()
        if (s.words && !flat) p.sky.words?.let { quoted += it }
        if (s.difference && !flat && index == 1) quoted += ahead()
        val oneLine = low || quoted.isEmpty()
        val shown = parts + if (oneLine) quoted.map { "'$it'" } else emptyList()
        val sample = (listOfNotNull("PM".takeIf { "a" in parts }, "Wed 28".takeIf { "EEE d" in parts }) + if (oneLine) quoted else emptyList()).joinToString(" · ")
        val dateSize = if (shown.isEmpty()) 0f else fit(sample, plain, nameSize * 0.95f, iw)
        val dateH = if (shown.isEmpty()) 0f else tall(plain, dateSize)

        // What stands at the foot of a high panel
        val lines = mutableListOf<String>()
        if (!low && !oneLine) lines += quoted.joinToString(" · ")
        if (!low && s.sunTimes && p.sky.rise != null) lines += "Sunrise " + clockTime(p.sky.rise, zone) + " · Sunset " + clockTime(p.sky.set!!, zone)
        val lineH = tall(plain, nameSize * 0.85f)
        val linesH = lines.size * lineH
        val foot = temp != null && !top
        var tempSize = if (foot) min(s.tempSize.toFloat(), min(ih * 0.30f, iw * 0.5f / width(temp!!, bold, 1f))) else 0f
        val tempH = if (foot) tempSize * 0.95f + 4f else 0f

        // The time takes what is left
        val f = ClockViews.face(ctx, s, s.weight)
        val room = ih - rowH - dateH - linesH - tempH - 2f
        val digits = if (is24) "00:00" else "10:00"
        val rows = if (p.stacked) 2 else 1
        val byWidth = iw * 0.98f / f.paint.measureText(if (p.stacked) "00" else digits) * 100f
        val size = min(byWidth, (room / rows - 2 * EDGE) / f.digit).coerceAtLeast(10f) * s.scale / 100f
        val formats = if (p.stacked) listOf(if (is24) "HH" else "hh", "mm") else listOf(if (is24) "HH:mm" else "h:mm")
        formats.forEach { fm ->
            col.addView(R.id.col, piece(fm, zone, size, ink, s.weight).also {
                it.setViewPadding(R.id.tc, 0, px(EDGE - f.above * size), 0, px(EDGE - f.below * size))
            })
        }
        if (shown.isNotEmpty()) col.addView(R.id.col, piece(shown.joinToString(" '·' "), zone, dateSize, soft, plain))
        val timeH = rows * (f.digit * size + 2 * EDGE)
        val headEnd = p.r.top + padV + rowH + timeH + dateH

        var bottom = p.r.bottom - padV
        lines.asReversed().forEach { l ->
            text(c, l, x, bottom - descent(plain, nameSize * 0.85f), fit(l, plain, nameSize * 0.85f, iw), soft, plain)
            bottom -= lineH
        }
        var tempLeft = p.r.right
        if (foot) {
            val tw = width(temp!!, bold, tempSize)
            val y = if (s.tempPlace == Place.UNDER) headEnd + tempSize * 0.92f else bottom - tempSize * 0.08f
            val tx = if (s.tempPlace == Place.BOTTOM_RIGHT) p.r.right - pad - tw else x
            tempLeft = tx
            text(c, temp, tx, y, tempSize, ink, bold)
        }
        if (s.drawing && !low && p.sky.reading != null) {
            val leftTaken = if (foot && s.tempPlace != Place.BOTTOM_RIGHT) width(temp!!, bold, tempSize) + 12f else 0f
            val rightTaken = if (foot && s.tempPlace == Place.BOTTOM_RIGHT) width(temp!!, bold, tempSize) + 12f else 0f
            val size2 = min(min(bottom - headEnd - 4f, iw - leftTaken - rightTaken), 110f)
            if (size2 >= 26f) SkyArt.picture(c, if (rightTaken > 0) x else p.r.right - pad - size2, bottom - size2, size2, p.sky, inkOver(p))
        }
        // Bright stars and drops keep to the strip beside the time
        val timeW = f.paint.measureText(if (p.stacked) "00" else digits) * size / 100f
        p.free = RectF(x + timeW + 6f, p.r.top + padV + rowH + 4f, p.r.right - 6f, p.r.top + padV + rowH + timeH).takeIf { it.width() > 14 && it.height() > 14 }
        return col
    }

    private fun inkOver(p: Panel): Int? = when {
        s.ink != 0 -> s.ink
        s.cardOpacity < 35 -> Color.WHITE
        else -> null
    }

    private fun degrees(r: Reading) = if (s.fahrenheit) "${(r.celsius * 1.8 + 32).roundToInt()}°F" else "${r.celsius.roundToInt()}°C"

    private fun clockTime(at: Long, zone: String): String =
        (DateFormat.getTimeFormat(ctx).clone() as java.text.DateFormat).apply { if (zone.isNotEmpty()) timeZone = TimeZone.getTimeZone(zone) }.format(Date(at))

    private fun ahead(): String {
        fun off(z: String) = (if (z.isEmpty()) ZoneId.systemDefault() else ZoneId.of(z)).rules.getOffset(Instant.ofEpochMilli(now)).totalSeconds
        val hours = (off(s.zone2) - off(s.zone1)) / 3600.0
        val n = if (hours % 1.0 == 0.0) hours.toInt().toString() else hours.toString()
        return (if (hours >= 0) "+" else "") + n + " h"
    }

    // --- Tools

    private fun px(dp: Float) = (dp * density).roundToInt()

    private fun bitmap(sharp: Float) =
        Bitmap.createBitmap(max(1, (w * density * sharp).roundToInt()), max(1, (h * density * sharp).roundToInt()), Bitmap.Config.ARGB_8888)

    private fun canvas(b: Bitmap, sharp: Float) = Canvas(b).apply {
        // Not plain "density": a Canvas has one of its own
        val k = this@SkyClock.density * sharp
        scale(k, k)
        val q = min(s.corner.toFloat(), h / 2)
        clipPath(Path().apply { addRoundRect(RectF(0f, 0f, w, h), q, q, Path.Direction.CW) })
    }

    private fun piece(format: String, zone: String, size: Float, color: Int, weight: Int) =
        RemoteViews(ctx.packageName, (if (s.shadow) s.font.shadowLayouts else s.font.layouts)[weight]).apply {
            setCharSequence(R.id.tc, "setFormat12Hour", format)
            setCharSequence(R.id.tc, "setFormat24Hour", format)
            if (zone.isNotEmpty()) setString(R.id.tc, "setTimeZone", zone)
            setTextViewTextSize(R.id.tc, TypedValue.COMPLEX_UNIT_DIP, size)
            setTextColor(R.id.tc, color)
        }

    private val paints = List(3) { ClockViews.face(ctx, s, it).paint }
    private fun width(t: String, weight: Int, size: Float) = paints[weight].measureText(t) * size / 100f
    private fun fit(t: String, weight: Int, size: Float, room: Float) = min(size, max(8f, size * room * 0.98f / max(1f, width(t, weight, size))))
    private fun tall(weight: Int, size: Float) = paints[weight].fontMetrics.let { (it.descent - it.ascent) * size / 100f }
    private fun descent(weight: Int, size: Float) = paints[weight].fontMetrics.descent * size / 100f

    private fun text(c: Canvas, t: String, x: Float, base: Float, size: Float, color: Int, weight: Int) {
        c.drawText(t, x, base, Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = paints[weight].typeface
            fontFeatureSettings = "tnum"
            textSize = size
            this.color = color
            if (s.shadow) setShadowLayer(3f, 0f, 0.8f, 0x80000000.toInt())
        })
    }

    private companion object { const val EDGE = ClockViews.EDGE }
}
