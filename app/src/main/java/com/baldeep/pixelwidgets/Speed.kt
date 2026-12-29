package com.baldeep.pixelwidgets

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

enum class SpeedShow(val label: String) {
    /** The higher of the two, with an arrow. */
    SMART("Smart"), DOWN("Download"), UP("Upload"), TOTAL("Total")
}

/** What stands in the status bar while next to nothing is loading. */
enum class SpeedIdle(val label: String) { HIDE("Show nothing"), ZERO("Show 0"), DOT("Small dot") }

/** The choices for the speed in the status bar. */
data class SpeedStyle(
    val on: Boolean = false,
    val show: SpeedShow = SpeedShow.SMART,
    /** Megabits, as internet plans are sold, and not megabytes. */
    val bits: Boolean = false,
    val idle: SpeedIdle = SpeedIdle.HIDE,
    val seconds: Int = 2,
    /** Null for the phone's own font. */
    val font: WidgetFont? = null,
) {
    /** For a backup, which leaves out whether it is on: that needs Android's permission on each phone. */
    fun toJson(): JSONObject = JSONObject().put("show", show.name).put("bits", bits).put("idle", idle.name).put("seconds", seconds).put("font", font?.name ?: "")

    companion object {
        fun fromJson(o: JSONObject) = SpeedStyle(
            false, SpeedShow.entries.firstOrNull { it.name == o.optString("show") } ?: SpeedShow.SMART, o.optBoolean("bits"),
            SpeedIdle.entries.firstOrNull { it.name == o.optString("idle") } ?: SpeedIdle.HIDE, o.optInt("seconds", 2).coerceIn(1, 60),
            WidgetFont.entries.firstOrNull { it.name == o.optString("font") },
        )

        fun prefs(ctx: Context): SharedPreferences = ctx.getSharedPreferences("speed", Context.MODE_PRIVATE)

        fun load(ctx: Context): SpeedStyle = prefs(ctx).let { p ->
            SpeedStyle(
                p.getBoolean("on", false),
                SpeedShow.entries.firstOrNull { it.name == p.getString("show", null) } ?: SpeedShow.SMART,
                p.getBoolean("bits", false), SpeedIdle.entries.firstOrNull { it.name == p.getString("idle", null) } ?: SpeedIdle.HIDE,
                p.getInt("seconds", 2).coerceIn(1, 60),
                WidgetFont.entries.firstOrNull { it.name == p.getString("font", null) },
            )
        }

        fun save(ctx: Context, s: SpeedStyle) = prefs(ctx).edit()
            .putBoolean("on", s.on).putString("show", s.show.name).putBoolean("bits", s.bits).putString("idle", s.idle.name).putInt("seconds", s.seconds).putString("font", s.font?.name).apply()
    }
}

/** A speed in words: the number in at most three signs, so that it fits the icon, and its unit. */
data class SpeedText(val number: String, val unit: String) {
    override fun toString() = "$number $unit"

    companion object {
        /** [narrow] leaves room for the arrow: 840 KB/s becomes 0.8 MB/s. */
        fun of(bytesPerSecond: Long, bits: Boolean, narrow: Boolean = false): SpeedText {
            val units = if (bits) listOf("Kbps", "Mbps", "Gbps") else listOf("KB/s", "MB/s", "GB/s")
            var n = bytesPerSecond.coerceAtLeast(0) * (if (bits) 8 else 1) / 1000.0
            var i = 0
            // 999.5 would be written as 1000
            while (n >= (if (narrow && i == 0) 99.5 else 999.5) && i < units.lastIndex) {
                n /= 1000
                i++
            }
            return SpeedText(if (i > 0 && n < 9.95) "%.1f".format(Locale.US, n) else "%.0f".format(Locale.US, n), units[i])
        }

        fun size(bytes: Long): String = when {
            bytes >= 999_500_000 -> "%.1f GB".format(Locale.US, bytes / 1e9)
            bytes >= 999_500 -> "%.0f MB".format(Locale.US, bytes / 1e6)
            else -> "%.0f KB".format(Locale.US, bytes / 1e3)
        }
    }
}

/** What the icon says: [up] is null without an arrow. */
data class SpeedSign(val text: SpeedText, val up: Boolean? = null) {
    companion object {
        val DOT = SpeedSign(SpeedText("•", ""))
        val NOTHING = SpeedSign(SpeedText("", ""))
    }
}

/** Tells when the speed has been next to nothing for a while, so that a short pause does not make the icon come and go. */
class SpeedQuiet {
    private var since = -1L

    /** [clock] in milliseconds. */
    fun see(speed: Long, clock: Long): Boolean {
        if (speed >= LEAST) since = -1 else if (since < 0) since = clock
        return since >= 0 && clock - since >= WAIT
    }

    companion object {
        /** Phones chat a little all the time. */
        const val LEAST = 5_000L
        const val WAIT = 6_000L
    }
}

/**
 * Chooses the direction that smart mode shows. It turns when the other one is clearly higher twice in a row, or at once
 * when it is far higher, so that the arrow holds still while both are about the same.
 */
class SpeedTurn {
    var up = false
        private set
    private var waiting = false

    fun see(down: Long, upload: Long) {
        val now = if (up) upload else down
        val other = if (up) down else upload
        val far = other >= LEAST && other > now * 4
        val clear = other >= LEAST && other > now * 3 / 2
        if (far || (clear && waiting)) {
            up = !up
            waiting = false
        } else waiting = clear
    }

    private companion object {
        const val LEAST = SpeedQuiet.LEAST
    }
}

/** What went through one of the phone's connections since the phone started. */
data class Count(val down: Long, val up: Long, val mobile: Boolean)

/** Bytes a second, and the bytes of today. */
data class SpeedReading(val down: Long, val up: Long, val wifi: Long, val mobile: Long)

/**
 * Turns Android's counters, which only grow until the phone restarts, into speeds and today's use. Each connection is
 * held against its own last count, so that one that comes or goes makes no jump.
 */
class SpeedMeter(
    /** The start of the phone that the counts belong to. */
    private val boot: Int,
    saved: String? = null,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    private val last = HashMap<String, Pair<Long, Long>>()
    /** Whether this has been counting since the phone started, so that a new connection's whole count is news. */
    private var fromStart = false
    private var day = LocalDate.MIN
    private var wifi = 0L
    private var mobile = 0L
    private var at = 0L
    /** Time, bytes down and bytes up of the last steps. */
    private val steps = ArrayDeque<Triple<Long, Long, Long>>()

    init {
        if (saved != null) runCatching {
            val o = JSONObject(saved)
            day = LocalDate.parse(o.getString("day"))
            wifi = o.getLong("wifi")
            mobile = o.getLong("mobile")
            at = o.getLong("at")
            if (o.getInt("boot") == boot) {
                fromStart = o.getBoolean("fromStart")
                val counts = o.getJSONObject("last")
                counts.keys().forEach { k -> counts.getJSONArray(k).let { last[k] = it.getLong(0) to it.getLong(1) } }
            } else fromStart = true
        }
    }

    fun save(): String = JSONObject().put("boot", boot).put("fromStart", fromStart).put("day", day.toString()).put("wifi", wifi).put("mobile", mobile).put("at", at)
        .put("last", JSONObject().apply { last.forEach { (k, v) -> put(k, org.json.JSONArray(listOf(v.first, v.second))) } }).toString()

    /** Adds what came since the last call to today's use. [now] is the time of day, [clock] runs on evenly, both in milliseconds. */
    fun add(counts: Map<String, Count>, now: Long, clock: Long) {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        // Of a stretch that began yesterday, only the part since midnight is today's
        var part = 1.0
        if (today != day) {
            val midnight = today.atStartOfDay(zone).toInstant().toEpochMilli()
            if (at in 1 until midnight) part = (now - midnight).toDouble() / (now - at)
            day = today
            wifi = 0
            mobile = 0
        }
        at = now
        var down = 0L
        var up = 0L
        counts.forEach { (name, c) ->
            val before = last[name] ?: if (fromStart) 0L to 0L else c.down to c.up
            // A count that fell was started anew
            val d = if (c.down >= before.first) c.down - before.first else c.down
            val u = if (c.up >= before.second) c.up - before.second else c.up
            last[name] = c.down to c.up
            down += d
            up += u
            val used = ((d + u) * part).toLong()
            if (c.mobile) mobile += used else wifi += used
        }
        steps.addLast(Triple(clock, down, up))
        // Android renews its counters about once a second, so a speed is taken over no less than two
        while (steps.size > 2 && clock - steps[1].first >= SPAN) steps.removeFirst()
    }

    /** After a pause, what came during it must not count as speed. */
    fun rest() = steps.clear()

    fun reading(): SpeedReading {
        val time = if (steps.size < 2) 0 else steps.last().first - steps.first().first
        // The first step holds what came before it
        fun speed(of: (Triple<Long, Long, Long>) -> Long) = if (time <= 0) 0 else steps.drop(1).sumOf(of) * 1000 / time
        return SpeedReading(speed { it.second }, speed { it.third }, wifi, mobile)
    }

    private companion object {
        const val SPAN = 1900L
    }
}
