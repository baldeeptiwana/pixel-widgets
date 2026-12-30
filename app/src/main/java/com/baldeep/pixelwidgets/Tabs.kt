package com.baldeep.pixelwidgets

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class Page(val title: String, val icon: Int) {
    ALL("All widgets", R.drawable.ic_widgets), HOME("On Home screen", R.drawable.ic_on_home), SETTINGS("Settings", R.drawable.ic_settings)
}

/** How the widgets on the Home screen are shown. The app remembers it. */
enum class Shown(val label: String, val icon: Int) {
    TILES("Large", R.drawable.ic_view_tiles), LIST("List", R.drawable.ic_view_list), ICONS("Icons", R.drawable.ic_view_icons);

    companion object {
        private fun prefs(ctx: Context) = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)
        fun of(ctx: Context) = entries.firstOrNull { it.name == prefs(ctx).getString("view", null) } ?: TILES
        fun keep(ctx: Context, shown: Shown) = prefs(ctx).edit().putString("view", shown.name).apply()
    }
}

/**
 * Something in All widgets that is turned on and off, and not put on the Home screen. A tap on it calls [onOpen], for its
 * own settings. [about] may change, to tell why it is off. [picture] stands beside its name.
 */
class Extra(
    val name: String, val about: String, val on: Boolean,
    val onFlip: (Boolean) -> Unit, val onOpen: () -> Unit, val picture: @Composable () -> Unit,
)

fun iconOf(kind: Kind) = when (kind) { Kind.CLOCK -> R.drawable.ic_clock; Kind.FIT -> R.drawable.ic_heart; Kind.FOLDER -> R.drawable.ic_folder; Kind.BATTERY -> R.drawable.ic_battery; Kind.MUSIC -> R.drawable.ic_music }

/** The scene with [content] on it, and the tabs floating over its foot. A dot marks a tab where something waits for the person. */
@Composable
fun AppScreen(page: Page, onPage: (Page) -> Unit, bar: SnackbarHostState = remember { SnackbarHostState() }, update: Boolean = false, trouble: Boolean = false, content: @Composable () -> Unit) = Scene(calm = true) {
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) { content() }
    Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        SnackbarHost(bar)
        Row(Modifier.padding(horizontal = 12.dp).frost(CircleShape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape).padding(6.dp).selectableGroup(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            Page.entries.forEach { p ->
                val on = p == page
                val ink = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                Row(
                    // The chosen one gives way, should its name be written very large
                    (if (on) Modifier.weight(1f, fill = false) else Modifier).height(52.dp).clip(CircleShape).background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .selectable(on, role = Role.Tab) { onPage(p) }.then(if (on) Modifier else Modifier.semantics { contentDescription = p.title }).padding(start = 18.dp, end = if (on) 22.dp else 18.dp),
                    Arrangement.spacedBy(9.dp), Alignment.CenterVertically,
                ) {
                    val dot = p == Page.SETTINGS && update || p == Page.HOME && trouble
                    BadgedBox({ if (dot) Badge(Modifier.semantics { contentDescription = if (p == Page.HOME) "A widget needs attention" else "An update is ready" }) }) {
                        Icon(painterResource(p.icon), null, Modifier.size(24.dp), tint = ink)
                    }
                    if (on) Text(p.title, color = ink, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** What a tab leaves free at its foot, so that the last thing can be scrolled out from under the tabs. */
@Composable
private fun foot(): Dp = 100.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

/** A tab's title, with what stands at its [end], and what the tab holds. */
@Composable
fun Tab(page: Page, end: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fadeTop().verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = foot())) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 24.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(page.title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            end()
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp), Arrangement.spacedBy(14.dp), content = content)
    }

@Composable
private fun ViewButton(now: Shown, pick: (Shown) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    RoundButton(now.icon, "Change the view") { open = true }
    DropdownMenu(open, { open = false }, shape = RoundedCornerShape(24.dp), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Shown.entries.forEach { v ->
            DropdownMenuItem(
                { Text(v.label, style = MaterialTheme.typography.titleSmall) }, { open = false; pick(v) }, Modifier.semantics { selected = v == now }.background(if (v == now) wash() else Color.Transparent),
                leadingIcon = { Icon(painterResource(v.icon), null) }, contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
            )
        }
    }
}

/** A widget straight on the scene. What lies over it takes the taps, so that the widget itself never does. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Stage(says: String, label: String, onTap: () -> Unit, modifier: Modifier = Modifier, onHold: (() -> Unit)? = null, picture: @Composable () -> Unit) = Box(modifier, contentAlignment = Alignment.Center) {
    picture()
    Box(Modifier.matchParentSize().clip(RoundedCornerShape(30.dp)).semantics { contentDescription = says }.combinedClickable(onClickLabel = label, onLongClickLabel = "More", onLongClick = onHold, onClick = onTap))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Line(name: String, about: String, onTap: () -> Unit, onHold: (() -> Unit)? = null, note: String? = null, picture: @Composable () -> Unit, end: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().lineAbove().combinedClickable(onLongClick = onHold, onClick = onTap).padding(start = 14.dp, end = 10.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(112.dp, 72.dp), contentAlignment = Alignment.Center) {
            picture()
            // Over the picture, as the widget in it would keep the taps. The row says the same to a screen reader
            Box(Modifier.matchParentSize().clearAndSetSemantics {}.combinedClickable(onLongClick = onHold, onClick = onTap))
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(about, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (note != null) Text(note, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
        }
        end()
    }
}

/** Rows on one panel. Each draws the line that parts it from the one above, which the panel cuts off for the first. */
@Composable
fun Lines(content: @Composable ColumnScope.() -> Unit) = Frosted(content = content)

@Composable
fun Modifier.lineAbove(): Modifier {
    val line = MaterialTheme.colorScheme.outlineVariant
    return drawBehind { drawRect(line, Offset(14.dp.toPx(), -1.dp.toPx()), Size(size.width - 28.dp.toPx(), 1.dp.toPx())) }
}

/** Three in a row. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun <T> Icons(all: List<T>, name: (T) -> String, icon: (T) -> Int, onTap: (T) -> Unit, onHold: ((T) -> Unit)? = null, mark: @Composable (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        all.chunked(3).forEach { row ->
            Row {
                row.forEach { one ->
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).combinedClickable(onLongClick = onHold?.let { { it(one) } }) { onTap(one) }.padding(vertical = 8.dp),
                        Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
                    ) {
                        Box {
                            Box(Modifier.size(80.dp).frost(RoundedCornerShape(28.dp)), contentAlignment = Alignment.Center) { Icon(painterResource(icon(one)), null, Modifier.size(34.dp)) }
                            mark(one)
                        }
                        Text(name(one), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
    Kind.FIT -> "Steps, heart rate, sleep and more"
    Kind.FOLDER -> "Your apps in any size, to scroll through"
    Kind.BATTERY -> "What is left, and when it runs out"
    Kind.MUSIC -> "The song that plays, with its buttons"
}

/** Every widget there is. A tap opens its page, to make it your own and then add it. */
@Composable
fun AllTab(data: FitData?, extras: List<Extra> = emptyList()) = Tab(Page.ALL) {
    val ctx = LocalContext.current
    Lines {
        Kind.entries.forEach { kind ->
            val s = Styles.load(ctx, kind, 0)
            val (w, h) = when (kind) { Kind.CLOCK -> 330f to 150f; Kind.FIT, Kind.BATTERY -> 330f to 120f; Kind.FOLDER -> 300f to 200f; Kind.MUSIC -> s.musicSize.w to s.musicSize.h }
            Line(kind.title, aboutKind(kind), { openEditor(ctx, kind, 0) }, picture = { SceneWidget(kind, s, data ?: FitData.sample, w, h, 72f) }) { Go() }
        }
    }
    if (extras.isNotEmpty()) Lines { extras.forEach { e -> Line(e.name, e.about, e.onOpen, picture = e.picture) { Switch(e.on, e.onFlip, Modifier.semantics { contentDescription = e.name }) } } }
}

/** Says that a row leads on. */
@Composable
fun Go() = Icon(painterResource(R.drawable.ic_go), null, Modifier.padding(end = 6.dp).size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)

/** On the upper corner of an icon. */
@Composable
private fun Mark(icon: Int, back: Color, front: Color, says: String?) = Box(
    Modifier.offset(58.dp, (-6).dp).size(26.dp).background(back, CircleShape), contentAlignment = Alignment.Center,
) { Icon(painterResource(icon), says, Modifier.size(18.dp), tint = front) }

// --- On Home screen

/** Narrow widgets that follow each other share a row. */
fun inRows(all: List<Placed>): List<List<Placed>> = all.fold(emptyList()) { rows, one ->
    val last = rows.lastOrNull()
    if (one.w < 200f && last?.size == 1 && last[0].w < 200f) rows.dropLast(1) + listOf(last + one) else rows + listOf(listOf(one))
}

/** What the sheet for one widget starts with. */
private enum class SheetStart { MENU, NAME, COPY }

@Composable
fun HomeTab(
    placed: List<Placed>, data: FitData?, waiting: List<Pair<String, Kept>> = emptyList(), onChange: () -> Unit = {}, onAll: () -> Unit = {},
    onFix: (Placed, Fix) -> Unit = { _, _ -> }, onAddKept: (String, Kept) -> Unit = { _, _ -> }, say: (String) -> Unit = {},
) {
    val ctx = LocalContext.current
    var shown by remember { mutableStateOf(Shown.of(ctx)) }
    Tab(Page.HOME, { if (placed.isNotEmpty()) ViewButton(shown) { shown = it; Shown.keep(ctx, it) } }) { HomeWidgets(shown, placed, data, waiting, onChange, onAll, onFix, onAddKept, say) }
}

@Composable
private fun HomeWidgets(
    shown: Shown, placed: List<Placed>, data: FitData?, waiting: List<Pair<String, Kept>>, onChange: () -> Unit, onAll: () -> Unit,
    onFix: (Placed, Fix) -> Unit, onAddKept: (String, Kept) -> Unit, say: (String) -> Unit,
) {
    val ctx = LocalContext.current
    var held by rememberSaveable { mutableStateOf<Int?>(null) }
    var how by rememberSaveable { mutableStateOf(SheetStart.MENU) }
    var chosen by rememberSaveable { mutableStateOf<Int?>(null) }
    fun hold(p: Placed, first: SheetStart = SheetStart.MENU) { how = first; held = p.id }
    if (waiting.isNotEmpty()) WaitingCard(waiting, placed, onAddKept, onChange)
    if (placed.isEmpty() && waiting.isEmpty()) Frosted {
        Column(Modifier.padding(20.dp), Arrangement.spacedBy(12.dp)) {
            Text("No widgets yet", style = MaterialTheme.typography.titleMedium)
            Text("Widgets that you put on your Home screen show up here, to edit them.", style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onAll) { Text("See all widgets") }
        }
    }
    when (shown) {
        Shown.TILES -> {
            inRows(placed).forEach { row ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        row.forEach { p -> key(p.id) {
                            val on = p.id == chosen
                            Stage(
                                p.name, if (on) "Edit" else "Choose", { if (on) openEditor(ctx, p.kind, p.id) else chosen = p.id },
                                Modifier.weight(1f).border(3.dp, if (on) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(34.dp)).padding(8.dp), { hold(p) },
                            ) { SceneWidget(p.kind, p.style, data, p.w, p.h, if (row.size > 1) 200f else 250f) }
                        } }
                    }
                    row.firstOrNull { it.id == chosen }?.let { p -> Actions(p, placed.any { it.kind == p.kind && it.id != p.id }) { hold(p, it) } }
                    row.forEach { p -> p.trouble?.let { t ->
                        Frosted(warn = true) {
                            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(t.text, Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium)
                                FixButton { onFix(p, t.fix) }
                            }
                        }
                    } }
                }
            }
            if (placed.isNotEmpty() && chosen == null) Text("Tap a widget to change it.", Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        }
        Shown.LIST -> if (placed.isNotEmpty()) Lines {
            placed.forEach { p -> key(p.id) {
                Line(p.name, p.about, { openEditor(ctx, p.kind, p.id) }, { hold(p) }, if (p.trouble != null) "Needs attention" else null, { SceneWidget(p.kind, p.style, data, p.w, p.h, 72f) }) { More(p) { hold(p) } }
            } }
        }
        Shown.ICONS -> Icons(placed, { it.name }, { iconOf(it.kind) }, { openEditor(ctx, it.kind, it.id) }, { hold(it) }) {
            if (it.trouble != null) Mark(R.drawable.ic_warn, MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError, "Needs attention")
        }
    }
    placed.firstOrNull { it.id == held }?.let { p -> key(p.id, how) { HoldSheet(p, placed, data, how, { held = null }, onChange, onFix, say) } }
}

/** Under the widget that was tapped: its name and what is done most. */
@Composable
private fun Actions(p: Placed, others: Boolean, open: (SheetStart) -> Unit) = Frosted {
    val ctx = LocalContext.current
    Text(p.name, Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Row(Modifier.fillMaxWidth().padding(8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Button(onClick = { openEditor(ctx, p.kind, p.id) }, Modifier.height(48.dp), contentPadding = PaddingValues(horizontal = 20.dp)) {
            Icon(painterResource(R.drawable.ic_edit), null, Modifier.size(20.dp))
            Text("Edit", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleSmall)
        }
        @Composable
        fun one(icon: Int, says: String, act: () -> Unit) = IconButton(onClick = act, Modifier.size(48.dp)) { Icon(painterResource(icon), says) }
        one(R.drawable.ic_rename, "Rename ${p.name}") { open(SheetStart.NAME) }
        if (others) one(R.drawable.ic_copy, "Copy the look of ${p.name}") { open(SheetStart.COPY) }
        one(R.drawable.ic_undo, "Restore saved settings of ${p.name}") { openEditor(ctx, p.kind, p.id, saved = true) }
        one(R.drawable.ic_more, "More for ${p.name}") { open(SheetStart.MENU) }
    }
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
    Frosted {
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
private fun HoldSheet(p: Placed, all: List<Placed>, data: FitData?, first: SheetStart, close: () -> Unit, onChange: () -> Unit, onFix: (Placed, Fix) -> Unit, say: (String) -> Unit) {
    val ctx = LocalContext.current
    var naming by remember { mutableStateOf(first == SheetStart.NAME) }
    var copying by remember { mutableStateOf(first == SheetStart.COPY) }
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
            Box(Modifier.size(92.dp, 68.dp), contentAlignment = Alignment.Center) { SceneWidget(p.kind, p.style, data, p.w, p.h, 56f) }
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
