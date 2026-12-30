package com.baldeep.pixelwidgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

/** One widget in a backup, with all of its settings, a folder's apps included. [name] is empty if it had none of its own. */
data class Kept(val kind: Kind, val id: Int, val name: String, val style: Style) {
    fun toJson(): JSONObject = JSONObject().put("kind", kind.name).put("id", id).put("name", name).put("style", JSONObject(style.toJson()))

    companion object {
        fun fromJson(o: JSONObject): Kept? {
            val kind = Kind.entries.firstOrNull { it.name == o.optString("kind") } ?: return null
            return Kept(kind, o.optInt("id"), o.optString("name"), Style.fromJson(o.getJSONObject("style").toString(), Style.default(kind)))
        }
    }
}

/**
 * Everything that a person set in the app, in one file that they keep where they like. Health numbers are not in it.
 * [phone] tells this installation from others, as another gives its widgets other numbers.
 */
data class Backup(
    val time: Long, val phone: String, val mode: Mode, val widgets: List<Kept>, val starts: List<Kept>,
    val looks: List<Pair<String, Style>>, val setups: List<Pair<Kind, Setup>>,
    /** Null in a backup from before there was a network speed. */
    val speed: SpeedStyle? = null,
    /** Null in a backup from before there was a cursor. */
    val cursor: CursorStyle? = null,
) {
    fun toJson(): String = JSONObject().apply {
        put("app", APP); put("form", 1); put("time", time); put("phone", phone); put("mode", mode.name)
        speed?.let { put("speed", it.toJson()) }
        cursor?.let { put("cursor", it.toJson()) }
        put("widgets", JSONArray(widgets.map { it.toJson() }))
        put("starts", JSONArray(starts.map { it.toJson() }))
        put("looks", JSONArray(looks.map { (n, s) -> JSONObject().put("name", n).put("style", JSONObject(s.toJson())) }))
        put("setups", JSONArray(setups.map { (k, s) -> JSONObject().put("kind", k.name).put("name", s.name).put("time", s.time).put("style", JSONObject(s.style.toJson())) }))
    }.toString(1)

    /** Puts it all back. Gives the number of widgets that are not on the Home screen, which now wait to be added. */
    fun restore(ctx: Context): Int {
        AppColors.choose(ctx, mode)
        speed?.let { SpeedStyle.save(ctx, it.copy(on = SpeedStyle.load(ctx).on)) }
        cursor?.let { CursorStyle.save(ctx, it.copy(on = CursorStyle.load(ctx).on)) }
        starts.forEach { Styles.save(ctx, it.kind, 0, it.style) }
        looks.forEach { (n, s) -> Looks.save(ctx, n, s) }
        setups.forEach { (k, s) -> Setups.save(ctx, k, s.name!!, s.style, s.time) }
        val same = phone == phone(ctx)
        val (here, gone) = widgets.partition { same && it.id in Widgets.ids(ctx, it.kind) }
        here.forEach { it.putOn(ctx, it.id) }
        Waiting.set(ctx, gone.map { UUID.randomUUID().toString() to it })
        return gone.size
    }

    companion object {
        private const val APP = "pixel-widgets"
        private const val MOST = 4_000_000

        private fun phone(ctx: Context): String {
            val prefs = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)
            return prefs.getString("phone", null) ?: UUID.randomUUID().toString().also { prefs.edit().putString("phone", it).apply() }
        }

        fun make(ctx: Context, time: Long = System.currentTimeMillis()) = Backup(
            time, phone(ctx), AppColors.mode(ctx),
            Kind.entries.flatMap { k -> Widgets.ids(ctx, k).map { Kept(k, it, Names.own(ctx, it) ?: "", Styles.load(ctx, k, it)) } },
            Kind.entries.map { Kept(it, 0, "", Styles.load(ctx, it, 0)) },
            Looks.all(ctx),
            Kind.entries.flatMap { k -> Setups.all(ctx, k).filter { it.name != null }.map { k to it } },
            SpeedStyle.load(ctx).copy(on = false),
            CursorStyle.load(ctx).copy(on = false),
        )

        /** Null if the text is not a backup of this app. */
        fun read(text: String): Backup? = try {
            val o = JSONObject(text)
            fun list(k: String) = o.optJSONArray(k)?.let { a -> List(a.length()) { a.getJSONObject(it) } } ?: emptyList()
            if (o.optString("app") != APP) null else Backup(
                o.getLong("time"), o.optString("phone"), Mode.entries.firstOrNull { it.name == o.optString("mode") } ?: Mode.PHONE,
                list("widgets").mapNotNull(Kept::fromJson), list("starts").mapNotNull(Kept::fromJson),
                list("looks").map { it.getString("name") to Style.fromJson(it.getJSONObject("style").toString(), Style()) },
                list("setups").mapNotNull { s ->
                    val kind = Kind.entries.firstOrNull { it.name == s.optString("kind") } ?: return@mapNotNull null
                    kind to Setup("", s.getString("name"), s.getLong("time"), Style.fromJson(s.getJSONObject("style").toString(), Style.default(kind)).withoutApps())
                },
                o.optJSONObject("speed")?.let(SpeedStyle::fromJson),
                o.optJSONObject("cursor")?.let(CursorStyle::fromJson),
            )
        } catch (e: JSONException) {
            null
        }

        /** Whether the file could be written. */
        suspend fun write(ctx: Context, to: Uri): Boolean = withContext(Dispatchers.IO) {
            try {
                val text = make(ctx).toJson()
                // "wt" also cuts off the rest of a longer file that is replaced
                (ctx.contentResolver.openOutputStream(to, "wt") ?: return@withContext false).use { it.write(text.toByteArray()) }
                true
            } catch (e: IOException) {
                false
            } catch (e: SecurityException) {
                false
            }
        }

        suspend fun open(ctx: Context, from: Uri): Backup? = withContext(Dispatchers.IO) {
            try {
                val bytes = ctx.contentResolver.openInputStream(from)?.use { it.readNBytes(MOST + 1) }
                if (bytes == null || bytes.size > MOST) null else read(String(bytes))
            } catch (e: IOException) {
                null
            } catch (e: SecurityException) {
                null
            }
        }
    }
}

/** Gives the placed widget [id] these settings. What it had stays among its last changes. */
fun Kept.putOn(ctx: Context, id: Int) {
    Setups.keep(ctx, kind, Styles.load(ctx, kind, id), style)
    Styles.save(ctx, kind, id, style)
    Names.set(ctx, id, name)
    Widgets.update(ctx, kind, id)
}

/** Widgets from a backup that are not on the Home screen. No app can put them there by itself, so each waits for a tap. */
object Waiting {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)

    fun all(ctx: Context): List<Pair<String, Kept>> = try {
        val a = JSONArray(prefs(ctx).getString("waiting", "[]"))
        List(a.length()) { a.getJSONObject(it) }.mapNotNull { o -> Kept.fromJson(o)?.let { o.getString("key") to it } }
    } catch (e: JSONException) {
        emptyList()
    }

    fun set(ctx: Context, all: List<Pair<String, Kept>>) =
        prefs(ctx).edit().putString("waiting", JSONArray(all.map { (key, k) -> k.toJson().put("key", key) }).toString()).apply()

    /** Gives the widget [id] the settings that wait under [key], if it is of the same kind. */
    fun use(ctx: Context, key: String, id: Int) {
        val all = all(ctx)
        val one = all.firstOrNull { it.first == key }?.second ?: return
        if (Widgets.kindOf(ctx, id) != one.kind) return
        one.putOn(ctx, id)
        set(ctx, all.filter { it.first != key })
    }

    /** Android asks the person first, and then says which widget came of it. False if this Home screen takes no widgets from apps. */
    fun add(ctx: Context, key: String, kind: Kind): Boolean {
        val m = AppWidgetManager.getInstance(ctx)
        if (!m.isRequestPinAppWidgetSupported) return false
        val done = PendingIntent.getBroadcast(
            // Mutable, because Android adds the widget's number to it
            ctx, 0, Intent(ctx, PinnedReceiver::class.java).setData(Uri.fromParts("waiting", key, null)), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return m.requestPinAppWidget(ComponentName(ctx, all(ctx).firstOrNull { it.first == key }?.let { Widgets.provider(kind, it.second.style) } ?: Widgets.provider(kind)), null, done)
    }
}

class PinnedReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        Waiting.use(ctx, intent.data?.schemeSpecificPart ?: return, id)
    }
}
