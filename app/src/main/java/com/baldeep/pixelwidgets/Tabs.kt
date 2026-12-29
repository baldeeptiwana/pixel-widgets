package com.baldeep.pixelwidgets

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class Page(val title: String, val icon: Int) {
    ALL("All widgets", R.drawable.ic_widgets), HOME("On Home screen", R.drawable.ic_on_home), SETTINGS("Settings", R.drawable.ic_settings)
}

/** How a tab lists its widgets. Each tab remembers its own. */
enum class Shown(val label: String, val icon: Int) {
    TILES("Tiles", R.drawable.ic_view_tiles), LIST("List", R.drawable.ic_view_list), ICONS("Icons", R.drawable.ic_view_icons);

    companion object {
        private fun prefs(ctx: Context) = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)
        fun of(ctx: Context, page: Page) = entries.firstOrNull { it.name == prefs(ctx).getString("shown_${page.name}", null) } ?: TILES
        fun keep(ctx: Context, page: Page, shown: Shown) = prefs(ctx).edit().putString("shown_${page.name}", shown.name).apply()
    }
}

/**
 * Something in All widgets that is turned on and off, and not put on the Home screen. A tap on it calls [onOpen], for its
 * own settings. [about] may change, to tell why it is off. [picture] is drawn on the tile and, smaller, in the list.
 */
class Extra(
    val name: String, val about: String, val icon: Int, val on: Boolean,
    val onFlip: (Boolean) -> Unit, val onOpen: () -> Unit, val picture: @Composable () -> Unit,
)

fun iconOf(kind: Kind) = when (kind) { Kind.CLOCK -> R.drawable.ic_clock; Kind.FIT -> R.drawable.ic_heart; Kind.FOLDER -> R.drawable.ic_folder; Kind.BATTERY -> R.drawable.ic_battery; Kind.MUSIC -> R.drawable.ic_music }

/** The tabs at the foot, and [content] above them. A dot marks a tab where something waits for the person. */
@Composable
fun AppScreen(page: Page, onPage: (Page) -> Unit, bar: SnackbarHostState = remember { SnackbarHostState() }, update: Boolean = false, trouble: Boolean = false, content: @Composable () -> Unit) {
    Scaffold(
        snackbarHost = { SnackbarHost(bar) },
        bottomBar = {
            NavigationBar {
                Page.entries.forEach { p ->
                    val dot = p == Page.SETTINGS && update || p == Page.HOME && trouble
                    NavigationBarItem(
                        selected = p == page, onClick = { onPage(p) }, label = { Text(p.title) },
                        icon = {
                            BadgedBox({ if (dot) Badge(Modifier.semantics { contentDescription = if (p == Page.HOME) "A widget needs attention" else "An update is ready" }) }) {
                                Icon(painterResource(p.icon), null)
                            }
                        },
                    )
                }
            }
        },
    ) { room -> Box(Modifier.padding(room).fillMaxSize()) { content() } }
}

/** A tab's title, its view buttons if it has any, and what it holds. */
@Composable
fun Tab(page: Page, views: Boolean = true, content: @Composable ColumnScope.(Shown) -> Unit) {
    val ctx = LocalContext.current
    var shown by remember(page) { mutableStateOf(Shown.of(ctx, page)) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp), Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(page.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge.copy(fontSize = MaterialTheme.typography.headlineSmall.fontSize), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (views) Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.padding(4.dp)) {
                    Shown.entries.forEach { v ->
                        val on = v == shown
                        IconButton(
                            onClick = { shown = v; Shown.keep(ctx, page, v) },
                            Modifier.semantics { selected = on }.background(if (on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, CircleShape),
                        ) { Icon(painterResource(v.icon), v.label, tint = if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
        content(shown)
    }
}

/** What stands in for the wallpaper under a widget: dark enough for white words, light enough for a black card. */
@Composable
private fun wall(): Color {
    val c = MaterialTheme.colorScheme
    return if (AppColors.dark()) lerp(c.surface, c.primary, 0.42f) else lerp(c.surface, c.primary, 0.55f)
}

private val tile = RoundedCornerShape(28.dp)

@Composable
private fun Tile(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Surface(modifier.fillMaxWidth(), tile, MaterialTheme.colorScheme.surfaceContainer) {
    Column(Modifier.padding(12.dp), content = content)
}

/** A picture on its stand-in wallpaper. What lies over it takes the taps, so that the widget itself never does. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Stage(label: String, onTap: () -> Unit, onHold: (() -> Unit)? = null, tall: Dp? = null, picture: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxWidth().then(if (tall != null) Modifier.heightIn(min = tall) else Modifier).clip(RoundedCornerShape(20.dp)).background(wall()),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.padding(12.dp)) { picture() }
        Box(Modifier.matchParentSize().combinedClickable(onClickLabel = label, onLongClickLabel = "More", onLongClick = onHold, onClick = onTap))
    }
}

/** The same in the list. [taps] go over the picture, as the widget in it would keep them from what lies around. */
@Composable
private fun Thumb(taps: Modifier = Modifier.clickable(enabled = false) {}, picture: @Composable () -> Unit) = Box(Modifier.size(92.dp, 68.dp).clip(RoundedCornerShape(16.dp)).background(wall()).padding(6.dp), contentAlignment = Alignment.Center) {
    picture()
    Box(Modifier.matchParentSize().then(taps))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Line(name: String, about: String, onTap: () -> Unit, onHold: (() -> Unit)? = null, note: String? = null, picture: @Composable () -> Unit, end: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).combinedClickable(onLongClick = onHold, onClick = onTap).padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The row beside it says the same to a screen reader
        Thumb(Modifier.clearAndSetSemantics {}.combinedClickable(onLongClick = onHold, onClick = onTap), picture)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(about, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (note != null) Text(note, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
        }
        end()
    }
}

@Composable
fun Lines(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.clip(tile), Arrangement.spacedBy(2.dp), content = content)

/** Three in a row. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun <T> Icons(all: List<T>, name: (T) -> String, icon: (T) -> Int, onTap: (T) -> Unit, onHold: ((T) -> Unit)? = null, mark: @Composable (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        all.chunked(3).forEach { row ->
            Row {
                row.forEach { one ->
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).combinedClickable(onLongClick = onHold?.let { { it(one) } }) { onTap(one) }.padding(vertical = 8.dp),
                        Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
                    ) {
                        Box {
                            Box(Modifier.size(76.dp).background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(26.dp)), contentAlignment = Alignment.Center) {
                                Icon(painterResource(icon(one)), null, Modifier.size(34.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                            }
                            mark(one)
                        }
                        Text(name(one), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                repeat(3 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

// --- All widgets

private fun aboutKind(kind: Kind) = when (kind) {
    Kind.CLOCK -> "Two cities with their sky and weather"
    Kind.FIT -> "Steps, heart rate, sleep and more, filling toward your goals"
    Kind.FOLDER -> "Your apps in any size, to scroll through"
    Kind.BATTERY -> "How much is left and when it runs out, in nine looks"
    Kind.MUSIC -> "The song that plays, with the buttons to control it"
}

@Composable
fun AllTab(data: FitData?, placed: List<Placed>, extras: List<Extra> = emptyList()) = Tab(Page.ALL) { shown ->
    val ctx = LocalContext.current
    @Composable
    fun picture(kind: Kind, most: Float) = if (kind == Kind.MUSIC) Styles.load(ctx, kind, 0).let { s -> s.musicLayout.size.let { (w, h) -> WidgetPicture(kind, s, null, w, h, most) } }
        else WidgetPicture(kind, Styles.load(ctx, kind, 0), data ?: FitData.sample, if (kind == Kind.FOLDER) 300f else 330f, if (kind == Kind.CLOCK) 96f else if (kind == Kind.FIT || kind == Kind.BATTERY) 92f else 170f, most)
    when (shown) {
        Shown.TILES -> {
            Kind.entries.forEach { kind ->
                Tile {
                    Stage("Customize", { openEditor(ctx, kind, 0) }) { picture(kind, 170f) }
                    Column(Modifier.padding(start = 6.dp, end = 6.dp, top = 12.dp)) {
                        Text(kind.title, style = MaterialTheme.typography.titleMedium)
                        Text(aboutKind(kind), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (kind == Kind.FIT && data == null) SampleNote()
                    }
                    Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { addToHome(ctx, kind) }) { Text("Add to Home screen") }
                        FilledTonalButton(onClick = { openEditor(ctx, kind, 0) }) { Text("Customize") }
                    }
                }
            }
            extras.forEach { e ->
                Tile {
                    Stage("Settings", e.onOpen) { e.picture() }
                    Row(Modifier.padding(start = 6.dp, end = 6.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(e.name, style = MaterialTheme.typography.titleMedium)
                            Text(e.about, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(e.on, e.onFlip, Modifier.semantics { contentDescription = e.name })
                    }
                }
            }
        }
        Shown.LIST -> Lines {
            Kind.entries.forEach { kind ->
                val count = placed.count { it.kind == kind }
                Line(kind.title, if (count == 0) "Not on your Home screen" else "$count on your Home screen", { openEditor(ctx, kind, 0) }, picture = { picture(kind, 56f) }) {
                    Button(onClick = { addToHome(ctx, kind) }, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
                        Icon(painterResource(R.drawable.ic_plus), null, Modifier.size(18.dp))
                        Text("Add", Modifier.padding(start = 6.dp))
                    }
                }
            }
            extras.forEach { e -> Line(e.name, e.about, e.onOpen, picture = e.picture) { Switch(e.on, e.onFlip, Modifier.semantics { contentDescription = e.name }) } }
        }
        Shown.ICONS -> {
            Icons<Any>(
                Kind.entries + extras, { if (it is Kind) it.title else (it as Extra).name }, { if (it is Kind) iconOf(it) else (it as Extra).icon },
                { if (it is Kind) addToHome(ctx, it) else (it as Extra).onOpen() }, { if (it is Kind) openEditor(ctx, it, 0) else (it as Extra).onOpen() },
            ) { one ->
                if (one is Kind) Mark(R.drawable.ic_plus, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, null)
                else if ((one as Extra).on) Surface(Modifier.offset(44.dp, 58.dp), CircleShape, MaterialTheme.colorScheme.primary) {
                    Text("On", Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelMedium)
                }
            }
            Text(
                "Tap a widget to add it to your Home screen. Touch and hold to customize it first.", Modifier.fillMaxWidth().padding(8.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
        }
    }
}

/** On the lower corner of an icon, or on the upper one with [high]. */
@Composable
private fun Mark(icon: Int, back: Color, front: Color, says: String?, high: Boolean = false) = Box(
    Modifier.offset(54.dp, if (high) (-6).dp else 54.dp).size(26.dp).background(back, CircleShape), contentAlignment = Alignment.Center,
) { Icon(painterResource(icon), says, Modifier.size(18.dp), tint = front) }

// --- On Home screen

/** Narrow widgets that follow each other share a row. */
fun inRows(all: List<Placed>): List<List<Placed>> = all.fold(emptyList()) { rows, one ->
    val last = rows.lastOrNull()
    if (one.w < 200f && last?.size == 1 && last[0].w < 200f) rows.dropLast(1) + listOf(last + one) else rows + listOf(listOf(one))
}

@Composable
fun HomeTab(
    placed: List<Placed>, data: FitData?, waiting: List<Pair<String, Kept>> = emptyList(), onChange: () -> Unit = {}, onAll: () -> Unit = {},
    onFix: (Placed, Fix) -> Unit = { _, _ -> }, onAddKept: (String, Kept) -> Unit = { _, _ -> }, say: (String) -> Unit = {},
) = Tab(Page.HOME, views = placed.isNotEmpty()) { shown ->
    val ctx = LocalContext.current
    var held by rememberSaveable { mutableStateOf<Int?>(null) }
    if (waiting.isNotEmpty()) WaitingCard(waiting, placed, onAddKept, onChange)
    if (placed.isEmpty() && waiting.isEmpty()) Tile {
        Column(Modifier.padding(8.dp), Arrangement.spacedBy(12.dp)) {
            Text("No widgets yet", style = MaterialTheme.typography.titleMedium)
            Text("Widgets that you put on your Home screen show up here, to edit them.", style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onAll) { Text("See all widgets") }
        }
    }
    when (shown) {
        Shown.TILES -> inRows(placed).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { p -> key(p.id) {
                    Tile(Modifier.weight(1f)) {
                        Row(Modifier.padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            More(p) { held = p.id }
                        }
                        Stage("Edit ${p.name}", { openEditor(ctx, p.kind, p.id) }, { held = p.id }, if (row.size > 1) 214.dp else null) { WidgetPicture(p.kind, p.style, data, p.w, p.h, if (row.size > 1) 190f else 230f) }
                        p.trouble?.let { t ->
                            Row(
                                Modifier.padding(top = 12.dp).fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(20.dp)).padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(t.text, Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
                                FixButton { onFix(p, t.fix) }
                            }
                        }
                    }
                } }
            }
        }
        Shown.LIST -> if (placed.isNotEmpty()) Lines {
            placed.forEach { p -> key(p.id) {
                Line(p.name, p.about, { openEditor(ctx, p.kind, p.id) }, { held = p.id }, if (p.trouble != null) "Needs attention" else null, { WidgetPicture(p.kind, p.style, data, p.w, p.h, 56f) }) { More(p) { held = p.id } }
            } }
        }
        Shown.ICONS -> Icons(placed, { it.name }, { iconOf(it.kind) }, { openEditor(ctx, it.kind, it.id) }, { held = it.id }) {
            if (it.trouble != null) Mark(R.drawable.ic_warn, MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError, "Needs attention", high = true)
        }
    }
    placed.firstOrNull { it.id == held }?.let { HoldSheet(it, placed, data, { held = null }, onChange, onFix, say) }
}

@Composable
private fun More(p: Placed, open: () -> Unit) = IconButton(onClick = open) { Icon(painterResource(R.drawable.ic_more), "More for ${p.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }

@Composable
private fun FixButton(act: () -> Unit) = Button(
    onClick = act, colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer),
) { Text("Fix") }

/** Widgets from a backup, each with one tap to come back. */
@Composable
private fun WaitingCard(waiting: List<Pair<String, Kept>>, placed: List<Placed>, onAdd: (String, Kept) -> Unit, onChange: () -> Unit) {
    val ctx = LocalContext.current
    var using by remember { mutableStateOf<Pair<String, Kept>?>(null) }
    var dropping by remember { mutableStateOf(false) }
    Surface(shape = tile, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(20.dp), Arrangement.spacedBy(12.dp)) {
            Text("From your backup", style = MaterialTheme.typography.titleMedium)
            Text("Android wants you to add each one yourself. It comes with its settings.", style = MaterialTheme.typography.bodyMedium)
            waiting.forEach { one ->
                val (key, kept) = one
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(kept.name.ifEmpty { kept.kind.title }, style = MaterialTheme.typography.titleSmall)
                        Text(Placed.about(kept.kind, kept.style), style = MaterialTheme.typography.bodyMedium)
                        if (placed.any { it.kind == kept.kind }) TextButton(onClick = { using = one }, contentPadding = ButtonDefaults.TextButtonWithIconContentPadding, modifier = Modifier.offset((-12).dp)) { Text("Use on a widget you have") }
                    }
                    Button(onClick = { onAdd(key, kept) }) { Text("Add") }
                }
            }
            TextButton(onClick = { dropping = true }, Modifier.offset((-12).dp)) { Text("Remove this list") }
        }
    }
    using?.let { (key, kept) ->
        AlertDialog(
            onDismissRequest = { using = null }, confirmButton = { TextButton(onClick = { using = null }) { Text("Cancel") } },
            title = { Text("Use it on which one?") },
            text = {
                Column {
                    placed.filter { it.kind == kept.kind }.forEach { p ->
                        Text(p.name, Modifier.fillMaxWidth().clickable { Waiting.use(ctx, key, p.id); using = null; onChange() }.padding(vertical = 14.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            },
        )
    }
    if (dropping) Sure("Remove this list?", "Your backup file stays, so you can restore it again.", "Remove", { dropping = false }) { Waiting.set(ctx, emptyList()); onChange() }
}

/** What can be done with one widget. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HoldSheet(p: Placed, all: List<Placed>, data: FitData?, close: () -> Unit, onChange: () -> Unit, onFix: (Placed, Fix) -> Unit, say: (String) -> Unit) {
    val ctx = LocalContext.current
    var naming by remember { mutableStateOf(false) }
    var copying by remember { mutableStateOf(false) }
    val others = all.filter { it.kind == p.kind && it.id != p.id }
    if (!naming && !copying) ModalBottomSheet(onDismissRequest = close) {
        HoldActions(
            p, others.size, data, onEdit = { close(); openEditor(ctx, p.kind, p.id) }, onRename = { naming = true }, onCopy = { copying = true },
            onSaved = { close(); openEditor(ctx, p.kind, p.id, saved = true) }, onFix = { close(); onFix(p, it) },
        )
    }
    if (naming) NameDialog("Rename this widget", Names.own(ctx, p.id) ?: "", "Only this app shows the name. Leave it empty for ${p.kind.title}.", 24, empty = true, close = close) {
        Names.set(ctx, p.id, it)
        close()
        onChange()
    }
    if (copying) {
        var chosen by remember { mutableStateOf(if (others.size == 1) setOf(others[0].id) else emptySet()) }
        AlertDialog(
            onDismissRequest = close,
            title = { Text("Copy its look to") },
            text = {
                Column {
                    others.forEach { o ->
                        fun flip() { chosen = if (o.id in chosen) chosen - o.id else chosen + o.id }
                        Row(Modifier.fillMaxWidth().clickable { flip() }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(o.id in chosen, { flip() })
                            Text(o.name, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    Text(
                        (if (p.kind == Kind.FOLDER) "Each folder keeps its own apps." else "What each one shows stays.") + " How it looked before is kept under Saved.",
                        Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            confirmButton = {
                Button(enabled = chosen.isNotEmpty(), onClick = {
                    Looks.useOn(ctx, p.kind, chosen.toList(), p.style)
                    close()
                    onChange()
                    say(if (chosen.size == 1) "Look copied to ${others.first { it.id in chosen }.name}" else "Look copied to ${chosen.size} widgets")
                }) { Text("Copy") }
            },
            dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
        )
    }
}

@Composable
fun HoldActions(p: Placed, others: Int, data: FitData?, onEdit: () -> Unit, onRename: () -> Unit, onCopy: () -> Unit, onSaved: () -> Unit, onFix: (Fix) -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Row(Modifier.padding(horizontal = 24.dp).padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumb { WidgetPicture(p.kind, p.style, data, p.w, p.h, 56f) }
            Column(Modifier.padding(start = 14.dp)) {
                Text(p.name, style = MaterialTheme.typography.titleLarge)
                Text(p.about, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        p.trouble?.let { Action(R.drawable.ic_warn, "Fix what's wrong", it.text, MaterialTheme.colorScheme.error) { onFix(it.fix) } }
        Action(R.drawable.ic_edit, "Edit", "Its look and what it shows", act = onEdit)
        Action(R.drawable.ic_rename, "Rename", "Shown only in this app", act = onRename)
        if (others > 0) Action(R.drawable.ic_copy, if (others == 1) "Copy its look to your other ${one(p.kind)}" else "Copy its look to other ${p.kind.all}", "Colors, font and shape", act = onCopy)
        Action(R.drawable.ic_undo, "Restore saved settings", "Yours, or how it was before the last changes", act = onSaved)
        Text(
            "To move, resize or remove it, touch and hold it on your Home screen.", Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun one(kind: Kind) = when (kind) { Kind.CLOCK -> "clock"; Kind.FIT -> "Fitbit widget"; Kind.FOLDER -> "folder"; Kind.BATTERY -> "battery widget"; Kind.MUSIC -> "music widget" }

@Composable
private fun Action(icon: Int, title: String, note: String, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant, act: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = act).padding(horizontal = 24.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Icon(painterResource(icon), null, tint = tint)
    Column(Modifier.padding(start = 18.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** [taken]: names that would be replaced. */
@Composable
fun NameDialog(title: String, start: String, note: String?, most: Int, empty: Boolean = false, taken: List<String> = emptyList(), close: () -> Unit, done: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(start) }
    AlertDialog(
        onDismissRequest = close,
        confirmButton = { Button(enabled = empty || name.isNotBlank(), onClick = { done(name.trim()) }) { Text(if (name.trim() in taken) "Replace" else "Save") } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(most) }, label = { Text("Name") }, singleLine = true)
                if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium)
            }
        },
    )
}
