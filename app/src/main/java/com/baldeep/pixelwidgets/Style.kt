package com.baldeep.pixelwidgets

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.min

/** [all]: what several of them are called. */
enum class Kind(val title: String, val all: String) { CLOCK("Big clock", "clocks"), FIT("Fitbit today", "Fitbit widgets"), FOLDER("Smart folder", "folders"), BATTERY("Battery", "battery widgets"), MUSIC("Music", "music widgets") }

/** The folder's icons. */
enum class IconColors(val label: String) {
    CREAM("Cream on black"), WALLPAPER("Wallpaper color"), ORIGINAL("Original colors"), CUSTOM("My own")
}

enum class IconShape(val label: String) { CLOVER("Clover"), CIRCLE("Circle"), SQUARE("Square") }

enum class ClockLayout(val label: String) {
    DUO("Side by side"), BIG("One big, one small"), SOLO("One clock"), STACK("Stacked digits")
}

enum class Scheme(val label: String) {
    SKY("Sky"), WALLPAPER("Wallpaper"), ICE("Ice"), SAND("Sand"), MINT("Mint"), ROSE("Rose"),
    WHITE("White"), NIGHT("Night"), OLIVE("Forest"), CUSTOM("Custom")
}

enum class Place(val label: String) {
    TOP("Top right"), BOTTOM_LEFT("Bottom left"), BOTTOM_RIGHT("Bottom right"), UNDER("Under the time"), HIDDEN("Hidden")
}

/** The colors of the sky look. */
enum class Tone(val label: String) { WEATHER("Weather"), DARK("Dark"), LIGHT("Light"), WALLPAPER("Wallpaper") }

/** More about the weather. A clock can show several. */
enum class Detail(val label: String) {
    FEELS("Feels like"), HUMIDITY("Humidity"), WIND("Wind"), RAIN("Rain chance"), RANGE("High and low"), VPD("VPD")
}

enum class Stat(val label: String, val icon: Int) {
    DISTANCE("Distance", R.drawable.ic_distance),
    ACTIVE("Active calories", R.drawable.ic_active),
    TOTAL("Total calories", R.drawable.ic_total),
    FLOORS("Floors", R.drawable.ic_floors),
    SLEEP("Sleep last night", R.drawable.ic_sleep),
    RESTING("Resting heart rate", R.drawable.ic_resting),
    STAGES("Sleep stages", R.drawable.ic_stages),
    HRV("Heart rate variability", R.drawable.ic_hrv),
    BREATHING("Breathing rate", R.drawable.ic_breathing),
}

enum class FitLayout(val label: String) { BLOCKS("Filled blocks"), CARDS("Two cards") }

/** The numbers that can have a block. [color] is what its block starts with. */
enum class Block(val label: String, val icon: Int, val color: Int) {
    STEPS("Steps", R.drawable.ic_steps, 0xFF00A896.toInt()),
    HEART("Heart rate", R.drawable.ic_heart, 0xFFE8506E.toInt()),
    DISTANCE("Distance", R.drawable.ic_distance, 0xFF2E9BD6.toInt()),
    ACTIVE("Active cal", R.drawable.ic_active, 0xFFF08A24.toInt()),
    TOTAL("Cal burned", R.drawable.ic_total, 0xFFF08A24.toInt()),
    FLOORS("Floors", R.drawable.ic_floors, 0xFF6BA53A.toInt()),
    SLEEP("Sleep", R.drawable.ic_sleep, 0xFF9A6BE0.toInt()),
    RESTING("Resting", R.drawable.ic_resting, 0xFF57B96A.toInt()),
    STAGES("Stages", R.drawable.ic_stages, 0xFF6C7BE8.toInt()),
    HRV("HRV", R.drawable.ic_hrv, 0xFF57B96A.toInt()),
    BREATHING("Breathing", R.drawable.ic_breathing, 0xFF3BB3B8.toInt()),
}

/** In place of a color: chosen by the look, or taken from the wallpaper. Neither is a color that can be picked, as both are see-through. */
const val AUTO = 0
const val FROM_WALLPAPER = 1

/** Everything a person can set on one widget. */
data class Style(
    val scheme: Scheme = Scheme.ICE,
    val customColor: Int = 0xFF3B5BDB.toInt(),
    val cardOpacity: Int = 100,
    val pillOpacity: Int = 45,
    /** 0: chosen by the card's color. */
    val ink: Int = 0,
    /** The Fitbit widget's pills: [AUTO], [FROM_WALLPAPER] or a color. */
    val pillColor: Int = AUTO,
    /** The Fitbit widget's icons, dots and bars: [AUTO], [FROM_WALLPAPER] or a color. */
    val accent: Int = AUTO,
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
    val lat1: Double? = 29.65,
    val lon1: Double? = -82.32,
    val name2: String = "Patiala",
    val zone2: String = "Asia/Kolkata",
    val lat2: Double? = 30.34,
    val lon2: Double? = 76.39,
    /** 0 follows the phone, else 12 or 24 */
    val hours: Int = 0,
    val showNames: Boolean = true,
    val showDate: Boolean = true,
    // The clock's weather, on the sky look
    val weather: Boolean = true,
    val fahrenheit: Boolean = true,
    val tempPlace: Place = Place.TOP,
    val tempSize: Int = 28,
    val words: Boolean = false,
    val drawing: Boolean = false,
    val effects: Boolean = true,
    val moving: Boolean = true,
    val difference: Boolean = false,
    val tone: Tone = Tone.WEATHER,
    val details: List<Detail> = emptyList(),
    /** The city's day on a bar, on the sky look. */
    val dayBar: Boolean = true,
    // Fitbit
    val goal: Int = 10000,
    val miles: Boolean = true,
    val stats: List<Stat> = listOf(Stat.DISTANCE, Stat.TOTAL, Stat.SLEEP),
    val showHeart: Boolean = true,
    val fitLayout: FitLayout = FitLayout.BLOCKS,
    /** Block colors that the person picked. The others keep [Block.color]. */
    val blockColors: Map<Block, Int> = emptyMap(),
    /** What fills a block, beside the step goal: meters, kilocalories, floors and minutes of sleep. */
    val goalMeters: Int = 8000,
    val goalKcal: Int = 2200,
    val goalFloors: Int = 10,
    val goalSleep: Int = 480,
    val showWeek: Boolean = true,
    val showTime: Boolean = true,
    /** What a tap does: one of [Tap]'s words, or the package name of an app. */
    val tapClock: String = Tap.ALARMS,
    val tapSteps: String = Tap.REFRESH,
    val tapRest: String = Tap.HEALTH,
    // Folder
    /** The apps, as components, in the person's order. */
    val apps: List<String> = emptyList(),
    val iconColors: IconColors = IconColors.CREAM,
    /** For [IconColors.CUSTOM]: [AUTO], [FROM_WALLPAPER] or a color. */
    val iconBack: Int = AUTO,
    val iconFront: Int = AUTO,
    val iconShape: IconShape = IconShape.CLOVER,
    val iconSize: Int = 50,
    val appNames: Boolean = false,
    val plus: Boolean = true,
    // Battery
    val batteryLook: BatteryLook = BatteryLook.SUN,
    /** From this percent down, the battery widget turns red. 0: never. */
    val lowLevel: Int = 20,
    val tapBattery: String = Tap.BATTERY,
    // Music
    /** What size a new widget is added in. Not that of one on the Home screen, which only the person can change. */
    /** What a new folder is added in. */
    val folderSize: FolderSize = FolderSize.SLIM,
    /** What a new clock is added in. */
    val clockSize: ClockSize = ClockSize.STRIP,
    val musicSize: MusicSize = MusicSize.SQUARE,
    val musicLayout: MusicLayout = MusicLayout.CORNERS,
    val coverShape: Form = Form.CIRCLE,
    val playShape: Form = Form.SQUARE,
    val buttonShape: Form = Form.CIRCLE,
    val thumbsUp: Boolean = true,
    val thumbsDown: Boolean = false,
    val songText: Boolean = true,
    val songProgress: Boolean = true,
    val musicColors: MusicColors = MusicColors.COVER,
    /** For [MusicColors.CUSTOM]: the play button, the other buttons and the card. */
    val musicMain: Int = 0xFFF3EAD2.toInt(),
    val musicOther: Int = 0xFF0B0B08.toInt(),
    val musicCard: Int = 0xFF1B1A10.toInt(),
    /** The player to show, or [Music.ANY]. */
    val musicApp: String = Music.YOUTUBE_MUSIC,
) {
    val city1 get() = City(name1, zone1, lat1, lon1)
    val city2 get() = City(name2, zone2, lat2, lon2)

    /** This style with the colors, font and shape of [other]. What it shows stays. */
    fun withLook(other: Style) = copy(
        scheme = other.scheme, customColor = other.customColor, cardOpacity = other.cardOpacity,
        pillOpacity = other.pillOpacity, ink = other.ink, corner = other.corner, font = other.font,
        weight = other.weight, shadow = other.shadow, pillColor = other.pillColor, accent = other.accent,
        tone = other.tone, blockColors = other.blockColors,
    )

    /** From one folder to another, the icons' colors and shape belong to the look too. */
    fun withFolderLook(other: Style) = withLook(other).copy(iconColors = other.iconColors, iconBack = other.iconBack, iconFront = other.iconFront, iconShape = other.iconShape)

    /** From one music widget to another, so do the shapes, the arrangement and the buttons' colors. */
    fun withMusicLook(other: Style) = withLook(other).copy(
        musicLayout = other.musicLayout, coverShape = other.coverShape, playShape = other.playShape, buttonShape = other.buttonShape,
        musicColors = other.musicColors, musicMain = other.musicMain, musicOther = other.musicOther, musicCard = other.musicCard,
    )

    /** What a new widget starts with. A new folder starts empty. */
    fun forNew() = copy(apps = emptyList())

    /** These settings, as they are saved or put on another widget: a folder's apps and size stay with that folder. */
    fun withoutApps() = copy(apps = emptyList(), folderSize = FolderSize.SLIM)

    fun toJson(): String = JSONObject().apply {
        put("version", 3)
        put("scheme", scheme.name); put("customColor", customColor)
        put("cardOpacity", cardOpacity); put("pillOpacity", pillOpacity)
        put("pillColor", pillColor); put("accent", accent)
        put("ink", ink); put("corner", corner); put("font", font.name); put("weight", weight)
        put("shadow", shadow); put("scale", scale); put("layout", layout.name)
        put("name1", name1); put("zone1", zone1); put("name2", name2); put("zone2", zone2)
        put("hours", hours); put("showNames", showNames); put("showDate", showDate)
        put("goal", goal); put("miles", miles); put("stats", stats.joinToString(",") { it.name })
        put("fitLayout", fitLayout.name)
        put("blockColors", JSONObject().apply { blockColors.forEach { (b, c) -> put(b.name, c) } })
        put("goalMeters", goalMeters); put("goalKcal", goalKcal); put("goalFloors", goalFloors); put("goalSleep", goalSleep)
        put("showHeart", showHeart); put("showWeek", showWeek)
        lat1?.let { put("lat1", it) }; lon1?.let { put("lon1", it) }
        lat2?.let { put("lat2", it) }; lon2?.let { put("lon2", it) }
        put("weather", weather); put("fahrenheit", fahrenheit); put("tempPlace", tempPlace.name); put("tempSize", tempSize)
        put("words", words); put("drawing", drawing); put("effects", effects); put("moving", moving)
        put("difference", difference)
        put("tone", tone.name); put("details", details.joinToString(",") { it.name }); put("dayBar", dayBar)
        put("showTime", showTime); put("tapClock", tapClock); put("tapSteps", tapSteps); put("tapRest", tapRest)
        put("apps", JSONArray(apps)); put("iconColors", iconColors.name); put("iconBack", iconBack); put("iconFront", iconFront)
        put("iconShape", iconShape.name); put("iconSize", iconSize); put("appNames", appNames); put("plus", plus); put("folderSize", folderSize.name); put("clockSize", clockSize.name)
        put("batteryLook", batteryLook.name); put("lowLevel", lowLevel); put("tapBattery", tapBattery)
        put("musicForm", 2); put("musicSize", musicSize.name); put("musicLayout", musicLayout.name); put("coverShape", coverShape.name); put("playShape", playShape.name); put("buttonShape", buttonShape.name)
        put("thumbsUp", thumbsUp); put("thumbsDown", thumbsDown); put("songText", songText); put("songProgress", songProgress)
        put("musicColors", musicColors.name); put("musicMain", musicMain); put("musicOther", musicOther); put("musicCard", musicCard); put("musicApp", musicApp)
    }.toString()

    companion object {
        val clock = Style(cardOpacity = 0, ink = Color.WHITE, weight = 2, shadow = true)
        val fit = Style()
        val folder = Style(scheme = Scheme.CUSTOM, customColor = 0xFF1B1A10.toInt(), corner = 28)
        val music = Style(corner = 30, weight = 2)
        val battery = Style(scheme = Scheme.CUSTOM, customColor = 0xFF1D1A07.toInt(), weight = 2)

        fun default(kind: Kind) = when (kind) { Kind.CLOCK -> clock; Kind.FIT -> fit; Kind.FOLDER -> folder; Kind.BATTERY -> battery; Kind.MUSIC -> music }

        private inline fun <reified T : Enum<T>> pick(name: String, fallback: T): T =
            enumValues<T>().firstOrNull { it.name == name } ?: fallback

        fun fromJson(text: String, d: Style): Style = try {
            val o = JSONObject(text)
            // Styles saved before the weather came have a zone, but no coordinates
            fun at(k: String, zone: String, home: String, d: Double?) =
                if (o.has(k)) o.getDouble(k) else if (o.optString(zone, home) == home) d else null
            Style(
                scheme = pick(o.optString("scheme"), d.scheme),
                customColor = o.optInt("customColor", d.customColor),
                cardOpacity = o.optInt("cardOpacity", d.cardOpacity),
                pillOpacity = o.optInt("pillOpacity", d.pillOpacity),
                ink = o.optInt("ink", d.ink),
                pillColor = o.optInt("pillColor", d.pillColor),
                accent = o.optInt("accent", d.accent),
                corner = o.optInt("corner", d.corner),
                font = pick(o.optString("font"), d.font),
                weight = o.optInt("weight", d.weight).coerceIn(0, 2),
                shadow = o.optBoolean("shadow", d.shadow),
                scale = o.optInt("scale", d.scale),
                layout = pick(o.optString("layout"), d.layout),
                name1 = o.optString("name1", d.name1),
                zone1 = o.optString("zone1", d.zone1),
                lat1 = at("lat1", "zone1", d.zone1, d.lat1),
                lon1 = at("lon1", "zone1", d.zone1, d.lon1),
                lat2 = at("lat2", "zone2", d.zone2, d.lat2),
                lon2 = at("lon2", "zone2", d.zone2, d.lon2),
                weather = o.optBoolean("weather", d.weather),
                fahrenheit = o.optBoolean("fahrenheit", d.fahrenheit),
                tempPlace = pick(o.optString("tempPlace"), d.tempPlace),
                tempSize = o.optInt("tempSize", d.tempSize),
                words = o.optBoolean("words", d.words),
                drawing = o.optBoolean("drawing", d.drawing),
                effects = o.optBoolean("effects", d.effects),
                moving = o.optBoolean("moving", d.moving),
                difference = o.optBoolean("difference", d.difference),
                tone = pick(o.optString("tone"), d.tone),
                // "detail": from the time when there was one at most
                details = if (o.has("details") || o.has("detail")) o.optString("details", o.optString("detail")).split(",")
                    .mapNotNull { n -> Detail.entries.firstOrNull { it.name == n } } else d.details,
                dayBar = o.optBoolean("dayBar", d.dayBar),
                name2 = o.optString("name2", d.name2),
                zone2 = o.optString("zone2", d.zone2),
                hours = o.optInt("hours", d.hours),
                showNames = o.optBoolean("showNames", d.showNames),
                showDate = o.optBoolean("showDate", d.showDate),
                goal = o.optInt("goal", d.goal).coerceAtLeast(1),
                miles = o.optBoolean("miles", d.miles),
                // Before version 2, active calories were on from the start, but Google Health does not share them
                stats = if (o.has("stats") && !(o.optInt("version", 1) < 2 && o.getString("stats") == "DISTANCE,ACTIVE,TOTAL")) o.getString("stats").split(",")
                    .mapNotNull { n -> Stat.entries.firstOrNull { it.name == n } } else d.stats,
                showHeart = o.optBoolean("showHeart", d.showHeart),
                fitLayout = pick(o.optString("fitLayout"), d.fitLayout),
                blockColors = o.optJSONObject("blockColors")?.let { m -> Block.entries.filter { m.has(it.name) }.associateWith { m.getInt(it.name) } } ?: d.blockColors,
                goalMeters = o.optInt("goalMeters", d.goalMeters).coerceAtLeast(1),
                goalKcal = o.optInt("goalKcal", d.goalKcal).coerceAtLeast(1),
                goalFloors = o.optInt("goalFloors", d.goalFloors).coerceAtLeast(1),
                goalSleep = o.optInt("goalSleep", d.goalSleep).coerceAtLeast(1),
                showWeek = o.optBoolean("showWeek", d.showWeek),
                showTime = o.optBoolean("showTime", d.showTime),
                tapClock = o.optString("tapClock", d.tapClock),
                tapSteps = o.optString("tapSteps", d.tapSteps),
                tapRest = o.optString("tapRest", d.tapRest),
                apps = o.optJSONArray("apps")?.let { a -> List(a.length()) { a.getString(it) } } ?: d.apps,
                iconColors = pick(o.optString("iconColors"), d.iconColors),
                iconBack = o.optInt("iconBack", d.iconBack),
                iconFront = o.optInt("iconFront", d.iconFront),
                iconShape = pick(o.optString("iconShape"), d.iconShape),
                iconSize = o.optInt("iconSize", d.iconSize).coerceIn(32, 72),
                appNames = o.optBoolean("appNames", d.appNames),
                plus = o.optBoolean("plus", d.plus),
                batteryLook = pick(o.optString("batteryLook"), d.batteryLook),
                lowLevel = o.optInt("lowLevel", d.lowLevel).coerceIn(0, 50),
                tapBattery = o.optString("tapBattery", d.tapBattery),
                folderSize = pick(o.optString("folderSize"), d.folderSize),
                clockSize = pick(o.optString("clockSize"), d.clockSize),
                musicSize = pick(o.optString("musicSize"), d.musicSize),
                musicLayout = pick(o.optString("musicLayout"), d.musicLayout),
                // Up to 1.34 the buttons alone still had a cover
                coverShape = if (o.optInt("musicForm", 1) < 2 && o.optString("musicLayout") == MusicLayout.BUTTONS.name) Form.NONE else pick(o.optString("coverShape"), d.coverShape),
                playShape = pick(o.optString("playShape"), d.playShape),
                buttonShape = pick(o.optString("buttonShape"), d.buttonShape),
                thumbsUp = o.optBoolean("thumbsUp", d.thumbsUp),
                thumbsDown = o.optBoolean("thumbsDown", d.thumbsDown),
                songText = o.optBoolean("songText", d.songText),
                songProgress = o.optBoolean("songProgress", d.songProgress),
                musicColors = pick(o.optString("musicColors"), d.musicColors),
                musicMain = o.optInt("musicMain", d.musicMain),
                musicOther = o.optInt("musicOther", d.musicOther),
                musicCard = o.optInt("musicCard", d.musicCard),
                musicApp = o.optString("musicApp", d.musicApp),
            ).let { if (o.optInt("version", 1) < 3) it.copy(name1 = it.city1.ownName(), name2 = it.city2.ownName()) else it }
        } catch (e: org.json.JSONException) {
            d
        }
    }
}

data class Preset(val label: String, val apply: (Style) -> Style)

/** Without pill and accent colors of its own. */
private fun Style.plain() = copy(pillColor = AUTO, accent = AUTO)

fun presets(kind: Kind): List<Preset> = if (kind == Kind.MUSIC) musicPresets else listOfNotNull(
    if (kind == Kind.FOLDER || kind == Kind.BATTERY) Preset("Olive black") { it.copy(scheme = Scheme.CUSTOM, customColor = Style.default(kind).customColor, cardOpacity = 100, ink = 0, shadow = false).plain() }
    else Preset("Day and night") { it.withSky().copy(effects = true, moving = true, drawing = false, dayBar = true) },
    if (kind == Kind.BATTERY) Preset("Cream on black") { it.copy(scheme = Scheme.CUSTOM, customColor = 0xFF050504.toInt(), cardOpacity = 100, ink = 0, shadow = false).plain() } else null,
    if (kind == Kind.BATTERY) Preset("Yellow") { it.copy(scheme = Scheme.CUSTOM, customColor = 0xFFFFD447.toInt(), cardOpacity = 100, ink = 0, shadow = false).plain() } else null,
    Preset("Invisible") { it.copy(cardOpacity = 0, pillOpacity = if (kind == Kind.FIT) 0 else it.pillOpacity, ink = Color.WHITE, shadow = true).plain() },
    Preset("Ice cards") { it.copy(scheme = Scheme.ICE, cardOpacity = 100, pillOpacity = 45, ink = 0, shadow = false, corner = 26).plain() },
    Preset("Glass") { it.copy(scheme = Scheme.WHITE, cardOpacity = 22, pillOpacity = 45, ink = Color.WHITE, shadow = true, corner = 28).plain() },
    Preset("Wallpaper") { it.copy(scheme = Scheme.WALLPAPER, cardOpacity = 100, pillOpacity = 45, ink = 0, shadow = false).plain() },
    Preset("Night") { it.copy(scheme = Scheme.NIGHT, cardOpacity = 100, pillOpacity = 45, ink = 0, shadow = false).plain() },
)

/** The sky look: yellow by day, black by night, and the color of the weather. */
fun Style.withSky() = copy(scheme = Scheme.SKY, cardOpacity = 100, pillOpacity = 45, ink = 0, shadow = false).plain()

/** Saved styles: one for each placed widget, and one per kind that a new widget starts with. */
object Styles {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("styles", Context.MODE_PRIVATE)
    private fun key(kind: Kind, id: Int) = if (id == 0) "new_${kind.name}" else "w$id"

    fun load(ctx: Context, kind: Kind, id: Int): Style {
        val d = Style.default(kind)
        val p = prefs(ctx)
        val saved = p.getString(key(kind, id), null)
        // Up to 1.40, the apps of the last folder were kept for the next one
        if (saved != null) return Style.fromJson(saved, d).let { if (id == 0) it.forNew() else it }
        val base = p.getString(key(kind, 0), null)?.let { Style.fromJson(it, d).forNew() } ?: d
        if (id != 0) save(ctx, kind, id, base)
        return base
    }

    fun save(ctx: Context, kind: Kind, id: Int, style: Style) =
        prefs(ctx).edit().putString(key(kind, id), (if (id == 0) style.forNew() else style).toJson()).apply()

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

    fun rename(ctx: Context, from: String, to: String) {
        if (from == to) return
        val look = prefs(ctx).getString(from, null) ?: return
        prefs(ctx).edit().remove(from).putString(to, look).apply()
    }

    /** The look of [style] for the placed widgets [ids], which are all of this [kind]. */
    fun useOn(ctx: Context, kind: Kind, ids: List<Int>, style: Style) = ids.forEach { id ->
        put(ctx, kind, id, style)
        Widgets.update(ctx, kind, id)
    }

    private fun put(ctx: Context, kind: Kind, id: Int, style: Style) {
        val old = Styles.load(ctx, kind, id)
        val new = if (kind == Kind.FOLDER) old.withFolderLook(style) else if (kind == Kind.MUSIC) old.withMusicLook(style) else old.withLook(style)
        Setups.keep(ctx, kind, old, new)
        Styles.save(ctx, kind, id, new)
    }

    /** Gives every placed widget of this [kind], and each new one, the look of [style]. Other kinds stay as they are. */
    fun useOnAll(ctx: Context, kind: Kind, style: Style) {
        (Widgets.ids(ctx, kind).toList() + 0).forEach { put(ctx, kind, it, style) }
        Widgets.updateAll(ctx)
    }
}

/** One widget's settings, all of them but a folder's apps, as they were at [time]. [name] is null for a copy that the app made by itself. */
data class Setup(val id: String, val name: String?, val time: Long, val style: Style)

/** Settings that a person saved to go back to, and the last few that Done replaced. Each kind of widget has its own. */
object Setups {
    private const val KEEP = 5
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("setups", Context.MODE_PRIVATE)

    /** The person's own first, then the app's. In each, the newest first. */
    fun all(ctx: Context, kind: Kind): List<Setup> = prefs(ctx).all.mapNotNull { (id, v) ->
        if (!id.startsWith(kind.name + ":")) return@mapNotNull null
        try {
            val o = JSONObject(v as String)
            Setup(id, if (o.has("name")) o.getString("name") else null, o.getLong("time"), Style.fromJson(o.getString("style"), Style.default(kind)).withoutApps()) // some were saved with apps, up to 1.22
        } catch (e: org.json.JSONException) {
            null
        }
    }.sortedWith(compareBy<Setup> { it.name == null }.thenByDescending { it.time })
        .let { all -> all.filter { it.name != null } + all.filter { it.name == null }.distinctBy { it.style } }

    private fun put(ctx: Context, id: String, name: String?, time: Long, style: Style) = prefs(ctx).edit().putString(
        id, JSONObject().apply { name?.let { put("name", it) }; put("time", time); put("style", style.withoutApps().toJson()) }.toString(),
    ).apply()

    /** Saves [style] as [name], in place of an earlier one of that name. */
    fun save(ctx: Context, kind: Kind, name: String, style: Style, time: Long = System.currentTimeMillis()) = put(ctx, "${kind.name}:own:$name", name, time, style)

    /** Keeps the settings [old] that [new] is about to replace. */
    fun keep(ctx: Context, kind: Kind, old: Style, new: Style) {
        if (old.withoutApps() == new.withoutApps()) return
        val auto = all(ctx, kind).filter { it.name == null }
        if (auto.any { it.style == old.withoutApps() }) return
        auto.drop(KEEP - 1).forEach { delete(ctx, it.id) }
        // Two in the same moment must not take each other's place
        val now = maxOf(System.currentTimeMillis(), (auto.firstOrNull()?.time ?: 0) + 1)
        put(ctx, "${kind.name}:auto:$now", null, now, old)
    }

    fun delete(ctx: Context, id: String) = prefs(ctx).edit().remove(id).apply()
}

/** The colors that a style comes to, right now, on this phone. */
class Palette(val card: Int, val ink: Int, val soft: Int)

fun alpha(color: Int, a: Float): Int =
    Color.argb((a * 255).toInt().coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

internal fun isLight(c: Int) = Color.luminance(c) > 0.36f

fun cardColor(ctx: Context, s: Style): Int {
    val night = ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    return when (s.scheme) {
        Scheme.SKY -> Sky.over(ctx, s.city1, s.weather).colors(ctx, s.tone).a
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

private const val DARK_INK = 0xFF10262E.toInt()
private const val LIGHT_INK = 0xFFF2F6F8.toInt()

fun palette(ctx: Context, s: Style): Palette {
    val base = cardColor(ctx, s)
    val ink = when {
        s.ink != 0 -> s.ink
        s.cardOpacity < 35 -> Color.WHITE
        isLight(base) -> DARK_INK
        else -> LIGHT_INK
    }
    return Palette(card = alpha(base, s.cardOpacity / 100f), ink = ink, soft = alpha(ink, 0.72f))
}

/** The Fitbit widget's colors. What lies on a pill has colors of its own, as a pill can be of any color. */
class FitPalette(
    val card: Int, val ink: Int, val soft: Int, val bars: Int,
    val pill: Int, val strongPill: Int, val onPill: Int, val onPillSoft: Int, val faint: Int, val accent: Int,
)

/** [a] with the share [t] of [b] mixed in. */
internal fun mix(a: Int, b: Int, t: Float) = Color.rgb(
    (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
    (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
    (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt(),
)

fun fitPalette(ctx: Context, s: Style): FitPalette {
    val base = cardColor(ctx, s)
    val clear = s.cardOpacity < 35
    val themed = s.scheme == Scheme.WALLPAPER
    val lightCard = !clear && isLight(base)
    /** The automatic text color on a light or dark ground: on the wallpaper look, a tint of the wallpaper's color. */
    fun inkOn(light: Boolean) = when {
        s.ink != 0 -> s.ink
        themed -> ctx.getColor(if (light) android.R.color.system_accent1_900 else android.R.color.system_accent1_50)
        light -> DARK_INK
        else -> LIGHT_INK
    }
    val ink = if (s.ink == 0 && clear && !themed) Color.WHITE else inkOn(lightCard)

    val p = s.pillOpacity / 100f
    val own = when (s.pillColor) {
        AUTO -> null
        FROM_WALLPAPER -> ctx.getColor(if (lightCard) android.R.color.system_accent1_200 else android.R.color.system_accent1_700)
        else -> s.pillColor
    }
    // The ground that a pill's text really lies on. A see-through pill on a see-through card is mostly wallpaper.
    val lightPill = if (own == null || clear && p < 0.5f) lightCard else Color.luminance(if (clear) own else mix(base, own, p)) > 0.2f
    val onPill = if (own == null || clear && p < 0.5f) ink else inkOn(lightPill)

    fun accentOn(light: Boolean, auto: Int) = when {
        s.accent == FROM_WALLPAPER || s.accent == AUTO && themed ->
            ctx.getColor(if (light) android.R.color.system_accent1_600 else android.R.color.system_accent1_200)
        s.accent == AUTO -> auto
        else -> s.accent
    }
    return FitPalette(
        card = alpha(base, s.cardOpacity / 100f),
        ink = ink,
        soft = alpha(ink, 0.72f),
        bars = accentOn(lightCard, ink),
        pill = if (own == null) alpha(ink, 0.26f * p) else alpha(own, p),
        strongPill = if (own == null) alpha(ink, 0.50f * p) else alpha(mix(own, onPill, 0.16f), p),
        onPill = onPill,
        onPillSoft = alpha(onPill, 0.72f),
        faint = alpha(onPill, 0.24f),
        accent = accentOn(lightPill, onPill),
    )
}

/** One block's colors: [fill] over [track], with the icon on a [chip]. */
class BlockPalette(val track: Int, val fill: Int, val chip: Int, val icon: Int, val text: Int)

internal fun toward(c: Int, to: Int, ok: (Float) -> Boolean): Int {
    var t = 0f
    while (t < 1f && !ok(Color.luminance(mix(c, to, t)))) t += 0.04f
    return mix(c, to, min(t, 1f))
}

/**
 * Any color, made into a block that can be read: on a dark card a deep fill under light text, on a light card
 * the reverse. [plain]: a number with no goal, whose block has only a tinted icon.
 */
fun blockPalette(ctx: Context, s: Style, b: Block, plain: Boolean): BlockPalette {
    val lightCard = s.cardOpacity >= 35 && isLight(cardColor(ctx, s))
    val base = when (s.accent) {
        AUTO -> s.blockColors[b] ?: b.color
        FROM_WALLPAPER -> ctx.getColor(android.R.color.system_accent1_400)
        else -> s.accent
    }
    val icon = if (lightCard) toward(base, Color.BLACK) { it < 0.12f } else toward(base, Color.WHITE) { it > 0.42f }
    if (plain) {
        val f = fitPalette(ctx, s)
        val track = if (s.cardOpacity < 35 && s.pillColor == AUTO) 0x73000000 else f.pill
        return BlockPalette(track, track, f.strongPill, icon, f.onPill)
    }
    val fill = if (lightCard) toward(toward(base, Color.WHITE) { it > 0.45f }, Color.BLACK) { it < 0.62f }
    else toward(toward(base, Color.BLACK) { it < 0.13f }, Color.WHITE) { it > 0.07f }
    return BlockPalette(
        track = if (lightCard) mix(fill, Color.WHITE, 0.55f) else mix(fill, Color.BLACK, 0.45f),
        fill = fill,
        chip = if (lightCard) mix(fill, Color.WHITE, 0.85f) else mix(fill, Color.BLACK, 0.72f),
        icon = icon,
        text = if (s.ink != 0) s.ink else if (lightCard) mix(base, Color.BLACK, 0.85f) else mix(base, Color.WHITE, 0.88f),
    )
}
