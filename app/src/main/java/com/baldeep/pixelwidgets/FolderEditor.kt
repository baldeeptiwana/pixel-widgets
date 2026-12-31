package com.baldeep.pixelwidgets

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val rowHeight = 60.dp

/** [list] with the item at [from] moved to [to]. */
fun <T> moved(list: List<T>, from: Int, to: Int): List<T> =
    if (from !in list.indices || to !in list.indices) list else list.toMutableList().apply { add(to, removeAt(from)) }

/** Which apps the folder holds, and their order. */
@Composable
fun AppsTab(s: Style, set: (Style) -> Unit) {
    val ctx = LocalContext.current
    var adding by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(s)
    Button(onClick = { adding = true }) { Text(if (s.apps.isEmpty()) "Choose apps" else "Add or remove apps") }
    if (s.apps.isEmpty()) Text("This folder is empty. Choose its apps here, or add it to your Home screen and tap the + in it.", style = MaterialTheme.typography.bodyMedium)
    else Panel { Group("In the folder (${s.apps.size})") {
        Text("Drag the handle to change the order.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        var dragged by remember { mutableStateOf<String?>(null) }
        var by by remember { mutableFloatStateOf(0f) }
        val step = with(LocalDensity.current) { rowHeight.toPx() }
        Column {
            s.apps.forEach { id ->
                key(id) {
                    val app = remember(id) { FolderApps.find(ctx, id) }
                    val name = app?.name ?: "Not installed"
                    fun move(way: Int): Boolean {
                        val at = latest.apps.indexOf(id)
                        if (at + way !in latest.apps.indices) return false
                        set(latest.copy(apps = moved(latest.apps, at, at + way)))
                        return true
                    }
                    Row(
                        Modifier.fillMaxWidth().height(rowHeight).zIndex(if (dragged == id) 1f else 0f)
                            .offset { IntOffset(0, if (dragged == id) by.roundToInt() else 0) }
                            .semantics {
                                customActions = listOf(CustomAccessibilityAction("Move up") { move(-1) }, CustomAccessibilityAction("Move down") { move(1) })
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(44.dp).pointerInput(id) {
                                detectVerticalDragGestures(
                                    onDragStart = { dragged = id; by = 0f },
                                    onDragEnd = { dragged = null },
                                    onDragCancel = { dragged = null },
                                ) { change, d ->
                                    change.consume()
                                    by += d
                                    // One place at a time. The row keeps under the finger, as what it moved is taken off.
                                    if (by > step / 2 && move(1)) by -= step else if (by < -step / 2 && move(-1)) by += step
                                }
                            },
                            contentAlignment = Alignment.Center,
                        ) { Icon(painterResource(R.drawable.ic_drag), "Drag $name") }
                        AppIcon(s, id)
                        Text(name, Modifier.weight(1f).padding(horizontal = 14.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { set(latest.copy(apps = latest.apps - id)) }) { Icon(painterResource(R.drawable.ic_remove), "Remove $name") }
                    }
                }
            }
        }
    } }
    if (adding) AppsDialog(s, { adding = false }) { set(s.copy(apps = it)); adding = false }
}

@Composable
fun AppIcon(s: Style, id: String, size: Dp = 44.dp) {
    val ctx = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val look = listOf(px, s.iconColors, s.iconBack, s.iconFront, s.iconShape)
    val picture by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, id, look) {
        value = withContext(Dispatchers.Default) { FolderIcon.draw(ctx, s, id, px).asImageBitmap() }
    }
    Box(Modifier.size(size)) { picture?.let { Image(it, null, Modifier.size(size)) } }
}

@Composable
private fun AppsDialog(s: Style, close: () -> Unit, done: (List<String>) -> Unit) {
    val ctx = LocalContext.current
    var find by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf(s.apps) }
    val apps by produceState(emptyList<FolderApp>()) { value = withContext(Dispatchers.IO) { FolderApps.all(ctx) } }
    AlertDialog(
        onDismissRequest = close,
        confirmButton = { Button(onClick = { done(chosen) }) { Text("Use ${chosen.size}") } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
        title = { Text("Choose apps") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(find, { find = it }, Modifier.fillMaxWidth(), label = { Text("App name") }, singleLine = true)
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(apps.filter { it.name.contains(find.trim(), ignoreCase = true) }, key = { it.id }) { app ->
                        fun flip() { chosen = if (app.id in chosen) chosen - app.id else chosen + app.id }
                        Row(Modifier.fillMaxWidth().height(56.dp).clickable { flip() }, verticalAlignment = Alignment.CenterVertically) {
                            AppIcon(s, app.id)
                            Text(app.name, Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Checkbox(app.id in chosen, { flip() })
                        }
                    }
                }
            }
        },
    )
}

/** The part of the Look tab that only the folder has. */
@Composable
fun FolderIcons(s: Style, set: (Style) -> Unit) {
    Group("Icons") {
        Chips(IconColors.entries, { it.label }, { s.iconColors == it }) { set(s.copy(iconColors = it)) }
        if (s.iconColors != IconColors.ORIGINAL) Text(
            "Uses each app's own one-color icon. Apps without one get a simple version of their icon.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (s.iconColors == IconColors.CUSTOM) {
        ColorChoice("Icon background", s.iconBack, "Black") { set(s.copy(iconBack = it)) }
        ColorChoice("Icon drawing", s.iconFront, "Cream") { set(s.copy(iconFront = it)) }
    }
    Group("Icon shape") { Chips(IconShape.entries, { it.label }, { s.iconShape == it }) { set(s.copy(iconShape = it)) } }
    Slide("Icon size", s.iconSize, 36..64, { "$it" }) { set(s.copy(iconSize = it)) }
    Toggle("App names", "Needs a folder at least two apps wide", s.appNames) { set(s.copy(appNames = it)) }
    Toggle("Plus button", "Last in the folder. Opens your apps over the Home screen, to drag in or tap.", s.plus) { set(s.copy(plus = it)) }
}

/** How big a new folder is. It comes first, as the preview is shown in it. */
@Composable
fun FolderSizes(now: FolderSize, pick: (FolderSize) -> Unit) = Sizes(FolderSize.entries, now, "folder", { it.columns }, { it.rows }, pick)

/** The same for a new clock. */
@Composable
fun ClockSizes(now: ClockSize, pick: (ClockSize) -> Unit) = Sizes(ClockSize.entries, now, "clock", { it.columns }, { it.rows }, pick)

@Composable
private fun <T> Sizes(all: List<T>, now: T, what: String, columns: (T) -> Int, rows: (T) -> Int, pick: (T) -> Unit) = Section("Size", cells(columns(now), rows(now)), first = true) {
    all.chunked(4).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { size ->
                val on = size == now
                val ink = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest)
                        .clickable { pick(size) }.semantics { selected = on }.padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.height(44.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.size((columns(size) * 11).dp, (rows(size) * 11).dp).background(ink, RoundedCornerShape(4.dp)))
                    }
                    Text(cells(columns(size), rows(size)), style = MaterialTheme.typography.labelLarge, color = ink)
                }
            }
        }
    }
    Text("Columns by rows. On the Home screen you can still touch and hold the $what and drag its edges.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
