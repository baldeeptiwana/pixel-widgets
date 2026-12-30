package com.baldeep.pixelwidgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONException
import org.json.JSONObject
import java.util.UUID

/**
 * How every widget gets from the app to the Home screen. Only the Home screen can place one: its own window shows the widget,
 * and a person either drags it from there to a place or lets the Home screen find one. The app can only tell them so before.
 */
object Placing {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)

    fun tells(ctx: Context) = !prefs(ctx).getBoolean("noPlaceHint", false)
    fun tellNoMore(ctx: Context) = prefs(ctx).edit().putBoolean("noPlaceHint", true).apply()

    /** The [add] key of the widget that was placed last. */
    val placed = MutableStateFlow<String?>(null)

    /** Asks the Home screen for a new widget that gets just this [style]. Gives a key, or null if this Home screen takes no widgets from apps. */
    fun add(ctx: Context, kind: Kind, style: Style): String? {
        val key = UUID.randomUUID().toString()
        // One at a time: a request that was turned down never comes back
        prefs(ctx).edit().putString("adding", Kept(kind, 0, "", style).toJson().put("key", key).toString()).apply()
        return key.takeIf { ask(ctx, kind, style, Uri.fromParts("adding", key, null)) }
    }

    /** [what] comes back to [PinnedReceiver] with the number of the new widget. */
    fun ask(ctx: Context, kind: Kind, style: Style, what: Uri): Boolean {
        val m = AppWidgetManager.getInstance(ctx)
        if (!m.isRequestPinAppWidgetSupported) return false
        val done = PendingIntent.getBroadcast(
            // Mutable, because Android adds the widget's number to it
            ctx, 0, Intent(ctx, PinnedReceiver::class.java).setData(what), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // The folder's general preview has apps in it, which this one may not
        val look = if (kind != Kind.FOLDER) null else Bundle().apply {
            putParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW, FolderViews.build(ctx, 0, style, style.folderSize.w, style.folderSize.h))
        }
        return m.requestPinAppWidget(ComponentName(ctx, Widgets.provider(kind, style)), look, done)
    }

    /** Gives the new widget [id] what it was added with. */
    fun use(ctx: Context, key: String, id: Int) {
        val kept = try {
            JSONObject(prefs(ctx).getString("adding", null) ?: return).takeIf { it.optString("key") == key }?.let(Kept::fromJson)
        } catch (e: JSONException) {
            null
        }
        if (kept == null || Widgets.kindOf(ctx, id) != kept.kind) return
        Styles.save(ctx, kept.kind, id, kept.style)
        Widgets.update(ctx, kept.kind, id)
        prefs(ctx).edit().remove("adding").apply()
        placed.value = key
    }
}

class PinnedReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        val key = intent.data?.schemeSpecificPart ?: return
        if (intent.data?.scheme == "adding") Placing.use(ctx, key, id) else Waiting.use(ctx, key, id)
    }
}

/** Before the Home screen's window opens: how to choose the widget's place there. */
@Composable
fun PlaceDialog(close: () -> Unit, never: () -> Unit, go: () -> Unit) {
    var quiet by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Choose its place") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DragPicture()
                Text("Next, Android shows your widget. Touch and hold it there, then drag it to the spot you want.")
                Text("The Add to home screen button in that window picks a spot for you.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth().toggleable(quiet, role = Role.Checkbox) { quiet = it }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(quiet, null)
                    Text("Don't show this again", Modifier.weight(1f).padding(start = 8.dp))
                }
            }
        },
        confirmButton = { Button(onClick = { if (quiet) never(); go() }) { Text("Continue") } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    )
}

/** A widget that a finger takes from the window at the bottom to a free place among the icons. */
@Composable
private fun DragPicture() {
    val t by rememberInfiniteTransition(label = "drag").animateFloat(0f, 1f, infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "drag")
    val c = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxWidth().height(150.dp)) {
        val u = size.height / 150f
        val phone = Size(110 * u, size.height)
        val left = (size.width - phone.width) / 2
        fun box(x: Float, y: Float, w: Float, h: Float, r: Float, color: Color) = drawRoundRect(color, Offset(left + x * u, y * u), Size(w * u, h * u), CornerRadius(r * u))
        box(0f, 0f, 110f, 150f, 14f, c.surfaceContainerLowest)
        for (row in 0..2) for (column in 0..3) if (row != 1 || column < 1) box(10f + column * 24, 12f + row * 24, 18f, 18f, 6f, c.outlineVariant)
        val go = ((t - 0.2f) / 0.45f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
        // The window goes away once the drag starts
        if (go == 0f) box(4f, 92f, 102f, 54f, 12f, c.surfaceContainerHighest)
        else drawRoundRect(c.primary, Offset(left + 34 * u, 36 * u), Size(66 * u, 18 * u), CornerRadius(6 * u), Stroke(1.5f * u))
        val x = 22f + (34f - 22f) * go
        val y = 108f + (36f - 108f) * go
        box(x, y, 66f, 18f, 6f, c.primary)
        if (t in 0.08f..0.72f) drawCircle(c.onSurface.copy(alpha = 0.45f), 8 * u, Offset(left + (x + 33) * u, (y + 12) * u))
        drawRoundRect(c.outline, Offset(left, 0f), phone, CornerRadius(14 * u), Stroke(1.5f * u))
    }
}
