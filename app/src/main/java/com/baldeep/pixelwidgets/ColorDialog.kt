package com.baldeep.pixelwidgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.view.Gravity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.drop

/** The colors picked last, the newest first, for every widget. */
object RecentColors {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("colors", Context.MODE_PRIVATE)
    fun all(ctx: Context): List<Int> = prefs(ctx).getString("recent", "")!!.split(",").mapNotNull { it.toIntOrNull() }
    fun add(ctx: Context, color: Int) =
        prefs(ctx).edit().putString("recent", (listOf(color) + (all(ctx) - color)).take(6).joinToString(",")).apply()
}

fun colorCode(color: Int) = "#%06X".format(color and 0xFFFFFF)

/** The color of a code such as #CFC88A, with or without the #. Null when it is not one. */
fun parseColor(code: String): Int? =
    code.trim().removePrefix("#").takeIf { it.matches(Regex("[0-9a-fA-F]{6}")) }?.let { it.toInt(16) or (0xFF shl 24) }

/** Ready-made colors, eight in a row: white to black, then each color from light to dark. */
object ReadyColors {
    class Ready(val name: String, val color: Int)

    private val tones = listOf("Very light", "Light", "", "Deep", "Dark")
    val rows: List<List<Ready>> = listOf(
        listOf("White" to 0xFFFFFF, "Very light gray" to 0xEEEEEE, "Light gray" to 0xCCCCCC, "Gray" to 0x999999, "Medium gray" to 0x666666, "Dark gray" to 0x434343, "Very dark gray" to 0x212121, "Black" to 0x000000)
            .map { (name, c) -> Ready(name, c or (0xFF shl 24)) },
    ) + listOf(
        listOf(0xFFCDD2, 0xFFE0B2, 0xFFF9C4, 0xC8E6C9, 0xB2DFDB, 0xBBDEFB, 0xD1C4E9, 0xF8BBD0),
        listOf(0xEF9A9A, 0xFFB74D, 0xFFF176, 0x81C784, 0x4DB6AC, 0x64B5F6, 0x9575CD, 0xF48FB1),
        listOf(0xF44336, 0xFF9800, 0xFFEB3B, 0x4CAF50, 0x009688, 0x2196F3, 0x673AB7, 0xE91E63),
        listOf(0xC62828, 0xE65100, 0xF9A825, 0x2E7D32, 0x00695C, 0x1565C0, 0x4527A0, 0xAD1457),
        listOf(0x7F1D1D, 0x7A2E00, 0x7A5200, 0x14421A, 0x003D36, 0x0B2F66, 0x26145C, 0x5C0A30),
    ).mapIndexed { i, row ->
        row.zip(listOf("red", "orange", "yellow", "green", "teal", "blue", "purple", "pink")) { c, hue -> Ready("${tones[i]} $hue".trim().replaceFirstChar { it.uppercase() }, c or (0xFF shl 24)) }
    }

    /** The colors that Android takes from the wallpaper. */
    fun phone(ctx: Context) = listOf(
        android.R.color.system_accent1_100, android.R.color.system_accent1_200, android.R.color.system_accent1_400, android.R.color.system_accent1_600,
        android.R.color.system_accent1_800, android.R.color.system_accent2_200, android.R.color.system_accent3_200, android.R.color.system_neutral1_900,
    ).mapIndexed { i, c -> Ready("Wallpaper color ${i + 1}", ctx.getColor(c)) }
}

/** The look with the color that is being picked, for a preview that shows it at once. */
class Trial {
    /** Whether a change that comes now is only to be looked at. */
    var on = false
    var style by mutableStateOf<Style?>(null)
}

/** Null where there is no preview in view while a color is picked. */
val LocalTrial = compositionLocalOf<Trial?> { null }

/**
 * A panel at the foot of the screen, so that the preview at the top stays in view. With a [Trial], [done] is called for
 * each color on the way, and that goes to the preview only. After the last call, for the color to keep, it closes itself.
 */
@Composable
fun ColorDialog(start: Int, close: () -> Unit, done: (Int) -> Unit) {
    val ctx = LocalContext.current
    val trial = LocalTrial.current
    val set by rememberUpdatedState(done)
    var color by remember { mutableIntStateOf(start) }
    if (trial != null) {
        LaunchedEffect(trial) {
            // Drawing the widget takes longer than a finger needs for its next step, so some steps are left out, but never the last
            snapshotFlow { color }.drop(1).conflate().collect {
                trial.on = true
                try { set(it) } finally { trial.on = false }
                delay(40)
            }
        }
        DisposableEffect(trial) { onDispose { trial.style = null } }
    }
    // A touch on the preview must not throw the color away
    Dialog(close, DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setGravity(Gravity.BOTTOM); window?.setDimAmount(0f) }
        Surface(
            Modifier.fillMaxWidth().heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.58f).dp).semantics { paneTitle = "Pick a color" },
            RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 12.dp,
        ) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                ColorPicker(start, Modifier.weight(1f, fill = false), boxed = trial == null) { color = it }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(8.dp, Alignment.End)) {
                    TextButton(onClick = close) { Text("Cancel") }
                    Button(onClick = { RecentColors.add(ctx, color); trial?.style = null; done(color); close() }) { Text("Use color") }
                }
            }
        }
    }
}

/** [boxed]: shows the color in a box of its own, where no preview does. */
@Composable
fun ColorPicker(start: Int, modifier: Modifier = Modifier, boxed: Boolean = false, onColor: (Int) -> Unit) {
    val first = remember { FloatArray(3).also { AColor.colorToHSV(start, it) } }
    var hue by remember { mutableFloatStateOf(first[0]) }
    var sat by remember { mutableFloatStateOf(first[1]) }
    var light by remember { mutableFloatStateOf(first[2]) }
    // The exact color given, until it is changed: the way through hue and back can shift it by a hair
    var color by remember { mutableIntStateOf(start) }
    var typing by remember { mutableStateOf<String?>(null) }
    val recent = LocalContext.current.let { ctx -> remember { RecentColors.all(ctx).map { ReadyColors.Ready("Recent color ${colorCode(it)}", it) } } }
    val phone = LocalContext.current.let { ctx -> remember { ReadyColors.phone(ctx) } }
    var tab by remember { mutableIntStateOf(0) }

    fun move(h: Float = hue, s: Float = sat, l: Float = light) {
        hue = h; sat = s; light = l; typing = null
        color = AColor.HSVToColor(floatArrayOf(h, s, l))
        onColor(color)
    }
    fun take(c: Int) {
        val hsv = FloatArray(3).also { AColor.colorToHSV(c, it) }
        // Gray has no hue of its own, so the last one stays
        if (hsv[1] > 0f) hue = hsv[0]
        sat = hsv[1]; light = hsv[2]; color = c
        onColor(c)
    }

    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            listOf("Colors", "Palette").forEachIndexed { i, name -> FilterChip(tab == i, { tab = i; typing = null }, { Text(name) }) }
            Box(Modifier.weight(1f))
            if (tab == 1 && typing == null) TextButton(onClick = { typing = colorCode(color) }) { Text(colorCode(color)) }
            if (boxed) Box(Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(Color(color)).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp)).semantics { contentDescription = "Your color" })
        }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (tab == 0) {
                ReadyColors.rows.forEach { Swatches(it, color, ::take) }
                Text("From your wallpaper", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge)
                Swatches(phone, color, ::take)
                if (recent.isNotEmpty()) {
                    Text("Recent", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge)
                    Swatches(recent, color, ::take)
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally)) {
                    Palette(hue, sat, Modifier.weight(1f, fill = false).widthIn(max = 290.dp)) { h, s ->
                        // On a nearly black color every point would give black again
                        move(h, s, if (light < 0.2f) 1f else light)
                    }
                    Brightness(light, Color.hsv(hue.coerceIn(0f, 360f), sat, 1f), Modifier.fillMaxHeight()) { move(l = it) }
                }
            }
            if (tab == 1) {
                typing?.let { code ->
                    OutlinedTextField(
                        code, { typing = it.take(7); parseColor(it)?.let { c -> take(c) } }, Modifier.fillMaxWidth().padding(top = 8.dp),
                        label = { Text("Color code") }, singleLine = true, isError = parseColor(code) == null,
                    )
                }
            }
        }
    }
}

/** A row of up to eight colors to tap. The chosen one has a check mark. */
@Composable
private fun Swatches(colors: List<ReadyColors.Ready>, chosen: Int, take: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup()) {
        for (n in 0 until 8) {
            val one = colors.getOrNull(n)
            if (one == null) { Box(Modifier.weight(1f)); continue }
            Box(
                Modifier.weight(1f).height(35.dp).selectable(one.color == chosen, role = Role.RadioButton) { take(one.color) }
                    .semantics { contentDescription = one.name }
                    .wrapContentWidth().padding(vertical = 1.5.dp).size(32.dp).clip(CircleShape).background(Color(one.color)).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                Alignment.Center,
            ) {
                if (one.color == chosen) Text("✓", color = if (AColor.luminance(one.color) < 0.4f) Color.White else Color.Black, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Every point that the finger touches or drags over, also when it leaves the area. */
private fun Modifier.touches(at: PointerInputScope.(Offset) -> Unit) = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown()
        down.consume()
        at(down.position)
        drag(down.id) { it.consume(); at(it.position) }
    }
}

private fun DrawScope.knob(at: Offset, color: Color) {
    val r = 12.dp.toPx()
    drawCircle(color, r, at)
    drawCircle(Color.Black.copy(alpha = 0.45f), r, at, style = Stroke(5.dp.toPx()))
    drawCircle(Color.White, r, at, style = Stroke(3.dp.toPx()))
}

/** The hexagon of all colors: white in the middle, stronger toward the edge, each color in its own direction. */
object Hexagon {
    /** How far the edge is from the middle in the direction of [hue], for corners at the distance 1. */
    fun edge(hue: Float) = (cos(PI / 6) / cos(Math.toRadians(hue.mod(60f) - 30.0))).toFloat()

    /** The hue and the strength at [x] and [y] from the middle. Outside of the hexagon, those of the edge. */
    fun at(x: Float, y: Float): Pair<Float, Float> {
        val hue = Math.toDegrees(atan2(-y, x).toDouble()).toFloat().mod(360f)
        return hue to (hypot(x, y) / edge(hue)).coerceAtMost(1f)
    }

    fun spot(hue: Float, sat: Float): Offset {
        val a = Math.toRadians(hue.toDouble())
        return Offset(cos(a).toFloat(), -sin(a).toFloat()) * (sat * edge(hue))
    }

    val picture by lazy {
        val w = 360
        val h = (w * HEIGHT).roundToInt()
        val dots = IntArray(w * h) { n ->
            val (hue, sat) = at((n % w + 0.5f) / w * 2 - 1, ((n / w + 0.5f) / h * 2 - 1) * HEIGHT)
            AColor.HSVToColor(floatArrayOf(hue, sat, 1f))
        }
        Bitmap.createBitmap(dots, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    const val HEIGHT = 0.8660254f
}

@Composable
private fun Palette(hue: Float, sat: Float, modifier: Modifier, pick: (Float, Float) -> Unit) {
    val now by rememberUpdatedState(pick)
    Canvas(
        modifier.aspectRatio(1 / Hexagon.HEIGHT).testTag("palette")
            .semantics { contentDescription = "All colors. Drag to pick one: white is in the middle, strong colors are at the edge." }
            .touches { p -> Hexagon.at((p.x * 2 - size.width) / size.width, (p.y * 2 - size.height) / size.width).let { (h, s) -> now(h, s) } },
    ) {
        val r = size.width / 2
        val shape = Path().apply {
            for (k in 0 until 6) (center + Hexagon.spot(k * 60f, 1f) * r).let { if (k == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) }
            close()
        }
        clipPath(shape) { drawImage(Hexagon.picture, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())) }
        knob(center + Hexagon.spot(hue, sat) * r, Color.hsv(hue.coerceIn(0f, 360f), sat, 1f))
    }
}

/** Upright, from the full color down to black. */
@Composable
private fun Brightness(value: Float, full: Color, modifier: Modifier, set: (Float) -> Unit) {
    val now by rememberUpdatedState(set)
    val line = MaterialTheme.colorScheme.outlineVariant
    Canvas(
        modifier.width(32.dp).testTag("brightness")
            .semantics {
                contentDescription = "Brightness"
                progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
                setProgress { now(it.coerceIn(0f, 1f)); true }
            }
            .touches { p -> 12.dp.toPx().let { r -> now((1 - (p.y - r) / (size.height - 2 * r)).coerceIn(0f, 1f)) } },
    ) {
        val r = 12.dp.toPx()
        val wide = 18.dp.toPx()
        val from = Offset((size.width - wide) / 2, 0f)
        val area = Size(wide, size.height)
        drawRoundRect(Brush.verticalGradient(listOf(full, Color.Black), r, size.height - r), from, area, CornerRadius(wide / 2))
        drawRoundRect(line, from, area, CornerRadius(wide / 2), Stroke(1.dp.toPx()))
        knob(Offset(center.x, r + (1 - value) * (size.height - 2 * r)), lerp(Color.Black, full, value))
    }
}
