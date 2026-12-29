package com.baldeep.pixelwidgets

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.core.graphics.PathParser
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** An app that can be in a folder. [id] is its component, as one package can have several entries in the app list. */
data class FolderApp(val id: String, val name: String)

object FolderApps {
    /** Every app in the phone's app list, by name. */
    fun all(ctx: Context): List<FolderApp> {
        val pm = ctx.packageManager
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { FolderApp(ComponentName(it.activityInfo.packageName, it.activityInfo.name).flattenToShortString(), it.loadLabel(pm).toString()) }
            .distinctBy { it.id }
            .sortedBy { it.name.lowercase() }
    }

    /** The app, or null if it is not installed any more or turned off. */
    fun find(ctx: Context, id: String): FolderApp? {
        val pm = ctx.packageManager
        val c = ComponentName.unflattenFromString(id) ?: return null
        return try {
            FolderApp(id, pm.getActivityInfo(c, 0).loadLabel(pm).toString())
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
    }

    /** Changes when the app is updated, and perhaps its icon with it. */
    fun stamp(ctx: Context, id: String): Long = try {
        ctx.packageManager.getPackageInfo(id.substringBefore('/'), 0).lastUpdateTime
    } catch (e: PackageManager.NameNotFoundException) {
        0
    }
}

/** Draws an app's icon in the folder's colors and shape. */
object FolderIcon {
    private const val WORK = 192
    private val cache = LruCache<String, Bitmap>(300)

    /** The outline of a shape, in a square of 50. */
    internal fun outline(shape: IconShape): Path = when (shape) {
        IconShape.CLOVER -> PathParser.createPathFromPathData(
            "M14,0C20,0 21,3 25,3C29,3 30,0 36,0C44,0 50,6 50,14C50,20 47,21 47,25C47,29 50,30 50,36C50,44 44,50 36,50" +
                "C30,50 29,47 25,47C21,47 20,50 14,50C6,50 0,44 0,36C0,30 3,29 3,25C3,21 0,20 0,14C0,6 6,0 14,0Z"
        )
        IconShape.CIRCLE -> Path().apply { addOval(0f, 0f, 50f, 50f, Path.Direction.CW) }
        IconShape.SQUARE -> Path().apply { addRoundRect(0f, 0f, 50f, 50f, 14f, 14f, Path.Direction.CW) }
    }

    /** The shape's color and the drawing's color. Null: the app's own colors. */
    fun colors(ctx: Context, s: Style): Pair<Int, Int>? = when (s.iconColors) {
        IconColors.CREAM -> BLACK to CREAM
        IconColors.WALLPAPER -> ctx.getColor(android.R.color.system_accent1_900) to ctx.getColor(android.R.color.system_accent1_100)
        IconColors.ORIGINAL -> null
        IconColors.CUSTOM -> pick(ctx, s.iconBack, BLACK, android.R.color.system_accent1_900) to pick(ctx, s.iconFront, CREAM, android.R.color.system_accent1_100)
    }

    private fun pick(ctx: Context, c: Int, auto: Int, wall: Int) = if (c == AUTO) auto else if (c == FROM_WALLPAPER) ctx.getColor(wall) else c

    fun draw(ctx: Context, s: Style, id: String, px: Int): Bitmap {
        val colors = colors(ctx, s)
        val key = "$id ${FolderApps.stamp(ctx, id)} $colors ${s.iconShape} $px"
        cache.get(key)?.let { return it }
        val icon = try {
            ctx.packageManager.getActivityIcon(ComponentName.unflattenFromString(id)!!)
        } catch (e: PackageManager.NameNotFoundException) {
            ctx.packageManager.defaultActivityIcon
        }
        return draw(icon, s.iconShape, colors, px).also { cache.put(key, it) }
    }

    fun draw(icon: Drawable, shape: IconShape, colors: Pair<Int, Int>?, px: Int): Bitmap {
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val path = Path(outline(shape)).apply { transform(Matrix().apply { setScale(px / 50f, px / 50f) }) }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        val smooth = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val all = RectF(0f, 0f, px.toFloat(), px.toFloat())
        if (colors == null) {
            // The app's own picture, cut to the shape. An old icon with a shape of its own lies on white.
            val picture = if (icon is AdaptiveIconDrawable) visible(icon.background, icon.foreground) else Bitmap.createBitmap(WORK, WORK, Bitmap.Config.ARGB_8888).also {
                Canvas(it).apply { drawColor(Color.WHITE); put(icon, 0.14f) }
            }
            c.drawPath(path, fill.apply { color = Color.WHITE })
            c.drawBitmap(picture, null, all, smooth.apply { xfermode = android.graphics.PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) })
            return out
        }
        c.drawPath(path, fill.apply { color = colors.first })
        smooth.colorFilter = PorterDuffColorFilter(colors.second, PorterDuff.Mode.SRC_IN)
        c.drawBitmap(glyph(icon), null, all, smooth)
        return out
    }

    /** The app's own one-color drawing, or one made from its icon, as an alpha channel. */
    fun glyph(icon: Drawable): Bitmap {
        if (icon !is AdaptiveIconDrawable) return simplify(Bitmap.createBitmap(WORK, WORK, Bitmap.Config.ARGB_8888).also { Canvas(it).put(icon, 0.18f) })
        icon.monochrome?.let { return visible(it) }
        return simplify(visible(icon.background, icon.foreground))
    }

    private fun Canvas.put(d: Drawable, inset: Float) {
        val i = (WORK * inset).roundToInt()
        d.setBounds(i, i, WORK - i, WORK - i)
        d.draw(this)
    }

    /** Layers of an adaptive icon are half as large again as the part that shows. */
    private fun visible(vararg layers: Drawable?): Bitmap = Bitmap.createBitmap(WORK, WORK, Bitmap.Config.ARGB_8888).also { b ->
        val c = Canvas(b)
        layers.filterNotNull().forEach { c.put(it, -0.25f) }
    }

    /**
     * What stands out from the icon's ground becomes the drawing. The ground is the color found most; how far a point
     * is from it decides how solid it is, so that inner lines stay. With nothing to tell apart, the outline is used.
     */
    fun simplify(b: Bitmap): Bitmap {
        val n = b.width
        val px = IntArray(n * n).also { b.getPixels(it, 0, n, 0, 0, n, n) }
        val seen = HashMap<Int, Int>()
        px.forEach { if (Color.alpha(it) > 200) { val k = it shr 4 and 0x0F0F0F; seen[k] = (seen[k] ?: 0) + 1 } }
        val most = seen.maxByOrNull { it.value }?.key ?: return b
        val ground = Color.rgb((most shr 16 and 15) * 17, (most shr 8 and 15) * 17, (most and 15) * 17)
        val far = IntArray(px.size) {
            val c = px[it]
            val d = max(abs(Color.red(c) - Color.red(ground)), max(abs(Color.green(c) - Color.green(ground)), abs(Color.blue(c) - Color.blue(ground))))
            max(0, d - 24) * Color.alpha(c) / 255
        }
        // Not the very farthest point, as one bright dot would make all else faint
        val top = far.sortedArray()[(far.size * 0.995f).toInt()]
        val part = far.count { it > top / 2 } / far.size.toFloat()
        val alphas = if (top < 24 || part < 0.005f) IntArray(px.size) { Color.alpha(px[it]) } else IntArray(px.size) { (far[it] * 255 / max(1, top * 7 / 10)).coerceAtMost(255) }
        return centered(Bitmap.createBitmap(IntArray(px.size) { Color.argb(alphas[it], 255, 255, 255) }, n, n, Bitmap.Config.ARGB_8888), alphas)
    }

    /** Brings a drawing to the middle, and to the size that apps give their own one-color icons. */
    private fun centered(b: Bitmap, alphas: IntArray): Bitmap {
        val n = b.width
        val on = alphas.indices.filter { alphas[it] > 96 }
        if (on.isEmpty()) return b
        val box = android.graphics.Rect(on.minOf { it % n }, on.first() / n, on.maxOf { it % n } + 1, on.last() / n + 1)
        val k = n * 0.58f / max(box.width(), box.height())
        val (w, h) = box.width() * k / 2 to box.height() * k / 2
        return Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawBitmap(b, box, RectF(n / 2f - w, n / 2f - h, n / 2f + w, n / 2f + h), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        }
    }

    private const val BLACK = 0xFF050505.toInt()
    private const val CREAM = 0xFFF4EEDD.toInt()
}
