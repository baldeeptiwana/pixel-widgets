package com.baldeep.pixelwidgets

import android.content.Intent
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import java.util.Date

/** How the way from the Fitbit to the widget stands. [granted] is null while Health Connect has not answered. */
data class HealthState(
    val granted: Set<String>?, val data: FitData?, val sharing: Sharing = Sharing.ON, val others: List<String> = emptyList(),
    val failure: String? = null, val gaps: List<Pair<String, Boolean>> = emptyList(),
)

@Composable
fun SettingsTab(
    health: HealthState, usage: Boolean = false, update: @Composable () -> Unit = {}, updating: Boolean = false,
    onConnect: () -> Unit = {}, onAsk: () -> Unit = {}, onUsage: () -> Unit = {}, onInfo: () -> Unit = {},
    onSave: () -> Unit = {}, onLoad: () -> Unit = {}, onLooks: () -> Unit = {},
) = Tab(Page.SETTINGS) {
    val ctx = LocalContext.current
    if (updating) update()
    Frosted {
        val mode = AppColors.mode(ctx)
        Segments(Mode.entries, { it.label }, mode, Modifier.padding(8.dp)) { AppColors.choose(ctx, it) }
    }
    Head("Access")
    HealthCards(health, onConnect, onAsk)
    val music = Music.allowed(ctx)
    Lines {
        HealthRows(health, onConnect, onAsk)
        SettingRow(R.drawable.ic_used, "Most used apps first", if (usage) "On, when you add apps to a folder with the plus" else "Off, for your folders. Needs Usage access, which stays on this phone.", onUsage)
        SettingRow(R.drawable.ic_music, "Music control", if (music) "On, to see and control what plays. No notification is read." else "Off. It needs Notification access, which Android asks for before an app may control your music.", { Music.openAccess(ctx) })
        if (!usage || !music) SettingRow(R.drawable.ic_settings, "If Android says it's restricted", "Open App info, tap the three dots at the top, then Allow restricted settings.", onInfo)
    }
    if (health.data?.isEmpty == false && health.failure == null && !health.granted.isNullOrEmpty()) Text(
        "Is Google Health ahead of the widget? It shares about every 15 minutes. To make it share now, pull down on its Today tab, then tap the widget.",
        Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodySmall,
    )
    Head("Your settings")
    Lines {
        SettingRow(R.drawable.ic_save, "Back up to a file", "Every widget with its name and settings, a folder's apps too. No health numbers.", onSave)
        SettingRow(R.drawable.ic_load, "Restore from a file", "After a new phone or a reinstall", onLoad)
        SettingRow(R.drawable.ic_looks, "Saved looks", "Use, rename or delete them", onLooks)
    }
    Head("About")
    if (!updating) Frosted { Column(Modifier.padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)) { update() } }
    Text(
        "Your health numbers stay on this phone. The app goes online only for the clock's weather and city search, from Open-Meteo.com, where it sends only the city, and to look for its own updates on GitHub.com. It reads steps, distance, floors, " +
            "calories, heart rate, its variability, breathing rate and sleep only to show them on the widget. The song that plays stays on this phone too.",
        Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun Head(text: String) = Text(text, Modifier.padding(start = 8.dp, top = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)

@Composable
fun SettingRow(icon: Int, title: String, text: String, onTap: () -> Unit, warn: Boolean = false) = Row(
    Modifier.fillMaxWidth().lineAbove().clickable(onClick = onTap).heightIn(min = 68.dp).padding(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Box(Modifier.size(44.dp).background(wash(), CircleShape), contentAlignment = Alignment.Center) { Icon(painterResource(icon), null, Modifier.size(22.dp)) }
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (warn) Icon(painterResource(R.drawable.ic_warn), "Needs attention", tint = MaterialTheme.colorScheme.error)
    else Go()
}

private const val BACKGROUND = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND

/** What needs the person. */
@Composable
private fun HealthCards(h: HealthState, onConnect: () -> Unit, onAsk: () -> Unit) {
    val granted = h.granted ?: return
    if (granted.isEmpty() || (Health.permissions - granted - BACKGROUND).isNotEmpty()) HealthCard(granted, onConnect, onAsk)
    if (granted.isEmpty()) return
    if (h.data == null || h.data.isEmpty) NoNumbersCard(h.sharing, h.data != null, h.others, h.failure, onConnect)
    else if (h.gaps.isNotEmpty()) GapsCard(h.gaps)
}

/** How things stand. */
@Composable
private fun HealthRows(h: HealthState, onConnect: () -> Unit, onAsk: () -> Unit) {
    val ctx = LocalContext.current
    val granted = h.granted
    if (granted == null) return SettingRow(R.drawable.ic_heart, "Health Connect", "It hasn't answered yet. Tap to open it.", onConnect)
    if (granted.isEmpty()) return
    val steps = h.data?.steps
    SettingRow(
        R.drawable.ic_heart, "Health Connect",
        when {
            h.failure != null -> "The last try to read your numbers failed. It said: ${h.failure}"
            h.data == null || h.data.isEmpty -> "This app may read your numbers"
            steps == null -> "Connected. No steps yet today."
            else -> "Connected. %,d steps today.".format(steps) + (h.data.asOf?.let { " Newest reading: " + DateFormat.getTimeFormat(ctx).format(Date(it)) + "." } ?: "")
        },
        onConnect, warn = h.failure != null,
    )
    if (BACKGROUND !in granted) SettingRow(R.drawable.ic_undo, "Background access is off", "Numbers wait until you open the app. Tap to allow it.", onAsk, warn = true)
}

/** Every look that was saved by name. */
@Composable
fun LooksPage(onBack: () -> Unit, say: (String) -> Unit) {
    val ctx = LocalContext.current
    var looks by remember { mutableStateOf(Looks.all(ctx)) }
    var naming by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
    var using by remember { mutableStateOf<Triple<String, Style, Kind>?>(null) }
    val kinds = remember { Kind.entries.filter { Widgets.ids(ctx, it).isNotEmpty() } }
    SubScreen("Saved looks", onBack) {
        if (looks.isEmpty()) Text("None yet. Edit a widget, open Ready-made looks, and tap Save this look.", Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodyLarge)
        looks.forEach { (name, style) ->
            Panel {
                Text(name, style = MaterialTheme.typography.titleMedium)
                SceneWidget(Kind.CLOCK, Style.clock.withLook(style), null, 330f, 96f, 96f)
                if (kinds.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    kinds.forEach { k -> FilledTonalButton(onClick = { using = Triple(name, style, k) }) { Text("Use on ${k.all}") } }
                }
                Row {
                    TextButton(onClick = { naming = name }) { Text("Rename") }
                    TextButton(onClick = { deleting = name }) { Text("Delete") }
                }
            }
        }
    }
    naming?.let { old ->
        NameDialog("Rename this look", old, null, 20, taken = looks.map { it.first } - old, close = { naming = null }) {
            Looks.rename(ctx, old, it)
            looks = Looks.all(ctx)
            naming = null
        }
    }
    deleting?.let { name ->
        Sure("Delete $name?", "Widgets that use it keep how they look.", "Delete", { deleting = null }) { Looks.delete(ctx, name); looks = Looks.all(ctx) }
    }
    using?.let { (name, style, kind) ->
        Sure("Use $name on all your ${kind.all}?", "What each one shows stays. How they looked before is kept under Saved.", "Use on all", { using = null }) {
            Looks.useOnAll(ctx, kind, style)
            say("$name is on your ${kind.all}")
        }
    }
}

@Composable
fun HealthCard(granted: Set<String>, onConnect: () -> Unit, onAsk: () -> Unit) {
    val missing = Health.permissions - granted
    Frosted {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when {
                granted.isEmpty() -> {
                    Text("Connect your Fitbit", style = MaterialTheme.typography.titleMedium)
                    Text("1. In Google Health, open the settings and turn on Health Connect sync.\n2. Then allow this app to read it.", style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = onAsk) { Text("Allow access") }
                }
                missing.isNotEmpty() -> {
                    Text("Some access is off", style = MaterialTheme.typography.titleMedium)
                    Text("Heart rate variability and breathing rate are new. Allow them only if you want them on the widget. Background access keeps the numbers fresh while this app is closed.", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onAsk) { Text("Allow the rest") }
                        FilledTonalButton(onClick = onConnect) { Text("Open Health Connect") }
                    }
                }
            }
        }
    }
}

/** Says which link of the chain from the Fitbit to the widget is broken. */
@Composable
fun NoNumbersCard(sharing: Sharing, answered: Boolean, others: List<String>, failure: String?, onConnect: () -> Unit) {
    val ctx = LocalContext.current
    val how = "1. In Google Health, open Connections, then Partner apps.\n" +
        "2. Tap \"Sync your favorite health apps\", then Set up.\n" +
        "3. Allow every kind of data, and background access.\n" +
        "4. Pull down on the Today tab, then come back here."
    val (title, words) = when {
        sharing == Sharing.NO_APP -> "Google Health isn't on this phone" to "The Fitbit numbers come from that app. Install it and sign in."
        sharing == Sharing.OFF -> "Google Health isn't sharing your numbers" to how
        failure != null && !answered -> "Health Connect didn't answer" to "It said: $failure"
        !answered -> return
        else -> "Nothing from Google Health yet today" to
            "It is allowed to write to Health Connect, but nothing has arrived. Pull down on its Today tab, wait a minute, then come back here."
    }
    Frosted(warn = true) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(words, style = MaterialTheme.typography.bodyMedium)
            if (answered) Text(
                if (others.isEmpty()) "Health Connect has no steps from any app this week."
                else "This week, Health Connect has steps only from: ${others.joinToString()}.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ctx.packageManager.getLaunchIntentForPackage(Health.GOOGLE_HEALTH)?.let { open ->
                    Button(onClick = { ctx.startActivity(open) }) { Text("Open Google Health") }
                }
                FilledTonalButton(onClick = onConnect) { Text("Health Connect") }
            }
        }
    }
}

/** Names the numbers that did not come, and tells a switch that is off from a number that is only late. */
@Composable
fun GapsCard(gaps: List<Pair<String, Boolean>>) {
    val ctx = LocalContext.current
    val (late, off) = gaps.partition { it.second }
    Frosted {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Some numbers are missing", style = MaterialTheme.typography.titleMedium)
            if (off.isNotEmpty()) Text(
                "Google Health isn't allowed to share: ${off.joinToString { it.first }}.\nIn Health Connect, open App permissions, then Google Health, and allow it to write them.",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (late.isNotEmpty()) Text(
                "Allowed, but not sent yet today: ${late.joinToString { it.first }}.\nPull down on the Today tab in Google Health, then come back here.",
                style = MaterialTheme.typography.bodyMedium,
            )
            FilledTonalButton(onClick = { ctx.startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)) }) { Text("Open Health Connect") }
        }
    }
}

