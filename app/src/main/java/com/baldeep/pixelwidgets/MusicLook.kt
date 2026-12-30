package com.baldeep.pixelwidgets

import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Shader
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.PathParser
import java.text.BreakIterator
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Where the cover, the words and the buttons go. [size]: the size, in dp, that suits it best. */
enum class MusicLayout(val label: String, val size: Pair<Float, Float>) {
    CORNERS("Around the cover", 186f to 186f),
    OVER("On the cover", 186f to 186f),
    BELOW("Row below", 186f to 186f),
    CARD("Card", 374f to 186f),
    LOOSE("Loose pieces", 374f to 186f),
    BLOCK("Filled block", 374f to 84f),
    BUTTONS("In a row", 374f to 84f),
}

/** Sizes to add the widget in. An app can't resize one that is on the Home screen, so each size is a widget of its own to Android. */
enum class MusicSize(val label: String, val w: Float, val h: Float, val provider: Class<out MusicProvider>) {
    SQUARE("2 by 2", 186f, 186f, MusicProvider::class.java),
    WIDE("4 by 2", 374f, 186f, MusicWideProvider::class.java),
    STRIP("4 by 1", 374f, 84f, MusicStripProvider::class.java),
    SHORT("2 by 1", 186f, 84f, MusicShortProvider::class.java),
}

/** The shape of a cover or a button. */
enum class Form(val label: String) {
    CIRCLE("Circle"), SQUARE("Rounded square"), PILL("Pill"), CLOVER("Clover"), FLOWER("Flower"), LEAF("Leaf"), NONE("Icon only");

    /** Its outline in [r]. Only the pill and the rounded square stretch. */
    fun path(r: RectF, corner: Float = min(r.width(), r.height()) * 0.34f): Path {
        val side = min(r.width(), r.height())
        val box = if (this == SQUARE || this == PILL) r else RectF(r.centerX() - side / 2, r.centerY() - side / 2, r.centerX() + side / 2, r.centerY() + side / 2)
        return when (this) {
            CIRCLE, NONE -> Path().apply { addOval(box, Path.Direction.CW) }
            SQUARE -> Path().apply { addRoundRect(box, min(corner, side / 2), min(corner, side / 2), Path.Direction.CW) }
            PILL -> Path().apply { addRoundRect(box, side / 2, side / 2, Path.Direction.CW) }
            CLOVER -> Path(FolderIcon.outline(IconShape.CLOVER)).apply { transform(Matrix().apply { setRectToRect(RectF(0f, 0f, 50f, 50f), box, Matrix.ScaleToFit.FILL) }) }
            FLOWER -> Path().apply {
                for (i in 0..180) {
                    val a = i * 2 * PI / 180 - PI / 2
                    val k = side / 2 * (0.94 + 0.06 * cos(8 * (a + PI / 2)))
                    val (x, y) = box.centerX() + (k * cos(a)).toFloat() to box.centerY() + (k * sin(a)).toFloat()
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            LEAF -> Path().apply { (side * 0.5f to side * 0.16f).let { (big, small) -> addRoundRect(box, floatArrayOf(big, big, small, small, big, big, small, small), Path.Direction.CW) } }
        }
    }

    companion object {
        /** [NONE]: no cover at all. */
        val covers = listOf(CIRCLE, SQUARE, CLOVER, FLOWER, LEAF, NONE)
    }
}

enum class MusicColors(val label: String) { COVER("From the cover"), WALLPAPER("Wallpaper"), CUSTOM("My own") }

/** The first seven are those that Baldeep saw drawn first. Each can be changed from there. Colors stay, but for the clover's, which are the app icons'. */
val musicPresets: List<Preset> = listOf(
    Preset("Round cover") { it.copy(musicLayout = MusicLayout.CORNERS, coverShape = Form.CIRCLE, playShape = Form.SQUARE, buttonShape = Form.CIRCLE, songProgress = true) },
    Preset("Full cover") { it.copy(musicLayout = MusicLayout.OVER, coverShape = Form.SQUARE, playShape = Form.PILL, buttonShape = Form.PILL, songProgress = false, songText = true) },
    Preset("Clover") {
        it.copy(
            musicLayout = MusicLayout.BELOW, coverShape = Form.CLOVER, playShape = Form.SQUARE, buttonShape = Form.SQUARE, songProgress = false,
            musicColors = MusicColors.CUSTOM, musicMain = Style.music.musicMain, musicOther = Style.music.musicOther,
        )
    },
    Preset("Card") { it.copy(musicLayout = MusicLayout.CARD, coverShape = Form.CIRCLE, playShape = Form.SQUARE, buttonShape = Form.PILL, songProgress = true, songText = true, cardOpacity = 100) },
    Preset("Loose pieces") { it.copy(musicLayout = MusicLayout.LOOSE, coverShape = Form.CIRCLE, playShape = Form.SQUARE, buttonShape = Form.PILL, songProgress = false, songText = true) },
    Preset("Filled block") { it.copy(musicLayout = MusicLayout.BLOCK, coverShape = Form.SQUARE, playShape = Form.SQUARE, buttonShape = Form.NONE, songProgress = true, songText = true, cardOpacity = 100) },
    Preset("Buttons only") { it.copy(musicLayout = MusicLayout.BUTTONS, coverShape = Form.NONE, playShape = Form.PILL, buttonShape = Form.PILL, songProgress = false) },
    // The mixes from the picture of built looks, which Baldeep missed here
    Preset("All clovers") { it.copy(musicLayout = MusicLayout.CORNERS, coverShape = Form.CLOVER, playShape = Form.CLOVER, buttonShape = Form.CLOVER, songProgress = true) },
    Preset("Clover ring") { it.copy(musicLayout = MusicLayout.CORNERS, coverShape = Form.CLOVER, playShape = Form.SQUARE, buttonShape = Form.CIRCLE, songProgress = true) },
    Preset("All flowers") { it.copy(musicLayout = MusicLayout.CORNERS, coverShape = Form.FLOWER, playShape = Form.FLOWER, buttonShape = Form.FLOWER, songProgress = true) },
    Preset("Leaves") { MusicReady.CREAM.on(it).copy(musicLayout = MusicLayout.BELOW, coverShape = Form.LEAF, playShape = Form.LEAF, buttonShape = Form.LEAF, songProgress = true) },
    Preset("Round and full") { it.copy(musicLayout = MusicLayout.OVER, coverShape = Form.CIRCLE, playShape = Form.PILL, buttonShape = Form.PILL, songProgress = true, songText = true) },
    Preset("Plain icons") { it.copy(musicLayout = MusicLayout.OVER, coverShape = Form.SQUARE, playShape = Form.NONE, buttonShape = Form.NONE, songProgress = true, songText = true) },
    Preset("Square ring") { it.copy(musicLayout = MusicLayout.CORNERS, coverShape = Form.SQUARE, playShape = Form.SQUARE, buttonShape = Form.NONE, songProgress = true) },
    Preset("Flower") { it.copy(musicLayout = MusicLayout.BELOW, coverShape = Form.FLOWER, playShape = Form.CLOVER, buttonShape = Form.SQUARE, songProgress = false, musicColors = MusicColors.WALLPAPER) },
)

val Style.showsText get() = songText && musicLayout !in listOf(MusicLayout.CORNERS, MusicLayout.BELOW, MusicLayout.BUTTONS)

/** Whether there is a place to show how far the song is: without a cover, there is no ring. */
val Style.canShowProgress get() = coverShape != Form.NONE || musicLayout in listOf(MusicLayout.CARD, MusicLayout.BLOCK, MusicLayout.OVER)

private fun same(p: MusicPlan) = listOf(p.cover, p.buttons, p.text, p.way, p.card, p.block, p.pill, p.over)

/** The ready-made looks for a widget of this size, those made for it first, and none that comes out like one before it. */
fun looksAt(s: Style, w: Float, h: Float): List<Preset> = musicPresets.distinctBy { one ->
    val look = one.apply(s)
    val p = MusicPlan.of(look, w, h)
    listOf(same(p), look.coverShape.takeIf { p.cover != null }, look.playShape, look.buttonShape.takeIf { p.buttons.size > 1 }, look.musicColors, look.musicMain, look.musicOther, look.musicCard)
}.sortedBy { one -> one.apply(s).musicLayout.size.let { (a, b) -> if (max(a / w, w / a) < 1.35f && max(b / h, h / b) < 1.35f) 0 else 1 } }

/** The placements that differ at this size. Of those that come out the same, the one in use, else the first. */
fun placementsAt(s: Style, w: Float, h: Float): List<MusicLayout> =
    MusicLayout.entries.groupBy { same(MusicPlan.of(s.copy(musicLayout = it), w, h)) }.values.map { all -> s.musicLayout.takeIf { it in all } ?: all.first() }.sorted()

/** Colors to take as they are. The first is the play button's, by which it goes. */
enum class MusicReady(val label: String, val main: Int, val other: Int, val card: Int) {
    RED("Red", 0xFFEF5350.toInt(), 0xFF4A1618.toInt(), 0xFF2A0D0E.toInt()),
    ORANGE("Orange", 0xFFFF9F40.toInt(), 0xFF4B2A0C.toInt(), 0xFF2A1806.toInt()),
    GREEN("Green", 0xFF5CCB8F.toInt(), 0xFF123C2A.toInt(), 0xFF0A231A.toInt()),
    BLUE("Blue", 0xFF6AA8FF.toInt(), 0xFF14315C.toInt(), 0xFF0B1C36.toInt()),
    PURPLE("Purple", 0xFFB39DFF.toInt(), 0xFF33235F.toInt(), 0xFF1D1438.toInt()),
    PINK("Pink", 0xFFF584BC.toInt(), 0xFF501F3B.toInt(), 0xFF2D1121.toInt()),
    WHITE("White", 0xFFF7F7F7.toInt(), 0xFF2B2B2B.toInt(), 0xFF161616.toInt()),
    CREAM("Cream", 0xFFF3EAD2.toInt(), 0xFF0B0B08.toInt(), 0xFF1B1A10.toInt());

    fun on(s: Style) = s.copy(musicColors = MusicColors.CUSTOM, musicMain = main, musicOther = other, musicCard = card)
}

/** All the colors from one that was picked: it is the play button's, and the rest are shades of it that it stands out from. */
fun Style.withColor(c: Int): Style {
    val hsl = FloatArray(3).also { ColorUtils.colorToHSL(c, it) }
    fun shade(l: Float) = ColorUtils.HSLToColor(floatArrayOf(hsl[0], min(hsl[1], 0.55f), l))
    val dark = ColorUtils.calculateLuminance(c) < 0.12
    return copy(musicColors = MusicColors.CUSTOM, musicMain = c, musicOther = shade(if (dark) 0.8f else 0.19f), musicCard = shade(if (dark) 0.92f else 0.1f))
}

enum class Way { NONE, RING, LINE, FILL }

/** Where everything goes in a widget of one size, in dp. */
class MusicPlan(
    /** Null for a widget without one. */
    val cover: RectF?, val buttons: Map<Act, RectF>, val text: RectF? = null, val way: Way = Way.NONE,
    /** Where the ring, line or fill is drawn. */
    val moving: RectF? = null, val card: RectF? = null, val block: RectF? = null, val pill: RectF? = null,
    /** The words and buttons lie on the cover, which is darkened for them. */
    val over: Boolean = false, val times: Boolean = false,
) {
    companion object {
        private fun box(x: Float, y: Float, w: Float, h: Float) = RectF(x, y, x + w, y + h)
        private fun RectF.grown(d: Float) = RectF(left - d, top - d, right + d, bottom + d)
        private const val RING = 7f

        /** In the order of a row. Of too little room, the thumbs go first, then the way back. */
        private fun acts(s: Style, most: Int): List<Act> {
            val all = listOfNotNull(Act.DOWN.takeIf { s.thumbsDown }, Act.PREVIOUS, Act.PLAY, Act.NEXT, Act.UP.takeIf { s.thumbsUp })
            val leave = listOf(Act.DOWN, Act.UP, Act.PREVIOUS, Act.NEXT).filter { it in all }.take(max(0, all.size - most))
            return all - leave.toSet()
        }

        /** Buttons side by side in [r], or one under the other. [end]: against the far end, not in the middle. */
        private fun row(r: RectF, acts: List<Act>, column: Boolean = false, end: Boolean = false, gap: Float = 6f): Map<Act, RectF> {
            val length = if (column) r.height() else r.width()
            val across = if (column) r.width() else r.height()
            fun share(a: Act) = when (a) { Act.PLAY -> 1.35f; Act.UP, Act.DOWN -> 0.88f; else -> 1f }
            fun thick(a: Act) = across * when (a) { Act.PLAY -> 1f; Act.UP, Act.DOWN -> 0.8f; else -> 0.86f }
            val one = (length - gap * (acts.size - 1)) / acts.map(::share).sum()
            // Not stretched beyond what still looks like a button
            val sizes = acts.map { min(one * share(it), thick(it) * if (it == Act.PLAY) 1.25f else 1.08f) }
            var at = (length - sizes.sum() - gap * (acts.size - 1)) * if (end) 1f else 0.5f
            return acts.zip(sizes).associate { (a, size) ->
                // Nor made long and thin
                val t = if (column) thick(a) else min(thick(a), size * 1.45f)
                val b = if (column) box(r.centerX() - t / 2, r.top + at, t, size) else box(r.left + at, r.centerY() - t / 2, size, t)
                at += size + gap
                a to b
            }
        }

        fun of(s: Style, w: Float, h: Float): MusicPlan {
            val ring = if (s.songProgress) RING else 0f
            val way = if (s.songProgress) Way.RING else Way.NONE
            fun ringed(cover: RectF, buttons: Map<Act, RectF>, text: RectF? = null, pill: RectF? = null) =
                MusicPlan(cover, buttons, text, way, cover.grown(RING).takeIf { s.songProgress }, pill = pill)

            val bare = s.coverShape == Form.NONE
            if (w < 116 && h < 116) {
                if (bare) return MusicPlan(null, row(box(0f, 0f, w, h), listOf(Act.PLAY)))
                val side = min(w, h)
                val b = max(side * 0.44f, min(side, 34f))
                val (x, y) = (w - side) / 2 to (h - side) / 2
                return ringed(box(x, y, side, side).grown(-2f - ring), mapOf(Act.PLAY to box(x + side - b, y + side - b, b, b)))
            }
            val slim = h < 116
            val tall = w < 116
            val wide = w >= h * 1.35f
            var layout = s.musicLayout
            if (tall) layout = MusicLayout.BUTTONS
            else if (slim) layout = when (layout) {
                MusicLayout.CARD, MusicLayout.BLOCK -> MusicLayout.BLOCK
                // Only a rounded square can fill a strip
                MusicLayout.OVER -> if (s.coverShape == Form.SQUARE) MusicLayout.OVER else MusicLayout.BUTTONS
                else -> MusicLayout.BUTTONS
            }
            val thumbs = listOfNotNull(Act.DOWN.takeIf { s.thumbsDown }, Act.UP.takeIf { s.thumbsUp })

            when (layout) {
                MusicLayout.CORNERS -> if (bare) {
                    // As around a cover, but closed up
                    val half = min((h - 6) / 2, w * 0.4f)
                    val top = (h - 2 * half - 6) / 2
                    val (first, second) = when (thumbs.size) {
                        0 -> listOf(Act.PREVIOUS, Act.NEXT) to listOf(Act.PLAY)
                        1 -> listOf(Act.PREVIOUS, thumbs[0]) to listOf(Act.PLAY, Act.NEXT)
                        else -> thumbs to listOf(Act.PREVIOUS, Act.PLAY, Act.NEXT)
                    }
                    return MusicPlan(null, row(box(0f, top, w, half), first) + row(box(0f, top + half + 6, w, half), second))
                } else {
                    val side = min(w, h)
                    val (x, y) = (w - side) / 2 to (h - side) / 2
                    val k = side / 186f
                    val end = x + side
                    val low = y + side
                    fun size(d: Float) = max(d * k, 38f)
                    val b = LinkedHashMap<Act, RectF>()
                    val both = s.thumbsUp && s.thumbsDown
                    size(48f).let { d -> if (s.thumbsUp) b[Act.UP] = box(end - d, y, d, d) else if (s.thumbsDown) b[Act.DOWN] = box(end - d, y, d, d) }
                    if (both) {
                        size(48f).let { d -> b[Act.DOWN] = box(x, y, d, d) }
                        size(54f).let { d -> b[Act.PREVIOUS] = box(x, low - d, d, d); b[Act.NEXT] = box(end - d, low - d, d, d) }
                        size(64f).let { d -> b[Act.PLAY] = box(x + (side - d) / 2, low - d, d, d) }
                    } else {
                        size(46f).let { d -> b[Act.PREVIOUS] = box(x, y + 4 * k, d, d) }
                        size(66f).let { d -> b[Act.PLAY] = box(x, low - d, d, d) }
                        size(54f).let { d -> b[Act.NEXT] = box(end - d, low - d, d, d) }
                    }
                    return ringed(box(x, y, side, side).grown(-3f - ring), b)
                }
                MusicLayout.OVER -> {
                    if (slim) {
                        val cover = box(0f, 0f, w, h)
                        val acts = acts(s, ((w * if (s.songText) 0.58f else 0.9f) / 42).toInt().coerceAtLeast(1))
                        val room = if (s.songText) min(w * 0.6f, acts.size * 50f + 14) else w - 28
                        val b = row(box(w - 14 - room, 13f, room, h - 26), acts, end = s.songText)
                        val text = box(18f, 10f, b.values.minOf { it.left } - 26, h - 20).takeIf { s.songText && it.width() > 50 }
                        return MusicPlan(cover, b, text, if (s.songProgress) Way.LINE else Way.NONE, box(18f, h - 13, w - 36, 9f).takeIf { s.songProgress }, over = true)
                    }
                    // Without a cover, a card in its place
                    val full = s.coverShape == Form.SQUARE || bare
                    val cover = if (full) box(0f, 0f, w, h) else min(w, h).let { box((w - it) / 2, (h - it) / 2, it, it) }
                    // The corners of a circle or flower have no cover to lie on
                    val side = if (full) 12f else cover.width() * 0.13f
                    val low = cover.bottom - if (full) 12f else cover.height() * 0.1f
                    val high = (cover.height() * 0.23f).coerceIn(38f, 64f)
                    val line = if (s.songProgress) 14f else 0f
                    val b = LinkedHashMap(row(box(cover.left + side, low - high, cover.width() - 2 * side, high), listOf(Act.PREVIOUS, Act.PLAY, Act.NEXT)))
                    val d = (cover.height() * 0.24f).coerceIn(38f, 52f)
                    val t = if (full) 10f else 0f
                    if (s.thumbsUp) b[Act.UP] = box(cover.right - t - d, cover.top + t, d, d)
                    if (s.thumbsDown) b[Act.DOWN] = box(cover.left + t, cover.top + t, d, d)
                    val words = min(48f, cover.height() * 0.24f)
                    val text = box(cover.left + side + 3, low - high - line - 5 - words, cover.width() - 2 * side - 6, words)
                    return MusicPlan(cover.takeIf { !bare }, b, text.takeIf { s.songText }, if (line > 0) Way.LINE else Way.NONE, box(text.left, low - high - line - 2, text.width(), line).takeIf { line > 0 }, cover.takeIf { bare }, over = !bare)
                }
                MusicLayout.BELOW -> if (bare) {
                    // The thumbs above, where the cover would be
                    val high = min(h * if (thumbs.isEmpty()) 0.8f else 0.56f, w * 0.44f)
                    val low = if (thumbs.isEmpty()) -6f else min(h * 0.38f, w * 0.32f)
                    val top = (h - high - low - 6) / 2
                    return MusicPlan(null, (if (thumbs.isEmpty()) emptyMap() else row(box(0f, top, w, low), thumbs)) + row(box(0f, top + low + 6, w, high), listOf(Act.PREVIOUS, Act.PLAY, Act.NEXT)))
                } else {
                    val high = min(h * 0.36f, w * 0.36f).coerceAtMost(96f)
                    val side = min(w * 0.96f, h - high * 0.68f)
                    val top = (h - side - high * 0.68f) / 2
                    val cover = box((w - side) / 2, top, side, side).grown(-ring)
                    val b = LinkedHashMap(row(box(0f, top + side - high * 0.32f, w, high), listOf(Act.PREVIOUS, Act.PLAY, Act.NEXT)))
                    val d = max(38f, side * 0.33f).coerceAtMost(72f)
                    if (s.thumbsUp) b[Act.UP] = box(min(w - d, cover.right - d * 0.62f), top, d, d)
                    if (s.thumbsDown) b[Act.DOWN] = box(max(0f, cover.left - d * 0.38f), top, d, d)
                    return ringed(cover, b)
                }
                MusicLayout.LOOSE -> if (!wide) {
                    // One under the other: the cover, the words over its lower edge, the buttons
                    val high = min(h * 0.32f, 84f)
                    val words = if (s.songText) min(h * 0.27f, 64f) else 0f
                    val lap = if (bare) 0f else words * 0.4f
                    val side = if (bare) 0f else min(w * 0.9f, h - high - words + lap - 6)
                    val top = max(0f, (h - side - words + lap - high - 6) / 2)
                    val pill = if (s.songText) box(0f, top + side - lap, w, words) else null
                    val from = top + side + words - lap + 6
                    val b = row(box(0f, from, w, high), acts(s, (w / 36).toInt()), gap = 5f)
                    val text = pill?.let { RectF(it.left + it.height() * 0.4f, it.top + 4, it.right - it.height() * 0.4f, it.bottom - 4) }
                    val cover = box((w - side) / 2, top, side, side).grown(-ring)
                    return if (bare) MusicPlan(null, b, text, pill = pill) else ringed(cover, b, text, pill)
                } else {
                    val side = if (bare) 0f else min(h - 4, w * 0.48f)
                    val cover = box(0f, (h - side) / 2, side, side).grown(-ring)
                    val from = side - side * 0.13f
                    val behind = if (bare) 0f else 6f
                    val pill = if (s.songText) box(from - behind, h * 0.09f, w - from + behind, min(h * 0.35f, 84f)) else null
                    val high = min(h * 0.42f, 96f)
                    val top = if (pill == null) (h - high) / 2 else pill.bottom + (h * 0.96f - pill.bottom - high) / 2 + 3
                    val b = row(box(from, top, w - from, high), acts(s, ((w - from) / 36).toInt()))
                    val text = pill?.let { RectF(it.left + it.height() * 0.38f + 4, it.top + 5, it.right - it.height() * 0.32f, it.bottom - 5) }
                    return if (bare) MusicPlan(null, b, text, pill = pill) else ringed(cover, b, text, pill)
                }
                MusicLayout.BUTTONS -> {
                    val column = h >= w * 1.35f
                    if (bare) {
                        if (column && tall || wide || thumbs.isEmpty()) {
                            val most = ((if (column && tall) h else w) / 40).toInt().coerceAtLeast(1)
                            return MusicPlan(null, row(box(0f, 0f, w, h), acts(s, most), column && tall))
                        }
                        // Nearly square: the thumbs under the rest
                        val high = min(h * 0.56f, w * 0.44f)
                        val low = min(h * 0.38f, w * 0.32f)
                        val top = (h - high - low - 6) / 2
                        return MusicPlan(null, row(box(0f, top, w, high), listOf(Act.PREVIOUS, Act.PLAY, Act.NEXT)) + row(box(0f, top + high + 6, w, low), thumbs))
                    }
                    if (!wide && !slim && !tall) {
                        // All the buttons in one row, clear of the cover above them
                        val high = min(h * 0.32f, 84f)
                        val side = min(w * 0.96f, h - high - 8)
                        val top = (h - side - high - 8) / 2
                        return ringed(box((w - side) / 2, top, side, side).grown(-1 - ring), row(box(0f, top + side + 8, w, high), acts(s, (w / 36).toInt()), gap = 5f))
                    }
                    val across = min(w, h)
                    val side = if (column) across - 2 else min(across - 2, w * 0.42f)
                    val cover = box(if (column) (w - side) / 2 else 0f, if (column) 0f else (h - side) / 2, side, side).grown(-1 - ring)
                    val rest = if (column) box(6f, side + 8, w - 12, h - side - 8) else box(side + 8, h * 0.05f, w - side - 8, h * 0.9f)
                    return ringed(cover, row(rest, acts(s, ((if (column) rest.height() else rest.width()) / 40).toInt().coerceAtLeast(1)), column))
                }
                MusicLayout.CARD, MusicLayout.BLOCK -> {
                    val fill = layout == MusicLayout.BLOCK
                    val card = box(0f, 0f, w, h)
                    val block = if (fill) card.grown(-7f) else null
                    val fillWay = if (!s.songProgress) Way.NONE else if (fill) Way.FILL else Way.LINE
                    if (slim) {
                        val side = h - 28
                        val from = if (bare) 20f else 14 + side + 10
                        val acts = acts(s, ((w - from - 12) / 38 * if (s.songText && w > 280) 0.7f else 1f).toInt().coerceAtLeast(1))
                        val room = min(w - from - 12, acts.size * (if (acts.size > 4) 37f else 42f) + 10)
                        val b = row(box(w - 14 - room, 17f, room, h - 34), acts, end = true, gap = 3f)
                        val text = box(from, 12f, b.values.minOf { it.left } - from - 6, h - 24).takeIf { s.songText && it.width() > 50 }
                        return MusicPlan(box(14f, 14f, side, side).takeIf { !bare }, b, text, fillWay, block.takeIf { s.songProgress }, card, block)
                    }
                    val pad = 14f
                    val line = if (fillWay == Way.LINE) 32f else 0f
                    if (wide) {
                        val side = min(h - 2 * pad, w * 0.44f)
                        val from = if (bare) pad + 4 else pad + side + 14
                        val room = w - from - pad
                        val high = min(56f, h * 0.32f)
                        val b = row(box(from, h - pad - high, room, high), acts(s, (room / 34).toInt()), gap = 5f)
                        val top = h - pad - high - line - if (line > 0) 6 else 8
                        return MusicPlan(
                            box(pad, (h - side) / 2, side, side).takeIf { !bare }, b, box(from, pad + 2, room, min(52f, top - pad - 2)).takeIf { s.songText }, fillWay,
                            if (fill) block else box(from, top, room, line).takeIf { s.songProgress }, card, block, times = true,
                        )
                    }
                    val high = min(56f, h * 0.27f)
                    val b = row(box(pad, h - pad - high, w - 2 * pad, high), acts(s, ((w - 2 * pad) / 36).toInt()), gap = 4f)
                    val lineTop = h - pad - high - line - 4
                    val lineBox = if (fill) block else box(pad + 2, lineTop, w - 2 * pad - 4, line)
                    val above = lineTop - pad - 4
                    // Under the cover there is room for the words only when the widget is high
                    if (bare) return MusicPlan(null, b, box(pad + 2, pad + (above - min(above, 60f)) / 2, w - 2 * pad - 4, min(above, 60f)).takeIf { s.songText }, fillWay, lineBox.takeIf { s.songProgress }, card, block, times = true)
                    if (above < 118) {
                        val side = min(above, 84f)
                        return MusicPlan(box(pad, pad, side, side), b, box(pad + side + 10, pad, w - 2 * pad - side - 10, side).takeIf { s.songText }, fillWay, lineBox.takeIf { s.songProgress }, card, block, times = true)
                    }
                    val words = if (s.songText) 50f else 0f
                    val side = min(w - 2 * pad, above - words)
                    return MusicPlan(
                        box((w - side) / 2, pad + (above - words - side) / 2, side, side), b, box(pad + 2, lineTop - words - 2, w - 2 * pad - 4, words - 4).takeIf { s.songText },
                        fillWay, lineBox.takeIf { s.songProgress }, card, block, times = true,
                    )
                }
            }
        }
    }
}

/** The widget's colors. [other] is for all buttons but play. */
class MusicPalette(val card: Int, val main: Int, val onMain: Int, val other: Int, val onOther: Int, val fill: Int, val text: Int) {
    val soft = alpha(text, 0.74f)

    companion object {
        private fun tone(h: Float, s: Float, l: Float) = ColorUtils.HSLToColor(floatArrayOf(h, s, l))

        fun of(ctx: Context, s: Style, cover: Bitmap): MusicPalette {
            val p = when (s.musicColors) {
                MusicColors.COVER -> cover(cover)
                MusicColors.WALLPAPER -> MusicPalette(
                    ctx.getColor(android.R.color.system_accent1_900), ctx.getColor(android.R.color.system_accent1_100), ctx.getColor(android.R.color.system_accent1_900),
                    ctx.getColor(android.R.color.system_accent1_800), ctx.getColor(android.R.color.system_accent1_100), ctx.getColor(android.R.color.system_accent1_700), ctx.getColor(android.R.color.system_accent1_50),
                )
                MusicColors.CUSTOM -> own(s)
            }
            return if (s.ink == 0) p else MusicPalette(p.card, p.main, p.onMain, p.other, p.onOther, p.fill, s.ink)
        }

        /** A color to draw on [c] with: [like] if it can be told from it, else [c] itself made much lighter or darker. */
        private fun on(c: Int, like: Int): Int {
            val full = c or 0xFF000000.toInt()
            if (ColorUtils.calculateContrast(like or 0xFF000000.toInt(), full) >= 4.5) return like
            val (end, part) = if (ColorUtils.calculateContrast(Color.WHITE, full) > ColorUtils.calculateContrast(Color.BLACK, full)) Color.WHITE to 0.88f else Color.BLACK to 0.86f
            // On a middling color only plain black or white can be read
            return mix(c, end, part).takeIf { ColorUtils.calculateContrast(it or 0xFF000000.toInt(), full) >= 4.5 } ?: end
        }

        private fun own(s: Style): MusicPalette {
            val text = on(s.musicCard, s.musicMain)
            return MusicPalette(s.musicCard, s.musicMain, on(s.musicMain, s.musicOther), s.musicOther, on(s.musicOther, s.musicMain), mix(s.musicCard, s.musicMain, 0.24f), text)
        }

        /** Two colors that the cover has most of. The lighter one goes to the play button, the darker one to the rest. */
        fun cover(b: Bitmap): MusicPalette {
            val n = 32
            val px = IntArray(n * n)
            Bitmap.createScaledBitmap(b, n, n, true).getPixels(px, 0, n, 0, 0, n, n)
            val hsl = FloatArray(3)
            // For each of 12 hues: how much there is of it, its direction, its strength and lightness
            val sums = Array(12) { DoubleArray(5) }
            px.forEach {
                ColorUtils.colorToHSL(it, hsl)
                val weight = hsl[1] * (1 - abs(2 * hsl[2] - 1)).toDouble()
                if (weight < 0.06) return@forEach
                val a = Math.toRadians(hsl[0].toDouble())
                val bin = sums[(hsl[0] / 30).toInt() % 12]
                bin[0] += weight; bin[1] += weight * cos(a); bin[2] += weight * sin(a); bin[3] += weight * hsl[1]; bin[4] += weight * hsl[2]
            }
            val first = sums.indices.maxBy { sums[it][0] }
            fun hue(i: Int) = ((Math.toDegrees(atan2(sums[i][2], sums[i][1])) + 360) % 360).toFloat()
            fun strength(i: Int) = (sums[i][3] / sums[i][0]).toFloat()
            // Black, white and gray, with next to no color
            if (sums[first][0] < px.size * 0.012) return MusicPalette(tone(0f, 0f, 0.12f), tone(0f, 0f, 0.88f), tone(0f, 0f, 0.1f), tone(0f, 0f, 0.2f), tone(0f, 0f, 0.92f), tone(0f, 0f, 0.3f), tone(0f, 0f, 0.95f))
            val second = sums.indices.filter { min((it - first + 12) % 12, (first - it + 12) % 12) >= 2 && sums[it][0] > sums[first][0] * 0.18 }.maxByOrNull { sums[it][0] } ?: first
            val (light, dark) = listOf(first, second).sortedByDescending { sums[it][4] / sums[it][0] }.let { it[0] to it[1] }
            val (lh, ls) = hue(light) to strength(light).coerceIn(0.4f, 0.95f)
            val (dh, ds) = hue(dark) to strength(dark).coerceIn(0.22f, 0.5f)
            return MusicPalette(
                card = tone(dh, ds, 0.15f), main = tone(lh, ls, 0.79f), onMain = tone(dh, ds, 0.16f), other = tone(dh, ds, 0.25f),
                onOther = tone(lh, ls, 0.88f), fill = tone(dh, ds, 0.31f), text = tone(lh, ls * 0.7f, 0.94f),
            )
        }
    }
}

/** Covers of our own. Real ones belong to their makers, so previews and pictures never show one. */
object MusicArt {
    /** For previews: an evening by a road. */
    val sample: Bitmap by lazy {
        square { c, p ->
            p.shader = LinearGradient(0f, 0f, 0f, 200f, intArrayOf(0xFF3B1F5B.toInt(), 0xFFC9486B.toInt(), 0xFFFF9A55.toInt()), floatArrayOf(0f, 0.45f, 0.75f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, 200f, 200f, p)
            p.shader = null
            c.drawCircle(104f, 98f, 36f, p.apply { color = 0xFFFFD98A.toInt() })
            fun put(d: String, color: Int) = c.drawPath(PathParser.createPathFromPathData(d), p.apply { this.color = color })
            put("M0,128L38,92L70,122L112,84L156,126L200,98V200H0Z", 0xFF6D2A58.toInt())
            put("M0,150Q60,126 110,146T200,138V200H0Z", 0xFF35163F.toInt())
            put("M92,200L107,146L111,146L132,200Z", 0xCCF7B06A.toInt())
        }
    }

    /** For a song without a cover, and before the first song. */
    val blank: Bitmap by lazy {
        square { c, p ->
            p.shader = LinearGradient(0f, 0f, 200f, 200f, 0xFF39424E.toInt(), 0xFF1C2229.toInt(), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, 200f, 200f, p)
            p.shader = null
            c.translate(46f, 40f)
            c.scale(4.5f, 4.5f)
            c.drawPath(PathParser.createPathFromPathData("M12,3v10.55A4,4 0 1,0 14,17V7h4V3Z"), p.apply { color = 0xFF8D9AA8.toInt() })
        }
    }

    private fun square(draw: (Canvas, Paint) -> Unit) = Bitmap.createBitmap(500, 500, Bitmap.Config.ARGB_8888).also {
        draw(Canvas(it).apply { scale(2.5f, 2.5f) }, Paint(Paint.ANTI_ALIAS_FLAG))
    }
}

/** Draws the widget, in dp: what stays under the ring or line, the ring or line itself, and what lies above. */
class MusicRenderer(private val ctx: Context, private val s: Style, private val song: Song?, cover: Bitmap?, private val note: Pair<String, String>?, private val w: Float, private val h: Float, soft: Float = 1f) {
    private val art = cover ?: MusicArt.blank
    val pal = MusicPalette.of(ctx, s, art)
    private val pen = Pen(ctx, s)
    val plan = MusicPlan.of(s, w, h)

    private val density = ctx.resources.displayMetrics.density
    /** A very large widget is drawn a little softer, as Android drops one whose pictures take too much. */
    private val sharp = min(1f, sqrt(Ticker.room(ctx) * 0.3f / (w * h * density * density * 4))) * soft
    private fun paint(c: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c }

    private fun coverPath(r: RectF, grow: Float = 0f): Path {
        val g = RectF(r.left - grow, r.top - grow, r.right + grow, r.bottom + grow)
        val full = plan.over && s.coverShape == Form.SQUARE
        return if (full) Form.SQUARE.path(g, s.corner.toFloat()) else s.coverShape.path(g, r.width() * 0.26f + grow)
    }

    private fun corner(r: RectF, inner: Float = 0f) = min(max(4f, s.corner - inner), r.height() / 2)

    fun base(): Bitmap = pen.bitmap(w, h, sharp).also { out ->
        val c = pen.canvas(out, sharp)
        val a = s.cardOpacity / 100f
        plan.card?.let { r ->
            // Around a filled block, the card is a dark rim
            val color = if (plan.block != null) mix(pal.card, Color.BLACK, 0.5f) else pal.card
            c.drawRoundRect(r, corner(r), corner(r), paint(alpha(color, a)))
        }
        plan.block?.let { r -> c.drawRoundRect(r, corner(r, 7f), corner(r, 7f), paint(alpha(mix(pal.card, pal.fill, 0.25f), a))) }
    }

    private fun drawCover(c: Canvas) {
        val r = plan.cover ?: return
        c.drawPath(coverPath(r), artIn(r))
        if (!plan.over) return
        val dark = mix(pal.card, Color.BLACK, 0.35f)
        val shade = if (h < 116) LinearGradient(0f, 0f, 0f, h, alpha(dark, 0.72f), alpha(dark, 0.78f), Shader.TileMode.CLAMP)
        else LinearGradient(0f, r.top + r.height() * 0.3f, 0f, r.bottom, intArrayOf(alpha(dark, 0f), alpha(dark, 0.78f), alpha(dark, 0.96f)), floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP)
        c.drawPath(coverPath(r), Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = shade })
    }

    /** The cover, filling [r]. */
    private fun artIn(r: RectF): Paint {
        val k = max(r.width() / art.width, r.height() / art.height)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.shader = BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply { setScale(k, k); postTranslate(r.centerX() - art.width * k / 2, r.centerY() - art.height * k / 2) })
        }
        return p
    }

    /** All of it as one picture, for the settings. */
    fun whole(): Bitmap = base().also { out ->
        val c = Canvas(out)
        plan.moving?.let { r -> progress()?.let { c.drawBitmap(it, r.left * density * sharp, r.top * density * sharp, null) } }
        c.drawBitmap(top(), 0f, 0f, null)
    }

    /** The cover alone, in one shape. */
    fun coverAlone(f: Form, side: Float): Bitmap = pen.bitmap(side, side).also { out ->
        val r = RectF(2f, 2f, side - 2, side - 2)
        pen.canvas(out).drawPath(f.path(r), if (f != Form.NONE) artIn(r) else stroke(0x99FFFFFF.toInt()).apply { strokeWidth = 2f; pathEffect = DashPathEffect(floatArrayOf(7f, 7f), 0f) })
    }

    /** One button alone. A pill is told from a circle by its width. */
    fun buttonAlone(act: Act, side: Float): Bitmap = pen.bitmap(side * 1.4f, side).also { out ->
        val pill = (if (act == Act.PLAY) s.playShape else s.buttonShape) == Form.PILL
        button(pen.canvas(out), act, if (pill) RectF(1f, side * 0.08f, side * 1.4f - 1, side * 0.92f) else RectF(side * 0.2f, 0f, side * 1.2f, side))
    }

    /** The picture for [MusicPlan.moving], or null if there is nothing to show there. */
    fun progress(): Bitmap? {
        val r = plan.moving ?: return null
        val share = song?.share() ?: return null
        return pen.bitmap(r.width(), r.height(), sharp).also { out ->
            val c = pen.canvas(out, sharp)
            c.translate(-r.left, -r.top)
            when (plan.way) {
                Way.RING -> ring(c, share)
                Way.LINE -> line(c, r, share)
                Way.FILL -> {
                    val p = Path().apply { addRoundRect(r, corner(r, 7f), corner(r, 7f), Path.Direction.CW) }
                    p.op(Path().apply { addRect(r.left, r.top, r.left + r.width() * share, r.bottom, Path.Direction.CW) }, Path.Op.INTERSECT)
                    c.drawPath(p, paint(alpha(pal.fill, s.cardOpacity / 100f)))
                }
                Way.NONE -> {}
            }
        }
    }

    private fun stroke(color: Int) = paint(color).apply { style = Paint.Style.STROKE; strokeWidth = 4f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }

    /** Around the cover's own shape, from the top, clockwise. */
    private fun ring(c: Canvas, share: Float) {
        val cover = plan.cover ?: return
        val path = coverPath(cover, 4.5f)
        c.drawPath(path, stroke(0x59000000))
        val m = PathMeasure(path, true)
        val at = FloatArray(2)
        val top = (0 until 240).minBy { i -> m.getPosTan(m.length * i / 240, at, null); at[1] + abs(at[0] - cover.centerX()) * 0.5f } * m.length / 240
        val part = Path()
        val end = top + max(0.5f, m.length * share)
        m.getSegment(top, min(end, m.length), part, true)
        if (end > m.length) m.getSegment(0f, end - m.length, part, top >= m.length - 0.01f)
        c.drawPath(part, stroke(pal.main))
    }

    private fun line(c: Canvas, r: RectF, share: Float) {
        val color = if (plan.over) Color.WHITE else pal.main
        val y = r.top + min(8f, r.height() / 2)
        val (from, to) = r.left + 2 to r.right - 2
        val x = from + (to - from) * share
        if (x + 7 < to) c.drawLine(x + 7, y, to, y, stroke(alpha(color, 0.25f)))
        val high = min(3.4f, r.height() / 2 - 2)
        val wave = Path().apply {
            moveTo(from, y)
            var i = from
            while (i < x) { i = min(x, i + 1f); lineTo(i, y + high * sin((i - from) * 2 * PI / 16).toFloat()) }
        }
        c.drawPath(wave, stroke(color).apply { strokeWidth = 3.6f })
        if (!plan.times || r.height() < 28) return
        val size = 11.5f
        fun time(ms: Long) = (ms / 1000).let { t -> if (t >= 3600) "%d:%02d:%02d".format(t / 3600, t / 60 % 60, t % 60) else "%d:%02d".format(t / 60, t % 60) }
        pen.text(c, time(song!!.now()), r.left, r.top + 27, size, pal.soft, 1)
        time(song.length).let { pen.text(c, it, r.right - pen.width(it, 1, size), r.top + 27, size, pal.soft, 1) }
    }

    fun top(): Bitmap = pen.bitmap(w, h, sharp).also { out ->
        val c = pen.canvas(out, sharp)
        fun pill() = plan.pill?.let { r -> c.drawRoundRect(r, r.height() / 2, r.height() / 2, paint(pal.other)) }
        // Beside the cover it comes out from under it. Below, its words would lie on the cover
        val above = (plan.pill?.left ?: 0f) < (plan.cover?.left ?: 0f)
        if (!above) pill()
        drawCover(c)
        if (above) pill()
        plan.text?.let { words(c, it) }
        plan.buttons.forEach { (act, r) -> button(c, act, r) }
        if (plan.text == null && note != null) {
            // With no room for words, what is wrong stands on the cover
            val on = plan.cover ?: RectF(0f, 0f, w, h)
            val size = pen.fit(note.first, 1, 13f, on.width() * 0.8f)
            val wide = pen.width(note.first, 1, size) + 18
            val r = RectF(on.centerX() - wide / 2, on.centerY() - 13, on.centerX() + wide / 2, on.centerY() + 13)
            c.drawRoundRect(r, 13f, 13f, paint(0xE6101010.toInt()))
            pen.text(c, note.first, r.left + 9, r.centerY() + size * 0.36f, size, Color.WHITE, 1)
        }
    }

    private fun words(c: Canvas, r: RectF) {
        val (title, artist) = note ?: (song?.let { it.title to it.artist } ?: return)
        val text = if (s.ink != 0) s.ink else if (plan.over) Color.WHITE else if (plan.pill != null) pal.onOther else pal.text
        val big = (min(18f, r.height() * 0.42f) * s.scale / 100f).let { if (note == null) it else pen.fit(title, s.weight, it, r.width()) }
        val small = big * 0.78f
        val gap = big * 0.3f
        val all = big * 0.74f + if (artist.isEmpty()) 0f else gap + small
        val y = r.top + (r.height() - all) / 2 + big * 0.74f
        c.save()
        c.clipRect(r.left - 2, r.top - 6, r.right + 2, r.bottom + 6)
        pen.text(c, cut(title, s.weight, big, r.width()), r.left, y, big, text, s.weight)
        if (artist.isNotEmpty()) pen.text(c, cut(artist, min(1, s.weight), small, r.width()), r.left, y + gap + small * 0.8f, small, alpha(text, 0.76f), min(1, s.weight))
        c.restore()
    }

    /** Shortened between whole letters, as in some scripts one letter is made of several characters. */
    private fun cut(t: String, weight: Int, size: Float, room: Float): String {
        if (pen.width(t, weight, size) <= room) return t
        val ends = BreakIterator.getCharacterInstance().apply { setText(t) }
        var end = ends.last()
        while (end > 0 && pen.width(t.take(end).trimEnd() + "…", weight, size) > room) end = ends.previous()
        return t.take(max(0, end)).trimEnd() + "…"
    }

    private fun button(c: Canvas, act: Act, r: RectF) {
        val form = if (act == Act.PLAY) s.playShape else s.buttonShape
        val on = act == Act.UP && song?.thumb == Thumb.UP || act == Act.DOWN && song?.thumb == Thumb.DOWN
        val strong = act == Act.PLAY || on
        // Around the cover, next is as strong as play, as it is the one used most
        val main = strong || act == Act.NEXT && plan.cover != null && s.musicLayout == MusicLayout.CORNERS && plan.buttons[Act.PLAY]!!.centerX() < w / 2 && h >= 116 && w >= 116
        val back = if (main) pal.main else if (plan.over) alpha(mix(pal.other, Color.WHITE, 0.12f), 0.86f) else pal.other
        val can = song == null || !song.live || when (act) { Act.UP -> song.canUp; Act.DOWN -> song.canDown; else -> true }
        val bare = form == Form.NONE
        if (!bare) c.drawPath(form.path(r), paint(back))
        val ink = if (!bare) (if (main) pal.onMain else pal.onOther) else if (strong) pal.main else if (plan.card != null) pal.text else Color.WHITE
        val side = min(r.width(), r.height()) * if (bare) 0.62f else 0.5f
        c.save()
        c.translate(r.centerX() - side / 2, r.centerY() - side / 2)
        c.scale(side / 24, side / 24)
        val p = paint(if (can) ink else alpha(ink, 0.4f))
        if (bare && plan.card == null) p.setShadowLayer(3f, 0f, 1f, 0x99000000.toInt())
        when (act) {
            Act.PLAY -> c.drawPath(if (song?.playing == true) PAUSE else PLAY, p)
            Act.NEXT -> c.drawPath(NEXT, p)
            Act.PREVIOUS -> { c.scale(-1f, 1f, 12f, 12f); c.drawPath(NEXT, p) }
            Act.UP, Act.DOWN -> {
                if (act == Act.DOWN) c.rotate(180f, 12f, 12f)
                c.drawPath(THUMB, if (on) p else p.apply { style = Paint.Style.STROKE; strokeWidth = 2f; strokeJoin = Paint.Join.ROUND })
            }
        }
        c.restore()
    }

    private companion object {
        fun icon(d: String): Path = PathParser.createPathFromPathData(d)
        val PLAY = icon("M7.5,4.9V19.1A0.9,0.9 0 0,0 8.9,19.9L19.8,12.8A0.95,0.95 0 0,0 19.8,11.2L8.9,4.1A0.9,0.9 0 0,0 7.5,4.9Z")
        val PAUSE = icon("M6.5,5H10.3V19H6.5ZM13.7,5H17.5V19H13.7Z")
        val NEXT = icon("M5,5.9V18.1A0.8,0.8 0 0,0 6.2,18.8L15.2,12.7A0.85,0.85 0 0,0 15.2,11.3L6.2,5.2A0.8,0.8 0 0,0 5,5.9ZM16.6,5H19.2V19H16.6Z")
        val THUMB = icon("M3,10.5H7V20H3ZM7,10.5L12,3.6C13,2.7 14.7,3.4 14.6,4.9L13.9,9.2H19.2A1.9,1.9 0 0,1 21.1,11.5L19.7,18.4A2,2 0 0,1 17.7,20H7Z")
    }
}

object MusicViews {
    private val zones = mapOf(
        Act.PREVIOUS to R.id.tap_previous, Act.PLAY to R.id.tap_play, Act.NEXT to R.id.tap_next, Act.UP to R.id.tap_up, Act.DOWN to R.id.tap_down,
    )

    private fun RemoteViews.place(id: Int, r: RectF) {
        setViewLayoutWidth(id, r.width(), TypedValue.COMPLEX_UNIT_DIP)
        setViewLayoutHeight(id, r.height(), TypedValue.COMPLEX_UNIT_DIP)
        setViewLayoutMargin(id, RemoteViews.MARGIN_LEFT, r.left, TypedValue.COMPLEX_UNIT_DIP)
        setViewLayoutMargin(id, RemoteViews.MARGIN_TOP, r.top, TypedValue.COMPLEX_UNIT_DIP)
        setViewVisibility(id, View.VISIBLE)
    }

    /** [sample]: for the app's previews, a made-up song while there is no real one. */
    fun build(ctx: Context, s: Style, w: Float, h: Float, sample: Boolean = false): RemoteViews {
        val allowed = Music.allowed(ctx)
        val (real, cover) = if (allowed) Music.shown(ctx, s.musicApp) else null to null
        val made = sample && real == null
        val note = when {
            made || real != null -> null
            !allowed -> "Allow access" to "Tap to set it up"
            else -> "Nothing yet" to "Tap to play a song"
        }
        return build(ctx, s, w, h, if (made) Song.sample else real, if (made) MusicArt.sample else cover, note, allowed)
    }

    fun build(ctx: Context, s: Style, w: Float, h: Float, song: Song?, cover: Bitmap?, note: Pair<String, String>?, allowed: Boolean): RemoteViews {
        val root = RemoteViews(ctx.packageName, R.layout.music_root)
        val draw = MusicRenderer(ctx, s, song, cover, note, w, h)
        root.setImageViewBitmap(R.id.base, draw.base())
        root.setImageViewBitmap(R.id.top, draw.top())
        putProgress(root, draw)
        val open = if (allowed) Music.open(ctx, s.musicApp) else Tap.intent(ctx, Tap.SETTINGS)
        root.setOnClickPendingIntent(android.R.id.background, open)
        root.place(R.id.tap_cover, listOfNotNull(draw.plan.cover, draw.plan.text).reduceOrNull { a, b -> RectF(a).apply { union(b) } } ?: RectF(0f, 0f, w, h))
        root.setOnClickPendingIntent(R.id.tap_cover, open)
        root.setContentDescription(R.id.tap_cover, note?.first ?: song?.let { it.title + if (it.artist.isEmpty()) "" else ", " + it.artist })
        zones.forEach { (act, id) ->
            val r = draw.plan.buttons[act] ?: return@forEach root.setViewVisibility(id, View.GONE)
            root.place(id, r)
            val can = song?.live == true && when (act) { Act.UP -> song.canUp; Act.DOWN -> song.canDown; else -> true }
            root.setOnClickPendingIntent(id, if (can) Music.tap(ctx, s.musicApp, act) else open)
            val on = act == Act.UP && song?.thumb == Thumb.UP || act == Act.DOWN && song?.thumb == Thumb.DOWN
            root.setContentDescription(id, if (act == Act.PLAY && song?.playing == true) "Pause" else act.says + if (on) ", on" else "")
        }
        return root
    }

    private fun putProgress(root: RemoteViews, draw: MusicRenderer) {
        val picture = draw.progress()
        val r = draw.plan.moving
        if (picture == null || r == null) return root.setViewVisibility(R.id.progress, View.GONE)
        root.place(R.id.progress, r)
        root.setImageViewBitmap(R.id.progress, picture)
    }

    private val steps = ConcurrentHashMap<Int, Int>()
    fun drawnWhole(id: Int) { steps[id] = 0 }

    /** Moves the ring or line alone. As in [Ticker.most], the whole widget is sent anew before the replaced pictures take up the room. */
    fun updateProgress(ctx: Context, id: Int) {
        val s = Styles.load(ctx, Kind.MUSIC, id)
        if (!s.songProgress) return
        val (w, h) = Widgets.size(ctx, id)
        val (song, cover) = Music.shown(ctx, s.musicApp)
        if (song?.share() == null) return
        val draw = MusicRenderer(ctx, s, song, cover, null, w, h)
        val r = draw.plan.moving ?: return
        val dots = ctx.resources.displayMetrics.density.let { it * it * 4 }
        val room = Ticker.room(ctx) * 0.8f - 2 * w * h * dots
        val since = (steps[id] ?: 0) + 1
        if (since > (room / (r.width() * r.height() * dots)).toInt().coerceIn(0, 40)) return Widgets.update(ctx, Kind.MUSIC, id)
        steps[id] = since
        val root = RemoteViews(ctx.packageName, R.layout.music_root)
        putProgress(root, draw)
        AppWidgetManager.getInstance(ctx).partiallyUpdateAppWidget(id, root)
    }

    fun updateAll(ctx: Context) = Widgets.ids(ctx, Kind.MUSIC).forEach { Widgets.update(ctx, Kind.MUSIC, it) }
}
