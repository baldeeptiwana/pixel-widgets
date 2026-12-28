package com.baldeep.pixelwidgets

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color as AColor
import android.os.Bundle
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.ZoneId
import kotlin.math.min
import kotlin.math.roundToInt

/** The settings of one placed widget, or (id 0) those that a new widget starts with. */
class EditActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        val kind = (if (id != 0) Widgets.kindOf(this, id) else Kind.entries.firstOrNull { it.name == intent.getStringExtra("kind") })
        if (kind == null) return finish()
        setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        val (w, h) = if (id != 0) Widgets.size(this, id) else 360f to 92f
        setContent {
            AppTheme {
                Surface(Modifier.fillMaxSize()) {
                    var style by remember { mutableStateOf(Styles.load(this@EditActivity, kind, id)) }
                    Editor(
                        kind, style, Health.saved(this@EditActivity) ?: FitData.sample, w, h, placed = id != 0,
                        onChange = {
                            style = it
                            Styles.save(this@EditActivity, kind, id, it)
                            if (id != 0) Widgets.update(this@EditActivity, kind, id)
                        },
                        onDone = {
                            if (id == 0) addToHome(this@EditActivity, kind)
                            finish()
                        },
                    )
                }
            }
        }
    }
}

private val bright = Brush.linearGradient(listOf(Color(0xFF12B5C9), Color(0xFF2E7DD7), Color(0xFFD33A5B), Color(0xFFF08A24), Color(0xFFE2BC22)))
private val dark = Brush.linearGradient(listOf(Color(0xFF0B1220), Color(0xFF1D2B45), Color(0xFF0E1A17)))
private val pale = Brush.linearGradient(listOf(Color(0xFFF4EFE6), Color(0xFFDDE7EC)))

/** The widget itself, made by the same code as on the Home screen, on a stand-in for a wallpaper. */
@Composable
fun WidgetPreview(kind: Kind, style: Style, data: FitData?, w: Float, h: Float, ground: Int = 0) {
    BoxWithConstraints(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(listOf(bright, dark, pale)[ground]).padding(horizontal = 12.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        val wide = min(w, maxWidth.value)
        AndroidView(
            factory = { FrameLayout(it) },
            modifier = Modifier.size(wide.dp, h.dp),
            update = { box ->
                val views = if (kind == Kind.CLOCK) ClockViews.build(box.context, style, wide, h)
                else FitViews.build(box.context, style, data, true, wide, h)
                box.removeAllViews()
                box.addView(views.apply(box.context, box))
            },
        )
        // Taps on the preview must not leave the app
        Box(Modifier.matchParentSize().clickable(enabled = false) {})
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Editor(
    kind: Kind, s: Style, data: FitData?, w: Float, h: Float, placed: Boolean,
    startTab: Int = 0, onChange: (Style) -> Unit, onDone: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(startTab) }
    var ground by rememberSaveable { mutableIntStateOf(0) }
    var tall by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (kind == Kind.CLOCK) "Big clock" else "Fitbit today", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            Button(onClick = onDone) { Text(if (placed) "Done" else "Add to Home screen") }
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WidgetPreview(kind, s, data, w, if (tall) 190f else h, ground)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Bright", "Dark", "Pale").forEachIndexed { i, n -> FilterChip(ground == i, { ground = i }, { Text(n) }) }
                if (!placed) FilterChip(tall, { tall = !tall }, { Text("Two rows high") })
            }
        }
        PrimaryTabRow(selectedTabIndex = tab) {
            listOf("Look", if (kind == Kind.CLOCK) "Clocks" else "Numbers").forEachIndexed { i, n ->
                Tab(tab == i, { tab = i }, text = { Text(n) })
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            when {
                tab == 0 -> Look(kind, s, onChange)
                kind == Kind.CLOCK -> Clocks(s, onChange)
                else -> Numbers(s, onChange)
            }
        }
    }
}

// --- The tabs

@Composable
private fun Look(kind: Kind, s: Style, set: (Style) -> Unit) {
    Group("Start from") {
        Chips(presets(kind), { it.label }, { it.apply(s) == s }) { set(it.apply(s)) }
    }
    SavedLooks(s, set)
    Group("Card color") {
        val ctx = LocalContext.current
        var custom by remember { mutableStateOf(false) }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Scheme.entries.forEach { c ->
                Swatch(c.label, Color(cardColor(ctx, s.copy(scheme = c))), s.scheme == c) {
                    // A new color on an invisible card would not show
                    set(s.copy(scheme = c, cardOpacity = if (s.cardOpacity == 0) 100 else s.cardOpacity))
                    if (c == Scheme.CUSTOM) custom = true
                }
            }
        }
        if (custom) ColorDialog(s.customColor, { custom = false }) { set(s.copy(scheme = Scheme.CUSTOM, customColor = it)); custom = false }
    }
    Slide("Card opacity", s.cardOpacity, 0..100, { if (it == 0) "Invisible" else "$it%" }) { set(s.copy(cardOpacity = it)) }
    if (kind == Kind.FIT) Slide("Pill opacity", s.pillOpacity, 0..100, { if (it == 0) "Invisible" else "$it%" }) { set(s.copy(pillOpacity = it)) }
    Slide("Roundness", s.corner, 0..48, { "$it" }) { set(s.copy(corner = it)) }
    Group("Text color") {
        var custom by remember { mutableStateOf(false) }
        val fixed = listOf(0 to "Automatic", AColor.WHITE to "White", AColor.BLACK to "Black")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            fixed.forEach { (c, n) -> FilterChip(s.ink == c, { set(s.copy(ink = c)) }, { Text(n) }) }
            FilterChip(fixed.none { it.first == s.ink }, { custom = true }, { Text("Custom") })
        }
        if (custom) ColorDialog(if (s.ink == 0) AColor.WHITE else s.ink, { custom = false }) { set(s.copy(ink = it)); custom = false }
    }
    Group("Font") {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WidgetFont.entries.forEach { f ->
                FilterChip(s.font == f, { set(s.copy(font = f)) }, { Text(f.label, fontFamily = remember(f) { FontFamily(Font(f.fonts[1])) }) })
            }
        }
        if (s.font.fonts.distinct().size > 1) Chips(listOf(0, 1, 2), { listOf("Light", "Medium", "Bold")[it] }, { s.weight == it }) { set(s.copy(weight = it)) }
    }
    Slide("Text size", s.scale, 60..(if (kind == Kind.CLOCK) 100 else 125), { "$it%" }) { set(s.copy(scale = it)) }
    Toggle("Text shadow", "Easier to read on a busy wallpaper", s.shadow) { set(s.copy(shadow = it)) }
}

@Composable
private fun Clocks(s: Style, set: (Style) -> Unit) {
    Group("Layout") { Chips(ClockLayout.entries, { it.label }, { s.layout == it }) { set(s.copy(layout = it)) } }
    Place("First clock", s.name1, s.zone1) { n, z -> set(s.copy(name1 = n, zone1 = z)) }
    if (s.layout != ClockLayout.SOLO) Place("Second clock", s.name2, s.zone2) { n, z -> set(s.copy(name2 = n, zone2 = z)) }
    Group("Hours") { Chips(listOf(0, 12, 24), { if (it == 0) "Like the phone" else "$it-hour" }, { s.hours == it }) { set(s.copy(hours = it)) } }
    Toggle("City names", null, s.showNames) { set(s.copy(showNames = it)) }
    Toggle("Day and date", null, s.showDate) { set(s.copy(showDate = it)) }
    TapRow("A tap opens", s.tapClock, listOf(Tap.ALARMS, Tap.SETTINGS)) { set(s.copy(tapClock = it)) }
}

@Composable
private fun Numbers(s: Style, set: (Style) -> Unit) {
    Slide("Daily step goal", s.goal / 500, 2..60, { "%,d".format(it * 500) }) { set(s.copy(goal = it * 500)) }
    Group("Show") {
        Text("One row high, the widget fits heart rate and the first three that are on. Make it two rows high for more.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Stat.entries.forEach { st ->
            Toggle(st.label, null, st in s.stats) { on -> set(s.copy(stats = Stat.entries.filter { if (it == st) on else it in s.stats })) }
        }
        Toggle("Heart rate", "The last reading that your Fitbit synced", s.showHeart) { set(s.copy(showHeart = it)) }
        Toggle("Last 7 days", "Bars, when the widget is two rows high", s.showWeek) { set(s.copy(showWeek = it)) }
        Toggle("Time of the last reading", "Tells how old your Fitbit's last sync is", s.showTime) { set(s.copy(showTime = it)) }
    }
    Group("Distance in") { Chips(listOf(true, false), { if (it) "Miles" else "Kilometers" }, { s.miles == it }) { set(s.copy(miles = it)) } }
    val taps = listOf(Tap.REFRESH, Tap.HEALTH, Tap.SETTINGS)
    TapRow("A tap on the steps", s.tapSteps, taps) { set(s.copy(tapSteps = it)) }
    TapRow("A tap on the rest", s.tapRest, taps) { set(s.copy(tapRest = it)) }
}

@Composable
private fun SavedLooks(s: Style, set: (Style) -> Unit) {
    val ctx = LocalContext.current
    var looks by remember { mutableStateOf(Looks.all(ctx)) }
    var naming by remember { mutableStateOf(false) }
    var everywhere by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<String?>(null) }
    val current = looks.firstOrNull { s.withLook(it.second) == s }?.first
    Group("My looks") {
        if (looks.isEmpty()) Text("Save the colors, font and shape that you like, then use them on any widget.", style = MaterialTheme.typography.bodyMedium)
        else Chips(looks, { it.first }, { it.first == current }) { set(s.withLook(it.second)) }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (current == null) FilledTonalButton(onClick = { naming = true }) { Text("Save this look") }
            else TextButton(onClick = { deleting = current }) { Text("Delete $current") }
            TextButton(onClick = { everywhere = true }) { Text("Use on all widgets") }
        }
    }
    if (naming) {
        var name by remember { mutableStateOf("") }
        val taken = looks.any { it.first == name.trim() }
        AlertDialog(
            onDismissRequest = { naming = false },
            confirmButton = {
                Button(enabled = name.isNotBlank(), onClick = {
                    Looks.save(ctx, name.trim(), s)
                    looks = Looks.all(ctx)
                    naming = false
                }) { Text(if (taken) "Replace" else "Save") }
            },
            dismissButton = { TextButton(onClick = { naming = false }) { Text("Cancel") } },
            title = { Text("Name this look") },
            text = { OutlinedTextField(name, { name = it.take(20) }, label = { Text("Name") }, singleLine = true) },
        )
    }
    deleting?.let { name ->
        Sure("Delete $name?", "Widgets that use it keep how they look.", "Delete", { deleting = null }) {
            Looks.delete(ctx, name)
            looks = Looks.all(ctx)
        }
    }
    if (everywhere) Sure(
        "Use this look on all widgets?", "It replaces the colors, font and shape of every widget. What each one shows stays.", "Use on all", { everywhere = false },
    ) { Looks.useEverywhere(ctx, s) }
}

@Composable
private fun Sure(title: String, note: String, yes: String, close: () -> Unit, act: () -> Unit) {
    AlertDialog(
        onDismissRequest = close,
        confirmButton = { Button(onClick = { act(); close() }) { Text(yes) } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
        title = { Text(title) },
        text = { Text(note) },
    )
}

@Composable
private fun TapRow(title: String, tap: String, own: List<String>, set: (String) -> Unit) {
    val ctx = LocalContext.current
    var picking by remember { mutableStateOf(false) }
    Group(title) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            own.forEach { FilterChip(tap == it, { set(it) }, { Text(Tap.label(ctx, it)) }) }
            FilterChip(tap !in own, { picking = true }, { Text(if (tap in own) "Another app" else Tap.label(ctx, tap)) })
        }
    }
    if (picking) AppDialog({ picking = false }) { set(it); picking = false }
}

@Composable
private fun AppDialog(close: () -> Unit, pick: (String) -> Unit) {
    val ctx = LocalContext.current
    var find by remember { mutableStateOf("") }
    val apps by produceState(emptyList<Pair<String, String>>()) { value = withContext(Dispatchers.IO) { Tap.apps(ctx) } }
    AlertDialog(
        onDismissRequest = close,
        confirmButton = { TextButton(onClick = close) { Text("Cancel") } },
        title = { Text("Open an app") },
        text = {
            Column {
                OutlinedTextField(find, { find = it }, Modifier.fillMaxWidth(), label = { Text("App name") }, singleLine = true)
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(apps.filter { it.first.contains(find.trim(), ignoreCase = true) }) { (name, pkg) ->
                        Text(name, Modifier.fillMaxWidth().clickable { pick(pkg) }.padding(vertical = 14.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
    )
}

// --- The controls

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        content()
    }
}

@Composable
private fun <T> Chips(all: List<T>, label: (T) -> String, on: (T) -> Boolean, pick: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        all.forEach { FilterChip(on(it), { pick(it) }, { Text(label(it)) }) }
    }
}

@Composable
private fun Slide(title: String, value: Int, range: IntRange, show: (Int) -> String, set: (Int) -> Unit) {
    Column {
        Row {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(show(value), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { if (it.roundToInt() != value) set(it.roundToInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            modifier = Modifier.semantics { contentDescription = title },
        )
    }
}

@Composable
private fun Toggle(title: String, note: String?, on: Boolean, set: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { set(!on) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(on, set)
    }
}

@Composable
private fun Swatch(name: String, color: Color, on: Boolean, pick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            Modifier.size(52.dp).clip(CircleShape).background(color)
                .border(if (on) 4.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                .clickable(onClick = pick).semantics { contentDescription = name; selected = on }
        )
        Text(name, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun ColorDialog(start: Int, close: () -> Unit, done: (Int) -> Unit) {
    val hsv = remember { FloatArray(3).also { AColor.colorToHSV(start, it) } }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var sat by remember { mutableFloatStateOf(hsv[1]) }
    var light by remember { mutableFloatStateOf(hsv[2]) }
    val color = AColor.HSVToColor(floatArrayOf(hue, sat, light))
    AlertDialog(
        onDismissRequest = close,
        confirmButton = { Button(onClick = { done(color) }) { Text("Use color") } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
        title = { Text("Pick a color") },
        text = {
            Column {
                Box(Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(20.dp)).background(Color(color)))
                Text("Hue", Modifier.padding(top = 16.dp))
                Slider(hue, { hue = it }, valueRange = 0f..360f)
                Text("Strength")
                Slider(sat, { sat = it })
                Text("Brightness")
                Slider(light, { light = it })
            }
        },
    )
}

@Composable
private fun Place(title: String, name: String, zone: String, set: (String, String) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    Group(title) {
        OutlinedTextField(name, { set(it.take(24), zone) }, Modifier.fillMaxWidth(), label = { Text("Name on the widget") }, singleLine = true)
        TextButton(onClick = { picking = true }) { Text("Time zone: " + zoneName(zone)) }
    }
    if (picking) ZoneDialog({ picking = false }) { z ->
        // A name that only repeated the old zone follows the new one
        val follows = name.isBlank() || name == city(zone) || zone != z
        set(if (follows) city(z) else name, z)
        picking = false
    }
}

private fun city(zone: String) = if (zone.isEmpty()) "Here" else zone.substringAfterLast('/').replace('_', ' ')
private fun zoneName(zone: String) = if (zone.isEmpty()) "this phone's" else city(zone)

@Composable
private fun ZoneDialog(close: () -> Unit, pick: (String) -> Unit) {
    var find by remember { mutableStateOf("") }
    val all = remember { listOf("") + ZoneId.getAvailableZoneIds().filter { '/' in it && !it.startsWith("Etc/") && !it.startsWith("SystemV/") }.sortedBy(::city) }
    val shown = all.filter { find.isBlank() || it.replace('_', ' ').contains(find.trim(), ignoreCase = true) }
    AlertDialog(
        onDismissRequest = close,
        confirmButton = { TextButton(onClick = close) { Text("Cancel") } },
        title = { Text("Time zone") },
        text = {
            Column {
                OutlinedTextField(find, { find = it }, Modifier.fillMaxWidth(), label = { Text("Large city or region") }, singleLine = true)
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(shown) { z ->
                        Column(Modifier.fillMaxWidth().clickable { pick(z) }.padding(vertical = 10.dp)) {
                            Text(if (z.isEmpty()) "This phone's time zone" else city(z), style = MaterialTheme.typography.bodyLarge)
                            if (z.isNotEmpty()) Text(z.replace('_', ' '), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
    )
}
