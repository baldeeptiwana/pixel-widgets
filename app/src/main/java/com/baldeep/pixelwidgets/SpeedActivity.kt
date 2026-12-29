package com.baldeep.pixelwidgets

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LifecycleResumeEffect

/** The settings of the speed in the status bar. */
class SpeedActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppTheme {
                BarColors()
                Surface(Modifier.fillMaxSize()) {
                    val state = rememberSpeed()
                    LifecycleResumeEffect(Unit) {
                        SpeedService.watch(true)
                        onPauseOrDispose { SpeedService.watch(false) }
                    }
                    SpeedScreen(state.style, state.blocked, onBack = { toFirstScreen() }, onAllow = state.allow, clear = state.clear, onClear = state.offer, onLook = { toStatusBar(this) }, onChange = state.change)
                }
            }
        }
    }
}

class SpeedState(val style: SpeedStyle, val blocked: SpeedBlock?, /** Nothing stays behind in the status bar. */ val clear: Boolean, val allow: () -> Unit, val offer: () -> Unit, val change: (SpeedStyle) -> Unit)

/** The settings as they are saved, with Android's question about notifications before it is turned on. */
@Composable
fun rememberSpeed(): SpeedState {
    val ctx = LocalContext.current
    var style by remember { mutableStateOf(SpeedStyle.load(ctx)) }
    var blocked by remember { mutableStateOf<SpeedBlock?>(null) }
    var clear by remember { mutableStateOf(SpeedService.hidden(ctx)) }
    fun set(s: SpeedStyle) {
        style = s
        SpeedStyle.save(ctx, s)
        SpeedService.match(ctx)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { yes ->
        blocked = SpeedService.block(ctx)
        if (yes && blocked.let { it == null || it == SpeedBlock.SILENT }) set(style.copy(on = true))
    }
    // It may have been turned off in the notification, or allowed in Android's settings
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        style = SpeedStyle.load(ctx)
        clear = SpeedService.hidden(ctx)
        val now = SpeedService.block(ctx)
        // Before it is turned on, there is nothing to complain about
        if (now == null || style.on || blocked != null) blocked = now
        SpeedService.match(ctx)
    }
    val offer = {
        SpeedService.offer(ctx)
        ctx.startActivity(SpeedService.settings(ctx))
    }
    return SpeedState(style, blocked, clear, { ctx.startActivity(if (blocked == SpeedBlock.APP) notifications(ctx) else SpeedService.settings(ctx, SpeedService.CHANNEL)) }, offer) { s ->
        if (s.on && !style.on && SpeedService.block(ctx).let { it != null && it != SpeedBlock.SILENT }) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else set(s)
    }
}

private fun notifications(ctx: Context) = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)

/** Android's page about notifications, which leads to the one about the status bar. */
private fun toStatusBar(ctx: Context) = try {
    ctx.startActivity(Intent("android.settings.NOTIFICATION_SETTINGS"))
} catch (e: ActivityNotFoundException) {
    ctx.startActivity(Intent(Settings.ACTION_SETTINGS))
}

@Composable
fun SpeedScreen(s: SpeedStyle, blocked: SpeedBlock?, onBack: () -> Unit, onAllow: () -> Unit, clear: Boolean = false, onClear: () -> Unit = {}, onLook: () -> Unit = {}, onChange: (SpeedStyle) -> Unit) {
    var asking by remember { mutableStateOf(false) }
    if (asking) AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text("Turn off one switch") },
        text = { Text("Android opens next. Turn off only \"${SpeedService.KEEP_NAME}\", then come back. Leave the app's other notifications on, or the number goes away too.") },
        confirmButton = { TextButton(onClick = { asking = false; onClear() }) { Text("Open settings") } },
        dismissButton = { TextButton(onClick = { asking = false }) { Text("Cancel") } },
    )
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), "Back") }
            Text("Network speed", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Card(
                onClick = { onChange(s.copy(on = !s.on)) }, shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Show in the status bar", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Switch(s.on, { onChange(s.copy(on = it)) }, Modifier.semantics { contentDescription = "Show in the status bar" })
                }
            }
            if (blocked != null) Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(blocked.title, style = MaterialTheme.typography.titleMedium)
                    Text(blocked.words, style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = onAllow) { Text("Open settings") }
                }
            }
            else if (s.on) Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Look at the top of your screen", style = MaterialTheme.typography.titleMedium)
                    Text("While this page is open the number always shows, even at 0. If you don't see it, find Status bar in Android's notification settings, and make sure Notification icons isn't set to None.", style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = onLook) { Text("I don't see it") }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SpeedPreview(s, Modifier.clip(RoundedCornerShape(28.dp)))
                Text("An example, not your speed now.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Group("Speed to show") { Chips(SpeedShow.entries, { it.label }, { s.show == it }) { onChange(s.copy(show = it)) } }
                    if (s.show == SpeedShow.SMART) Text("Shows whichever is higher, with an arrow: down for download, up for upload.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Group("Font") {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(s.font == null, { onChange(s.copy(font = null)) }, { Text("Automatic", fontFamily = remember { FontFamily(PhoneFont.typeface()) }) })
                            WidgetFont.entries.forEach { f ->
                                FilterChip(s.font == f, { onChange(s.copy(font = f)) }, { Text(f.label, fontFamily = remember(f) { FontFamily(Font(f.fonts[1])) }) })
                            }
                        }
                    }
                    Text(
                        if (s.font == null) "The font that your phone's notifications use." else "For the icon only. Android writes the swipe-down view in the phone's own font.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Group("Units") { Chips(listOf(false, true), { if (it) "Mbps" else "MB/s" }, { s.bits == it }) { onChange(s.copy(bits = it)) } }
                    Group("When nothing is loading") { Chips(SpeedIdle.entries, { it.label }, { s.idle == it }) { onChange(s.copy(idle = it)) } }
                    if (s.idle == SpeedIdle.HIDE) {
                        Text(
                            if (clear) "The number and its notification go away, and come back when something loads."
                            else "The number goes away, but its line stays when you swipe down, and Android may leave an empty space at the top. One switch in Android's settings removes both.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!clear && s.on) FilledTonalButton(onClick = { asking = true }) { Text("Remove what is left") }
                    }
                    Group("Update every") { Chips(listOf(1, 2, 5), { "$it sec" }, { s.seconds == it }) { onChange(s.copy(seconds = it)) } }
                }
            }
            Text(
                "Pauses while the screen is off. A slower update uses less battery. Swipe down to see both speeds and today's data use, counted from when you turn this on. It only reads the phone's own counters and sends nothing.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Its place in All widgets. The switch turns it on, and a tap opens the options. */
@Composable
fun speedExtra(): Extra {
    val ctx = LocalContext.current
    val state = rememberSpeed()
    return speedExtra(state.style, state.blocked, { state.change(state.style.copy(on = it)) }) { ctx.startActivity(Intent(ctx, SpeedActivity::class.java)) }
}

fun speedExtra(s: SpeedStyle, blocked: SpeedBlock?, flip: (Boolean) -> Unit, open: () -> Unit) = Extra(
    "Network speed", blocked?.short ?: "Your internet speed, in the status bar", R.drawable.ic_speed, s.on, flip, open,
) {
    val ctx = LocalContext.current
    Row(
        Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFF14303A)).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("3:22", style = MaterialTheme.typography.titleSmall, color = Color.White, fontFamily = remember { FontFamily(PhoneFont.typeface()) })
        val sign = s.example(if (s.show == SpeedShow.UP) 840_000 else 1_200_000, false)
        Image(remember(sign, s.font) { SpeedIcon.draw(ctx, sign, s.font).asImageBitmap() }, null, Modifier.size(24.dp))
    }
}

private fun SpeedStyle.example(n: Long, up: Boolean) = (show == SpeedShow.SMART).let { smart -> SpeedSign(SpeedText.of(n, bits, smart), up.takeIf { smart }) }

/** The status bar as it would look: with something loading, and with nothing. */
@Composable
fun SpeedPreview(s: SpeedStyle, modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth().background(Color(0xFF14303A)).padding(horizontal = 20.dp, vertical = 6.dp)) {
    fun sign(n: Long, up: Boolean) = s.example(n, up)
    when (s.show) {
        SpeedShow.SMART -> {
            Example(sign(1_200_000, false), s.font, "while downloading")
            Example(sign(840_000, true), s.font, "while uploading")
        }
        SpeedShow.DOWN -> Example(sign(1_200_000, false), s.font, "while downloading")
        SpeedShow.UP -> Example(sign(840_000, true), s.font, "while uploading")
        SpeedShow.TOTAL -> Example(sign(1_284_000, false), s.font, "while loading")
    }
    Example(when (s.idle) { SpeedIdle.HIDE -> SpeedSign.NOTHING; SpeedIdle.ZERO -> sign(0, false); SpeedIdle.DOT -> SpeedSign.DOT }, s.font, "when nothing is loading")
}

@Composable
private fun Example(sign: SpeedSign, font: WidgetFont?, words: String) {
    val ctx = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("3:22", style = MaterialTheme.typography.titleSmall, color = Color.White, fontFamily = remember { FontFamily(PhoneFont.typeface()) })
        Image(remember(sign, font) { SpeedIcon.draw(ctx, sign, font).asImageBitmap() }, if (sign == SpeedSign.NOTHING) "Nothing" else if (sign == SpeedSign.DOT) "A small dot" else sign.text.toString(), Modifier.size(24.dp))
        Text(words, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFB4C8CD))
    }
}
