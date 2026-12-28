package com.baldeep.pixelwidgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.text.format.DateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Measures and draws a style's text, in dp. The Home screen never loads an app's fonts for a TextClock,
 * so the time is drawn here, anew each minute (see [Ticker]).
 */
class Pen(private val ctx: Context, private val s: Style) {
    private class Face(val paint: Paint, val digitTop: Float, val digitBottom: Float)

    private val density = ctx.resources.displayMetrics.density
    private val faces = List(3) { w ->
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = ctx.resources.getFont(s.font.fonts[w])
            fontFeatureSettings = "tnum"
            textSize = 100f
        }
        val box = Rect().also { p.getTextBounds("0123456789", 0, 10, it) }
        Face(p, box.top / 100f, box.bottom / 100f)
    }

    val is24 = when (s.hours) { 12 -> false; 24 -> true; else -> DateFormat.is24HourFormat(ctx) }
    /** The widest time, to size the digits by, so that they keep one size all day. */
    val widest = if (is24) "00:00" else "10:00"

    fun width(t: String, weight: Int, size: Float) = faces[weight].paint.measureText(t) * size / 100f
    fun tall(weight: Int, size: Float) = faces[weight].paint.fontMetrics.let { (it.descent - it.ascent) * size / 100f }
    fun descent(weight: Int, size: Float) = faces[weight].paint.fontMetrics.descent * size / 100f
    fun fit(t: String, weight: Int, size: Float, room: Float) = min(size, max(8f, size * room * 0.98f / max(1f, width(t, weight, size))))

    fun digitHeight(size: Float) = faces[s.weight].let { (it.digitBottom - it.digitTop) * size }

    /** The largest digits for a room, times the person's text size. */
    fun digitSize(sample: String, w: Float, h: Float) =
        min(w * 0.98f / width(sample, s.weight, 1f), h / digitHeight(1f)).coerceAtLeast(8f) * s.scale / 100f

    fun text(c: Canvas, t: String, x: Float, base: Float, size: Float, color: Int, weight: Int) {
        c.drawText(t, x, base, Paint(faces[weight].paint).apply {
            textSize = size
            this.color = color
            if (s.shadow) setShadowLayer(3f, 0f, 0.8f, 0x80000000.toInt())
        })
    }

    /** Digits with their upper edge at [top]. */
    fun digits(c: Canvas, t: String, x: Float, top: Float, size: Float, color: Int) =
        text(c, t, x, top - faces[s.weight].digitTop * size, size, color, s.weight)

    fun bitmap(w: Float, h: Float, sharp: Float = 1f): Bitmap =
        Bitmap.createBitmap(max(1, (w * density * sharp).roundToInt()), max(1, (h * density * sharp).roundToInt()), Bitmap.Config.ARGB_8888)

    fun canvas(b: Bitmap, sharp: Float = 1f): Canvas {
        val c = Canvas(b)
        c.scale(density * sharp, density * sharp)
        return c
    }

    companion object {
        fun local(zone: String, now: Long): ZonedDateTime =
            Instant.ofEpochMilli(now).atZone(if (zone.isEmpty()) ZoneId.systemDefault() else ZoneId.of(zone))

        fun format(pattern: String, at: ZonedDateTime): String = DateTimeFormatter.ofPattern(pattern, Locale.getDefault()).format(at)
    }
}
