package com.baldeep.pixelwidgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.format.DateFormat
import java.text.NumberFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Draws the Fitbit widget. All sizes are in dp. The settings preview and the Home screen use this same drawing. */
class FitRenderer(private val ctx: Context, private val s: Style, private val data: FitData?, private val connected: Boolean) {
    private val pal = fitPalette(ctx, s)
    private val density = ctx.resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    // Linear, as the canvas is scaled: else each letter's place is rounded to a whole dp
    private val type = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply { fontFeatureSettings = "tnum" }
    private val body: Typeface = ctx.resources.getFont(s.font.fonts[min(s.weight, 1)])
    private val bold: Typeface = ctx.resources.getFont(s.font.fonts[max(s.weight, 1)])
    private val k = s.scale / 100f
    private lateinit var c: Canvas

    fun draw(w: Float, h: Float): Bitmap {
        val bmp = Bitmap.createBitmap(max(1, (w * density).roundToInt()), max(1, (h * density).roundToInt()), Bitmap.Config.ARGB_8888)
        c = Canvas(bmp)
        c.scale(density, density)
        when {
            !connected -> note(RectF(0f, 0f, w, h), "Tap to connect Health Connect")
            h >= TALL -> twoCards(w, h)
            else -> oneCard(w, h)
        }
        return bmp
    }

    // --- The two layouts

    private fun twoCards(w: Float, h: Float) {
        val gap = 8f
        val top = if (s.stats.isEmpty()) h else (h - gap) * if (s.stats.size > 4) 0.54f else 0.6f
        val a = RectF(0f, 0f, w, top)
        card(a)
        val pad = 14f
        val titleSize = min(15f, top * 0.15f) * k
        text("Steps today", pad + 2f, pad + titleSize * 0.85f, titleSize, pal.ink, body, w - 2 * pad)
        asOf()?.let {
            val size = titleSize * 0.8f
            text(it, w - pad - 2f - width(it, body, size), pad + titleSize * 0.85f, size, pal.soft, body, w / 2)
        }
        val row = RectF(pad, pad + titleSize * 1.35f + 4f, w - pad, top - pad)
        stepsRow(row, 8f)
        if (s.stats.isEmpty()) return
        val b = RectF(0f, top + gap, w, h)
        card(b)
        val inner = RectF(b.left + pad, b.top + 10f, b.right - pad, b.bottom - 10f)
        cells(inner, if (s.stats.size > 4) 3 else s.stats.size, if (s.stats.size > 4) 2 else 1, if (s.stats.size > 4) 6f else 8f).take(s.stats.size).forEachIndexed { i, r -> stat(r, s.stats[i]) }
    }

    private fun oneCard(w: Float, h: Float) {
        val pad = if (h < 70f) 6f else 9f
        val gap = if (h < 70f) 5f else 7f
        val all = RectF(0f, 0f, w, h)
        card(all)
        val inner = RectF(pad, pad, w - pad, h - pad)
        val small: List<Stat?> = (if (s.showHeart) listOf<Stat?>(null) else emptyList()) + s.stats
        if (small.isEmpty() || w < 200f) return steps(inner, if (inner.height() >= 62f) asOf() else null)
        val high = inner.height() >= 62f
        val shown = if (high) small.take(4) else small.take(if (w < 300f) 1 else 2)
        val cols = if (high && shown.size > 1) 2 else if (high) 1 else shown.size
        val rows = if (high) (shown.size + 1) / 2 else 1
        val stepsW = inner.width() * if (cols == 1) 0.62f else 0.5f
        steps(RectF(inner.left, inner.top, inner.left + stepsW, inner.bottom), if (high) asOf() else null)
        val right = RectF(inner.left + stepsW + gap, inner.top, inner.right, inner.bottom)
        val cell = cells(right, cols, rows, gap)
        shown.forEachIndexed { i, st ->
            val r = RectF(cell[i])
            if (shown.size % 2 == 1 && i == shown.lastIndex && cols == 2) r.right = right.right
            if (st == null) heart(r) else stat(r, st)
        }
    }

    // --- The parts

    private fun stepsRow(r: RectF, gap: Float) {
        val heartW = if (s.showHeart) r.width() * 0.24f else 0f
        val weekW = if (s.showWeek && r.width() > 220f) r.width() * 0.24f else 0f
        var right = r.right
        if (heartW > 0) {
            heart(RectF(right - heartW, r.top, right, r.bottom)); right -= heartW + gap
        }
        if (weekW > 0) {
            week(RectF(right - weekW, r.top + 4f, right - 2f, r.bottom - 4f)); right -= weekW + gap + 4f
        }
        steps(RectF(r.left, r.top, right, r.bottom))
    }

    private fun steps(r: RectF, time: String? = null) {
        pill(r, pal.pill)
        val h = r.height()
        val icon = min(h * 0.46f, 26f) * k
        val pad = min(h * 0.22f, 16f)
        icon(R.drawable.ic_steps, r.left + pad, r.centerY() - icon / 2, icon, pal.accent)
        val x = r.left + pad + icon + pad * 0.6f
        val room = r.right - pad - x
        val steps = data?.steps
        val main = steps?.let { NumberFormat.getIntegerInstance().format(it) } ?: "–"
        val goal = " / " + short(s.goal.toDouble())
        val full = fit(main, bold, min(h * 0.35f, 30f) * k, room)
        // A little smaller, if that makes room for the goal
        val withGoal = full * room * 0.99f / (width(main, bold, full) + width(goal, body, max(full * 0.55f, 11f)))
        val big = if (withGoal < full && withGoal > full * 0.72f) withGoal * 0.96f else full
        val mainW = width(main, bold, big)
        val goalSize = max(big * 0.5f, 10f)
        val goalFits = mainW + width(goal, body, goalSize) <= room
        val dotsH = min(min(5f, h * 0.08f), room / 16f)
        val timeSize = if (time == null) 0f else 10.5f * k
        val block = big * 0.72f + 8f + dotsH + if (time == null) 0f else 6f + timeSize * 0.75f
        val base = r.centerY() - block / 2 + big * 0.72f
        text(main, x, base, big, pal.onPill, bold, room)
        if (goalFits) text(goal, x + mainW, base, goalSize, pal.onPillSoft, body, room)
        if (time != null) text(time, x, base + 8f + dotsH + 6f + timeSize * 0.75f, timeSize, pal.onPillSoft, body, room)
        // Ten dots: each is a tenth of the goal
        val part = (steps ?: 0L).toFloat() / s.goal
        val n = 10
        val gap = dotsH * 0.6f
        val dw = min((room - gap * (n - 1)) / n, dotsH * 2.4f)
        for (i in 0 until n) {
            val left = x + i * (dw + gap)
            val dot = RectF(left, base + 8f, left + dw, base + 8f + dotsH)
            fill.color = pal.faint
            c.drawRoundRect(dot, dotsH / 2, dotsH / 2, shaded(false))
            val share = (part * n - i).coerceIn(0f, 1f)
            if (share > 0f) {
                c.save()
                c.clipRect(dot.left, dot.top, dot.left + dw * share, dot.bottom)
                fill.color = pal.accent
                c.drawRoundRect(dot, dotsH / 2, dotsH / 2, fill)
                c.restore()
            }
        }
    }

    /** The time of the newest reading. A time, not "5 min ago", which would be wrong until the next refresh. */
    private fun asOf(): String? =
        data?.asOf?.takeIf { s.showTime }?.let { "at " + DateFormat.getTimeFormat(ctx).format(Date(it)) }

    private fun heart(r: RectF) {
        pill(r, pal.strongPill)
        iconAndText(r, R.drawable.ic_heart, data?.bpm?.toString() ?: "–")
    }

    private fun stat(r: RectF, st: Stat) {
        pill(r, pal.pill)
        val value = when (st) {
            Stat.DISTANCE -> data?.meters?.let {
                val v = if (s.miles) it / 1609.344 else it / 1000
                String.format(Locale.getDefault(), if (v < 10) "%.1f" else "%.0f", v) + if (s.miles) " mi" else " km"
            }
            Stat.ACTIVE -> data?.activeKcal?.let { NumberFormat.getIntegerInstance().format(it.roundToInt()) }
            Stat.TOTAL -> data?.totalKcal?.let { NumberFormat.getIntegerInstance().format(it.roundToInt()) }
            Stat.SLEEP -> data?.sleepMinutes?.let { "${it / 60}h ${it % 60}m" }
            Stat.RESTING -> data?.resting?.toString()
            Stat.FLOORS -> data?.floors?.let { it.roundToInt().toString() }
        } ?: "–"
        iconAndText(r, st.icon, value)
    }

    private fun iconAndText(r: RectF, res: Int, value: String) {
        val icon = min(r.height() * 0.5f, 20f) * k
        val gap = 5f
        val room = r.width() - icon - gap - min(20f, r.width() * 0.2f)
        val size = fit(value, body, min(r.height() * 0.44f, 17f) * k, room)
        val total = icon + gap + width(value, body, size)
        val x = r.centerX() - total / 2
        icon(res, x, r.centerY() - icon / 2, icon, pal.accent)
        text(value, x + icon + gap, r.centerY() + size * 0.355f, size, pal.onPill, body, room)
    }

    private fun week(r: RectF) {
        val days = data?.week?.takeIf { it.size == 7 } ?: List(7) { 0L }
        val top = max(days.max(), s.goal.toLong()).toFloat()
        val gap = 3f
        val w = (r.width() - gap * 6) / 7
        days.forEachIndexed { i, v ->
            val left = r.left + i * (w + gap)
            val h = max(w, r.height() * v / top)
            fill.color = if (i == 6) pal.bars else alpha(pal.bars, 0.38f)
            c.drawRoundRect(RectF(left, r.bottom - h, left + w, r.bottom), w / 2, w / 2, shaded(false))
        }
    }

    private fun note(r: RectF, words: String) {
        card(r)
        val size = fit(words, body, 15f * k, r.width() - 32f)
        text(words, r.centerX() - width(words, body, size) / 2, r.centerY() + size * 0.355f, size, pal.ink, body, r.width())
    }

    // --- Drawing

    private fun cells(r: RectF, cols: Int, rows: Int, gap: Float): List<RectF> {
        val w = (r.width() - gap * (cols - 1)) / cols
        val h = (r.height() - gap * (rows - 1)) / rows
        return List(cols * rows) {
            val x = r.left + (it % cols) * (w + gap)
            val y = r.top + (it / cols) * (h + gap)
            RectF(x, y, x + w, y + h)
        }
    }

    private fun card(r: RectF) {
        val q = min(s.corner.toFloat(), r.height() / 2)
        fill.color = pal.card
        c.drawRoundRect(r, q, q, fill)
    }

    private fun pill(r: RectF, color: Int) {
        val q = min(s.corner * 0.85f, r.height() / 2)
        fill.color = color
        c.drawRoundRect(r, q, q, fill)
    }

    private fun shaded(on: Boolean): Paint = fill.also { if (!on) it.clearShadowLayer() }

    private fun icon(res: Int, x: Float, y: Float, size: Float, color: Int) {
        val d = ctx.getDrawable(res)!!.mutate()
        fun at(dy: Float, tint: Int) {
            c.save()
            c.translate(x, y + dy)
            c.scale(size / 100f, size / 100f)
            d.setTint(tint)
            d.setBounds(0, 0, 100, 100)
            d.draw(c)
            c.restore()
        }
        if (s.shadow) at(0.8f, 0x55000000)
        at(0f, color)
    }

    private fun width(t: String, face: Typeface, size: Float): Float {
        type.typeface = face
        type.textSize = size
        return type.measureText(t)
    }

    private fun fit(t: String, face: Typeface, size: Float, room: Float): Float {
        val w = width(t, face, size)
        return if (w <= room || w == 0f) size else max(8f, size * room / w)
    }

    private fun text(t: String, x: Float, base: Float, size: Float, color: Int, face: Typeface, room: Float) {
        type.typeface = face
        type.textSize = fit(t, face, size, room)
        type.color = color
        if (s.shadow) type.setShadowLayer(3f, 0f, 0.8f, 0x80000000.toInt()) else type.clearShadowLayer()
        c.drawText(t, x, base, type)
    }

    private fun short(v: Double): String =
        if (v >= 1000) (if (v % 1000 == 0.0) "%.0fk" else "%.1fk").format(Locale.getDefault(), v / 1000) else v.roundToInt().toString()

    companion object {
        /** From this height, in dp, the widget has two cards. */
        const val TALL = 132f

        fun describe(s: Style, d: FitData?): String {
            if (d == null) return "Steps today: no data yet"
            val parts = mutableListOf(if (d.steps == null) "No steps yet today" else "${d.steps} of ${s.goal} steps today")
            if (s.showHeart && d.bpm != null) parts += "heart rate ${d.bpm}"
            return parts.joinToString(", ")
        }
    }
}
