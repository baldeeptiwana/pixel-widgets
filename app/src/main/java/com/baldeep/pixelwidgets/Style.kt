package com.baldeep.pixelwidgets

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import org.json.JSONObject

enum class Kind { CLOCK, FIT }

enum class ClockLayout(val label: String) {
    DUO("Side by side"), BIG("One big, one small"), SOLO("One clock"), STACK("Stacked digits")
}

enum class Scheme(val label: String) {
    WALLPAPER("Wallpaper"), ICE("Ice"), SAND("Sand"), MINT("Mint"), ROSE("Rose"),
    WHITE("White"), NIGHT("Night"), OLIVE("Forest"), CUSTOM("Custom")
}

enum class Stat(val label: String, val icon: Int) {
    DISTANCE("Distance", R.drawable.ic_distance),
    ACTIVE("Active calories", R.drawable.ic_active),
    TOTAL("Total calories", R.drawable.ic_total),
    FLOORS("Floors", R.drawable.ic_floors),
    SLEEP("Sleep last night", R.drawable.ic_sleep),
    RESTING("Resting heart rate", R.drawable.ic_resting),
}

/** Everything a person can set on one widget. */
data class Style(
    val scheme: Scheme = Scheme.ICE,
    val customColor: Int = 0xFF3B5BDB.toInt(),
    val cardOpacity: Int = 100,
    val pillOpacity: Int = 45,
    /** 0: chosen by the card's color. */
    val ink: Int = 0,
    val corner: Int = 26,
    val font: WidgetFont = WidgetFont.GOOGLE,
    /** 0 light, 1 medium, 2 bold */
    val weight: Int = 1,
    val shadow: Boolean = false,
    val scale: Int = 100,
    // Clock
    val layout: ClockLayout = ClockLayout.DUO,
    val name1: String = "Gainesville",
    val zone1: String = "America/New_York",
    val name2: String = "Patiala",
    val zone2: String = "Asia/Kolkata",
    /** 0 follows the phone, else 12 or 24 */
    val hours: Int = 0,
    val showNames: Boolean = true,
    val showDate: Boolean = true,
    // Fitbit
    val goal: Int = 10000,
    val miles: Boolean = true,
    val stats: List<Stat> = listOf(Stat.DISTANCE, Stat.ACTIVE, Stat.TOTAL),
    val showHeart: Boolean = true,
    val showWeek: Boolean = true,
    val showTime: Boolean = true,
    /** What a tap does: one of [Tap]'s words, or the package name of an app. */
    val tapClock: String = Tap.ALARMS,
    val tapSteps: String = Tap.REFRESH,
    val tapRest: String = Tap.HEALTH,
) {
    /** This style with the colors, font and shape of [other]. What it shows stays. */
    fun withLook(other: Style) = copy(
        scheme = other.scheme, customColor = other.customColor, cardOpacity = other.cardOpacity,
        pillOpacity = other.pillOpacity, ink = other.ink, corner = other.corner, font = other.font,
        weight = other.weight, shadow = other.shadow,
    )

    fun toJson(): String = JSONObject().apply {
        put("scheme", scheme.name); put("customColor", customColor)
        put("cardOpacity", cardOpacity); put("pillOpacity", pillOpacity)
        put("ink", ink); put("corner", corner); put("font", font.name); put("weight", weight)
        put("shadow", shadow); put("scale", scale); put("layout", layout.name)
        put("name1", name1); put("zone1", zone1); put("name2", name2); put("zone2", zone2)
        put("hours", hours); put("showNames", showNames); put("showDate", showDate)
        put("goal", goal); put("miles", miles); put("stats", stats.joinToString(",") { it.name })
        put("showHeart", showHeart); put("showWeek", showWeek)
        put("showTime", showTime); put("tapClock", tapClock); put("tapSteps", tapSteps); put("tapRest", tapRest)
    }.toString()

    companion object {
        val clock = Style(cardOpacity = 0, ink = Color.WHITE, weight = 2, shadow = true)
        val fit = Style()

        fun default(kind: Kind) = if (kind == Kind.CLOCK) clock else fit

        private inline fun <reified T : Enum<T>> pick(name: String, fallback: T): T =
            enumValues<T>().firstOrNull { it.name == name } ?: fallback

        fun fromJson(text: String, d: Style): Style = try {
            val o = JSONObject(text)
            Style(
                scheme = pick(o.optString("scheme"), d.scheme),
                customColor = o.optInt("customColor", d.customColor),
                cardOpacity = o.optInt("cardOpacity", d.cardOpacity),
                pillOpacity = o.optInt("pillOpacity", d.pillOpacity),
                ink = o.optInt("ink", d.ink),
                corner = o.optInt("corner", d.corner),
                font = pick(o.optString("font"), d.font),
                weight = o.optInt("weight", d.weight).coerceIn(0, 2),
                shadow = o.optBoolean("shadow", d.shadow),
                scale = o.optInt("scale", d.scale),
                layout = pick(o.optString("layout"), d.layout),
                name1 = o.optString("name1", d.name1),
                zone1 = o.optString("zone1", d.zone1),
                name2 = o.optString("name2", d.name2),
                zone2 = o.optString("zone2", d.zone2),
                hours = o.optInt("hours", d.hours),
                showNames = o.optBoolean("showNames", d.showNames),
                showDate = o.optBoolean("showDate", d.showDate),
                goal = o.optInt("goal", d.goal).coerceAtLeast(1),
                miles = o.optBoolean("miles", d.miles),
                stats = if (o.has("stats")) o.getString("stats").split(",")
                    .mapNotNull { n -> Stat.entries.firstOrNull { it.name == n } } else d.stats,
                showHeart = o.optBoolean("showHeart", d.showHeart),
                showWeek = o.optBoolean("showWeek", d.showWeek),
                showTime = o.optBoolean("showTime", d.showTime),
                tapClock = o.optString("tapClock", d.tapClock),
                tapSteps = o.optString("tapSteps", d.tapSteps),
                tapRest = o.optString("tapRest", d.tapRest),
            )
        } catch (e: org.json.JSONException) {
            d
        }
    }
}

data class Preset(val label: String, val apply: (Style) -> Style)

fun presets(kind: Kind): List<Preset> = listOf(
    Preset("Invisible") { it.copy(cardOpacity = 0, pillOpacity = if (kind == Kind.FIT) 0 else it.pillOpacity, ink = Color.WHITE, shadow = true) },
    Preset("Ice cards") { it.copy(scheme = Scheme.ICE, cardOpacity = 100, pillOpacity = 45, ink = 0, shadow = false, corner = 26) },
    Preset("Glass") { it.copy(scheme = Scheme.WHITE, cardOpacity = 22, pillOpacity = 45, ink = Color.WHITE, shadow = true, corner = 28) },
    Preset("Wallpaper") { it.copy(scheme = Scheme.WALLPAPER, cardOpacity = 100, pillOpacity = 45, ink = 0, shadow = false) },
    Preset("Night") { it.copy(scheme = Scheme.NIGHT, cardOpacity = 100, pillOpacity = 45, ink = 0, shadow = false) },
)

/** Saved styles: one for each placed widget, and one per kind that a new widget starts with. */
object Styles {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("styles", Context.MODE_PRIVATE)
    private fun key(kind: Kind, id: Int) = if (id == 0) "new_${kind.name}" else "w$id"

    fun load(ctx: Context, kind: Kind, id: Int): Style {
        val d = Style.default(kind)
        val p = prefs(ctx)
        val saved = p.getString(key(kind, id), null)
        if (saved != null) return Style.fromJson(saved, d)
        val base = p.getString(key(kind, 0), null)?.let { Style.fromJson(it, d) } ?: d
        if (id != 0) save(ctx, kind, id, base)
        return base
    }

    fun save(ctx: Context, kind: Kind, id: Int, style: Style) =
        prefs(ctx).edit().putString(key(kind, id), style.toJson()).apply()

    fun forget(ctx: Context, ids: IntArray) =
        prefs(ctx).edit().apply { ids.forEach { remove("w$it") } }.apply()
}

/** Looks that the person saved by name. They fit both kinds of widget. */
object Looks {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("looks", Context.MODE_PRIVATE)

    fun all(ctx: Context): List<Pair<String, Style>> =
        prefs(ctx).all.mapNotNull { (n, v) -> (v as? String)?.let { n to Style.fromJson(it, Style()) } }.sortedBy { it.first.lowercase() }

    fun save(ctx: Context, name: String, style: Style) = prefs(ctx).edit().putString(name, style.toJson()).apply()

    fun delete(ctx: Context, name: String) = prefs(ctx).edit().remove(name).apply()

    /** Gives every placed widget, and each new one, the look of [style]. */
    fun useEverywhere(ctx: Context, style: Style) {
        Kind.entries.forEach { kind ->
            (Widgets.ids(ctx, kind).toList() + 0).forEach { id -> Styles.save(ctx, kind, id, Styles.load(ctx, kind, id).withLook(style)) }
        }
        Widgets.updateAll(ctx)
    }
}

/** The colors that a style comes to, right now, on this phone. */
class Palette(val card: Int, val pill: Int, val strongPill: Int, val ink: Int, val soft: Int, val faint: Int)

fun alpha(color: Int, a: Float): Int =
    Color.argb((a * 255).toInt().coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

private fun isLight(c: Int) = Color.luminance(c) > 0.36f

fun cardColor(ctx: Context, s: Style): Int {
    val night = ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    return when (s.scheme) {
        Scheme.WALLPAPER -> ctx.getColor(if (night) android.R.color.system_accent1_800 else android.R.color.system_accent1_100)
        Scheme.ICE -> 0xFFCBE5ED.toInt()
        Scheme.SAND -> 0xFFF3E3C8.toInt()
        Scheme.MINT -> 0xFFCDEBD6.toInt()
        Scheme.ROSE -> 0xFFF6D5DA.toInt()
        Scheme.WHITE -> 0xFFFFFFFF.toInt()
        Scheme.NIGHT -> 0xFF15191E.toInt()
        Scheme.OLIVE -> 0xFF22392C.toInt()
        Scheme.CUSTOM -> s.customColor
    }
}

fun palette(ctx: Context, s: Style): Palette {
    val base = cardColor(ctx, s)
    val ink = when {
        s.ink != 0 -> s.ink
        s.cardOpacity < 35 -> Color.WHITE
        isLight(base) -> 0xFF10262E.toInt()
        else -> 0xFFF2F6F8.toInt()
    }
    val p = s.pillOpacity / 100f
    return Palette(
        card = alpha(base, s.cardOpacity / 100f),
        pill = alpha(ink, 0.26f * p),
        strongPill = alpha(ink, 0.50f * p),
        ink = ink,
        soft = alpha(ink, 0.72f),
        faint = alpha(ink, 0.24f),
    )
}
