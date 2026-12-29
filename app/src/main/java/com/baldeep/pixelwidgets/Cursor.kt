package com.baldeep.pixelwidgets

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.hypot

/** Which edges have a handle. */
enum class CursorEdge(val label: String) {
    LEFT("Left"), RIGHT("Right"), BOTH("Both"), /** For those who call the cursor in another way. */ NONE("No handle");

    val left get() = this == LEFT || this == BOTH
    val right get() = this == RIGHT || this == BOTH
}

/** What comes of holding the circle and then sliding it. */
enum class CursorSlide(val label: String) {
    /** Presses long before it moves, as is needed to pick up an icon. */
    DRAG("Pick up and drag"),
    /** Moves at once, as is needed to scroll or to turn a page. */
    SWIPE("Swipe")
}

/** The choices for the one-handed cursor. */
data class CursorStyle(
    /** Whether the person wants it. It works only if Android lets it, too. */
    val on: Boolean = false,
    val edge: CursorEdge = CursorEdge.RIGHT,
    /** Where the middle of the handle is, in percent of the screen from its top. */
    val place: Int = 52,
    /** How far the cursor goes, in tenths of the way of the thumb. */
    val pace: Int = 26,
    val slide: CursorSlide = CursorSlide.DRAG,
    /** A quick flick on the handle goes back, as it does on the rest of the edge. */
    val flick: Boolean = true,
    /** The handle's length and the width of the strip that feels the thumb, in dp. */
    val tall: Int = 160,
    val wide: Int = 20,
    /** The width of the circle, in dp. */
    val circle: Int = 104,
    /** A button that floats over all apps and calls the cursor. */
    val float: Boolean = false,
    /** The middle of that button, in thousandths of the screen. */
    val floatX: Int = 920,
    val floatY: Int = 700,
) {
    /** For a backup, which leaves out whether it is on: that needs Android's permission on each phone. */
    fun toJson(): JSONObject = JSONObject().put("edge", edge.name).put("place", place).put("pace", pace).put("slide", slide.name).put("flick", flick)
        .put("tall", tall).put("wide", wide).put("circle", circle).put("float", float).put("floatX", floatX).put("floatY", floatY)

    companion object {
        val PLACES = 10..90
        val PACES = 14..40
        /** Android gives an app at most 200 dp of an edge. */
        val TALLS = 60..200
        val WIDES = 12..48
        val CIRCLES = 64..168
        private val ALL = 0..1000

        private fun of(on: Boolean, edge: String?, place: Int, pace: Int, slide: String?, flick: Boolean, number: (String, Int) -> Int, float: Boolean) = CursorStyle(
            on, CursorEdge.entries.firstOrNull { it.name == edge } ?: CursorEdge.RIGHT, place.coerceIn(PLACES), pace.coerceIn(PACES),
            CursorSlide.entries.firstOrNull { it.name == slide } ?: CursorSlide.DRAG, flick,
            number("tall", 160).coerceIn(TALLS), number("wide", 20).coerceIn(WIDES), number("circle", 104).coerceIn(CIRCLES),
            float, number("floatX", 920).coerceIn(ALL), number("floatY", 700).coerceIn(ALL),
        )

        fun fromJson(o: JSONObject) = of(false, o.optString("edge"), o.optInt("place", 52), o.optInt("pace", 26), o.optString("slide"), o.optBoolean("flick", true), o::optInt, o.optBoolean("float"))

        fun prefs(ctx: Context): SharedPreferences = ctx.getSharedPreferences("cursor", Context.MODE_PRIVATE)

        fun load(ctx: Context) = prefs(ctx).let { p ->
            of(p.getBoolean("on", false), p.getString("edge", null), p.getInt("place", 52), p.getInt("pace", 26), p.getString("slide", null), p.getBoolean("flick", true), p::getInt, p.getBoolean("float", false))
        }

        fun save(ctx: Context, s: CursorStyle) = prefs(ctx).edit()
            .putBoolean("on", s.on).putString("edge", s.edge.name).putInt("place", s.place).putInt("pace", s.pace).putString("slide", s.slide.name).putBoolean("flick", s.flick)
            .putInt("tall", s.tall).putInt("wide", s.wide).putInt("circle", s.circle).putBoolean("float", s.float).putInt("floatX", s.floatX).putInt("floatY", s.floatY).apply()
    }
}

data class Spot(val x: Float, val y: Float)

/** What the thumb asked for. */
sealed interface Deed {
    data class Tap(val at: Spot) : Deed
    /** A touch on the handle that was meant for what lies under it. */
    data class Through(val at: Spot) : Deed
    data class Hold(val at: Spot) : Deed
    /** [ms] is the time that the thumb took. */
    data class Drag(val path: List<Spot>, val ms: Long) : Deed
    data object Back : Deed
    data object Notifications : Deed
}

/**
 * Turns the thumb's touches into a cursor and its deeds. It knows nothing of Android: places are in pixels of the whole
 * screen, times in milliseconds. After each touch, [wake] says when to call [time], if at all.
 */
class CursorHand(private val style: CursorStyle, private val w: Float, private val h: Float, /** Pixels in a dp. */ private val dp: Float, /** The height of the status bar. */ private val top: Float) {
    private enum class Phase { NONE, HANDLE, PRESS, MOVE, HELD, DRAG }

    private var phase = Phase.NONE
    private var start = Spot(0f, 0f)
    private var last = start
    private var began = 0L
    /** Whether the thumb came from the right. */
    private var right = style.edge != CursorEdge.LEFT
    private var trail = mutableListOf<Spot>()

    /** Whether there is a cursor on the screen. */
    var shown = false
        private set
    var cursor = Spot(0f, 0f)
        private set
    var circle = Spot(0f, 0f)
        private set
    var wake: Long? = null
        private set
    val held get() = phase == Phase.HELD || phase == Phase.DRAG
    /** Where a drag will go. */
    val path: List<Spot> get() = trail

    fun hide() {
        shown = false
        phase = Phase.NONE
        trail = mutableListOf()
        wake = null
    }

    /** Brings the cursor without a swipe, with the circle [at] a place, or where a thumb is likely to be. */
    fun summon(now: Long, at: Spot? = null) {
        hide()
        right = if (at != null) at.x > w / 2 else style.edge != CursorEdge.LEFT
        last = at ?: Spot(if (right) w - 80 * dp else 80 * dp, h * .62f)
        call()
        wake = now + REST
    }

    fun handleDown(x: Float, y: Float, now: Long, right: Boolean = style.edge != CursorEdge.LEFT) {
        hide()
        this.right = right
        begin(x, y, now, Phase.HANDLE)
        wake = now + CALL
    }

    fun handleMove(x: Float, y: Float, now: Long) {
        if (phase != Phase.HANDLE) return
        if (shown) steer(x, y) else {
            last = Spot(x, y)
            // Without the flick there is nothing to wait for
            if (inward() > REACH * dp && (!style.flick || now - began >= CALL)) call()
        }
    }

    fun handleUp(x: Float, y: Float, now: Long): Deed? {
        if (phase != Phase.HANDLE) return null
        handleMove(x, y, now)
        phase = Phase.NONE
        if (shown) {
            wake = now + REST
            return null
        }
        wake = null
        return when {
            inward() > REACH * dp -> Deed.Back
            hypot(x - start.x, y - start.y) < SLOP * dp -> Deed.Through(start)
            else -> null
        }
    }

    fun circleDown(x: Float, y: Float, now: Long) {
        if (!shown) return
        begin(x, y, now, Phase.PRESS)
        wake = now + HOLD
    }

    fun circleMove(x: Float, y: Float) {
        val far = hypot(x - start.x, y - start.y) >= SLOP * dp
        when (phase) {
            // From here on, so that the cursor doesn't jump by what it took to tell a slide from a tap
            Phase.PRESS -> if (far) { phase = Phase.MOVE; wake = null; last = Spot(x, y) }
            Phase.MOVE -> steer(x, y)
            Phase.HELD -> if (far) { phase = Phase.DRAG; last = Spot(x, y) }
            Phase.DRAG -> {
                steer(x, y)
                if (trail.last().let { hypot(cursor.x - it.x, cursor.y - it.y) } >= 2 * dp) trail += cursor
            }
            else -> {}
        }
    }

    fun circleUp(now: Long): Deed? {
        val deed = when (phase) {
            Phase.PRESS -> if (cursor.y < top) Deed.Notifications else Deed.Tap(cursor)
            Phase.HELD -> Deed.Hold(cursor)
            Phase.DRAG -> if (trail.size > 1) Deed.Drag(if (trail.last() == cursor) trail else trail + cursor, now - began - HOLD) else Deed.Hold(cursor)
            else -> null
        }
        phase = Phase.NONE
        trail = mutableListOf()
        wake = if (shown) now + REST else null
        return deed
    }

    /** What happens without a touch. True if there is something new to see. */
    fun time(now: Long): Boolean {
        if (now < (wake ?: return false)) return false
        wake = null
        when (phase) {
            Phase.HANDLE -> if (inward() > REACH * dp) call() else return false
            Phase.PRESS -> {
                phase = Phase.HELD
                trail = mutableListOf(cursor)
            }
            Phase.NONE -> hide()
            else -> return false
        }
        return true
    }

    /** Keeps the cursor for a while longer, after a deed that took its time. */
    fun rest(now: Long) { if (shown && phase == Phase.NONE) wake = now + REST }

    private fun begin(x: Float, y: Float, now: Long, p: Phase) {
        start = Spot(x, y)
        last = start
        began = now
        phase = p
    }

    private fun inward() = if (right) start.x - last.x else last.x - start.x

    private fun call() {
        shown = true
        wake = null
        circle = last
        cursor = Spot((last.x + (if (right) -70 else 70) * dp).coerceIn(0f, w - 1), (last.y - 150 * dp).coerceIn(0f, h - 1))
    }

    private fun steer(x: Float, y: Float) {
        val pace = style.pace / 10f
        cursor = Spot((cursor.x + (x - last.x) * pace).coerceIn(0f, w - 1), (cursor.y + (y - last.y) * pace).coerceIn(0f, h - 1))
        circle = Spot((circle.x + x - last.x).coerceIn(0f, w - 1), (circle.y + y - last.y).coerceIn(0f, h - 1))
        last = Spot(x, y)
    }

    companion object {
        /** Until then, a swipe from the handle may still be a flick. */
        const val CALL = 200L
        const val HOLD = 450L
        /** The cursor goes away after this. */
        const val REST = 4000L
        private const val SLOP = 8
        private const val REACH = 24
    }
}

/** Whether a touch along [path] would meet the circle around [middle], where the app's own window would catch it. */
fun meets(path: List<Spot>, middle: Spot, half: Float): Boolean {
    fun inside(s: Spot) = abs(s.x - middle.x) <= half && abs(s.y - middle.y) <= half
    if (path.any(::inside)) return true
    return path.zipWithNext().any { (a, b) ->
        val steps = (hypot(b.x - a.x, b.y - a.y) / half).toInt() + 1
        (1 until steps).any { i -> inside(Spot(a.x + (b.x - a.x) * i / steps, a.y + (b.y - a.y) * i / steps)) }
    }
}
