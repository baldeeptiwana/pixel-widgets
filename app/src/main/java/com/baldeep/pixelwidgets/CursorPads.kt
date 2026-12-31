package com.baldeep.pixelwidgets

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

enum class PadEdge(val label: String) {
    LEFT("Left"), RIGHT("Right"), TOP("Top"), BOTTOM("Bottom");

    /** Whether it runs from top to bottom. */
    val tall get() = this == LEFT || this == RIGHT
}

/** What a push pad does once it is full. */
enum class PadAct(val label: String) {
    SCREENSHOT("Screenshot"), NOTIFICATIONS("Notifications"), QUICK("Quick Settings"), HOME("Home screen"), BACK("Back"), RECENT("Recent apps"), SPLIT("Split screen"),
    ALL_APPS("All apps"), LIGHT("Flashlight"), PLAY("Play or pause"), NEXT("Next song"), VOLUME("Volume"), LOCK("Lock phone"), POWER("Power menu"), APP("Open an app")
}

/** A strip at an edge of the screen, there while the cursor is. The cursor pushes into it until it is full, and it does its [act]. */
data class PushPad(
    val edge: PadEdge = PadEdge.LEFT,
    /** Where its middle is, in percent of the edge from the top or the left. */
    val place: Int = 50,
    /** In dp. */
    val length: Int = 160,
    val act: PadAct = PadAct.SCREENSHOT,
    /** The package that [PadAct.APP] opens. */
    val app: String? = null,
) {
    /** From where to where it goes along its edge, all of it on the screen. */
    fun span(w: Float, h: Float, dp: Float): ClosedFloatingPointRange<Float> {
        val all = if (edge.tall) h else w
        val long = minOf(length * dp, all * .8f)
        val from = (all * place / 100f - long / 2).coerceIn(0f, all - long)
        return from..from + long
    }

    fun toJson(): JSONObject = JSONObject().put("edge", edge.name).put("place", place).put("length", length).put("act", act.name).put("app", app)

    companion object {
        const val MOST = 8
        val PLACES = 0..100
        val LENGTHS = 60..320

        fun toJson(all: List<PushPad>) = JSONArray(all.map { it.toJson() })

        /** Leaves out what this version of the app doesn't know. */
        fun fromJson(a: JSONArray): List<PushPad> = (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            PushPad(
                PadEdge.entries.firstOrNull { it.name == o.optString("edge") } ?: return@mapNotNull null,
                o.optInt("place", 50).coerceIn(PLACES), o.optInt("length", 160).coerceIn(LENGTHS),
                PadAct.entries.firstOrNull { it.name == o.optString("act") } ?: return@mapNotNull null,
                o.optString("app").ifEmpty { null },
            )
        }.take(MOST)

        /** The place on an edge that is nearest to a spot on a screen of [w] by [h]. */
        fun near(x: Float, y: Float, w: Float, h: Float): Pair<PadEdge, Int> {
            val edge = listOf(PadEdge.LEFT to x, PadEdge.RIGHT to w - x, PadEdge.TOP to y, PadEdge.BOTTOM to h - y).minBy { it.second }.first
            return edge to (100 * if (edge.tall) y / h else x / w).roundToInt().coerceIn(PLACES)
        }

        fun meet(a: PushPad, b: PushPad, w: Float, h: Float): Boolean {
            if (a.edge != b.edge) return false
            val (s, t) = a.span(w, h, 1f) to b.span(w, h, 1f)
            return s.start < t.endInclusive && t.start < s.endInclusive
        }

        /** One more, where there is room, for something that the others don't do. */
        fun next(all: List<PushPad>, w: Float, h: Float): PushPad {
            val act = PadAct.entries.firstOrNull { a -> a != PadAct.APP && all.none { it.act == a } } ?: PadAct.HOME
            val free = listOf(PadEdge.LEFT, PadEdge.RIGHT, PadEdge.BOTTOM, PadEdge.TOP).flatMap { e -> (if (e.tall) listOf(50, 25, 75) else listOf(50)).map { PushPad(e, it, act = act) } }
            return free.firstOrNull { f -> all.none { meet(it, f, w, h) } } ?: free[0]
        }
    }
}

/** How far the cursor has been pushed into one of [pads]. */
class PadPush(private val pads: List<PushPad>, private val w: Float, private val h: Float, private val dp: Float, private val far: Float) {
    private var pushed = 0f
    private var need = far
    /** The one that did its deed, until the cursor has been away from it. */
    private var spent = -1
    /** The one that the cursor is pushed into. */
    var at = -1
        private set
    val full get() = if (at < 0) 0f else (pushed / need).coerceIn(0f, 1f)

    fun reset() { at = -1; pushed = 0f }

    /** How far a place on the screen is from the edge of [p]. */
    private fun away(p: PushPad, s: Spot) = when (p.edge) { PadEdge.LEFT -> s.x; PadEdge.RIGHT -> w - 1 - s.x; PadEdge.TOP -> s.y; PadEdge.BOTTOM -> h - 1 - s.y }
    fun by(p: PushPad, s: Spot, most: Float) = away(p, s) <= most && (if (p.edge.tall) s.y else s.x) in p.span(w, h, dp)

    /** The cursor is at [cursor] and wanted to be at [goal], for a thumb at [thumb]. Gives the pad that has just become full. */
    fun move(cursor: Spot, goal: Spot, thumb: Spot, pace: Float): PushPad? {
        fun beyond(p: PushPad) = maxOf(0f, -away(p, goal))
        if (spent >= 0 && !by(pads[spent], cursor, 40 * dp)) spent = -1
        // A thumb trembles, so a small step back is no farewell
        if (at >= 0 && !by(pads[at], cursor, 10 * dp)) reset()
        val now = pads.indices.firstOrNull { it != spent && by(pads[it], cursor, 0f) && beyond(pads[it]) > 0 }
        if (now != null && now != at) {
            at = now
            pushed = 0f
            // Near its own edge of the screen, the thumb has less room
            need = minOf(far, maxOf(away(pads[now], thumb) * pace * .7f, 24 * dp))
        }
        if (at < 0) return null
        pushed += beyond(pads[at])
        if (pushed < need) return null
        spent = at
        reset()
        return pads[spent]
    }
}

/** For the list in the options. */
fun PushPad.where(): String = "${edge.label} edge, " + when {
    abs(place - 50) <= 10 -> "in the middle"
    edge.tall -> if (place < 50) "high" else "low"
    else -> if (place < 50) "on the left" else "on the right"
}
