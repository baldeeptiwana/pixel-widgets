package com.baldeep.pixelwidgets

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import java.util.Date

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AppTheme { Surface(Modifier.fillMaxSize()) { Home() } } }
    }
}

fun openEditor(ctx: Context, kind: Kind, id: Int) {
    ctx.startActivity(
        Intent(ctx, EditActivity::class.java)
            .putExtra("kind", kind.name)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
    )
}

fun addToHome(ctx: Context, kind: Kind) {
    val m = AppWidgetManager.getInstance(ctx)
    if (!m.isRequestPinAppWidgetSupported || !m.requestPinAppWidget(ComponentName(ctx, Widgets.provider(kind)), null, null)) {
        Toast.makeText(ctx, "Touch and hold the Home screen, then tap Widgets", Toast.LENGTH_LONG).show()
    }
}

@Composable
private fun Home() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var granted by remember { mutableStateOf<Set<String>?>(null) }
    var visit by remember { mutableIntStateOf(0) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        visit++
        Updates.check(ctx, asked = false)
        scope.launch {
            granted = Health.granted(ctx) ?: granted
            Widgets.refresh(ctx)
            visit++
        }
    }
    val ask = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        scope.launch {
            granted = Health.granted(ctx) ?: granted
            Widgets.refresh(ctx)
            visit++
        }
    }
    val placed = remember(visit) { Kind.entries.flatMap { k -> Widgets.ids(ctx, k).map { k to it } } }
    val data = remember(visit) { Health.saved(ctx) }
    val update by Updates.state.collectAsStateWithLifecycle()
    HomeContent(
        granted = granted,
        data = data,
        placed = placed,
        onConnect = {
            if (granted?.isNotEmpty() == true) {
                ctx.startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS))
            } else ask.launch(Health.permissions)
        },
        onAsk = { ask.launch(Health.permissions) },
        sharing = remember(visit) { Health.sharing(ctx) },
        others = remember(visit) { Health.others(ctx) },
        failure = remember(visit) { Health.failure(ctx) },
        gaps = remember(visit) { data?.let { Health.gaps(ctx, it) } ?: emptyList() },
        update = {
            UpdateCard(
                update, remember { Updates.installed(ctx).second }, remember(visit) { Updates.mayInstall(ctx) },
                onCheck = { Updates.check(ctx, asked = true) },
                onAllow = { ctx.startActivity(Updates.permission(ctx)) },
                onUpdate = { Updates.install(ctx, it) },
            )
        },
    )
}

@Composable
fun HomeContent(
    granted: Set<String>?,
    data: FitData?,
    placed: List<Pair<Kind, Int>>,
    onConnect: () -> Unit,
    onAsk: () -> Unit,
    sharing: Sharing = Sharing.ON,
    others: List<String> = emptyList(),
    failure: String? = null,
    gaps: List<Pair<String, Boolean>> = emptyList(),
    update: @Composable () -> Unit = {},
) {
    val ctx = LocalContext.current
    Column(
        Modifier.verticalScroll(rememberScrollState()).safeDrawingPadding().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Pixel Widgets", style = MaterialTheme.typography.headlineLarge)
        update()
        // What needs the person comes first, and what works stands at the end
        val connected = granted != null && granted.containsAll(Health.permissions) && failure == null
        if (!connected) HealthCard(granted, data, failure, onConnect, onAsk)
        if (!granted.isNullOrEmpty() && data != null && !data.isEmpty && gaps.isNotEmpty()) GapsCard(gaps)
        if (!granted.isNullOrEmpty() && (data == null || data.isEmpty)) NoNumbersCard(sharing, data != null, others, failure, onConnect)
        val real = data?.takeIf { !it.isEmpty }
        if (placed.isNotEmpty()) {
            Title("On your Home screen")
            placed.forEach { (kind, id) ->
                Card(
                    onClick = { openEditor(ctx, kind, id) },
                    shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(kind.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            FilledTonalButton(onClick = { openEditor(ctx, kind, id) }) { Text("Edit") }
                        }
                        val (w, h) = remember(id) { Widgets.size(ctx, id) }
                        WidgetPreview(kind, Styles.load(ctx, kind, id), data, w, h)
                    }
                }
            }
        }
        Title("Add a widget")
        Kind.entries.forEach { KindCard(it.title, it, real) }
        if (connected) {
            Title("Fitbit numbers")
            HealthCard(granted, data, failure, onConnect, onAsk)
        }
        Text(
            "Your health numbers stay on this phone. The app goes online only for the clock's weather and city search, from Open-Meteo.com, where it sends only the city, and to look for its own updates on GitHub.com. It reads steps, distance, floors, " +
                "calories, heart rate, its variability, breathing rate and sleep only to show them on the widget.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Title(text: String) = Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))

@Composable
private fun HealthCard(granted: Set<String>?, data: FitData?, failure: String?, onConnect: () -> Unit, onAsk: () -> Unit) {
    if (granted == null) return
    val ctx = LocalContext.current
    val missing = Health.permissions - granted
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (missing.isEmpty()) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.primaryContainer
        ),
    ) {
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
                else -> {
                    Text("Health Connect is on", style = MaterialTheme.typography.titleMedium)
                    val steps = data?.steps
                    Text(
                        if (data == null || data.isEmpty) "This app is allowed to read your numbers."
                        else if (steps == null) "No steps yet today."
                        else "%,d steps read today.".format(steps) + (data.asOf?.let { " Google Health's newest reading here is from " + DateFormat.getTimeFormat(ctx).format(Date(it)) + "." } ?: ""),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (failure != null) Text("The last try to read them failed. Health Connect said: $failure", style = MaterialTheme.typography.bodyMedium)
                    else if (data != null && !data.isEmpty) Text(
                        "Is Google Health ahead of the widget? It shares about every 15 minutes. To make it share now, pull down on its Today tab, then tap the widget.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Says which link of the chain from the Fitbit to the widget is broken. */
@Composable
private fun NoNumbersCard(sharing: Sharing, answered: Boolean, others: List<String>, failure: String?, onConnect: () -> Unit) {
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
    Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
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
private fun GapsCard(gaps: List<Pair<String, Boolean>>) {
    val ctx = LocalContext.current
    val (late, off) = gaps.partition { it.second }
    Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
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

@Composable
private fun KindCard(title: String, kind: Kind, data: FitData?) {
    val ctx = LocalContext.current
    Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            WidgetPreview(kind, Styles.load(ctx, kind, 0), data ?: FitData.sample, if (kind == Kind.FOLDER) 300f else 330f, if (kind == Kind.CLOCK) 96f else if (kind == Kind.FIT) 92f else 170f)
            if (kind == Kind.FIT && data == null) SampleNote()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { addToHome(ctx, kind) }) { Text("Add to Home screen") }
                FilledTonalButton(onClick = { openEditor(ctx, kind, 0) }) { Text("Customize") }
            }
        }
    }
}
