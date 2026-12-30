package com.baldeep.pixelwidgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** The battery widget's colors. [pop] is what stands for the charge, [fill] the same as a ground that [ink] can be read on. */
class BatteryPalette(val card: Int, val ink: Int, val soft: Int, val pop: Int, val dim: Int, val track: Int, val fill: Int)

fun batteryPalette(ctx: Context, s: Style, low: Boolean = false): BatteryPalette {
    val base = cardColor(ctx, s)
    val clear = s.cardOpacity < 35
    val light = !clear && isLight(base)
    val auto = {
        val hsv = FloatArray(3).also { Color.colorToHSV(base, it) }
        when {
            clear -> Color.WHITE
            hsv[1] < 0.08f -> if (light) 0xFF10262E.toInt() else 0xFFF4EEDB.toInt()
            light -> Color.HSVToColor(floatArrayOf(hsv[0], min(1f, hsv[1] * 1.6f + 0.2f), 0.26f))
            else -> Color.HSVToColor(floatArrayOf(hsv[0], min(hsv[1], 0.5f), 0.85f))
        }
    }
    val own = when {
        s.accent == FROM_WALLPAPER || s.accent == AUTO && s.scheme == Scheme.WALLPAPER && !clear ->
            ctx.getColor(if (light) android.R.color.system_accent1_600 else android.R.color.system_accent1_200)
        s.accent == AUTO -> auto()
        else -> s.accent
    }
    val pop = if (low) (if (light) 0xFFB3260A.toInt() else 0xFFFF8A66.toInt()) else own
    val ink = if (s.ink != 0) s.ink else if (clear) Color.WHITE else mix(own, if (light) Color.BLACK else Color.WHITE, 0.55f)
    return BatteryPalette(
        card = alpha(base, s.cardOpacity / 100f), ink = ink, soft = alpha(ink, 0.74f), pop = pop, dim = alpha(pop, 0.36f), track = alpha(own, 0.17f),
        fill = if (clear) alpha(pop, 0.32f)
        else if (light) (if (s.accent == AUTO && !low) mix(base, Color.WHITE, 0.55f) else toward(pop, Color.WHITE) { it > 0.5f })
        // The same hue, deep enough for light text
        else FloatArray(3).also { Color.colorToHSV(pop, it) }.let { Color.HSVToColor(floatArrayOf(it[0], min(1f, it[1] * 1.35f), it[2] * if (low) 0.62f else 0.48f)) },
    )
}

/**
 * Where the sun or the moon stands. [part] is how far it has come from its rise to its set, and [height] how high the
 * sun is: 1 at noon, 0 at sunrise and sunset, -1 in the middle of the night. [lit]: the bright share of tonight's moon.
 */
class SkyNow(val day: Boolean, val part: Float, val lit: Float, val waxing: Boolean) {
    val height = sin(PI * part).toFloat() * if (day) 1 else -1
}

/** The moon is taken to be up from sunset to sunrise, which it truly is only when it is full. Its shape is the real one. */
fun skyAt(ctx: Context, city: City, now: Long): SkyNow {
    fun sun(t: Long): Pair<Long, Long> {
        val sky = Sky.over(ctx, city, false, t)
        if (sky.rise != null && sky.set != null) return sky.rise to sky.set
        // No place is known, or the sun does not rise there
        val day = Instant.ofEpochMilli(t).atZone(if (city.zone.isEmpty()) ZoneId.systemDefault() else ZoneId.of(city.zone)).toLocalDate()
        val zone = if (city.zone.isEmpty()) ZoneId.systemDefault() else ZoneId.of(city.zone)
        return day.atTime(6, 0).atZone(zone).toInstant().toEpochMilli() to day.atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
    }
    val whole = 86_400_000L
    val (rise, set) = sun(now)
    val day = now in rise until set
    val (from, to) = if (day) rise to set else if (now < rise) sun(now - whole).second to rise else set to sun(now + whole).first
    // From the new moon of 6 January 2000, 18:14 UTC
    val age = ((now - 947_182_440_000L) / 86_400_000.0 / 29.530588853).let { it - floor(it) }
    return SkyNow(day, ((now - from).toFloat() / (to - from)).coerceIn(0f, 1f), ((1 - cos(2 * PI * age)) / 2).toFloat(), age < 0.5)
}

/** Draws the battery widget at any size. All sizes are in dp. */
class BatteryRenderer(private val ctx: Context, private val s: Style, private val p: Power) {
    private val low = p.level <= s.lowLevel && !p.plugged
    private val pal = batteryPalette(ctx, s, low)
    private val pen = Pen(ctx, s)
    private val big = s.weight
    private val body = min(s.weight, 1)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val zone = ZoneId.systemDefault()
    private val part = p.level / 100f
    private lateinit var c: Canvas
    private var w = 0f
    private var h = 0f
    /** How large things are, against the sizes that the looks were drawn in. */
    private var u = 1f
    /** A column as narrow as one or two icons. */
    private var slim = false

    // --- What it says

    private fun at(t: Long): ZonedDateTime = Instant.ofEpochMilli(t).atZone(zone)
    private fun clock(t: Long) = Pen.format(if (pen.is24) "H:mm" else "h:mm a", at(t))
    private fun days(t: Long) = ChronoUnit.DAYS.between(at(p.now).toLocalDate(), at(t).toLocalDate())
    /** With the day of the week, if it is not today. */
    private fun moment(t: Long) = if (days(t) == 0L) clock(t) else Pen.format("EEE", at(t)) + " " + clock(t)

    private val percent = "${p.level}%"
    /** The moment alone, or the best there is in its place. */
    private val short = (p.empty ?: p.full)?.let { moment(it) } ?: state()

    private fun state() = when {
        p.isFull -> "Full"
        p.charging -> "Charging"
        p.plugged -> "Plugged in"
        else -> "No estimate yet"
    }

    val whenWords: String = when {
        p.isFull -> "Fully charged"
        p.empty != null -> "Until ${moment(p.empty)}"
        p.full != null -> "Full at ${moment(p.full)}"
        else -> state()
    }

    /** How long it lasts: to five minutes, as the last digit would change all the time. */
    private val lasts: String? = p.left()?.let {
        val m = (it / 60_000).let { m -> if (m > 60) m / 5 * 5 else m }
        if (m >= 60) "${m / 60} h" + (if (m % 60 > 0) " ${m % 60} min" else "") else "$m min"
    }

    private val hours: String? = p.left()?.let { val n = (it / 3_600_000f).roundToInt(); if (it < 5_400_000) lasts else "$n hours" }

    /** [whenWords], or only the moment where a line is short. */
    private val brief get() = if (slim) short else whenWords

    // --- Drawing

    fun draw(w: Float, h: Float): Bitmap {
        this.w = w
        this.h = h
        val out = pen.bitmap(w, h)
        c = pen.canvas(out)
        val tall = h >= w * 0.72f
        slim = tall && w < 130f
        u = when {
            slim -> (w / 120f).coerceIn(0.4f, 1f)
            tall -> (min(w, h * 0.95f) / 170f).coerceIn(0.4f, 1.7f)
            else -> min(h / 95f, if (w < 250f) w / 250f else max(0.74f, w / if (s.batteryLook == BatteryLook.BLOCK) 350f else 300f)).coerceIn(0.4f, 1.7f)
        }
        if (s.batteryLook != BatteryLook.SUN) {
            fill.color = pal.card
            c.drawPath(shape(), fill)
        }
        when (s.batteryLook) {
            BatteryLook.SUN -> sun(tall)
            BatteryLook.HOURS -> hoursLeft(tall)
            BatteryLook.BLOCK -> block(tall)
            BatteryLook.WAVE -> wave(tall)
            BatteryLook.MOON -> moon(tall)
            BatteryLook.LINE -> falling(tall)
            BatteryLook.WORDS -> words(tall)
            BatteryLook.DOTS -> dots(tall)
            BatteryLook.DIAL -> dial(tall)
        }
        return out
    }

    private fun shape() = min(s.corner.toFloat(), min(w, h) / 2).let { q -> Path().apply { addRoundRect(0f, 0f, w, h, q, q, Path.Direction.CW) } }

    private enum class Side { LEFT, MIDDLE, RIGHT }

    /** Text that shrinks to fit [room]. Returns its width. */
    private fun say(t: String, x: Float, base: Float, size: Float, color: Int, room: Float, bold: Boolean = false, side: Side = Side.LEFT): Float {
        val weight = if (bold) big else body
        val z = pen.fit(t, weight, size * s.scale / 100f, room)
        val wide = pen.width(t, weight, z)
        pen.text(c, t, when (side) { Side.LEFT -> x; Side.MIDDLE -> x - wide / 2; Side.RIGHT -> x - wide }, base, z, color, weight)
        return wide
    }

    /** The percent, with a bolt while the phone is on a charger. */
    private fun level(x: Float, base: Float, size: Float, color: Int, room: Float, side: Side = Side.LEFT) {
        val z = size * s.scale / 100f
        val bolt = if (p.plugged) z * 0.5f else 0f
        val wide = min(pen.width(percent, big, z), room - bolt)
        val left = when (side) { Side.LEFT -> x; Side.MIDDLE -> x - (wide + bolt) / 2; Side.RIGHT -> x - wide - bolt }
        val used = say(percent, left, base, size, color, room - bolt, bold = true)
        if (bolt > 0) bolt(left + used + z * 0.14f, base - z * 0.72f, z * 0.72f, color)
    }

    private fun bolt(x: Float, y: Float, tall: Float, color: Int) {
        val k = tall / 19f
        fill.color = color
        c.drawPath(Path().apply {
            moveTo(x + 7 * k, y); lineTo(x, y + 11 * k); lineTo(x + 5 * k, y + 11 * k); lineTo(x + 4 * k, y + 19 * k)
            lineTo(x + 12 * k, y + 8 * k); lineTo(x + 7 * k, y + 8 * k); close()
        }, fill)
    }

    // --- The looks

    /**
     * The sky as it is now: the sun goes from the left to the right between sunrise and sunset, and the moon between
     * sunset and sunrise. The near hill is colored as far as the battery is full.
     */
    private fun sun(tall: Boolean) {
        val sky = skyAt(ctx, s.city1, p.sky ?: p.now)
        val e = sky.height
        val top = blend(e, -1f to 0xFF090D24, -0.25f to 0xFF141A44, 0f to 0xFF4B3A78, 0.25f to 0xFF2F6F9F, 0.6f to 0xFF1F7FC4)
        val foot = blend(e, -1f to 0xFF1A1F42, -0.25f to 0xFF33305F, 0f to 0xFFE8744C, 0.25f to 0xFFF2B98A, 0.6f to 0xFF8FCBE6)
        c.save()
        c.clipPath(shape())
        c.drawRect(0f, 0f, w, h, Paint().apply { shader = LinearGradient(0f, 0f, 0f, h, top, foot, Shader.TileMode.CLAMP); alpha = s.cardOpacity * 255 / 100 })
        if (e < 0.05f) for (k in 0 until 26) {
            fill.color = alpha(Color.WHITE, ((0.05f - e) * 3).coerceAtMost(0.9f))
            c.drawCircle(w * ((k * 0.7549f + 0.13f) % 1f), h * 0.7f * ((k * 0.5698f + 0.31f) % 1f), if (k % 3 > 0) 0.8f else 1.3f, fill)
        }
        val r = (if (tall) 22f else 18f) * u
        // On a high widget the hills stay low
        val land = min(h, w * 0.7f)
        fun ground(v: Float) = h - land * (1 - v)
        val low0 = ground(0.86f) + r
        val high = if (tall) max(92f * u + r, h * 0.42f).coerceAtMost(low0 - r) else r + 9f * u
        val x = w * (0.07f + 0.86f * sky.part)
        val y = low0 - (low0 - high) * sin(PI * sky.part).toFloat()
        val glow = if (sky.day) blend(e, 0f to 0xFFFF7A3C, 0.3f to 0xFFFFD04A, 1f to 0xFFFFE267) else 0xFFF6EFCF.toInt()
        val far = r * if (sky.day) 2.8f else 2f
        c.drawCircle(x, y, far, Paint().apply { shader = RadialGradient(x, y, far, alpha(glow, if (sky.day) 0.72f else 0.35f), alpha(glow, 0f), Shader.TileMode.CLAMP) })
        if (sky.day) {
            fill.color = glow
            c.drawCircle(x, y, r, fill)
        } else phase(x, y, r, max(0.1f, sky.lit), glow, mix(top, Color.WHITE, 0.14f), sky.waxing)
        fun hill(color: Int, a: Float, b: Float, d: Float, e: Float, f: Float, g: Float) {
            fill.color = color
            c.drawPath(Path().apply {
                moveTo(0f, ground(a)); cubicTo(w * 0.2f, ground(b), w * 0.35f, ground(d), w * 0.55f, ground(e)); cubicTo(w * 0.75f, ground(2 * e - d), w * 0.85f, ground(f), w, ground(g))
                lineTo(w, h); lineTo(0f, h); close()
            }, fill)
        }
        hill(blend(e, -0.3f to 0xFF141B33, 0f to 0xFF4A3350, 0.35f to 0xFF3F7550), 0.86f, 0.74f, 0.92f, 0.84f, 0.72f, 0.82f)
        val lit = if (low) 0xFFFF6B4A.toInt() else blend(e, -0.3f to 0xFF3E8A6C, 0f to 0xFF6FA35A, 0.35f to 0xFF7CC466)
        fun near(color: Int) = hill(color, 0.93f, 0.85f, 0.97f, 0.91f, 0.87f, 0.91f)
        near(blend(e, -0.3f to 0xFF0A0F1E, 0f to 0xFF2A2036, 0.35f to 0xFF24523A))
        c.clipRect(0f, 0f, w * part, h)
        near(lit)
        c.restore()
        val ink = if (s.ink != 0) s.ink else Color.WHITE
        val pad = 19f * u
        if (tall) {
            level(pad, 46f * u, 35f * u, ink, w - 2 * pad)
            say(brief, pad, 68f * u, 15.5f * u, ink, w - 2 * pad, bold = true)
            return
        }
        // The words stand on the side that the sun or the moon is not on
        val right = sky.part < 0.5f
        val room = (if (right) w - x else x) - r - pad - 5f * u
        val side = if (right) Side.RIGHT else Side.LEFT
        val from = if (right) w - pad else pad
        val base = h / 2 - 3f * u
        level(from, base, 34f * u, ink, room, side)
        say(whenWords, from, base + 21f * u, 15.5f * u, ink, room, bold = true, side = side)
    }

    /** The color at [v] between those at the stops around it. */
    private fun blend(v: Float, vararg stops: Pair<Float, Long>): Int {
        val i = stops.indexOfFirst { v <= it.first }.let { if (it < 0) stops.lastIndex else max(1, it) }
        val (a, b) = stops[i - 1] to stops[i]
        return mix(a.second.toInt(), b.second.toInt(), ((v - a.first) / (b.first - a.first)).coerceIn(0f, 1f))
    }

    /** A moon of which the share [lit] is bright, on its right side or on its left. */
    private fun phase(x: Float, y: Float, r: Float, lit: Float, bright: Int, dark: Int, right: Boolean = true) {
        c.save()
        if (!right) c.scale(-1f, 1f, x, y)
        fill.color = dark
        c.drawCircle(x, y, r, fill)
        // The lit half, and on its inner side half an ellipse that adds to it or takes from it
        val waist = abs(1 - 2 * lit) * r
        fill.color = bright
        c.drawPath(Path().apply {
            arcTo(RectF(x - r, y - r, x + r, y + r), -90f, 180f, true)
            arcTo(RectF(x - waist, y - r, x + waist, y + r), 90f, if (lit > 0.5f) 180f else -180f, false)
            close()
        }, fill)
        fill.color = 0x1A000000
        for ((a, b, q) in craters) c.drawCircle(x + a * r, y + b * r, q * r, fill)
        c.restore()
    }

    private fun hoursLeft(tall: Boolean) {
        val pad = 18f * u
        val left = (p.left() ?: 0L) / 3_600_000f
        val title = if (p.empty != null) "$hours left" else state()
        val right = if (p.full != null) whenWords else if (p.empty != null) short else percent
        val y0 = 29f * u
        if (tall) {
            say(if (slim && p.empty != null) lasts!! else title, pad, y0 + 3 * u, 20f * u, pal.ink, w - 2 * pad, bold = true)
            say(if (slim || right == percent) (if (p.empty != null) short else right) else "$right · $percent", pad, y0 + 22f * u, 13f * u, pal.soft, w - 2 * pad)
        } else {
            val used = say(title, pad, y0, 17f * u, pal.ink, (w - 2 * pad) * 0.55f, bold = true)
            say(right, w - pad, y0, 14.5f * u, pal.soft, w - 2 * pad - used - 10f * u, side = Side.RIGHT)
        }
        val small = max(9f, 11f * u)
        val foot = h - max(9f * u, small * 0.7f)
        val top = y0 + (if (tall) 34f else 11f) * u
        val bottom = foot - small * 0.75f - 6f * u
        // On a charger there are no hours to count, so the bars show the charge
        val counting = p.empty != null
        val n = if (counting) (ceil(max(24f, left) / 12) * 12).toInt().coerceAtMost(48) else 24
        val each = (w - 2 * pad) / n
        val start = at(p.now)
        val now = start.hour + start.minute / 60f
        fun color(i: Int) = if (!counting || low || (now + i) % 24 >= 7 && (now + i) % 24 < 19) pal.pop else pal.dim
        if (slim) {
            // Lying bars, now at the foot, so that the pile sinks as the hours pass
            val from = y0 + 32f * u
            val high = (h - pad - from) / n
            for (i in 0 until n) {
                val share = ((if (counting) left else part * n) - i).coerceIn(0f, 1f)
                val y = h - pad - (i + 0.5f) * high
                fill.color = if (share <= 0.02f) alpha(pal.soft, 0.5f) else color(i)
                val thick = high * 0.36f
                if (share <= 0.02f) c.drawCircle(w / 2, y, min(1.4f, thick), fill)
                else c.drawRoundRect(pad, y - thick, pad + max(2 * thick, (w - 2 * pad) * share), y + thick, thick, thick, fill)
            }
            return
        }
        for (i in 0 until n) {
            val share = ((if (counting) left else part * n) - i).coerceIn(0f, 1f)
            val x = pad + i * each
            if (share <= 0.02f) {
                fill.color = alpha(pal.soft, 0.5f)
                c.drawCircle(x + each / 2, (top + bottom) / 2, min(1.8f * u, each * 0.2f), fill)
                continue
            }
            fill.color = color(i)
            val bar = each * 0.76f
            val tallest = max(bar, (bottom - top) * share)
            c.drawRoundRect(x + (each - bar) / 2, bottom - tallest, x + (each + bar) / 2, bottom, bar / 2, bar / 2, fill)
        }
        if (!counting) return
        var free = pad + say("Now", pad, foot, small, pal.soft, w)
        for (k in 1..n) {
            val clock = (now.toInt() + k)
            if (clock % 6 != 0) continue
            val t = if (pen.is24) "${clock % 24}:00" else "${(clock + 11) % 12 + 1} ${if (clock % 24 < 12) "AM" else "PM"}"
            val wide = pen.width(t, body, small * s.scale / 100f)
            val x = pad + (clock - now) * each
            if (x - wide / 2 < free + 4f || x + wide / 2 > w - pad + 4f) continue
            say(t, x, foot, small, pal.soft, w, side = Side.MIDDLE)
            free = x + wide / 2
        }
    }

    private fun block(tall: Boolean) {
        val edge = 8f * min(u, 1f)
        val r = RectF(edge, edge, w - edge, h - edge)
        val q = min(max(s.corner - edge, 0f), min(r.width(), r.height()) / 2)
        c.save()
        c.clipPath(Path().apply { addRoundRect(r, q, q, Path.Direction.CW) })
        c.drawColor(pal.track)
        fill.color = pal.fill
        // The charge ends in a soft wave
        val along = if (tall) r.width() else r.height()
        val each = along / max(2, (along / (24f * u)).roundToInt() / 2 * 2)
        val swing = 9f * u * min(1f, 6 * min(part, 1 - part))
        c.drawPath(Path().apply {
            if (tall) {
                val y = r.bottom - r.height() * part
                moveTo(r.left, r.bottom); lineTo(r.left, y)
                for (k in 0 until (along / each).roundToInt()) rQuadTo(each / 2, if (k % 2 == 0) -swing else swing, each, 0f)
                lineTo(r.right, r.bottom)
            } else {
                val x = r.left + r.width() * part
                moveTo(r.left, r.top); lineTo(x, r.top)
                for (k in 0 until (along / each).roundToInt()) rQuadTo(if (k % 2 == 0) swing else -swing, each / 2, 0f, each)
                lineTo(r.left, r.bottom)
            }
            close()
        }, fill)
        c.restore()
        val second = lasts?.let { "$it left" } ?: if (p.full != null) "Charging" else null
        if (tall) {
            val x = r.left + 13f * u
            val room = r.width() - 26f * u
            level(x, r.top + 40f * u, 36f * u, pal.ink, room)
            say(brief, x, r.top + 63f * u, 15f * u, pal.ink, room, bold = true)
            if (!slim) second?.let { say(it, x, r.top + 81f * u, 12.5f * u, pal.ink, room) }
            return
        }
        val inset = 8f * u
        val chip = RectF(r.left + inset, r.top + inset, r.left + inset + 42f * u, r.bottom - inset)
        val cq = min(max(q - inset, 4f), chip.width() / 2)
        fill.color = if (s.cardOpacity < 35) 0x59000000 else cardColor(ctx, s)
        c.drawRoundRect(chip, cq, cq, fill)
        if (p.plugged) bolt(chip.centerX() - 7.5f * u, chip.centerY() - 12f * u, 24f * u, pal.pop) else cell(chip.centerX(), chip.centerY())
        val x = chip.right + 13f * u
        val narrow = w < 250f
        val side = if (narrow) 0f else pen.width("100%", big, 27f * u * s.scale / 100f) + 14f * u
        val room = r.right - 14f * u - x - side
        val mid = r.centerY()
        val under = if (narrow) whenWords else second
        val first = if (narrow) percent else whenWords
        say(first, x, if (under == null) mid + 7f * u else mid - 3f * u, (if (narrow) 25f else 20f) * u, pal.ink, room, bold = true)
        under?.let { say(it, x, mid + 18f * u, 14f * u, pal.ink, room) }
        if (!narrow) say(percent, r.right - 15f * u, mid + 9.5f * u, 27f * u, pal.ink, side, bold = true, side = Side.RIGHT)
    }

    /** A small battery, as full as the real one. */
    private fun cell(x: Float, y: Float) {
        line.color = pal.pop
        line.strokeWidth = 2.4f * u
        line.pathEffect = null
        c.drawRoundRect(x - 8 * u, y - 13 * u, x + 8 * u, y + 17 * u, 4 * u, 4 * u, line)
        fill.color = pal.pop
        c.drawRoundRect(x - 3.5f * u, y - 18 * u, x + 3.5f * u, y - 14.5f * u, u, u, fill)
        c.drawRoundRect(x - 4.6f * u, y + 13.6f * u - 23f * u * part, x + 4.6f * u, y + 13.6f * u, 1.5f * u, 1.5f * u, fill)
    }

    private fun wave(tall: Boolean) {
        val pad = 20f * u
        val room = w - 2 * pad
        val first = lasts ?: whenWords
        val y: Float
        if (tall) {
            val top = max(0f, (h - 170f * u) / 2)
            level(pad, top + 48f * u, 34f * u, pal.ink, room)
            say(if (slim) lasts ?: short else first, pad, top + 76f * u, 19f * u, pal.ink, room, bold = true)
            if (p.empty != null) say(brief, pad, top + 96f * u, 13.5f * u, pal.soft, room)
            y = min(h - 14f * u, top + 134f * u)
        } else {
            val narrow = w < 250f
            val used = say(first, pad, h / 2 - 7f * u, 27f * u, pal.ink, room * if (narrow) 0.68f else 0.56f, bold = true)
            say(if (p.empty != null && !narrow) "$short · $percent" else percent, w - pad, h / 2 - 7f * u, 15f * u, pal.soft, room - used - 10f * u, side = Side.RIGHT)
            y = h / 2 + 21f * u
        }
        val end = pad + room * part
        line.pathEffect = null
        line.strokeWidth = 5f * u
        if (end + 9f * u < w - pad) {
            line.color = pal.track
            c.drawLine(end + 9f * u, y, w - pad, y, line)
        }
        line.color = pal.pop
        c.drawPath(Path().apply {
            moveTo(pad, y)
            var x = pad
            var k = 0
            while (x < end - 0.5f) {
                val step = min(9f * u, end - x)
                rQuadTo(step / 2, (if (k++ % 2 == 0) -11f else 11f) * step / 9f, step, 0f)
                x += step
            }
        }, line)
    }

    private fun moon(tall: Boolean) {
        val r = if (tall) min(w * if (slim) 0.34f else 0.3f, (h - 62f * u) * 0.42f) else min(h * 0.34f, w * 0.17f)
        val x = if (tall) w / 2 else r + (h / 2 - r).coerceAtMost(24f * u) + 4f * u
        val y = if (tall) (h - 47f * u) / 2 + 1f * u else h / 2
        if (p.plugged) {
            fill.color = 0x2EFFF3B8
            c.drawCircle(x, y, r * 1.22f, fill)
        }
        val light = s.cardOpacity >= 35 && isLight(cardColor(ctx, s))
        phase(
            x, y, r, part, if (low) 0xFFFF9A78.toInt() else if (s.accent != AUTO) pal.pop else if (p.plugged) 0xFFFFF3B8.toInt() else 0xFFF6EFCF.toInt(),
            if (light) mix(cardColor(ctx, s), Color.BLACK, 0.3f) else 0xFF34382F.toInt(),
        )
        if (tall) {
            level(w / 2, y + r + 27f * u, 19f * u, pal.ink, w - 20f * u, Side.MIDDLE)
            say(brief, w / 2, y + r + 45f * u, (if (slim) 16f else 13f) * u, pal.soft, w - 14f * u, side = Side.MIDDLE)
            return
        }
        beside(x + r + 20f * u)
    }

    /** The percent and the time, right of a round picture. */
    private fun beside(x: Float) {
        val room = w - x - 16f * u
        level(x, h / 2 - 2f * u, 31f * u, pal.ink, room)
        say(whenWords, x, h / 2 + 21.5f * u, 16f * u, pal.soft, room)
    }

    private fun falling(tall: Boolean) {
        val pad = 18f * u
        val narrow = w < 250f
        val sub = hours ?: state()
        val x0: Float
        val top: Float
        if (tall) {
            level(pad, 45f * u, 32f * u, pal.ink, w - 2 * pad)
            say(if (slim) sub else whenWords, pad, 66f * u, 13.5f * u, pal.soft, w - 2 * pad)
            x0 = pad
            top = 82f * u
        } else {
            val col = (if (narrow) 62f else 88f) * u
            level(pad, h / 2 + 0.5f * u, (if (narrow) 24f else 31f) * u, pal.ink, col)
            say(sub, pad, h / 2 + 21.5f * u, 14f * u, pal.soft, col)
            x0 = pad + col + 14f * u
            top = 24f * u
        }
        val small = max(9f, 11.5f * u)
        val foot = h - max(9f * u, small * 0.7f)
        val ground = foot - small * 0.75f - 7f * u
        val x1 = w - pad - 5f * u
        fun y(v: Int) = ground - (ground - top) * v / 100f
        // Time runs evenly from the last full charge to the end. What is ahead keeps a fifth of it at least.
        val end = p.empty ?: p.full
        val ahead = end?.let { it - p.now } ?: 0L
        val back = max(0L, p.now - (p.past.firstOrNull()?.first ?: p.now))
        val nowAt = if (end == null) 1f else (back.toFloat() / max(1L, back + ahead)).coerceAtMost(0.8f)
        fun x(t: Long) = x0 + (x1 - x0) * nowAt * (1 - (p.now - t).toFloat() / max(1L, back))
        val shown = p.past + (p.now to p.level)
        val before = shown.first().second
        val was = Path().apply { moveTo(x0, y(before)); if (back > 0) shown.forEach { lineTo(x(it.first), y(it.second)) } }
        val target = if (p.empty != null) 0 else 100
        val here = if (back == 0L) x0 else x(p.now)
        line.pathEffect = null
        line.color = pal.track
        line.strokeWidth = 2f * u
        c.drawLine(x0, ground, x1, ground, line)
        fill.color = alpha(pal.pop, 0.15f)
        c.drawPath(Path(was).apply { if (end != null) lineTo(x1, y(target)); lineTo(if (end != null) x1 else here, ground); lineTo(x0, ground); close() }, fill)
        line.color = pal.pop
        if (end != null) {
            line.strokeWidth = 3f * u
            line.pathEffect = DashPathEffect(floatArrayOf(0.1f, 7f * u), 0f)
            c.drawLine(x1, y(target), here, y(p.level), line)
            line.pathEffect = null
            fill.color = pal.pop
            c.drawCircle(x1, y(target), 4f * u, fill)
        }
        line.strokeWidth = 4f * u
        c.drawPath(was, line)
        fill.color = pal.pop
        c.drawCircle(here, y(p.level), 6f * u, fill)
        val said = if (end == null) 0f else say(short, w - pad, foot, small, pal.ink, (w - x0) * 0.8f, bold = true, side = Side.RIGHT)
        val now = pen.width("Now", body, small * s.scale / 100f)
        // When it was full, or since when the app knows
        val begin = clock(p.now - back)
        val wide = pen.width(begin, body, small * s.scale / 100f)
        val fits = back > 0 && x0 + wide + 8f < min(here - now / 2, w - pad - said)
        if (fits) say(begin, x0, foot, small, pal.soft, w)
        val nx = max(x0, here - now / 2)
        if (nx + now + 8f < w - pad - said) say("Now", nx, foot, small, pal.soft, w)
    }

    private fun words(tall: Boolean) {
        val pad = 20f * u
        val room = w - 2 * pad
        val end = p.empty
        val day = end?.let { when (days(it)) { 0L -> "today"; 1L -> "tomorrow"; else -> "on " + Pen.format("EEEE", at(it)) } }
        // In the afternoon the question is whether the night can pass without the charger
        val night = end != null && at(p.now).hour >= 12 && at(end) >= at(p.now).toLocalDate().plusDays(1).atTime(7, 0).atZone(zone)
        val small = when {
            p.isFull -> "Ready to go"
            p.full != null -> "Charging, full at"
            p.plugged -> if (p.charging) "Charging" else "Plugged in"
            end == null -> "No estimate yet"
            low -> if (slim) "Charge by" else if (tall || w < 250f) "Charge soon" else "Charge soon. It runs out at"
            slim -> "Until"
            night -> "Lasts the night, until"
            else -> "Good until"
        }
        val time = if (p.isFull) "Fully charged" else (end ?: p.full)?.let { clock(it) } ?: percent
        val color = if (low) pal.pop else pal.soft
        if (tall) {
            // Spread over the height
            val mid = h / 2
            say(small, pad, mid - 32f * u, 14f * u, color, room)
            say(time, pad, mid + 5f * u, 33f * u, pal.ink, room, bold = true)
            day?.let { say(it, pad, mid + 29f * u, 19f * u, pal.ink, room, bold = true) }
            if (time != percent) say(percent, pad, mid + 53f * u, 14f * u, pal.soft, room)
            return
        }
        val side = if (time == percent) 0f else say(percent, w - pad, h / 2 - 12.5f * u, 15f * u, pal.soft, room * 0.3f, side = Side.RIGHT)
        say(small, pad, h / 2 - 12.5f * u, 15f * u, color, room - side - 10f * u)
        say(if (day != null && w >= 200f) "$time $day" else time, pad, h / 2 + 22.5f * u, 29f * u, pal.ink, room, bold = true)
    }

    private fun dots(tall: Boolean) {
        val pad = 19f * u
        val under = tall || w < 270f || h > w * 0.45f
        val cols = if (tall) 10 else 20
        val rows = 100 / cols
        val text = if (slim) 46f * u else if (under) 24f * u else 94f * u
        val step = if (under) min((w - 2 * pad) / cols, (h - text - 1.6f * pad) / rows) else min((w - 2 * pad - text) / cols, (h - 1.7f * pad) / rows)
        val wide = step * cols
        val x0 = if (under) (w - wide) / 2 else pad
        val y0 = if (under) (h - text - step * rows) / 2 + 2f * u else (h - step * rows) / 2
        for (i in 0 until 100) {
            fill.color = if (i < p.level) pal.pop else pal.track
            c.drawCircle(x0 + (i / rows + 0.5f) * step, y0 + (rows - 1 - i % rows + 0.5f) * step, step * 0.37f, fill)
        }
        if (slim) {
            level(w / 2, y0 + step * rows + 24f * u, 22f * u, pal.ink, w, Side.MIDDLE)
            say(short, w / 2, y0 + step * rows + 43f * u, 15f * u, pal.soft, w - 12f * u, side = Side.MIDDLE)
        } else if (under) {
            val base = min(h - 11f * u, y0 + step * rows + 18f * u)
            val left = min(x0, pad)
            level(left, base, 15f * u, pal.ink, (w - 2 * left) * 0.45f)
            say(short, w - left, base, 13f * u, pal.soft, (w - 2 * left) * 0.62f, side = Side.RIGHT)
        } else {
            level(w - pad, h / 2 - 1f * u, 30f * u, pal.ink, text, Side.RIGHT)
            say(short, w - pad, h / 2 + 20f * u, 13f * u, pal.soft, text, side = Side.RIGHT)
        }
    }

    private fun dial(tall: Boolean) {
        val around = min(w, h)
        val r = around * if (slim) 0.4f else if (tall) 0.365f else 0.31f
        val x = if (tall) w / 2 else around / 2 + 6f * u
        val y = h / 2
        val thick = r * if (tall) 0.195f else 0.27f
        val box = RectF(x - r, y - r, x + r, y + r)
        line.pathEffect = null
        line.strokeWidth = thick
        line.color = pal.track
        c.drawCircle(x, y, r, line)
        line.color = pal.pop
        // Midnight at the foot, noon at the top
        fun angle(t: Long) = at(t).let { (it.hour + it.minute / 60f) * 15f + 90f }
        val end = p.empty ?: p.full
        val from = angle(p.now)
        val sweep = if (end != null) ((end - p.now) / 3_600_000f * 15f).coerceIn(1f, 359.9f) else 360f * part
        val start = if (end != null) from else -90f
        c.drawArc(box, start, sweep, false, line)
        val a = (start + sweep) * PI / 180
        fill.color = if (s.cardOpacity < 35) 0xA6000000.toInt() else cardColor(ctx, s)
        c.drawCircle(x + r * cos(a).toFloat(), y + r * sin(a).toFloat(), thick * 0.28f, fill)
        // The hours only where they can be read, and only around an arc that goes by the clock
        if (end != null && r > 50f) for (hour in listOf(0, 6, 12, 18)) {
            val b = (hour * 15f + 90f) * PI / 180
            val t = if (pen.is24) "$hour" else "${(hour + 11) % 12 + 1}${if (hour < 12) "a" else "p"}"
            val z = r * 0.16f
            say(t, x + r * 0.73f * cos(b).toFloat(), y + r * 0.73f * sin(b).toFloat() + z * 0.36f, z * 100f / s.scale, pal.soft, r, side = Side.MIDDLE)
        }
        if (!tall) return beside(x + r + thick / 2 + 18f * u)
        if (slim) {
            level(x, y + r * 0.2f, r * 0.55f, pal.ink, r * 1.4f, Side.MIDDLE)
            say(short, x, y + r + thick / 2 + 20f * u, 16f * u, pal.soft, w - 14f * u, side = Side.MIDDLE)
            return
        }
        level(x, y + r * 0.05f, r * 0.37f, pal.ink, r * 1.12f, Side.MIDDLE)
        say(if (end != null) clock(end) else state(), x, y + r * 0.31f, r * 0.185f, pal.soft, r, side = Side.MIDDLE)
    }

    private companion object {
        val craters = listOf(
            Triple(0.3f, -0.35f, 0.17f), Triple(0.42f, 0.3f, 0.22f), Triple(-0.2f, 0.1f, 0.13f),
            Triple(0.02f, -0.62f, 0.09f), Triple(0.05f, 0.58f, 0.11f), Triple(-0.45f, -0.25f, 0.15f),
        )
    }
}
