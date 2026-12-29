package com.baldeep.pixelwidgets

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Rect as ARect
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

/** How long each app was in use, which only the person can allow an app to see. It is read to sort the panel, and not kept. */
object Usage {
    fun allowed(ctx: Context): Boolean = ctx.getSystemService(AppOpsManager::class.java)
        .unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName) == AppOpsManager.MODE_ALLOWED

    fun openAccess(ctx: Context) = try {
        ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
    } catch (e: ActivityNotFoundException) {
        ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }

    /** Milliseconds in the last two weeks, by package. */
    fun times(ctx: Context): Map<String, Long> {
        if (!allowed(ctx)) return emptyMap()
        val now = System.currentTimeMillis()
        return ctx.getSystemService(UsageStatsManager::class.java).queryAndAggregateUsageStats(now - 14 * 86_400_000L, now).mapValues { it.value.totalTimeInForeground }
    }

    /** The most used first, then the rest by name, as they came. */
    fun sort(apps: List<FolderApp>, times: Map<String, Long>): List<FolderApp> = apps.sortedByDescending { times[it.id.substringBefore('/')] ?: 0L }
}

/** Android's own page about this app. */
fun openAppInfo(ctx: Context) = ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))

/** Opens over the Home screen, from the folder's plus, to fill the folder. */
class FolderPanelActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        if (Widgets.kindOf(this, id) != Kind.FOLDER) return finish()
        val (w, h) = Widgets.size(this, id)
        val start = Styles.load(this, Kind.FOLDER, id)
        val prefs = getSharedPreferences("folders", MODE_PRIVATE)
        setContent {
            AppTheme {
                var apps by rememberSaveable { mutableStateOf(start.apps) }
                var leaving by remember { mutableStateOf(false) }
                var visit by remember { mutableIntStateOf(0) }
                var asked by remember { mutableStateOf(prefs.getBoolean("noUsage", false)) }
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { visit++ }
                val all by produceState(emptyList<FolderApp>(), visit) {
                    value = withContext(Dispatchers.IO) { Usage.sort(FolderApps.all(this@FolderPanelActivity), Usage.times(this@FolderPanelActivity)) }
                }
                fun save() {
                    // Read again, as the settings may have changed since
                    val now = Styles.load(this@FolderPanelActivity, Kind.FOLDER, id)
                    if (apps != now.apps) {
                        Styles.save(this@FolderPanelActivity, Kind.FOLDER, id, now.copy(apps = apps))
                        Widgets.update(this@FolderPanelActivity, Kind.FOLDER, id)
                    }
                    finish()
                }
                fun leave() = if (apps == start.apps) finish() else leaving = true
                BackHandler { leave() }
                if (leaving) LeaveDialog({ leaving = false }, { finish() }) { save() }
                val sorted = remember(visit) { Usage.allowed(this@FolderPanelActivity) }
                FolderPanel(
                    start.copy(apps = apps), w, h, all, sorted = sorted, near = intent.sourceBounds, offer = !sorted && !asked,
                    onApps = { apps = it }, onDone = { save() }, onLeave = { leave() },
                    onAllow = { Usage.openAccess(this@FolderPanelActivity) }, onInfo = { openAppInfo(this@FolderPanelActivity) },
                    onNoUsage = { asked = true; prefs.edit().putBoolean("noUsage", true).apply() },
                )
            }
        }
    }

}

/** An app on its way, out of the folder or [fromPanel]. [at] is where the finger is. */
private data class Held(val id: String, val at: Offset, val fromPanel: Boolean)

/** [list] with [id] at [index], wherever it was before. */
fun placed(list: List<String>, id: String, index: Int): List<String> = (list - id).let { it.toMutableList().apply { add(index.coerceIn(0, it.size), id) } }

/**
 * The folder, at its own size, over a panel with the phone's apps. A tap adds or removes an app. An app that is held
 * can be dragged into the folder, to another place in it, or out of it.
 * [near]: where the plus was tapped, to show the folder over its own place.
 */
@Composable
fun FolderPanel(
    s: Style, w: Float, h: Float, all: List<FolderApp>, sorted: Boolean, near: ARect? = null, offer: Boolean = false,
    onApps: (List<String>) -> Unit, onDone: () -> Unit, onLeave: () -> Unit = {},
    onAllow: () -> Unit = {}, onInfo: () -> Unit = {}, onNoUsage: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val buzz = LocalHapticFeedback.current
    val pal = palette(ctx, s.copy(cardOpacity = 100))
    val card = Color(pal.card)
    val ink = Color(pal.ink)
    val names = remember(all, s.apps) { all.associate { it.id to it.name } + s.apps.filter { id -> all.none { it.id == id } }.mapNotNull { FolderApps.find(ctx, it) }.associate { it.id to it.name } }
    // Apps that are gone keep their place in the list, but are not shown
    val inside = s.apps.filter { it in names }
    val latest by rememberUpdatedState(s.apps)

    var held by remember { mutableStateOf<Held?>(null) }
    // Where each icon is, for the finger to find it
    val panelSpots = remember { HashMap<String, Rect>() }
    val folderSpots = remember { HashMap<String, Rect>() }
    var folderBox by remember { mutableStateOf(Rect.Zero) }
    var panelBox by remember { mutableStateOf(Rect.Zero) }
    val folderGrid = rememberLazyGridState()
    val insets = WindowInsets.safeDrawing.asPaddingValues()

    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0x9E0A0A06))) {
        val panelTop = maxHeight * 0.54f
        val panelHeight = maxHeight - panelTop
        val shownH = min(h, (panelTop - insets.calculateTopPadding() - 24.dp).value)
        val shownW = min(w, maxWidth.value - 16f)
        val plan = FolderPlan.of(s, inside.size + 1, shownW, shownH)
        val cell = (shownW - 2 * FolderPlan.SIDE) / plan.columns
        // The plus was the last one, which tells where the folder's left edge is
        val left = if (near == null) (maxWidth.value - shownW) / 2 else {
            val column = if (inside.isEmpty()) -1 else inside.size % plan.columns
            val x = near.exactCenterX() / density.density
            if (column < 0) x - shownW / 2 else x - FolderPlan.SIDE - cell * (column + 0.5f)
        }.coerceIn(8f, maxWidth.value - shownW - 8f)

        /** The place in the folder that a point is over. */
        fun place(at: Offset): Int = with(density) {
            val step = (plan.rowHeight + plan.gap).dp.toPx()
            val scrolled = folderGrid.firstVisibleItemIndex / plan.columns * step + folderGrid.firstVisibleItemScrollOffset
            val column = ((at.x - folderBox.left - FolderPlan.SIDE.dp.toPx()) / cell.dp.toPx()).toInt().coerceIn(0, plan.columns - 1)
            val row = ((at.y - folderBox.top - plan.top.dp.toPx() + scrolled) / step).toInt().coerceAtLeast(0)
            row * plan.columns + column
        }
        fun result(now: Held): List<String> {
            if (folderBox.inflate(with(density) { 20.dp.toPx() }).contains(now.at)) {
                // Among all, also those that are gone, the place is before the app that is shown there
                val shown = inside - now.id
                val next = shown.getOrNull(place(now.at))
                val rest = latest - now.id
                return placed(rest, now.id, if (next == null) rest.size else rest.indexOf(next))
            }
            // Let go outside the folder, an app from the panel changes nothing, and one from the folder leaves it
            return if (now.fromPanel) latest else latest - now.id
        }
        val drop by rememberUpdatedState { now: Held -> val to = result(now); if (to != latest) onApps(to) }

        Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    // Null when the finger stayed for the time of a long press
                    val moved = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        while (true) {
                            val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            // An icon takes the first touch for itself, which is no scroll yet
                            if (!c.pressed || (c.isConsumed && c.previousPressed) || (c.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                        }
                    }
                    if (moved != null) return@awaitEachGesture
                    val p = down.position
                    val fromPanel = !folderBox.contains(p)
                    val id = (if (!fromPanel) folderSpots else if (panelBox.contains(p)) panelSpots else return@awaitEachGesture)
                        .entries.firstOrNull { it.value.contains(p) }?.key ?: return@awaitEachGesture
                    buzz.performHapticFeedback(HapticFeedbackType.LongPress)
                    held = Held(id, p, fromPanel)
                    try {
                        // Ahead of the lists, which would scroll, and of the icons, which would take the end for a tap
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val c = event.changes.firstOrNull { it.id == down.id } ?: break
                            event.changes.forEach { it.consume() }
                            held = Held(id, c.position, fromPanel)
                            if (!c.pressed) { drop(Held(id, c.position, fromPanel)); break }
                        }
                    } finally {
                        held = null
                    }
                }
            },
        ) {
            // A tap on the Home screen behind it
            Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Close", onClick = onLeave))

            val over = held?.let { folderBox.inflate(with(density) { 20.dp.toPx() }).contains(it.at) } == true
            val shape = RoundedCornerShape(min(s.corner.toFloat(), min(shownW, shownH) / 2).dp)
            val preview = held?.let { now -> result(now).filter { it in names } } ?: inside
            LazyVerticalGrid(
                GridCells.Fixed(plan.columns),
                Modifier.offset(left.dp, insets.calculateTopPadding() + 12.dp).size(shownW.dp, shownH.dp)
                    .onGloballyPositioned { folderBox = it.boundsInRoot() }.testTag("folder")
                    .clip(shape).background(card).border(if (over) 3.dp else 1.5.dp, if (over) MaterialTheme.colorScheme.primary else ink.copy(alpha = 0.4f), shape),
                folderGrid,
                contentPadding = PaddingValues(FolderPlan.SIDE.dp, plan.top.dp),
                verticalArrangement = Arrangement.spacedBy(plan.gap.dp),
            ) {
                items(preview, key = { it }) { id ->
                    Spot(id, folderSpots)
                    Column(
                        Modifier.height(plan.rowHeight.dp).onGloballyPositioned { folderSpots[id] = it.boundsInRoot() }.alpha(if (held?.id == id) 0.35f else 1f)
                            .semantics { contentDescription = names.getValue(id) + ", in the folder" },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AppIcon(s, id, s.iconSize.dp)
                        if (plan.names) Text(names.getValue(id), color = ink, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            // Held near the folder's upper or lower edge, it scrolls on
            val edge = with(density) { 36.dp.toPx() }
            val y = held?.at?.y
            val pull = if (!over || y == null) 0 else if (y < folderBox.top + edge && folderGrid.canScrollBackward) -1 else if (y > folderBox.bottom - edge && folderGrid.canScrollForward) 1 else 0
            LaunchedEffect(pull) {
                while (pull != 0) {
                    withFrameNanos { }
                    folderGrid.scrollBy(pull * edge / 8)
                }
            }

            Surface(
                Modifier.offset(0.dp, panelTop).fillMaxWidth().height(panelHeight).onGloballyPositioned { panelBox = it.boundsInRoot() }.testTag("panel"),
                shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp), color = card, contentColor = ink,
            ) {
                Column {
                    Row(Modifier.padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Tap apps to add them", style = MaterialTheme.typography.titleMedium)
                            Text(if (sorted) "Or hold and drag. Most used first." else "Or hold and drag.", style = MaterialTheme.typography.bodyMedium, color = ink.copy(alpha = 0.8f))
                        }
                        Button(onClick = onDone) { Text("Done") }
                    }
                    LazyVerticalGrid(
                        GridCells.Adaptive(68.dp), Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(12.dp, 0.dp, 12.dp, insets.calculateBottomPadding() + 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (offer) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { UsageOffer(onAllow, onInfo, onNoUsage) }
                        items(all, key = { it.id }) { app ->
                            val on = app.id in latest
                            Spot(app.id, panelSpots)
                            Column(
                                Modifier.onGloballyPositioned { panelSpots[app.id] = it.boundsInRoot() }.clip(RoundedCornerShape(16.dp))
                                    .clickable(onClickLabel = if (on) "Remove" else "Add") { onApps(if (on) latest - app.id else latest + app.id) }
                                    .semantics { selected = on }.alpha(if (on) 0.4f else 1f).padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                AppIcon(s, app.id, 50.dp)
                                Text(app.name, Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp), fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
            }

            held?.let { now ->
                val half = with(density) { 30.dp.toPx() }
                Box(Modifier.offset { IntOffset((now.at.x - half).roundToInt(), (now.at.y - half).roundToInt()) }) { AppIcon(s, now.id, 60.dp) }
            }
        }
    }
}

/** Forgets where an icon was once it is out of sight. */
@Composable
private fun Spot(id: String, spots: HashMap<String, Rect>) = DisposableEffect(id) { onDispose { spots.remove(id) } }

@Composable
private fun UsageOffer(onAllow: () -> Unit, onInfo: () -> Unit, onNo: () -> Unit) {
    var help by rememberSaveable { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(20.dp), color = LocalContentColor.current.copy(alpha = 0.12f), contentColor = LocalContentColor.current) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Show your most used apps first?", style = MaterialTheme.typography.titleMedium)
            Text(
                if (!help) "Turn on Usage access for Pixel Widgets. What you use stays on this phone."
                else "If Android said the setting is restricted: open App info, tap the three dots at the top, then Allow restricted settings. After that, turn on Usage access.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { help = true; onAllow() }) { Text("Turn on") }
                if (help) TextButton(onClick = onInfo, colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current)) { Text("App info") }
                TextButton(onClick = onNo, colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current)) { Text("No thanks") }
            }
        }
    }
}
