package com.baldeep.pixelwidgets

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.PathParser
import java.time.Instant
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

enum class Sort { CLEAR, PARTLY, CLOUD, FOG, RAIN, SNOW, STORM }

/** The colors of a panel. The second city takes [b], so that two panels stay apart under the same sky. */
class SkyColors(a: Long, b: Long, ink: Long, soft: Long, orb: Long, cloud: Long, back: Long, drop: Long) {
    val a = a.toInt(); val b = b.toInt(); val ink = ink.toInt(); val soft = soft.toInt()
    val orb = orb.toInt(); val cloud = cloud.toInt(); val back = back.toInt(); val drop = drop.toInt()
}

/** What the sky over a city is like now. */
class Sky(val up: Boolean, val rise: Long?, val set: Long?, val reading: Reading?) {
    val sort: Sort = when (val n = reading?.code ?: 0) {
        0, 1 -> Sort.CLEAR
        2 -> Sort.PARTLY
        3 -> Sort.CLOUD
        in 4..48 -> Sort.FOG
        in 49..67, in 80..82 -> Sort.RAIN
        in 68..86 -> Sort.SNOW
        else -> if (n > 86) Sort.STORM else Sort.CLEAR
    }
    /** 1 light, 2 usual, 3 heavy */
    val force = when (reading?.code) {
        51, 56, 61, 66, 71, 80, 85 -> 1
        55, 57, 65, 67, 75, 82, 86, 97, 99 -> 3
        else -> 2
    }
    val wind = (reading?.wind ?: 0.0).toFloat()
    val windy = wind >= 30
    val colors: SkyColors = (if (up) days else nights).getValue(
        when (sort) { Sort.PARTLY -> Sort.CLEAR; Sort.FOG -> Sort.CLOUD; else -> sort }
    )
    val words: String? = reading?.let {
        val n = it.code
        when {
            windy && n <= 3 -> "Windy"
            n == 0 -> if (up) "Sunny" else "Clear"
            n == 1 -> if (up) "Mostly sunny" else "Mostly clear"
            n == 2 -> "Partly cloudy"
            n == 3 -> "Cloudy"
            n <= 48 -> "Fog"
            n <= 57 -> "Drizzle"
            n == 61 -> "Light rain"
            n == 65 -> "Heavy rain"
            n == 66 || n == 67 -> "Freezing rain"
            n <= 65 -> "Rain"
            n == 71 -> "Light snow"
            n == 75 -> "Heavy snow"
            n <= 77 -> "Snow"
            n <= 82 -> "Showers"
            n <= 86 -> "Snow showers"
            else -> "Thunderstorm"
        }
    }

    companion object {
        private const val DARK = 0xFF121214L
        private const val SUN = 0xFFF4CE23L
        private const val WHITE = 0xFFFFFFFFL
        private val days = mapOf(
            Sort.CLEAR to SkyColors(SUN, 0xFFFFE27A, DARK, 0xFF3A3208, DARK, WHITE, 0xFFC79F0A, DARK),
            Sort.CLOUD to SkyColors(0xFFB9C6D2, 0xFFD3DCE4, DARK, 0xFF37424D, DARK, WHITE, 0xFF8496A7, 0xFF4F6275),
            Sort.SNOW to SkyColors(0xFF2C6C93, 0xFF326B90, WHITE, 0xFFEAF4FA, SUN, WHITE, 0xFFA9CBDD, WHITE),
            Sort.RAIN to SkyColors(0xFF2F5D8C, 0xFF426F9C, WHITE, 0xFFE6EFF7, SUN, WHITE, 0xFF9DB9D3, 0xFFA9DBFF),
            Sort.STORM to SkyColors(0xFF4A4672, 0xFF5C5887, WHITE, 0xFFE3E1F2, SUN, WHITE, 0xFFA9A5CC, 0xFFC9DDFF),
        )
        private val nights = mapOf(
            Sort.CLEAR to SkyColors(DARK, 0xFF2B2B2F, WHITE, 0xFFC7C7C7, SUN, 0xFFC3CCD6, 0xFF6B7785, WHITE),
            Sort.CLOUD to SkyColors(0xFF1F2630, 0xFF333D4A, WHITE, 0xFFCBD2DA, SUN, 0xFFC3CCD6, 0xFF7C8897, WHITE),
            Sort.SNOW to SkyColors(0xFF1C3344, 0xFF2B4659, WHITE, 0xFFD3E0E9, SUN, 0xFFD3DCE4, 0xFF7D95A6, WHITE),
            Sort.RAIN to SkyColors(0xFF12273D, 0xFF213B54, WHITE, 0xFFC9D6E2, SUN, 0xFFC3CCD6, 0xFF6F879D, 0xFF7FC4F5),
            Sort.STORM to SkyColors(0xFF201C3A, 0xFF332E55, WHITE, 0xFFD0CDE3, SUN, 0xFFC9C7DA, 0xFF7E7A9E, 0xFF9CC3F5),
        )
        private const val DAY = 86_400_000.0

        fun over(ctx: Context, city: City, weather: Boolean, now: Long = System.currentTimeMillis()): Sky {
            val reading = if (weather) Weather.at(ctx, city, now) else null
            val local = Instant.ofEpochMilli(now).atZone(if (city.zone.isEmpty()) ZoneId.systemDefault() else ZoneId.of(city.zone))
            if (city.lat == null || city.lon == null) return Sky(local.hour in 6..17, null, null, reading)
            val (rise, set) = sun(local.toLocalDate().toEpochDay(), city.lat, city.lon)
                ?: return Sky(local.hour in 6..17, null, null, reading)
            return Sky(now in rise until set, rise, set, reading)
        }

        /** Sunrise and sunset by the sunrise equation, right to a minute or two. Null where the sun stays up or down. */
        fun sun(day: Long, lat: Double, lon: Double): Pair<Long, Long>? {
            val r = PI / 180
            fun s(x: Double) = sin(x * r)
            val j = day - 10957 + 0.0008 - lon / 360
            val a = 357.5291 + 0.98560028 * j
            val l = a + 1.9148 * s(a) + 0.02 * s(2 * a) + 0.0003 * s(3 * a) + 282.9372
            val noon = 2451545 + j + 0.0053 * s(a) - 0.0069 * s(2 * l)
            val sd = s(l) * s(23.4397)
            val c = (s(-0.833) - s(lat) * sd) / (cos(lat * r) * cos(asin(sd)))
            if (c < -1 || c > 1) return null
            val w = acos(c) / r / 360
            return ((noon - w - 2440587.5) * DAY).toLong() to ((noon + w - 2440587.5) * DAY).toLong()
        }
    }
}

/** Draws weather: one picture of it, and what drifts over the panel, in [FRAMES] steps that the phone fades between. */
object SkyArt {
    const val FRAMES = 4
    private fun path(d: String): Path = PathParser().parsePathString(d).toPath().asAndroidPath()
    private val moon = path("M29 3A21.5 21.5 0 1 0 45 31A18 18 0 0 1 29 3z")
    private val cloud = path("M12 34A8.5 8.5 0 0 1 11 17A12 12 0 0 1 33.5 13.5A10.3 10.3 0 0 1 36 34z")
    private val bolt = path("M26 27L16 39L22.5 39L19.5 47.5L31 35L24.5 35L29 27z")
    private val star = path("M0 -5Q0.8 -0.8 5 0Q0.8 0.8 0 5Q-0.8 0.8 -5 0Q-0.8 -0.8 0 -5z")
    private val curls = listOf(
        "M2 6L24 6C28 6 30 3.5 30 0.5C30 -2.5 27.5 -4.5 25 -4.5C22.5 -4.5 21 -3 20.5 -1",
        "M6 12L36 12C40 12 42.5 14.5 42.5 17.5C42.5 20.5 40 22.5 37.5 22.5C35 22.5 33.5 21 33 19",
        "M2 18L20 18C23 18 25 20 25 22.5",
    ).map(::path)

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private fun line(color: Int, width: Float) = fill(color).apply {
        style = Paint.Style.STROKE; strokeWidth = width; strokeCap = Paint.Cap.ROUND
    }

    private inline fun Canvas.put(x: Float, y: Float, k: Float, draw: Canvas.() -> Unit) {
        save(); translate(x, y); scale(k, k); draw(); restore()
    }

    private fun Canvas.flake(x: Float, y: Float, r: Float, color: Int) {
        val p = line(color, r * 0.4f)
        for (a in listOf(0.0, PI / 3, 2 * PI / 3)) {
            val u = (r * cos(a)).toFloat(); val v = (r * sin(a)).toFloat()
            drawLine(x - u, y - v, x + u, y + v, p)
        }
    }

    /** Sun or moon, clouds, drops, flakes, a bolt or wind, [size] wide. */
    fun picture(c: Canvas, x: Float, y: Float, size: Float, sky: Sky, ink: Int?) = c.put(x, y, size / 48f) {
        val k = sky.colors
        val orb = ink ?: k.orb
        val drop = ink ?: k.drop
        val front = ink ?: k.cloud
        val back = ink?.let { alpha(it, 0.5f) } ?: k.back
        val slant = min(7f, 2 + sky.wind / 8)
        fun Canvas.orb() {
            if (!sky.up) return drawPath(moon, fill(orb))
            drawCircle(24f, 24f, 11f, fill(orb))
            repeat(8) { save(); rotate(it * 45f, 24f, 24f); drawRoundRect(21.5f, 1f, 26.5f, 9f, 2.5f, 2.5f, fill(orb)); restore() }
        }
        fun Canvas.wind() = put(1f, 27f, 0.95f) { curls.forEach { drawPath(it, line(drop, 3.2f)) } }
        val s = sky.sort
        when {
            s == Sort.CLEAR && !sky.windy -> orb()
            s == Sort.CLEAR -> { put(19f, 0f, 0.56f) { orb() }; wind() }
            s == Sort.PARTLY && !sky.windy -> { put(15f, 0f, 0.68f) { orb() }; put(0f, 14f, 0.92f) { drawPath(cloud, fill(front)) } }
            s == Sort.PARTLY || s == Sort.CLOUD && sky.windy -> {
                if (s == Sort.PARTLY) put(24f, -1f, 0.46f) { orb() } else put(24f, -2f, 0.5f) { drawPath(cloud, fill(back)) }
                put(4f, -2f, 0.7f) { drawPath(cloud, fill(front)) }
                put(0f, 3f, 1f) { wind() }
            }
            else -> {
                put(19f, -1f, 0.62f) { drawPath(cloud, fill(back)) }
                put(0f, if (s == Sort.CLOUD) 8f else 0f, 1f) { drawPath(cloud, fill(front)) }
                val p = line(drop, 3f)
                when (s) {
                    Sort.FOG -> { drawLine(6f, 39f, 34f, 39f, p); drawLine(14f, 45.5f, 42f, 45.5f, p) }
                    Sort.RAIN -> listOf(listOf(17f, 31f), listOf(12f, 23f, 34f), listOf(9f, 17f, 25f, 33f, 41f))[sky.force - 1]
                        .forEach { drawLine(it, 38f, it - slant, 46f, p) }
                    Sort.SNOW -> listOf(
                        listOf(14f to 41f, 31f to 42f), listOf(10f to 41f, 23f to 43f, 36f to 41f),
                        listOf(7f to 40f, 16f to 44f, 25f to 40f, 34f to 44f, 42f to 39f),
                    )[sky.force - 1].forEach { (u, v) -> flake(u, v, 3.6f, drop) }
                    Sort.STORM -> {
                        drawLine(10f, 38f, 10 - slant, 46f, p); drawLine(39f, 38f, 39 - slant, 46f, p)
                        drawPath(bolt, fill(orb))
                    }
                    else -> {}
                }
            }
        }
    }

    private class Dice(private var seed: Long) {
        fun roll(): Float { seed = seed * 16807 % 2147483647; return seed.toFloat() / 2147483647f }
    }

    /**
     * What moves over panel [r] in step [frame]. [free] is the part with no words: only there it is bright.
     * [ink] is set on a see-through panel, where the sky's own colors could vanish on the wallpaper.
     */
    fun drift(c: Canvas, r: RectF, free: RectF?, sky: Sky, ink: Int?, seed: Int, frame: Int) {
        val k = sky.colors
        val dice = Dice(seed % 9973L + 11)
        val part = frame / FRAMES.toFloat()
        val night = !sky.up && (sky.sort == Sort.CLEAR || sky.sort == Sort.PARTLY)
        val faint = ink ?: k.ink
        val bright = ink ?: k.drop
        c.save()
        c.clipRect(r)
        fun clear(x: Float, y: Float) = free != null && free.contains(x, y)
        fun grid(gap: Float, draw: (Int, Float, Float) -> Unit) {
            val g = max(gap, sqrt(r.width() * r.height() / 70))
            var n = 0
            var y = 6f
            while (y < r.height()) {
                var x = 6f
                while (x < r.width()) {
                    draw(n++, x + dice.roll() * g * 0.7f, y + dice.roll() * g * 0.7f)
                    x += g
                }
                y += g
            }
        }
        when {
            sky.sort == Sort.RAIN || sky.sort == Sort.STORM -> {
                val slant = min(12f, 3 + sky.wind / 5)
                grid(listOf(30f, 25f, 19f)[sky.force - 1]) { _, x, y ->
                    val h = r.height() + 16
                    val v = r.top - 8 + (y + part * h * 0.5f) % h
                    val u = r.left + (x - part * slant * 3 + r.width()) % r.width()
                    c.drawLine(u, v - 5, u - slant * 0.8f, v + 5, if (clear(u, v)) line(alpha(bright, 0.9f), 2f) else line(alpha(faint, 0.15f), 2f))
                }
            }
            sky.sort == Sort.SNOW -> grid(listOf(32f, 26f, 20f)[sky.force - 1]) { n, x, y ->
                val v = r.top + (y + part * r.height() * 0.4f) % r.height()
                val u = r.left + x + sin(part * 2 * PI + n).toFloat() * 3
                if (clear(u, v)) c.flake(u, v, 3.4f, bright) else c.drawCircle(u, v, 2.4f, fill(alpha(faint, 0.16f)))
            }
            night -> grid(24f) { n, x, y ->
                val u = r.left + x; val v = r.top + y
                val glow = 0.35f + 0.65f * (0.5f + 0.5f * cos((part + n * 0.37f) * 2 * PI).toFloat())
                if (clear(u, v)) c.put(u, v, 0.55f + 0.6f * glow) { drawPath(star, fill(alpha(if (n % 4 == 0) ink ?: k.orb else faint, glow))) }
                else c.drawCircle(u, v, 1.2f, fill(alpha(faint, 0.26f * glow)))
            }
            sky.sort == Sort.FOG -> repeat(max(2, (r.height() / 22).toInt())) {
                val w = r.width() * (0.4f + dice.roll() * 0.3f)
                val x = r.left + dice.roll() * r.width() * 0.4f + sin(part * 2 * PI + it).toFloat() * 8
                val y = r.top + 12 + it * 22
                c.drawLine(x, y, x + w, y, line(alpha(faint, 0.10f), 7f))
            }
            else -> {
                // Clouds that go by, more of them under a grey sky, and gusts as the wind grows
                val many = when (sky.sort) { Sort.CLEAR -> 0; Sort.PARTLY -> 2; else -> 4 }
                repeat(many) {
                    val size = 0.55f + dice.roll() * 0.5f
                    val x = r.left - 10 + dice.roll() * r.width() * 0.85f + part * 9
                    val y = r.top - 6 + dice.roll() * (r.height() - 30 * size)
                    c.put(x, y, size) { drawPath(cloud, fill(alpha(ink ?: k.cloud, if (sky.up) 0.34f else 0.13f))) }
                }
                if (sky.sort == Sort.CLEAR) free?.let { f ->
                    if (f.width() > 10 && f.height() > 10) repeat(3) {
                        val glow = 0.3f + 0.7f * (0.5f + 0.5f * cos((part + it / 3f) * 2 * PI).toFloat())
                        c.put(f.left + 5 + dice.roll() * (f.width() - 10), f.top + 5 + (it + 0.5f) * (f.height() - 10) / 3, 0.6f + 0.7f * glow) {
                            drawPath(star, fill(alpha(ink ?: k.cloud, glow)))
                        }
                    }
                }
                repeat(((sky.wind - 8) / 5).toInt().coerceIn(0, 6)) {
                    val x = r.left + 6 + dice.roll() * r.width() * 0.5f + part * 14
                    val y = r.top + 18 + (it + dice.roll() * 0.5f) * (r.height() - 26) / 6
                    c.put(x, y, 1f) { drawPath(curls[it % 3], line(alpha(faint, 0.12f), 2.6f)) }
                }
            }
        }
        c.restore()
    }
}
