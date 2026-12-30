package com.baldeep.pixelwidgets

import android.app.Activity
import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Bundle
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/** The settings of the one-handed cursor. */
class CursorActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppTheme {
                BarColors()
                Surface(Modifier.fillMaxSize()) {
                    val state = rememberCursor()
                    CursorScreen(state.style, state.allowed, { toFirstScreen() }, state.open, { openAppInfo(this) }, state.giveUp, ::addTile, { startActivity(Intent(Settings.ACTION_SETTINGS)) }, CursorService.ran(this), state.change)
                }
            }
        }
    }

    /** Android asks the person itself, and does nothing if the tile is there already. */
    private fun addTile() = getSystemService(StatusBarManager::class.java).requestAddTileService(
        ComponentName(this, CursorTile::class.java), getString(R.string.cursor_tile), Icon.createWithResource(this, R.drawable.ic_cursor), mainExecutor,
    ) { if (it == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) Toast.makeText(this, "The tile is already there", Toast.LENGTH_SHORT).show() }
}

/** In the Quick Settings. Without the cursor turned on, it opens the options. */
class CursorTile : TileService() {
    override fun onStartListening() { qsTile?.apply { state = Tile.STATE_INACTIVE; updateTile() } }

    override fun onClick() {
        if (CursorService.callFromTile() || isLocked) return
        startActivityAndCollapse(PendingIntent.getActivity(this, 0, Intent(this, CursorActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE))
    }
}

/** Shows nothing itself: the app's shortcut, which Quick Tap can open too, starts it to call the cursor. */
class CursorCallActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!CursorService.call()) startActivity(Intent(this, CursorActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}

class CursorState(val style: CursorStyle, val allowed: Boolean, val open: () -> Unit, val giveUp: () -> Unit, val change: (CursorStyle) -> Unit)

/** The settings as they are saved. Before Android's page opens for the permission, it says what that page is about. */
@Composable
fun rememberCursor(): CursorState {
    val ctx = LocalContext.current
    var style by remember { mutableStateOf(CursorStyle.load(ctx)) }
    var allowed by remember { mutableStateOf(CursorService.allowed(ctx)) }
    var asking by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        style = CursorStyle.load(ctx)
        allowed = CursorService.allowed(ctx)
    }
    val change = { s: CursorStyle ->
        style = s
        CursorStyle.save(ctx, s)
    }
    if (asking) CursorAsk({ asking = false }) {
        asking = false
        change(style.copy(on = true))
        ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }
    return CursorState(style, allowed, { asking = true }, { CursorService.giveUp(); allowed = false }) { s -> if (s.on && !style.on && !allowed) asking = true else change(s) }
}

@Composable
fun CursorAsk(onNo: () -> Unit, onYes: () -> Unit) = AlertDialog(
    onDismissRequest = onNo,
    title = { Text("Allow it in Android's settings") },
    text = {
        Text(
            "Accessibility opens next. Choose One-handed cursor and turn it on.\n\nThis is a strong permission: it lets the app tap, hold and drag for you. " +
                "It does so only when you use the circle, and it doesn't ask to read your screen.",
        )
    },
    confirmButton = { TextButton(onClick = onYes) { Text("Open settings") } },
    dismissButton = { TextButton(onClick = onNo) { Text("Cancel") } },
)

@Composable
fun CursorScreen(s: CursorStyle, allowed: Boolean, onBack: () -> Unit, onAllow: () -> Unit, onInfo: () -> Unit, onGiveUp: () -> Unit, onTile: () -> Unit = {}, onGestures: () -> Unit = {}, ran: Boolean = false, onChange: (CursorStyle) -> Unit) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val works = s.on && allowed
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { androidx.compose.material3.Icon(painterResource(R.drawable.ic_back), "Back") }
            Text("One-handed cursor", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            // Waiting for Android, the switch is off, and a tap on it asks again
            fun flip() = if (s.on && !allowed) onAllow() else onChange(s.copy(on = !s.on))
            Card(onClick = ::flip, shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Use the cursor", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Switch(works, { flip() }, Modifier.semantics { contentDescription = "Use the cursor" })
                }
            }
            if (s.on && !allowed) Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (ran) "Android has stopped the cursor" else "Android hasn't allowed it yet", style = MaterialTheme.typography.titleMedium)
                    Text(if (ran) "In Accessibility, choose One-handed cursor and turn it on. If it is on there already, turn it off and on again." else "In Accessibility, choose One-handed cursor and turn it on.", style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = onAllow) { Text("Open settings") }
                    Text(
                        "If Android said the setting is restricted: open App info, tap the three dots at the top, then Allow restricted settings. After that, open Accessibility again.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    FilledTonalButton(onClick = onInfo) { Text("App info") }
                }
            }
            Block {
                Text(if (works) "Try it now, right here" else "How it works", style = MaterialTheme.typography.titleMedium)
                HOW.forEach { (what, does) -> Column { Text(what, style = MaterialTheme.typography.titleSmall); Text(does, style = MaterialTheme.typography.bodyMedium, color = soft) } }
            }
            Block {
                Text("Features", style = MaterialTheme.typography.titleMedium)
                Choice("Hold, then lift", "A long press where the cursor points", s.press) { onChange(s.copy(press = it)) }
                Choice("Hold, then slide", "Scrolls or moves things. It happens when you lift", s.move) { onChange(s.copy(move = it)) }
                if (s.move) {
                    Chips(CursorSlide.entries, { it.label }, { s.slide == it }) { onChange(s.copy(slide = it)) }
                    Text(
                        when (s.slide) {
                            CursorSlide.BOTH -> "Slide after the first buzz to scroll. Keep holding for a second buzz, then slide to move something, like an app icon."
                            CursorSlide.DRAG -> "It presses, waits, then moves. For example, to move an app icon to another spot."
                            CursorSlide.SWIPE -> "It moves right away. For example, to scroll a page or clear a notification."
                        },
                        style = MaterialTheme.typography.bodyMedium, color = soft,
                    )
                }
                Choice("Push against the top", "Opens your notifications. Pull away and push again for Quick Settings", s.shade) { onChange(s.copy(shade = it)) }
                Choice("Push against the bottom", "Takes a screenshot, once the cursor has stayed there for a moment", s.shot) { onChange(s.copy(shot = it)) }
                Choice("Quick flick on the handle", "Goes back, as on the rest of the edge", s.flick) { onChange(s.copy(flick = it)) }
                Choice("Goes away by itself", if (s.leaves) "After 4 seconds without a touch" else "It stays until you touch elsewhere", s.leaves) { onChange(s.copy(leaves = it)) }
                Choice("Vibration", "When the cursor comes, when a hold starts, and at the edges", s.buzz) { onChange(s.copy(buzz = it)) }
            }
            Block {
                Text("The handle", style = MaterialTheme.typography.titleMedium)
                Group("Edge") { Chips(CursorEdge.entries, { it.label }, { s.edge == it }) { onChange(s.copy(edge = it)) } }
                if (s.edge == CursorEdge.NONE) Text("Call the cursor in one of the other ways below.", style = MaterialTheme.typography.bodyMedium, color = soft)
                else {
                    Slide("Handle position", s.place, CursorStyle.PLACES, { if (it < 40) "High" else if (it <= 60) "Middle" else "Low" }) { onChange(s.copy(place = it)) }
                    Slide("Handle length", s.tall, CursorStyle.TALLS, { "${it / 2}%" }) { onChange(s.copy(tall = it)) }
                    Slide("Handle width", s.wide, CursorStyle.WIDES, { "${it * 100 / CursorStyle.WIDES.last}%" }) { onChange(s.copy(wide = it)) }
                    Text("The width is the strip that feels your thumb. At 100%, the handle is as long as Android allows, as the rest of the edge is for Back.", style = MaterialTheme.typography.bodyMedium, color = soft)
                    if (s.place > 60) Text("Down here, the handle covers the edge of the keyboard.", style = MaterialTheme.typography.bodyMedium, color = soft)
                    }
            }
            Block {
                Text("The cursor", style = MaterialTheme.typography.titleMedium)
                Look { ctx, pen, c, w, h -> pen.cursor(c, w / 2, h / 3, s.shape, CursorPen.color(ctx, s.color), s.size / 100f) }
                Pictures("Shape", CursorShape.entries, { it.label }, s.shape, { onChange(s.copy(shape = it)) }) { ctx, pen, c, w, h, one ->
                    val tip = if (one == CursorShape.ARROW || one == CursorShape.CLASSIC) .15f else .5f
                    pen.cursor(c, w * tip, h * tip, one, CursorPen.color(ctx, s.color), .95f)
                }
                Slide("Cursor size", s.size, CursorStyle.SIZES, { "$it%" }) { onChange(s.copy(size = it)) }
                Tint("Cursor color", s.color) { onChange(s.copy(color = it)) }
                Slide("Cursor speed", s.pace, CursorStyle.PACES, { "${it / 10}.${it % 10}×" }) { onChange(s.copy(pace = it)) }
            }
            Block {
                Text("The circle", style = MaterialTheme.typography.titleMedium)
                Look(190) { ctx, pen, c, w, h -> pen.circle(c, w / 2, h / 2, (s.circle / 2f - 3) * h / 190, s.look, CursorPen.color(ctx, s.circleColor), s.clear) }
                Pictures("Style", CircleLook.entries, { it.label }, s.look, { onChange(s.copy(look = it)) }) { ctx, pen, c, w, h, one ->
                    pen.circle(c, w / 2, h / 2, w * .38f, one, CursorPen.color(ctx, s.circleColor), 100)
                }
                Slide("Circle size", s.circle, CursorStyle.CIRCLES, { "${it * 100 / CursorStyle().circle}%" }) { onChange(s.copy(circle = it)) }
                Slide("Visibility", s.clear, CursorStyle.CLEARS, { "$it%" }) { onChange(s.copy(clear = it)) }
                Tint("Circle color", s.circleColor) { onChange(s.copy(circleColor = it)) }
                Text("The handle and the floating button take this color too.", style = MaterialTheme.typography.bodyMedium, color = soft)
            }
            Block {
                Text("Other ways to call it", style = MaterialTheme.typography.titleMedium)
                Choice("Floating button", "Over all apps. Drag it anywhere, tap it for the cursor", s.float) { onChange(s.copy(float = it)) }
                Group("Quick Settings tile") {
                    Text("Swipe down from the top and tap it.", style = MaterialTheme.typography.bodyMedium, color = soft)
                    FilledTonalButton(onClick = onTile) { Text("Add the tile") }
                }
                Group("Two taps on the back of the phone") {
                    Text("In Android's settings: System, Gestures, Quick Tap. Choose Open app, tap the gear next to it, then the gear next to Pixel Widgets, and choose Show cursor.", style = MaterialTheme.typography.bodyMedium, color = soft)
                    FilledTonalButton(onClick = onGestures) { Text("Open Android's settings") }
                }
                Group("An icon of its own") {
                    Text("Touch and hold the Pixel Widgets icon, then drag Show cursor to your Home screen.", style = MaterialTheme.typography.bodyMedium, color = soft)
                }
            }
            if (!s.on && allowed) Block {
                Text("The permission is still on", style = MaterialTheme.typography.titleMedium)
                Text("The handle is gone, and the cursor does nothing. You can give the permission back too. To use the cursor again, you'd allow it in Android's settings once more.", style = MaterialTheme.typography.bodyMedium)
                FilledTonalButton(onClick = onGiveUp) { Text("Remove permission") }
            }
            Text(
                "It doesn't show on the lock screen. It makes touches only when you use it, doesn't ask to read your screen and sends nothing. Some banking apps may complain while an app has this permission.",
                style = MaterialTheme.typography.bodyMedium, color = soft,
            )
        }
    }
}

private val HOW = listOf(
    "Swipe in" to "From the handle at the edge. The cursor and a circle appear.",
    "Slide the circle" to "Moves the cursor, farther than your thumb.",
    "Tap the circle" to "Taps where the cursor points.",
    "Touch elsewhere" to "The cursor goes away.",
)

/** Shows a choice at its real size, on dark and on light. */
@Composable
private fun Look(tall: Int = 96, draw: (Context, CursorPen, android.graphics.Canvas, Float, Float) -> Unit) {
    val ctx = LocalContext.current
    Canvas(Modifier.fillMaxWidth().height(tall.dp).clip(RoundedCornerShape(20.dp))) {
        drawRect(Brush.horizontalGradient(0f to Color(0xFF14303A), .45f to Color(0xFF14303A), .55f to Color(0xFFE8E6EF), 1f to Color(0xFFE8E6EF)))
        // On each half once
        for (i in 0..1) translate(size.width / 2 * i) { draw(ctx, CursorPen(density), drawContext.canvas.nativeCanvas, size.width / 2, size.height) }
    }
}

/** Chips with a small picture of what they stand for. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Pictures(title: String, all: List<T>, label: (T) -> String, on: T, pick: (T) -> Unit, draw: (Context, CursorPen, android.graphics.Canvas, Float, Float, T) -> Unit) = Group(title) {
    val ctx = LocalContext.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        all.forEach { one ->
            FilterChip(on == one, { pick(one) }, { Text(label(one)) }, leadingIcon = {
                Canvas(Modifier.size(24.dp)) { draw(ctx, CursorPen(density * .6f), drawContext.canvas.nativeCanvas, size.width, size.height, one) }
            })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Tint(title: String, value: Int, set: (Int) -> Unit) {
    var custom by remember { mutableStateOf(false) }
    val fixed = listOf("Like phone" to CursorPen.PHONE, "White" to 0xFFFFFFFF.toInt(), "Black" to 0xFF000000.toInt())
    val own = fixed.none { it.second == value }
    Group(title) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            fixed.forEach { (name, color) -> FilterChip(value == color, { set(color) }, { Text(name) }) }
            FilterChip(own, { custom = true }, { Text("Custom") }, leadingIcon = if (!own) null else {
                { Canvas(Modifier.size(18.dp)) { drawCircle(Color(value)) } }
            })
        }
    }
    if (custom) ColorDialog(if (own) value else 0xFF7FD6B4.toInt(), { custom = false }) { set(it) }
}

@Composable
private fun Choice(title: String, about: String, on: Boolean, set: (Boolean) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(about, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(on, set, Modifier.semantics { contentDescription = title })
}

@Composable
private fun Block(content: @Composable () -> Unit) = Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { content() }
}

/** Its place in All widgets. The switch turns it on, and a tap opens the options. */
@Composable
fun cursorExtra(): Extra {
    val ctx = LocalContext.current
    val state = rememberCursor()
    return cursorExtra(state.style, state.allowed, CursorService.ran(ctx), { if (it && state.style.on) state.open() else state.change(state.style.copy(on = it)) }) { ctx.startActivity(Intent(ctx, CursorActivity::class.java)) }
}

fun cursorExtra(s: CursorStyle, allowed: Boolean, ran: Boolean, flip: (Boolean) -> Unit, open: () -> Unit) = Extra(
    "One-handed cursor", if (s.on && !allowed && ran) "Android has stopped it. Turn it on again" else if (s.on && !allowed) "Waiting for you to allow it in Android's settings" else "Reach the whole screen with your thumb", R.drawable.ic_cursor, s.on && allowed, flip, open,
) { CursorPicture(s.edge) }

/** The top of a phone, with the cursor far from the circle. */
@Composable
private fun CursorPicture(edge: CursorEdge) = Canvas(Modifier.size(96.dp, 56.dp)) {
    val u = size.width / 96
    fun x(v: Float) = (if (edge != CursorEdge.LEFT) v else 96 - v) * u
    drawRoundRect(Color(0xFF14303A), Offset.Zero, size, CornerRadius(12 * u))
    drawCircle(Color(0x55B4C5FF), 12 * u, Offset(x(68f), 36 * u))
    drawCircle(Color(0xFFB4C5FF), 12 * u, Offset(x(68f), 36 * u), style = Stroke(1.5f * u))
    drawRoundRect(Color.White, Offset(x(91f) - 1.25f * u, 16 * u), Size(2.5f * u, 28 * u), CornerRadius(1.25f * u))
    val arrow = CursorPen.arrow(.7f * u).asComposePath()
    translate(x(28f) - 4 * u, 10 * u) { drawPath(arrow, Color.White) }
}
