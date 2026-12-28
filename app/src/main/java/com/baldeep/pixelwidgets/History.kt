package com.baldeep.pixelwidgets

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import org.json.JSONObject

/** The settings before each change since they were opened, for the Undo button. */
class History(before: List<Style> = emptyList()) {
    private var steps by mutableStateOf(before)
    private var lastKey: String? = null
    private var lastAt = 0L

    val isEmpty get() = steps.isEmpty()

    fun changed(old: Style, new: Style, now: Long = SystemClock.uptimeMillis()) {
        if (old == new) return
        // One pull on a slider makes many changes, which are one step
        val key = number(old, new)
        val same = key != null && key == lastKey && now - lastAt < 1000
        lastKey = key
        lastAt = now
        if (!same) steps = (steps + old).takeLast(MOST)
    }

    /** What the settings were before the last change to [now]. */
    fun undo(now: Style): Style {
        lastKey = null
        // A slider that came back to where it was leaves a step that changes nothing
        val left = steps.dropLastWhile { it == now }
        steps = left.dropLast(1)
        return left.lastOrNull() ?: now
    }

    /** The name of the setting that differs, if it is one alone and a number. */
    private fun number(old: Style, new: Style): String? {
        val a = JSONObject(old.toJson())
        val b = JSONObject(new.toJson())
        val keys = (a.keys().asSequence() + b.keys().asSequence()).toSet().filter { a.opt(it)?.toString() != b.opt(it)?.toString() }
        return keys.singleOrNull()?.takeIf { b.opt(it) is Int }
    }

    companion object {
        private const val MOST = 40

        fun saver(kind: Kind): Saver<History, Any> = listSaver({ h -> h.steps.map { it.toJson() } }, { all -> History(all.map { Style.fromJson(it, Style.default(kind)) }) })
    }
}
