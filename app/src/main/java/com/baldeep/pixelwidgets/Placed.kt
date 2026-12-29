package com.baldeep.pixelwidgets

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.health.connect.client.permission.HealthPermission

/** What a person calls a placed widget. Only the app shows it. */
object Names {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("names", Context.MODE_PRIVATE)

    fun own(ctx: Context, id: Int): String? = prefs(ctx).getString("w$id", null)

    /** Its own name, or its kind's with a number if there are several of them. */
    fun of(ctx: Context, kind: Kind, id: Int): String {
        own(ctx, id)?.let { return it }
        val ids = Widgets.ids(ctx, kind)
        return if (ids.size < 2) kind.title else "${kind.title} ${ids.indexOf(id) + 1}"
    }

    /** Without a [name], the widget goes back to its kind's. */
    fun set(ctx: Context, id: Int, name: String) =
        prefs(ctx).edit().apply { if (name.isBlank()) remove("w$id") else putString("w$id", name.trim()) }.apply()

    fun forget(ctx: Context, ids: IntArray) = prefs(ctx).edit().apply { ids.forEach { remove("w$it") } }.apply()
}

/** What a tap on "Fix" does. */
enum class Fix { ASK_HEALTH, SETTINGS, APP_INFO, EDIT, MUSIC }

/** Something that keeps a widget from working as it should, and only the person can set right. */
data class Trouble(val text: String, val fix: Fix)

/** A widget on the Home screen, as the app lists it. */
data class Placed(
    val kind: Kind, val id: Int, val name: String, val about: String, val style: Style, val w: Float, val h: Float, val trouble: Trouble? = null,
) {
    companion object {
        fun all(ctx: Context): List<Placed> = Kind.entries.flatMap { kind ->
            Widgets.ids(ctx, kind).map { id ->
                val s = Styles.load(ctx, kind, id)
                val (w, h) = Widgets.size(ctx, id)
                Placed(kind, id, Names.of(ctx, kind, id), about(kind, s), s, w, h, trouble(ctx, kind, s))
            }
        }

        fun about(kind: Kind, s: Style) = when (kind) {
            Kind.CLOCK -> if (s.layout == ClockLayout.SOLO) "Clock, ${s.name1}" else "Clock, ${s.name1} and ${s.name2}"
            Kind.FIT -> "Fitbit, ${s.fitLayout.label.lowercase()}"
            Kind.BATTERY -> "Battery, ${s.batteryLook.label.lowercase()}"
            Kind.FOLDER -> "Folder, " + if (s.apps.size == 1) "1 app" else "${s.apps.size} apps"
            Kind.MUSIC -> "Music, " + s.musicLayout.label.lowercase()
        }

        fun trouble(ctx: Context, kind: Kind, s: Style): Trouble? {
            // Android then stops the work that keeps the others fresh
            if (kind != Kind.FOLDER && ctx.getSystemService(ActivityManager::class.java).isBackgroundRestricted)
                return Trouble("Battery use is set to Restricted, so this widget may stop updating", Fix.APP_INFO)
            return when (kind) {
                Kind.FIT -> fitTrouble(ctx)
                Kind.CLOCK, Kind.BATTERY -> null
                Kind.MUSIC -> if (Music.allowed(ctx)) null else Trouble("Needs notification access to see and control your music", Fix.MUSIC)
                Kind.FOLDER -> s.apps.count { FolderApps.find(ctx, it) == null }.takeIf { it > 0 }?.let {
                    Trouble(if (it == 1) "1 of its apps isn't on this phone" else "$it of its apps aren't on this phone", Fix.EDIT)
                }
            }
        }

        private fun fitTrouble(ctx: Context): Trouble? {
            val data = Health.saved(ctx)
            val none = data == null || data.isEmpty
            return when {
                !Health.connected(ctx) -> Trouble("Not connected to Health Connect", Fix.ASK_HEALTH)
                none && Health.sharing(ctx) == Sharing.NO_APP -> Trouble("Google Health isn't on this phone", Fix.SETTINGS)
                none && Health.sharing(ctx) == Sharing.OFF -> Trouble("Google Health isn't sharing your numbers", Fix.SETTINGS)
                !Health.inBackground(ctx) -> Trouble("Background access is off, so numbers wait until you open the app", Fix.ASK_HEALTH)
                Health.failure(ctx) != null -> Trouble("The last try to read your numbers failed", Fix.SETTINGS)
                else -> null
            }
        }
    }
}

/** Without it, Health Connect answers only while the app is open. */
fun Health.inBackground(ctx: Context) =
    ctx.checkSelfPermission(HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND) == PackageManager.PERMISSION_GRANTED
