package com.baldeep.pixelwidgets

import android.app.Activity
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Color as AColor
import android.os.Bundle
import android.text.format.DateUtils
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The settings of one placed widget, or (id 0) those that a new widget starts with. */
class EditActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        val kind = (if (id != 0) Widgets.kindOf(this, id) else Kind.entries.firstOrNull { it.name == intent.getStringExtra("kind") })
        if (kind == null) return finish()
        setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        val (w, h) = if (id != 0) Widgets.size(this, id) else if (kind == Kind.FOLDER) 300f to 200f else if (kind == Kind.MUSIC) 186f to 186f else 360f to 92f
        setContent {
            AppTheme {
                BarColors()
                Scene {
                    // A draft, kept when the phone is turned. The Home screen gets it only with Done or Save.
                    var style by rememberSaveable(stateSaver = draft(kind)) { mutableStateOf(Styles.load(this@EditActivity, kind, id)) }
                    val history = rememberSaveable(saver = History.saver(kind)) { History() }
                    var leaving by rememberSaveable { mutableStateOf(false) }
                    // The arrow leads to the app's first screen, the phone's own back to where the person came from
                    var byArrow by rememberSaveable { mutableStateOf(false) }
                    fun save() {
                        val old = Styles.load(this@EditActivity, kind, id)
                        Setups.keep(this@EditActivity, kind, old, style)
                        Styles.save(this@EditActivity, kind, id, style)
                        if (id != 0) Widgets.update(this@EditActivity, kind, id)
                        if (kind == Kind.MUSIC) MusicService.check(this@EditActivity)
                    }
                    fun go() = if (byArrow) toFirstScreen() else finish()
                    fun leave(arrow: Boolean) {
                        byArrow = arrow
                        if (style == Styles.load(this@EditActivity, kind, id)) go() else leaving = true
                    }
                    // A new widget: how to place it, then the Home screen's own window. This page waits behind that, in case the answer is no
                    var telling by rememberSaveable { mutableStateOf(false) }
                    var asked by rememberSaveable { mutableStateOf<String?>(null) }
                    fun place() {
                        telling = false
                        Styles.save(this@EditActivity, kind, 0, style)
                        asked = Placing.add(this@EditActivity, kind, style)
                        if (asked == null) sayHowToAdd(this@EditActivity)
                    }
                    LaunchedEffect(asked) { if (asked != null) Placing.placed.collect { if (it == asked) finish() } }
                    if (telling) PlaceDialog({ telling = false }, { Placing.tellNoMore(this@EditActivity) }) { place() }
                    BackHandler { leave(false) }
                    if (leaving) LeaveDialog({ leaving = false }, { go() }, kind.takeIf { id == 0 }) { save(); go() }
                    val real = Health.saved(this@EditActivity)?.takeIf { !it.isEmpty }
                    Editor(
                        kind, style, real ?: FitData.sample, w, h, placed = id != 0, sample = real == null, title = if (id != 0) Names.of(this@EditActivity, kind, id) else kind.title,
                        startTab = if (intent.getBooleanExtra(SAVED, false)) tabsOf(kind).lastIndex else 0, onBack = { leave(true) },
                        onChange = { history.changed(style, it); style = it },
                        onUndo = if (history.isEmpty) null else ({ style = history.undo(style) }),
                        onDone = {
                            if (id != 0) { save(); finish() } else if (Placing.tells(this@EditActivity)) telling = true else place()
                        },
                    )
                }
            }
        }
    }

    companion object {
        /** Opens the settings on their last tab, the saved ones. */
        const val SAVED = "saved"
    }
}

private fun tabsOf(kind: Kind) = when (kind) {
    Kind.CLOCK -> listOf("Look", "Clocks", "Weather", "Saved")
    Kind.FIT -> listOf("Look", "Numbers", "Saved")
    Kind.FOLDER -> listOf("Apps", "Look", "Saved")
    Kind.BATTERY -> listOf("Battery", "Look", "Saved")
    Kind.MUSIC -> listOf("Look", "Player", "Saved")
}

/** Settings can be opened from a widget, with no first screen under them, so to close them is not enough. */
fun Activity.toFirstScreen() {
    startActivity(
        Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    )
    finish()
}

private fun draft(kind: Kind) = Saver<Style, String>({ it.toJson() }, { Style.fromJson(it, Style.default(kind)) })

@Composable
fun LeaveDialog(stay: () -> Unit, discard: () -> Unit, new: Kind? = null, save: () -> Unit) = AlertDialog(
    onDismissRequest = stay,
    title = { Text("Save your changes?") },
    text = {
        Text(
            if (new == null) "Your Home screen still has the look from before."
            else "This widget isn't on your Home screen yet. Save keeps how it looks for the next one you add" + if (new == Kind.FOLDER) ", but not its apps." else "."
        )
    },
    confirmButton = { Button(onClick = save) { Text("Save") } },
    dismissButton = { TextButton(onClick = discard) { Text("Discard") } },
)

private val bright = Brush.linearGradient(listOf(Color(0xFF12B5C9), Color(0xFF2E7DD7), Color(0xFFD33A5B), Color(0xFFF08A24), Color(0xFFE2BC22)))
private val dark = Brush.linearGradient(listOf(Color(0xFF0B1220), Color(0xFF1D2B45), Color(0xFF0E1A17)))
private val pale = Brush.linearGradient(listOf(Color(0xFFF4EFE6), Color(0xFFDDE7EC)))

/** The widget itself, made by the same code as on the Home screen, on a stand-in for a wallpaper. */
@Composable
fun WidgetPreview(kind: Kind, style: Style, data: FitData?, w: Float, h: Float, ground: Int = 0, power: Power? = null) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(listOf(bright, dark, pale)[ground]).padding(horizontal = 12.dp, vertical = 20.dp), contentAlignment = Alignment.Center) {
        // A slim folder is taller than the settings have room for
        WidgetPicture(kind, style, data, w, h, if (kind == Kind.FOLDER || kind == Kind.BATTERY || kind == Kind.MUSIC) 230f else h, power, example = false)
    }
}

/** The widget straight on the scene. The pale morning gets a darker ground under one without a card, which may be white. */
@Composable
fun SceneWidget(kind: Kind, style: Style, data: FitData?, w: Float, h: Float, most: Float, power: Power? = null, example: Boolean = true) {
    val bare = !AppColors.dark() && kind != Kind.MUSIC && style.cardOpacity < 40
    Box(if (bare) Modifier.clip(RoundedCornerShape(24.dp)).background(Color(0xFF6E734A)) else Modifier) { WidgetPicture(kind, style, data, w, h, most, power, example) }
}

/** [power]: a battery to show in place of the phone's own. [example]: an empty folder shows some of the phone's apps. The widget alone, no taller than [most] and no wider than there is room. */
@Composable
fun WidgetPicture(kind: Kind, style: Style, data: FitData?, w: Float, h: Float, most: Float, power: Power? = null, example: Boolean = true) {
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        // Laid out at the widget's true size and then scaled as one picture, so that nothing sits otherwise than on the Home screen
        val k = min(1f, min(maxWidth.value / w, most / h))
        val minute by produceState(System.currentTimeMillis() / 60_000) {
            while (true) {
                delay(60_000 - System.currentTimeMillis() % 60_000)
                value = System.currentTimeMillis() / 60_000
            }
        }
        Box(Modifier.size((w * k).dp, (h * k).dp), contentAlignment = Alignment.Center) {
            AndroidView(
                // Android fills a scrolling list only inside a widget's own frame
                factory = { if (kind == Kind.FOLDER) AppWidgetHostView(it) else FrameLayout(it) },
                modifier = Modifier.requiredSize(w.dp, h.dp).graphicsLayer { scaleX = k; scaleY = k },
                update = { box ->
                    box.tag = minute // read here, so that the clock is drawn anew with it
                    val views = when (kind) {
                        Kind.CLOCK -> ClockViews.build(box.context, style, w, h)
                        Kind.FIT -> FitViews.build(box.context, style, data, null, w, h)
                        Kind.FOLDER -> FolderViews.build(box.context, 0, style, w, h, sample = example)
                        Kind.BATTERY -> BatteryViews.build(box.context, style, power ?: Battery.read(box.context), w, h)
                        Kind.MUSIC -> MusicViews.build(box.context, style, w, h, sample = true)
                    }
                    box.removeAllViews()
                    box.addView(views.apply(box.context, box))
                },
            )
        }
        // Taps on the preview must not leave the app
        Box(Modifier.matchParentSize().clickable(enabled = false) {})
    }
}

@Composable
fun Editor(
    kind: Kind, s: Style, data: FitData?, w: Float, h: Float, placed: Boolean,
    startTab: Int = 0, onChange: (Style) -> Unit, onDone: () -> Unit, sample: Boolean = false, onBack: () -> Unit = {},
    /** Null when there is nothing to undo. */
    onUndo: (() -> Unit)? = null,
    title: String = kind.title,
) {
    var tab by rememberSaveable { mutableIntStateOf(startTab) }
    val tabs = tabsOf(kind)
    // While a color is being picked, only the preview takes it. The settings below stay as they are until it is used
    val trial = remember { Trial() }
    val shown = trial.style ?: s
    val change = { new: Style -> if (trial.on) trial.style = new else onChange(new) }
    var ground by rememberSaveable { mutableIntStateOf(0) }
    var tall by rememberSaveable { mutableStateOf(false) }
    var trying by rememberSaveable { mutableStateOf(Trying.NOW) }
    var moment by rememberSaveable { mutableStateOf(Moment.NOW) }
    // A placed music widget can be looked at in other sizes, a new one is added in the size chosen
    var tried by rememberSaveable { mutableStateOf<MusicSize?>(null) }
    val at = s.folderSize.takeIf { kind == Kind.FOLDER && !placed }?.let { it.w to it.h } ?: (if (placed) tried else s.musicSize)?.takeIf { kind == Kind.MUSIC }?.let { it.w to it.h } ?: (w to if (tall) 190f else h)
    val ctx = LocalContext.current
    var fetched by remember { mutableIntStateOf(0) }
    LaunchedEffect(s.scheme, s.weather, s.lat1, s.lon1, s.lat2, s.lon2) {
        if (s.scheme == Scheme.SKY && s.weather && Weather.sample == null) {
            Weather.refresh(ctx, listOf(s.city1, s.city2), 25 * 60_000L)
            fetched++
            Widgets.updateAll(ctx)
        }
    }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        val done = @Composable { Button(onClick = onDone, Modifier.height(52.dp), contentPadding = PaddingValues(horizontal = 24.dp)) { Text("Done", style = MaterialTheme.typography.titleMedium) } }
        if (placed) BackBar(title, onBack, done) else BackBar(title, onBack)
        Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
            key(fetched) {
                val (mw, mh) = at
                val power = triedPower(ctx, kind, shown, trying, moment)
                // Straight on the scene, or on another ground, to see how it does there
                if (ground == 0) SceneWidget(kind, shown, data, mw, mh, if (kind == Kind.FOLDER || kind == Kind.BATTERY || kind == Kind.MUSIC) 230f else mh, power, example = false)
                else WidgetPreview(kind, shown, data, mw, mh, ground - 1, power)
            }
            if (kind == Kind.BATTERY) Chips(Trying.entries, { it.label }, { trying == it }) { trying = it }
            if (kind == Kind.BATTERY && s.batteryLook == BatteryLook.SUN) Chips(Moment.entries, { it.label }, { moment == it }) { moment = it }
            if (kind == Kind.FIT && sample) Text("Sample numbers. Yours appear once Google Health shares today's.", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Backdrop") { ground = (ground + 1) % 4 }
                if (!placed && kind != Kind.FOLDER && kind != Kind.MUSIC) PillButton(if (tall) "Two rows" else "One row") { tall = !tall }
                PillButton("Undo", R.drawable.ic_undo, enabled = onUndo != null) { onUndo?.invoke() }
            }
        }
        val round = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp)
        val sheet = Modifier.weight(1f).fillMaxWidth().frost(round).background(MaterialTheme.colorScheme.surfaceDim.copy(alpha = .4f))
        val low = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
        OnPanel { Column(sheet) {
            Segments(tabs, { it }, tabs[tab], Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp)) { tab = tabs.indexOf(it) }
            Column(
                Modifier.weight(1f).fadeTop().verticalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, top = 14.dp).then(if (placed) low else Modifier).padding(bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
            CompositionLocalProvider(LocalTrial provides trial) { when {
                tabs[tab] == "Look" -> {
                    if (kind == Kind.MUSIC) MusicSizes(if (placed) tried else s.musicSize, placed) { if (placed) tried = it else if (it != null) onChange(s.copy(musicSize = it)) }
                    Look(kind, s, data, at, change)
                }
                tabs[tab] == "Player" -> MusicPlayer(s, change)
                tabs[tab] == "Saved" -> Saved(kind, s, change)
                tabs[tab] == "Apps" -> {
                    if (!placed) FolderSizes(s.folderSize) { onChange(s.copy(folderSize = it)) }
                    AppsTab(s, change)
                }
                tabs[tab] == "Battery" -> BatteryTab(s, triedPower(ctx, kind, s, trying, moment), change)
                tabs[tab] == "Clocks" -> Clocks(s, change)
                tabs[tab] == "Weather" -> WeatherTab(s, change)
                else -> Numbers(s, change)
            } }
            }
            // A new widget is made here first, and then added
            if (!placed) BigButton("Add to Home screen", true, Modifier.then(low).fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), onDone)
        } }
    }
}

// --- The tabs

private fun percent(n: Int) = if (n == 0) "Invisible" else "$n%"
private fun colorName(c: Int, auto: String) = if (c == AUTO) auto else if (c == FROM_WALLPAPER) "Wallpaper" else "Custom"
internal fun sum(vararg parts: String?) = parts.filterNotNull().joinToString(" · ")

@Composable
private fun Look(kind: Kind, s: Style, data: FitData?, at: Pair<Float, Float>, set: (Style) -> Unit) {
    val blocks = s.fitLayout == FitLayout.BLOCKS
    Section("Ready-made looks", presets(kind).firstOrNull { it.apply(s) == s }?.label ?: "Start from one, or use your own", first = true) {
        if (kind == Kind.MUSIC) MusicTiles(s, at, set)
        else LookTiles(kind, s, data, at, set)
        HorizontalDivider()
        SavedLooks(kind, s, set)
    }
    if (kind == Kind.FOLDER) Section("Icons", sum(s.iconColors.label, s.iconShape.label, "Size ${s.iconSize}")) { FolderIcons(s, set) }
    val ownSky = kind == Kind.BATTERY && s.batteryLook == BatteryLook.SUN
    if (kind == Kind.BATTERY && !ownSky) Section("Battery color", colorName(s.accent, "Matches the card")) {
        ColorChoice("Bars, dots, lines and pictures", s.accent, "Match the card") { set(s.copy(accent = it)) }
    }
    if (kind == Kind.MUSIC) MusicLookSections(s, at, set)
    else Section("Background", sum(s.scheme.label.takeIf { !ownSky }, percent(s.cardOpacity))) {
        if (ownSky) Text("Sun and moon has its own sky colors, so the card color shows only on the other looks.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Group("Card color") {
            val ctx = LocalContext.current
            var custom by remember { mutableStateOf(false) }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Scheme.entries.filter { it != Scheme.SKY || kind == Kind.CLOCK || kind == Kind.FIT }.forEach { c ->
                    Swatch(c.label, Color(cardColor(ctx, s.copy(scheme = c))), s.scheme == c) {
                        if (c == Scheme.SKY) return@Swatch set(s.withSky())
                        // A new color on an invisible card would not show
                        set(s.copy(scheme = c, cardOpacity = if (s.cardOpacity == 0) 100 else s.cardOpacity))
                        if (c == Scheme.CUSTOM) custom = true
                    }
                }
            }
            if (custom) ColorDialog(s.customColor, { custom = false }) { set(s.copy(scheme = Scheme.CUSTOM, customColor = it)) }
        }
        Slide("Card opacity", s.cardOpacity, 0..100, ::percent) { set(s.copy(cardOpacity = it)) }
        Slide("Roundness", s.corner, 0..48, { "$it" }) { set(s.copy(corner = it)) }
    }
    if (kind == Kind.FIT) Section(if (blocks) "Blocks" else "Pills and icons", sum(s.fitLayout.label, colorName(s.accent, if (blocks) "A color for each" else "Automatic"))) {
        Group("Layout") { Chips(FitLayout.entries, { it.label }, { s.fitLayout == it }) { set(s.copy(fitLayout = it)) } }
        ColorChoice(if (blocks) "Block colors" else "Icons, dots and bars", s.accent, if (blocks) "One for each" else "Automatic") { set(s.copy(accent = it)) }
        if (blocks && s.accent == AUTO) BlockColors(s, set)
        HorizontalDivider()
        // A color of its own at a low opacity would hardly show
        ColorChoice(if (blocks) "Blocks without a goal" else "Pill color", s.pillColor) { set(s.copy(pillColor = it, pillOpacity = if (it == AUTO) 45 else if (s.pillColor == AUTO) 100 else s.pillOpacity)) }
        Slide(if (blocks) "Their opacity" else "Pill opacity", s.pillOpacity, 0..100, ::percent) { set(s.copy(pillOpacity = it)) }
    }
    // A folder without names has no text
    if (kind == Kind.FOLDER && !s.appNames || kind == Kind.MUSIC && !s.showsText) return
    val weights = listOf("Light", "Medium", "Bold")
    val hasWeights = s.font.fonts.distinct().size > 1
    Section("Text", sum(s.font.label, weights[s.weight].takeIf { hasWeights }, "${s.scale}%")) {
        Group("Font") {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                WidgetFont.entries.forEach { f ->
                    PictureTile(f.label, s.font == f, 84, 60, { set(s.copy(font = f)) }, fill = true) {
                        Text(when (kind) { Kind.CLOCK -> "8:53"; Kind.FIT -> "6,482"; Kind.BATTERY -> "72%"; else -> "Aa" }, fontFamily = remember(f) { FontFamily(Font(f.fonts.last())) }, fontSize = 23.sp, maxLines = 1)
                    }
                }
            }
        }
        if (hasWeights) Group("Thickness") { Chips(listOf(0, 1, 2), { weights[it] }, { s.weight == it }) { set(s.copy(weight = it)) } }
        Slide("Text size", s.scale, 60..(if (kind == Kind.CLOCK) 100 else 125), { "$it%" }) { set(s.copy(scale = it)) }
        Group("Text color") {
            var custom by remember { mutableStateOf(false) }
            val fixed = listOf(0 to "Automatic", AColor.WHITE to "White", AColor.BLACK to "Black")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                fixed.forEach { (c, n) -> PickChip(s.ink == c, { set(s.copy(ink = c)) }, { Text(n) }) }
                PickChip(fixed.none { it.first == s.ink }, { custom = true }, { Text("Custom") })
            }
            if (custom) ColorDialog(if (s.ink == 0) AColor.WHITE else s.ink, { custom = false }) { set(s.copy(ink = it)) }
        }
        Toggle("Text shadow", "Easier to read on a busy wallpaper", s.shadow) { set(s.copy(shadow = it)) }
    }
}

/** The ready-made looks, each as this widget would be in it. */
@Composable
private fun LookTiles(kind: Kind, s: Style, data: FitData?, at: Pair<Float, Float>, set: (Style) -> Unit) = LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    // A slim folder would be too small to be seen
    val (w, h) = if (kind == Kind.FOLDER) 220f to 150f else at
    items(presets(kind)) { one ->
        val look = one.apply(s)
        PictureTile(one.label, look == s, 118, 84, { set(look) }) { SceneWidget(kind, look, data, w, h, 68f) }
    }
}

/** A choice shown by a picture, with its name below. [fill]: the chosen one is filled, and not only framed. */
@Composable
fun PictureTile(name: String, on: Boolean, wide: Int, high: Int, pick: () -> Unit, fill: Boolean = false, picture: @Composable () -> Unit) {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(22.dp)
    Column(Modifier.width(wide.dp).semantics(mergeDescendants = true) { selected = on }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier.fillMaxWidth().height(high.dp).clip(shape).background(if (on && fill) c.primary else wash()).border(3.dp, if (on) c.primary else Color.Transparent, shape),
            contentAlignment = Alignment.Center,
        ) {
            CompositionLocalProvider(LocalContentColor provides if (on && fill) c.onPrimary else c.onSurface) { Box(Modifier.padding(8.dp), contentAlignment = Alignment.Center) { picture() } }
            // Over the picture, as the widget in it would keep the taps
            Box(Modifier.matchParentSize().clickable(onClick = pick))
        }
        Text(name, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 2)
    }
}

/** Batteries to try a look with. */
private enum class Trying(val label: String, private val level: Int) {
    NOW("Now", 0), FULL("90%", 90), HALF("50%", 50), LOW("12%", 12), CHARGING("Charging", 60);

    fun power(): Power? {
        val now = System.currentTimeMillis()
        val minute = 60_000L
        return when (this) {
            NOW -> null
            CHARGING -> Power(level, plugged = true, charging = true, full = Battery.round(now, now + 46 * minute), now = now, past = listOf(now - 900 * minute to 100, now - 600 * minute to 81, now - 200 * minute to 45, now - 25 * minute to 34))
            else -> Power(level, empty = Battery.round(now, now + level * 14 * minute), now = now, past = listOf(now - (100 - level) * 9 * minute to 100, now - (100 - level) * 4 * minute to (100 + level) / 2 + (100 - level) / 8))
        }
    }
}

/** Times of day to try the sky with. */
private enum class Moment(val label: String) {
    NOW("Time: now"), MORNING("Morning"), NOON("Noon"), EVENING("Evening"), NIGHT("Night");

    fun at(ctx: Context, city: City): Long? {
        val now = System.currentTimeMillis()
        val sky = Sky.over(ctx, city, false, now)
        val rise = sky.rise ?: return null
        val day = (sky.set ?: return null) - rise
        return when (this) { NOW -> null; MORNING -> rise + day / 10; NOON -> rise + day / 2; EVENING -> rise + day * 93 / 100; NIGHT -> rise + day + 4 * 3_600_000L }
    }
}

/** The battery and the sky to show in the preview. Null for the phone's own, now. */
private fun triedPower(ctx: Context, kind: Kind, s: Style, level: Trying, moment: Moment): Power? {
    if (kind != Kind.BATTERY) return null
    val power = level.power()
    val sky = (if (s.batteryLook == BatteryLook.SUN) moment.at(ctx, s.city1) else null) ?: return power
    return (power ?: Battery.read(ctx)).copy(sky = sky)
}

@Composable
private fun BatteryTab(s: Style, power: Power?, set: (Style) -> Unit) {
    Section("Ways to show it", s.batteryLook.label, first = true) {
        BatteryLook.entries.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { look ->
                    val on = s.batteryLook == look
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest)
                            .clickable { set(s.copy(batteryLook = look)) }.semantics { selected = on }.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        BatteryPicture(s.copy(batteryLook = look), power)
                        Text(look.label, style = MaterialTheme.typography.labelLarge, color = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface)
                    }
                }
                if (row.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
    if (s.batteryLook == BatteryLook.SUN) Section("Sunrise and sunset", s.name1) {
        PlaceRow("City", s.name1) { set(s.copy(name1 = it.name, zone1 = it.zone, lat1 = it.lat, lon1 = it.lon)) }
        Text("The sun crosses the sky from sunrise to sunset there, and the moon from sunset to sunrise, in tonight's shape. The near hill is colored as far as your battery is full.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (s.batteryLook == BatteryLook.LINE) Section("The line", "Since the last full charge") {
        Text("Android doesn't share earlier battery levels, so the app notes them itself while a battery widget is on your Home screen. Until your next full charge, the line starts where the app began, or where you last took the phone off the charger.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Section("Low battery", if (s.lowLevel == 0) "No warning color" else "Red at ${s.lowLevel}%") {
        Slide("Turns red at", s.lowLevel, 0..50, { if (it == 0) "Never" else "$it%" }) { set(s.copy(lowLevel = it)) }
    }
    val hours = { it: Int -> if (it == 0) "Like the phone" else "$it-hour" }
    Section("Time", hours(s.hours)) {
        Group("Hours") { Chips(listOf(0, 12, 24), hours, { s.hours == it }) { set(s.copy(hours = it)) } }
        Text("The time it runs out is your phone's own estimate, to the nearest quarter of an hour. It moves as you use the phone more or less.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Section("Tap", Tap.label(LocalContext.current, s.tapBattery)) {
        TapRow("A tap opens", s.tapBattery, listOf(Tap.BATTERY, Tap.REFRESH, Tap.SETTINGS)) { set(s.copy(tapBattery = it)) }
    }
}

/** One look, small, to choose it by. An image, so that it leaves the taps to what it lies in. */
@Composable
private fun BatteryPicture(s: Style, power: Power?) {
    val ctx = LocalContext.current
    val picture = remember(s, power?.face(s.batteryLook)) { BatteryRenderer(ctx, s, power ?: Battery.read(ctx)).draw(280f, 84f).asImageBitmap() }
    Image(picture, null, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
}

@Composable
private fun Clocks(s: Style, set: (Style) -> Unit) {
    val solo = s.layout == ClockLayout.SOLO
    Section("Cities", sum(s.name1, s.name2.takeIf { !solo }), first = true) {
        PlaceRow("First clock", s.name1) { set(s.copy(name1 = it.name, zone1 = it.zone, lat1 = it.lat, lon1 = it.lon)) }
        if (!solo) PlaceRow("Second clock", s.name2) { set(s.copy(name2 = it.name, zone2 = it.zone, lat2 = it.lat, lon2 = it.lon)) }
    }
    val hours = { it: Int -> if (it == 0) "Like the phone" else "$it-hour" }
    Section("Layout and time", sum(s.layout.label, hours(s.hours))) {
        Group("Layout") { Chips(ClockLayout.entries, { it.label }, { s.layout == it }) { set(s.copy(layout = it)) } }
        Group("Hours") { Chips(listOf(0, 12, 24), hours, { s.hours == it }) { set(s.copy(hours = it)) } }
    }
    val sky = s.scheme == Scheme.SKY
    Section("Shown with the time", sum("City names".takeIf { s.showNames }, "Date".takeIf { s.showDate }, "Time difference".takeIf { s.difference && sky }).ifEmpty { "Nothing" }) {
        Toggle("City names", null, s.showNames) { set(s.copy(showNames = it)) }
        Toggle("Day and date", null, s.showDate) { set(s.copy(showDate = it)) }
        if (sky) Toggle("Time difference", "How far ahead or behind the second city is", s.difference) { set(s.copy(difference = it)) }
    }
    Section("Tap", Tap.label(LocalContext.current, s.tapClock)) {
        TapRow("A tap opens", s.tapClock, listOf(Tap.ALARMS, Tap.REFRESH, Tap.SETTINGS)) { set(s.copy(tapClock = it)) }
    }
}

@Composable
private fun Numbers(s: Style, set: (Style) -> Unit) {
    Section("Numbers shown", sum(*s.stats.map { it.label }.toTypedArray(), "Heart rate".takeIf { s.showHeart }).ifEmpty { "Only steps" }, first = true) {
        Text("One row high, the widget fits heart rate and the first three that are on. Make it two rows high for more.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Stat.entries.forEach { st ->
            Toggle(st.label, if (st == Stat.ACTIVE) "Google Health doesn't share this, so it shows a dash" else null, st in s.stats) { on -> set(s.copy(stats = Stat.entries.filter { if (it == st) on else it in s.stats })) }
        }
        Toggle("Heart rate", "The last reading that your Fitbit synced", s.showHeart) { set(s.copy(showHeart = it)) }
        if (s.fitLayout == FitLayout.CARDS) Toggle("Last 7 days", "Bars, when the widget is two rows high", s.showWeek) { set(s.copy(showWeek = it)) }
        if (s.fitLayout == FitLayout.CARDS) Toggle("Time of the last reading", "Tells how old your Fitbit's last sync is", s.showTime) { set(s.copy(showTime = it)) }
    }
    Section("Goals", "%,d steps".format(s.goal)) {
        Slide("Daily step goal", s.goal / 500, 2..60, { "%,d".format(it * 500) }) { set(s.copy(goal = it * 500)) }
        if (s.fitLayout == FitLayout.BLOCKS) {
            val unit = if (s.miles) 1609.344 else 1000.0
            if (Stat.DISTANCE in s.stats) Slide("Distance goal", (s.goalMeters / unit * 2).roundToInt(), 1..40, { "${it / 2.0} " + if (s.miles) "mi" else "km" }) { set(s.copy(goalMeters = (it * unit / 2).roundToInt())) }
            if (Stat.TOTAL in s.stats) Slide("Calories goal", s.goalKcal / 50, 20..100, { "%,d".format(it * 50) }) { set(s.copy(goalKcal = it * 50)) }
            if (Stat.FLOORS in s.stats) Slide("Floors goal", s.goalFloors, 1..50, { "$it" }) { set(s.copy(goalFloors = it)) }
            if (Stat.SLEEP in s.stats) Slide("Sleep goal", s.goalSleep / 15, 16..48, { "${it / 4}h ${it % 4 * 15}m" }) { set(s.copy(goalSleep = it * 15)) }
        }
    }
    Section("Units", if (s.miles) "Miles" else "Kilometers") {
        Group("Distance in") { Chips(listOf(true, false), { if (it) "Miles" else "Kilometers" }, { s.miles == it }) { set(s.copy(miles = it)) } }
    }
    val ctx = LocalContext.current
    val taps = listOf(Tap.REFRESH, Tap.HEALTH, Tap.SETTINGS)
    Section("Taps", listOf(s.tapSteps, s.tapRest).distinct().joinToString(" · ") { Tap.label(ctx, it) }) {
        TapRow("A tap on the steps", s.tapSteps, taps) { set(s.copy(tapSteps = it)) }
        TapRow("A tap on the rest", s.tapRest, taps) { set(s.copy(tapRest = it)) }
    }
}

private fun lookOn(kind: Kind, s: Style, look: Style) = if (kind == Kind.MUSIC) s.withMusicLook(look) else s.withLook(look)

@Composable
private fun SavedLooks(kind: Kind, s: Style, set: (Style) -> Unit) {
    val ctx = LocalContext.current
    var looks by remember { mutableStateOf(Looks.all(ctx)) }
    var naming by remember { mutableStateOf(false) }
    var everywhere by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<String?>(null) }
    val current = looks.firstOrNull { lookOn(kind, s, it.second) == s }?.first
    Group("My looks") {
        if (looks.isEmpty()) Text("Save the colors, font and shape that you like, then use them on any widget. To save everything, open the Saved tab.", style = MaterialTheme.typography.bodyMedium)
        else Chips(looks, { it.first }, { it.first == current }) { set(lookOn(kind, s, it.second)) }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (current == null) FilledTonalButton(onClick = { naming = true }) { Text("Save this look") }
            else TextButton(onClick = { deleting = current }) { Text("Delete $current") }
            TextButton(onClick = { everywhere = true }) { Text("Use on all ${kind.all}") }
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
        "Use this look on all ${kind.all}?", (if (kind == Kind.FOLDER) "It replaces the colors, font and shapes of every folder. Each keeps its own apps." else "It replaces the colors, font and shape of all your ${kind.all}. What each one shows stays.") + " Your other widgets don't change.", "Use on all", { everywhere = false },
    ) { Looks.useOnAll(ctx, kind, s) }
}

/** All of this widget's settings, to save and to go back to. */
@Composable
private fun Saved(kind: Kind, s: Style, set: (Style) -> Unit) {
    val ctx = LocalContext.current
    var setups by remember { mutableStateOf(Setups.all(ctx, kind)) }
    var naming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Setup?>(null) }
    val what = when (kind) {
        Kind.CLOCK -> "colors, fonts, sizes, layout, cities and weather"
        Kind.FIT -> "colors, fonts, sizes, layout, numbers and goals"
        Kind.FOLDER -> "colors, icons, font and shape"
        Kind.BATTERY -> "how it is shown, colors, font and shape"
        Kind.MUSIC -> "colors, shapes, arrangement, buttons and player"
    }
    Panel { Group("Save these settings") {
        Text(if (kind == Kind.FOLDER) "Keeps how this folder looks: $what. Apps are not saved, so you can use the settings on another folder." else "Keeps everything about this widget: $what.", style = MaterialTheme.typography.bodyMedium)
        Button(onClick = { naming = true }) { Text("Save settings") }
    } }
    val (own, auto) = setups.partition { it.name != null }
    @Composable
    fun row(one: Setup) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val time = DateUtils.formatDateTime(ctx, one.time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH)
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(one.name ?: "Until $time", style = MaterialTheme.typography.bodyLarge)
            if (one.name != null) Text(time, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (one.name != null) TextButton(onClick = { deleting = one }) { Text("Delete") }
        val style = one.style.copy(apps = s.apps, folderSize = s.folderSize)
        FilledTonalButton(enabled = style != s, onClick = { set(style) }) { Text(if (style == s) "In use" else "Restore") }
    }
    if (own.isNotEmpty()) Panel { Group("Your saved settings") { own.forEach { row(it) } } }
    if (auto.isNotEmpty()) Panel { Group("Before your last changes") {
        Text("The app keeps the last five by itself, from all widgets of this kind.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        auto.forEach { row(it) }
    } }
    if (setups.isNotEmpty()) Text("Restore shows the settings in the preview. Tap Done to put them on your Home screen.", style = MaterialTheme.typography.bodyMedium)
    if (naming) {
        var name by remember { mutableStateOf("") }
        val taken = own.any { it.name == name.trim() }
        AlertDialog(
            onDismissRequest = { naming = false },
            confirmButton = {
                Button(enabled = name.isNotBlank(), onClick = {
                    Setups.save(ctx, kind, name.trim(), s)
                    setups = Setups.all(ctx, kind)
                    naming = false
                }) { Text(if (taken) "Replace" else "Save") }
            },
            dismissButton = { TextButton(onClick = { naming = false }) { Text("Cancel") } },
            title = { Text("Name these settings") },
            text = { OutlinedTextField(name, { name = it.take(24) }, label = { Text("Name") }, singleLine = true) },
        )
    }
    deleting?.let { one ->
        Sure("Delete ${one.name}?", "Your widget keeps how it is now.", "Delete", { deleting = null }) {
            Setups.delete(ctx, one.id)
            setups = Setups.all(ctx, kind)
        }
    }
}

@Composable
fun Sure(title: String, note: String, yes: String, close: () -> Unit, act: () -> Unit) {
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
            own.forEach { PickChip(tap == it, { set(it) }, { Text(Tap.label(ctx, it)) }) }
            PickChip(tap !in own, { picking = true }, { Text(if (tap in own) "Another app" else Tap.label(ctx, tap)) })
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

/** A card that holds settings of one kind. */
@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) = Frosted(shape = RoundedCornerShape(24.dp)) { Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(16.dp), content = content) }

/** A [Panel] that opens with a tap. Closed, it tells in [now] how things are set. [first]: open from the start. */
@Composable
fun Section(title: String, now: String, first: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    // By name, as another widget setting can add or remove a section above
    key(title) {
        var open by rememberSaveable { mutableStateOf(first) }
        Frosted(shape = RoundedCornerShape(24.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable(onClickLabel = if (open) "Close" else "Open") { open = !open }.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(now, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(painterResource(R.drawable.ic_expand), null, Modifier.rotate(if (open) 180f else 0f))
            }
            if (open) {
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(20.dp), content = content)
            }
        }
    }
}

@Composable
fun Group(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        content()
    }
}

@Composable
fun <T> Chips(all: List<T>, label: (T) -> String, on: (T) -> Boolean, pick: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        all.forEach { PickChip(on(it), { pick(it) }, { Text(label(it)) }) }
    }
}

@Composable
fun Slide(title: String, value: Int, range: IntRange, show: (Int) -> String, set: (Int) -> Unit) {
    Column {
        Row {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(show(value), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
        }
        ThinSlider(value.toFloat(), range.first.toFloat()..range.last.toFloat(), title) { if (it.roundToInt() != value) set(it.roundToInt()) }
    }
}

@Composable
fun Toggle(title: String, note: String?, on: Boolean, set: (Boolean) -> Unit) {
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
internal fun Swatch(name: String, color: Color, on: Boolean, pick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            Modifier.size(52.dp).clip(CircleShape).background(color)
                .border(if (on) 4.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                .clickable(onClick = pick).semantics { contentDescription = name; selected = on }
        )
        Text(name, style = MaterialTheme.typography.labelMedium)
    }
}

/** Each block's own color, to tap and change. */
@Composable
private fun BlockColors(s: Style, set: (Style) -> Unit) {
    var picking by remember { mutableStateOf<Block?>(null) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val shown = listOf(Block.STEPS) + (if (s.showHeart) listOf(Block.HEART) else emptyList()) + s.stats.map { Block.valueOf(it.name) }
        shown.forEach { b -> Swatch(b.label, Color(s.blockColors[b] ?: b.color), b in s.blockColors) { picking = b } }
    }
    if (s.blockColors.isNotEmpty()) TextButton(onClick = { set(s.copy(blockColors = emptyMap())) }) { Text("Back to the first colors") }
    picking?.let { b -> ColorDialog(s.blockColors[b] ?: b.color, { picking = null }) { set(s.copy(blockColors = s.blockColors + (b to it))) } }
}

/** Chosen by the look, taken from the wallpaper, or picked. */
@Composable
fun ColorChoice(title: String, value: Int, auto: String = "Automatic", set: (Int) -> Unit) {
    var custom by remember { mutableStateOf(false) }
    Group(title) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PickChip(value == AUTO, { set(AUTO) }, { Text(auto) })
            PickChip(value == FROM_WALLPAPER, { set(FROM_WALLPAPER) }, { Text("Wallpaper") })
            val own = value != AUTO && value != FROM_WALLPAPER
            PickChip(own, { custom = true }, { Text("Custom") }, leadingIcon = if (!own) null else {
                { Box(Modifier.size(18.dp).clip(CircleShape).background(Color(value)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)) }
            })
        }
    }
    if (custom) ColorDialog(if (value == AUTO || value == FROM_WALLPAPER) 0xFFCFC88A.toInt() else value, { custom = false }) { set(it) }
}

@Composable
private fun PlaceRow(title: String, name: String, set: (City) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    Group(title) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            FilledTonalButton(onClick = { picking = true }) { Text("Change the city") }
        }
    }
    if (picking) CityDialog({ picking = false }) { set(it); picking = false }
}

@Composable
private fun CityDialog(close: () -> Unit, pick: (City) -> Unit) {
    var find by remember { mutableStateOf("") }
    val online by produceState(emptyList<City>(), find) {
        if (find.trim().length < 2) { value = emptyList(); return@produceState }
        delay(350)
        value = Weather.search(find.trim())
    }
    val known = Weather.known.filter { (it.name + " " + it.area).contains(find.trim(), ignoreCase = true) }
    val shown = (known + online).distinctBy { it.name to it.area }
    AlertDialog(
        onDismissRequest = close,
        confirmButton = { TextButton(onClick = close) { Text("Cancel") } },
        title = { Text("Pick a city") },
        text = {
            Column {
                OutlinedTextField(find, { find = it }, Modifier.fillMaxWidth(), label = { Text("City") }, singleLine = true)
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    if (find.isBlank()) item {
                        CityLine("Wherever this phone is", "Its time zone. No weather.") { pick(City("Here", "", null, null)) }
                    }
                    items(shown) { c -> CityLine(c.name, c.area) { pick(c) } }
                    if (shown.isEmpty()) item { Text("No city found. The search needs internet.", Modifier.padding(vertical = 12.dp)) }
                }
            }
        },
    )
}

@Composable
private fun CityLine(name: String, area: String, pick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = pick).padding(vertical = 10.dp)) {
        Text(name, style = MaterialTheme.typography.bodyLarge)
        if (area.isNotEmpty()) Text(area, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeatherTab(s: Style, set: (Style) -> Unit) {
    if (s.scheme != Scheme.SKY) {
        Text("The weather comes with the Day and night look: a panel for each city, yellow by day, black by night, blue in the rain.", style = MaterialTheme.typography.bodyLarge)
        Button(onClick = { set(s.withSky()) }) { Text("Use Day and night") }
        Text("For weather on an invisible background, use it and then set Card opacity to 0.", style = MaterialTheme.typography.bodyMedium)
        return
    }
    Panel { Toggle("Weather", "From Open-Meteo.com, about every 30 minutes. Off: only day and night.", s.weather) { set(s.copy(weather = it)) } }
    if (s.weather) {
        Section("Temperature", if (s.tempPlace == Place.HIDDEN) "Hidden" else sum(s.tempPlace.label, if (s.fahrenheit) "Fahrenheit" else "Celsius"), first = true) {
            Group("Place") {
                Chips(Place.entries, { it.label }, { s.tempPlace == it }) { set(s.copy(tempPlace = it)) }
                Text("One row high, it stays at the top right.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (s.tempPlace != Place.HIDDEN) {
                Slide("Temperature size", s.tempSize, 12..56, { "$it" }) { set(s.copy(tempSize = it)) }
                Group("Unit") { Chips(listOf(true, false), { if (it) "Fahrenheit" else "Celsius" }, { s.fahrenheit == it }) { set(s.copy(fahrenheit = it)) } }
            }
        }
        Section("Details", sum("In words".takeIf { s.words }, *s.details.map { it.label }.toTypedArray()).ifEmpty { "None" }) {
            Toggle("Weather in words", "Such as Partly cloudy", s.words) { set(s.copy(words = it)) }
            Group("Extra details") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Detail.entries.forEach { one ->
                        PickChip(one in s.details, { set(s.copy(details = Detail.entries.filter { (it in s.details) != (it == one) })) }, { Text(one.label) })
                    }
                }
                Text("Pick as many as you like. The clock shows those that fit. Make the widget higher for more.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    Section("Sky", sum(s.tone.label + " colors", if (!s.effects) "Plain" else if (s.moving) "Moving" else "Still")) {
        Group("Colors") {
            Chips(Tone.entries, { it.label }, { s.tone == it }) { set(s.copy(tone = it)) }
            Text("Weather: yellow by day, black by night, blue in the rain. Wallpaper: your phone's own colors.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HorizontalDivider()
        Toggle("Sky in the background", "Sun, moon, stars, rain, snow, clouds and wind", s.effects) { set(s.copy(effects = it)) }
        if (s.effects) Toggle("Make it move", "Only while you see the Home screen", s.moving) { set(s.copy(moving = it)) }
        if (s.weather) Toggle("Weather picture", "A small cloud, rain or snow. A clear sky has the large sun or moon instead.", s.drawing) { set(s.copy(drawing = it)) }
    }
    Section("Sunrise and sunset", if (s.dayBar) "Bar on" else "Bar off") {
        Toggle("Bar of the day", "From midnight to midnight. The colored part is daylight, and the ring is the time now.", s.dayBar) { set(s.copy(dayBar = it)) }
    }
}
