package com.baldeep.pixelwidgets

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.TypedValue
import android.widget.RemoteViews
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * What moves behind the words of one panel, [w] x [h] dp.
 *
 * A widget can run no code on the Home screen, so each layer is one picture in a layout whose animation repeats
 * without end (res/anim). Falling and drifting pictures hold their pattern twice: the animation moves them by exactly one
 * pattern and starts again, which cannot be seen. Android draws them only while the Home screen is in view.
 */
class SkyLayers(
    private val sky: Sky, private val k: SkyColors, private val tone: Tone, private val ink: Int?,
    private val w: Float, private val h: Float, private val words: Words, private val second: Boolean, private val moving: Boolean, seed: Int,
) {
    /** Where the panel's words leave room: [time] is the right end of the time, [orb] a place for the sun or moon, [temp] the temperature. */
    class Words(val time: Float, val orb: RectF?, val temp: RectF?)

    /** One picture of [w] x [h] dp in [layout]. [right] and [bottom] are its distance from those edges, where the layout holds it there. */
    class Layer(val layout: Int, val w: Float, val h: Float, val right: Float = 0f, val bottom: Float = 0f, val draw: (Canvas) -> Unit)

    private val dice = Dice(seed % 9973L + 11)
    private val tall = h >= 130
    private val veil = ink ?: if (tone == Tone.WEATHER || tone == Tone.DARK) Color.WHITE else k.cloud
    private val veiled = if (tone == Tone.WEATHER && sky.up && ink == null) 1f else if (tone == Tone.WEATHER || tone == Tone.DARK) 0.26f else 0.45f
    private val faint = ink ?: k.ink

    /** 0 behind the words, 1 near the right edge. */
    private fun open(x: Float) = ((x - w * 0.5f) / (w * 0.25f)).coerceIn(0f, 1f)

    fun all(): List<Layer> = buildList {
        when (sky.sort) {
            Sort.CLEAR, Sort.PARTLY -> {
                if (sky.up) sun() else night()
                if (sky.sort == Sort.PARTLY) clouds(0.7f)
            }
            Sort.CLOUD -> clouds(1f)
            Sort.FOG -> fog()
            Sort.RAIN -> rain()
            Sort.STORM -> { flash(); rain() }
            Sort.SNOW -> snow()
        }
        if (sky.wind >= 14 && (sky.open || sky.sort == Sort.CLOUD)) gusts()
    }

    private fun MutableList<Layer>.sun() {
        val o = words.orb ?: return
        val r = o.width() / 2
        val own = tone == Tone.WEATHER && ink == null
        val disc = if (!own) ink ?: k.orb else if (second) 0xFFF9C60F.toInt() else 0xFFFFF3C2.toInt()
        val glow = if (own) Color.WHITE else disc
        val side = r * 4.6f
        add(Layer(if (moving) R.layout.sky_sun else R.layout.sky_still_low, side, side, w - o.centerX() - side / 2, h - o.centerY() - side / 2) { c ->
            for (n in 3 downTo 1) c.drawCircle(side / 2, side / 2, r * (1 + 0.4f * n), fill(alpha(glow, if (own) 0.17f else 0.10f)))
            c.drawCircle(side / 2, side / 2, r, fill(disc))
        })
    }

    private fun MutableList<Layer>.night() {
        val o = words.orb
        // Three sets of stars that glow by turns
        val sets = List(3) { mutableListOf<FloatArray>() }
        val many = (w * h / 1100).toInt().coerceIn(12, 60)
        repeat(many) { n ->
            val x = w * (0.08f + 0.92f * sqrt(dice.roll()))
            val y = 6 + dice.roll() * (h - 12)
            val size = 0.8f + dice.roll() * dice.roll() * 1.6f
            val hidden = o != null && RectF(o).apply { inset(-4f, -4f) }.contains(x, y) || words.temp?.contains(x, y) == true
            if (!hidden) sets[n % 3] += floatArrayOf(x, y, size, if (x > words.time) 1f else 0.25f)
        }
        listOf(R.layout.sky_star_quick, R.layout.sky_star_calm, R.layout.sky_star_slow).forEachIndexed { n, layout ->
            add(Layer(if (moving) layout else R.layout.sky_still, w, h) { c -> sets[n].forEach { (x, y, size, a) -> c.drawCircle(x, y, size, fill(alpha(faint, a))) } })
        }
        if (moving && sky.sort == Sort.CLEAR) add(Layer(R.layout.sky_meteor, 28f, 14f) { c ->
            c.drawLine(2f, 2f, 26f, 12f, line(Color.WHITE, 1.5f).apply { shader = LinearGradient(2f, 2f, 26f, 12f, alpha(faint, 0f), alpha(faint, 0.9f), Shader.TileMode.CLAMP) })
        })
        if (o != null) add(Layer(R.layout.sky_still_low, o.width(), o.height(), w - o.right, h - o.bottom) { c ->
            c.scale(o.width() / 48f, o.height() / 48f)
            c.drawPath(SkyArt.moon, fill(ink ?: k.orb))
        })
    }

    /** A pattern [period] wide that is there twice and moves sideways. */
    private fun MutableList<Layer>.sideways(layout: Int, draw: (Canvas, Float) -> Unit) {
        val period = w * 1.15f + 70
        add(Layer(if (moving) layout else R.layout.sky_still, period * 2, h) { c -> repeat(3) { c.save(); c.translate(period * (it - 0.5f), 0f); draw(c, period); c.restore() } })
    }

    private fun MutableList<Layer>.clouds(much: Float) {
        val unit = if (tall) 1.5f else 0.95f
        listOf(Triple(R.layout.sky_cloud_far, 1.7f, 0.35f), Triple(R.layout.sky_cloud_near, 2.3f, 0.6f)).forEachIndexed { n, (layout, size, a) ->
            val spots = List(2) { dice.roll() }
            sideways(layout) { c, period ->
                spots.forEachIndexed { i, roll ->
                    val z = size * unit * (1 - 0.2f * i)
                    c.save()
                    c.translate(period * (i + roll * 0.6f) / 2, h - (34 - 9 * n) * z + 4)
                    c.scale(z, z)
                    c.drawPath(SkyArt.cloud, fill(alpha(veil, a * veiled * much)))
                    c.restore()
                }
            }
        }
    }

    private fun MutableList<Layer>.gusts() {
        val many = ((sky.wind - 8) / 6).toInt().coerceIn(1, 5)
        listOf(R.layout.sky_gust_near, R.layout.sky_gust_far).forEachIndexed { n, layout ->
            val lines = List((many + 1 - n) / 2) { floatArrayOf(dice.roll(), dice.roll(), 50 + dice.roll() * 40) }
            if (lines.isNotEmpty()) sideways(layout) { c, period ->
                lines.forEachIndexed { i, (u, v, len) ->
                    val x = u * (period - len)
                    val y = 12 + (i + v * 0.7f) * (h - 22) / lines.size
                    val p = Path().apply {
                        moveTo(x, y)
                        for (q in 1..12) lineTo(x + len * q / 12, y + 3 * sin(q / 12f * 5f + i))
                    }
                    c.drawPath(p, line(Color.WHITE, 1.8f).apply {
                        shader = LinearGradient(x, 0f, x + len, 0f, intArrayOf(alpha(faint, 0f), alpha(faint, 0.26f), alpha(faint, 0f)), floatArrayOf(0f, 0.7f, 1f), Shader.TileMode.CLAMP)
                    })
                }
            }
        }
    }

    private fun MutableList<Layer>.fog() {
        val wide = w * 1.35f
        val rows = if (tall) 6 else 4
        listOf(R.layout.sky_fog_right, R.layout.sky_fog_left).forEachIndexed { n, layout ->
            add(Layer(if (moving) layout else R.layout.sky_still, wide, h) { c ->
                for (i in n until rows step 2) {
                    val y = h * (0.3f + 0.7f * (i + 0.5f) / rows)
                    val x = wide * 0.22f
                    c.drawLine(x, y, wide * 0.96f, y, line(Color.WHITE, if (tall) 17f else 12f).apply {
                        shader = LinearGradient(x, 0f, wide * 0.96f, 0f, intArrayOf(alpha(veil, 0f), alpha(veil, 0.6f * veiled), alpha(veil, 0f)), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
                    })
                }
            })
        }
    }

    /** Things that fall, slanted by a tenth of the picture's width: [draw] gets a place, how near it is, and the slant. */
    private fun MutableList<Layer>.fall(layout: Int, many: Int, near: Float, draw: (Canvas, Float, Float, Float, Float) -> Unit) {
        val period = h + 14
        val wide = (w + 12) / 0.9f
        val shift = wide * 0.1f
        val spots = List(many) { floatArrayOf(dice.roll() * (wide + 3 * shift), dice.roll() * period, near + dice.roll() * 0.25f) }
        add(Layer(if (moving) layout else R.layout.sky_still, wide, period * 2) { c ->
            spots.forEach { (x, y, z) -> for (n in -1..2) draw(c, x - n * shift, y + n * period, z, shift / period) }
        })
    }

    private fun MutableList<Layer>.rain() {
        val many = (w * h / listOf(1500, 900, 520)[sky.force - 1]).toInt().coerceIn(8, 90)
        val drop = ink ?: if (tone == Tone.WEATHER) 0xFFCFE8FF.toInt() else k.drop
        val draw = { c: Canvas, x: Float, y: Float, z: Float, lean: Float ->
            val len = 7 + 8 * z
            c.drawLine(x, y, x - len * lean, y + len, line(alpha(drop, z * (0.14f + 0.6f * open(x))), 0.7f + z * 0.8f))
        }
        fall(if (tall) R.layout.sky_rain_far_tall else R.layout.sky_rain_far, many * 6 / 10, 0.45f, draw)
        fall(if (tall) R.layout.sky_rain_near_tall else R.layout.sky_rain_near, many * 4 / 10, 0.75f, draw)
    }

    private fun MutableList<Layer>.snow() {
        val many = (w * h / listOf(1500, 950, 560)[sky.force - 1]).toInt().coerceIn(8, 90)
        val flake = ink ?: if (tone == Tone.WEATHER) Color.WHITE else k.drop
        val draw = { c: Canvas, x: Float, y: Float, z: Float, _: Float -> c.drawCircle(x, y, 0.7f + z * 1.7f, fill(alpha(flake, z * (0.2f + 0.7f * open(x))))) }
        fall(if (tall) R.layout.sky_snow_far_tall else R.layout.sky_snow_far, many * 6 / 10, 0.4f, draw)
        fall(if (tall) R.layout.sky_snow_near_tall else R.layout.sky_snow_near, many * 4 / 10, 0.75f, draw)
        add(Layer(R.layout.sky_still, w, h) { c ->
            val drift = Path().apply { moveTo(0f, h); quadTo(w * 0.55f, h - 2, w, h - if (tall) 34f else 14f); lineTo(w, h); close() }
            c.drawPath(drift, fill(alpha(veil, if (tone == Tone.WEATHER) 0.2f else 0.12f)))
        })
    }

    private fun MutableList<Layer>.flash() {
        if (!moving) return
        val lit = ink ?: if (tone == Tone.WEATHER || tone == Tone.DARK) 0xFFD6D0FF.toInt() else k.orb
        add(Layer(if (second) R.layout.sky_flash_two else R.layout.sky_flash, w, h) { c ->
            c.drawRect(0f, 0f, w, h, fill(Color.WHITE).apply { shader = RadialGradient(w * 0.85f, 0f, max(1f, w * 0.8f), alpha(lit, 0.75f), alpha(lit, 0f), Shader.TileMode.CLAMP) })
        })
    }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private fun line(color: Int, width: Float) = fill(color).apply { style = Paint.Style.STROKE; strokeWidth = width; strokeCap = Paint.Cap.ROUND }

    private class Dice(private var seed: Long) {
        fun roll(): Float { seed = seed * 16807 % 2147483647; return seed.toFloat() / 2147483647f }
    }

    companion object {
        /**
         * Puts the layers of each panel into [root]. All their pictures together take at most [bytes].
         * [round]: while it stays the same, an update keeps the layers that are there, and their motion goes on.
         */
        fun put(ctx: Context, pen: Pen, root: RemoteViews, panels: List<Pair<Int, List<Layer>>>, bytes: Long, round: Int) {
            val density = ctx.resources.displayMetrics.density
            val area = panels.sumOf { (_, all) -> all.sumOf { (it.w * it.h * density * density * 4).toDouble() } }
            val sharp = if (area == 0.0) 1f else min(0.8f, sqrt(bytes / area).toFloat())
            panels.forEach { (id, all) ->
                root.removeAllViews(id)
                all.forEachIndexed { n, layer ->
                    val views = RemoteViews(ctx.packageName, layer.layout)
                    val picture = pen.bitmap(layer.w, layer.h, sharp)
                    layer.draw(pen.canvas(picture, sharp))
                    views.setImageViewBitmap(R.id.art, picture)
                    views.setViewLayoutWidth(R.id.art, layer.w, TypedValue.COMPLEX_UNIT_DIP)
                    views.setViewLayoutHeight(R.id.art, layer.h, TypedValue.COMPLEX_UNIT_DIP)
                    if (layer.right != 0f) views.setViewLayoutMargin(R.id.art, RemoteViews.MARGIN_END, layer.right, TypedValue.COMPLEX_UNIT_DIP)
                    if (layer.bottom != 0f) views.setViewLayoutMargin(R.id.art, RemoteViews.MARGIN_BOTTOM, layer.bottom, TypedValue.COMPLEX_UNIT_DIP)
                    root.addStableView(id, views, round * 100 + n)
                }
            }
        }
    }
}
