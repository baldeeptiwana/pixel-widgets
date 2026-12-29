package com.baldeep.pixelwidgets

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt

enum class CursorShape(val label: String) { ARROW("Arrow"), CLASSIC("Classic"), RING("Ring"), DOT("Dot"), CROSS("Cross") }

enum class CircleLook(val label: String) { TINT("Tinted"), LINE("Outline"), SOLID("Solid"), GLOW("Glow"), DOTS("Dotted") }

/** Draws the cursor and its circle: over the apps, and in the options to show what a choice looks like. */
class CursorPen(private val dp: Float) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }

    /** What it points at is at [x], [y]: the tip of an arrow, or the middle of the others. [scale] is 1 for its usual size. */
    fun cursor(c: Canvas, x: Float, y: Float, shape: CursorShape, color: Int, scale: Float) {
        val u = dp * scale
        // Seen on light and on dark
        val rim = if (Color.luminance(color) > .3f) 0xFF111318.toInt() else Color.WHITE
        c.save()
        c.translate(x, y)
        when (shape) {
            CursorShape.ARROW -> both(c, arrow(u), color, rim)
            CursorShape.CLASSIC -> both(c, classic(u), color, rim)
            CursorShape.DOT -> both(c, Path().apply { addCircle(0f, 0f, 8 * u, Path.Direction.CW) }, color, rim)
            CursorShape.RING -> {
                lines(c, Path().apply { addCircle(0f, 0f, 11 * u, Path.Direction.CW) }, color, rim, 3 * u)
                both(c, Path().apply { addCircle(0f, 0f, 2 * u, Path.Direction.CW) }, color, rim)
            }
            CursorShape.CROSS -> lines(c, Path().apply {
                listOf(0f to -1f, 1f to 0f, 0f to 1f, -1f to 0f).forEach { (i, j) -> moveTo(5 * u * i, 5 * u * j); lineTo(15 * u * i, 15 * u * j) }
            }, color, rim, 3 * u)
        }
        c.restore()
    }

    private fun both(c: Canvas, p: Path, color: Int, rim: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
        c.drawPath(p, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2 * dp
        paint.color = rim
        c.drawPath(p, paint)
    }

    private fun lines(c: Canvas, p: Path, color: Int, rim: Int, thick: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = thick + 3 * dp
        paint.color = rim
        c.drawPath(p, paint)
        paint.strokeWidth = thick
        paint.color = color
        c.drawPath(p, paint)
    }

    /** [r] is its radius in pixels, [clear] how much of it is seen, in percent. */
    fun circle(c: Canvas, x: Float, y: Float, r: Float, look: CircleLook, color: Int, clear: Int) {
        fun of(rgb: Int, alpha: Float) = rgb and 0xFFFFFF or ((alpha * clear / 100f * 255).roundToInt().coerceIn(0, 255) shl 24)
        fun fill(alpha: Float) { paint.style = Paint.Style.FILL; paint.color = of(color, alpha); c.drawCircle(x, y, r, paint) }
        fun line() {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 5 * dp
            paint.color = of(0, .35f)
            c.drawCircle(x, y, r, paint)
            paint.strokeWidth = 3 * dp
            paint.color = of(color, 1f)
            c.drawCircle(x, y, r, paint)
        }
        when (look) {
            CircleLook.TINT -> { fill(.33f); line() }
            CircleLook.LINE -> line()
            CircleLook.SOLID -> fill(.85f)
            CircleLook.GLOW -> {
                paint.style = Paint.Style.FILL
                paint.color = Color.BLACK
                paint.shader = RadialGradient(x, y, r, intArrayOf(of(color, .9f), of(color, .5f), of(color, 0f)), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
                c.drawCircle(x, y, r, paint)
                paint.shader = null
            }
            CircleLook.DOTS -> {
                // As many dots as go around evenly
                val step = (2 * PI * r / (2 * PI * r / (10 * dp)).roundToInt().coerceAtLeast(6)).toFloat()
                paint.pathEffect = DashPathEffect(floatArrayOf(.1f, step - .1f), 0f)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 6 * dp
                paint.color = of(0, .35f)
                c.drawCircle(x, y, r, paint)
                paint.strokeWidth = 4 * dp
                paint.color = of(color, 1f)
                c.drawCircle(x, y, r, paint)
                paint.pathEffect = null
            }
        }
    }

    companion object {
        /** Stands for the color that the phone takes from its wallpaper. */
        const val PHONE = 0

        fun color(ctx: Context, value: Int) = if (value == PHONE) ctx.getColor(android.R.color.system_accent1_200) else value

        /** For the circle while it holds, and the way of a drag: orange, or blue if the circle is much like that. */
        fun held(circle: Int): Int {
            val warm = 0xFFFFB69C.toInt()
            val far = abs(Color.red(circle) - Color.red(warm)) + abs(Color.green(circle) - Color.green(warm)) + abs(Color.blue(circle) - Color.blue(warm))
            return if (far > 110) warm else 0xFF6FA8FF.toInt()
        }

        /** Its tip is at zero. */
        fun arrow(u: Float) = Path().apply {
            moveTo(0f, 0f); lineTo(25 * u, 13 * u); lineTo(13 * u, 16 * u); lineTo(8 * u, 27 * u); close()
        }

        private fun classic(u: Float) = Path().apply {
            moveTo(0f, 0f)
            listOf(0f to 23f, 5.5f to 18f, 9.5f to 27f, 13.5f to 25f, 9.5f to 16.5f, 17f to 16f).forEach { (a, b) -> lineTo(a * u, b * u) }
            close()
        }
    }
}
