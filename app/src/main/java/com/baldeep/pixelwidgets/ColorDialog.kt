package com.baldeep.pixelwidgets

import android.content.Context
import android.graphics.Color as AColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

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

@Composable
fun ColorDialog(start: Int, close: () -> Unit, done: (Int) -> Unit) {
    val ctx = LocalContext.current
    var color by remember { mutableIntStateOf(start) }
    AlertDialog(
        onDismissRequest = close,
        confirmButton = { Button(onClick = { RecentColors.add(ctx, color); done(color) }) { Text("Use color") } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
        title = { Text("Pick a color") },
        text = { ColorPicker(start, Modifier.verticalScroll(rememberScrollState())) { color = it } },
    )
}

@Composable
fun ColorPicker(start: Int, modifier: Modifier = Modifier, onColor: (Int) -> Unit) {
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
        // Gray has no hue of its own, so the bar stays where it was
        if (hsv[1] > 0f) hue = hsv[0]
        sat = hsv[1]; light = hsv[2]; color = c
        onColor(c)
    }

    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), Arrangement.spacedBy(8.dp)) {
            listOf("Colors", "Custom").forEachIndexed { i, name -> FilterChip(tab == i, { tab = i; typing = null }, { Text(name) }) }
        }
        if (tab == 0) {
            ReadyColors.rows.forEach { Swatches(it, color, ::take) }
            Text("From your wallpaper", Modifier.padding(top = 10.dp, bottom = 2.dp), style = MaterialTheme.typography.labelLarge)
            Swatches(phone, color, ::take)
            if (recent.isNotEmpty()) {
                Text("Recent", Modifier.padding(top = 10.dp, bottom = 2.dp), style = MaterialTheme.typography.labelLarge)
                Swatches(recent, color, ::take)
            }
        } else {
            val pure = Color.hsv(hue.coerceIn(0f, 360f), 1f, 1f)
            Canvas(
                Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(20.dp)).testTag("area")
                    .semantics { contentDescription = "Color area. Drag to the right for a stronger color, up for a brighter one." }
                    .pointerInput(Unit) {
                        fun at(p: Offset) = move(s = (p.x / size.width).coerceIn(0f, 1f), l = 1 - (p.y / size.height).coerceIn(0f, 1f))
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            at(down.position)
                            drag(down.id) { it.consume(); at(it.position) }
                        }
                    },
            ) {
                drawRect(Brush.horizontalGradient(listOf(Color.White, pure)))
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                val r = 12.dp.toPx()
                val spot = Offset((sat * size.width).coerceIn(r, size.width - r), ((1 - light) * size.height).coerceIn(r, size.height - r))
                drawCircle(Color(color), r, spot)
                drawCircle(Color.Black.copy(alpha = 0.45f), r, spot, style = Stroke(5.dp.toPx()))
                drawCircle(Color.White, r, spot, style = Stroke(3.dp.toPx()))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Row(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(14.dp)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))) {
                Half("Before", start, Modifier.weight(1f).clickable(onClickLabel = "Go back to this color") { typing = null; take(start) })
                Half("After", color, Modifier.weight(1f))
            }
            if (tab == 1 && typing == null) TextButton(onClick = { typing = colorCode(color) }) { Text(colorCode(color)) }
        }
        if (tab == 1) {
            typing?.let { code ->
                OutlinedTextField(
                    code, { typing = it.take(7); parseColor(it)?.let { c -> take(c) } }, Modifier.fillMaxWidth().padding(top = 8.dp),
                    label = { Text("Color code") }, singleLine = true, isError = parseColor(code) == null,
                )
            }
            Bar("Hue", hue / 360f, List(7) { Color.hsv(it * 60f % 360f, 1f, 1f) }) { move(h = it * 360f) }
            Bar("Strength", sat, List(2) { Color.hsv(hue.coerceIn(0f, 360f), it.toFloat(), light) }) { move(s = it) }
            Bar("Brightness", light, List(2) { Color.hsv(hue.coerceIn(0f, 360f), sat, it.toFloat()) }) { move(l = it) }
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
                Modifier.weight(1f).aspectRatio(1f).selectable(one.color == chosen, role = Role.RadioButton) { take(one.color) }
                    .semantics { contentDescription = one.name }
                    .padding(2.5.dp).clip(CircleShape).background(Color(one.color)).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                Alignment.Center,
            ) {
                if (one.color == chosen) Text("✓", color = if (AColor.luminance(one.color) < 0.4f) Color.White else Color.Black, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun Half(label: String, color: Int, modifier: Modifier) {
    Box(modifier.fillMaxHeight().background(Color(color)), Alignment.Center) {
        val dark = AColor.luminance(color) < 0.4f
        Text(label, style = MaterialTheme.typography.labelMedium, color = if (dark) Color.White else Color.Black)
    }
}

/** A slider on the colors that it leads to. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Bar(label: String, value: Float, colors: List<Color>, set: (Float) -> Unit) {
    Text(label, Modifier.padding(top = 10.dp))
    Slider(
        value, set, Modifier.height(36.dp).semantics { contentDescription = label },
        thumb = {
            Box(Modifier.size(26.dp).clip(CircleShape).background(Color.White).padding(3.dp).clip(CircleShape).background(
                if (colors.size > 2) Color.hsv((value * 360f).coerceIn(0f, 360f), 1f, 1f) else androidx.compose.ui.graphics.lerp(colors[0], colors[1], value),
            ))
        },
        track = { Box(Modifier.fillMaxWidth().height(16.dp).clip(CircleShape).background(Brush.horizontalGradient(colors)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)) },
    )
}
