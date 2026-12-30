package com.baldeep.pixelwidgets

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    /** The tab that a widget asked for. Set back to null once it is open. */
    private var wanted by mutableStateOf<Page?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) wanted = pageOf(intent)
        setContent { AppTheme { BarColors(); Main(wanted) { wanted = null } } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pageOf(intent)?.let { wanted = it }
    }

    companion object {
        /** An extra: the name of the [Page] to open. */
        const val TAB = "tab"

        /** Health Connect asks this app how it uses health numbers, which the settings tell. */
        fun pageOf(intent: Intent): Page? =
            if (intent.action == Intent.ACTION_VIEW_PERMISSION_USAGE) Page.SETTINGS else Page.entries.firstOrNull { it.name == intent.getStringExtra(TAB) }
    }
}

fun openEditor(ctx: Context, kind: Kind, id: Int, saved: Boolean = false) {
    ctx.startActivity(
        Intent(ctx, EditActivity::class.java)
            .putExtra("kind", kind.name)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(EditActivity.SAVED, saved)
    )
}

fun sayHowToAdd(ctx: Context) = Toast.makeText(ctx, "Touch and hold the Home screen, then tap Widgets", Toast.LENGTH_LONG).show()

@Composable
private fun Main(wanted: Page?, onOpened: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val bar = remember { SnackbarHostState() }
    var granted by remember { mutableStateOf<Set<String>?>(null) }
    var visit by remember { mutableIntStateOf(0) }
    var page by rememberSaveable { mutableStateOf(Page.ALL) }
    var looks by rememberSaveable { mutableStateOf(false) }
    var backup by remember { mutableStateOf<Backup?>(null) }
    /** The widget from a backup that is about to be placed. */
    var returning by rememberSaveable { mutableStateOf<String?>(null) }
    fun bringBack(key: String) { if (!Waiting.add(ctx, key)) sayHowToAdd(ctx) }
    var askedAt by remember { mutableLongStateOf(0L) }
    fun say(text: String) { scope.launch { bar.currentSnackbarData?.dismiss(); bar.showSnackbar(text) } }

    LaunchedEffect(wanted) { if (wanted != null) { page = wanted; looks = false; onOpened() } }
    BackHandler(page != Page.ALL || looks) { if (looks) looks = false else page = Page.ALL }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        visit++
        MusicService.check(ctx)
        Updates.check(ctx, asked = false)
        // Also starts the clock again after Android has stopped the app
        if (Kind.entries.any { Widgets.ids(ctx, it).isNotEmpty() }) Widgets.schedule(ctx)
        scope.launch {
            granted = Health.granted(ctx) ?: granted
            Widgets.refresh(ctx)
            visit++
        }
    }
    fun openHealth() = ctx.startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS))
    val ask = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { now ->
        // After a second "no", Health Connect answers at once without asking, so its own settings are the way
        if (SystemClock.elapsedRealtime() - askedAt < 700 && !now.containsAll(Health.permissions)) openHealth()
        scope.launch {
            granted = Health.granted(ctx) ?: granted
            Widgets.refresh(ctx)
            visit++
        }
    }
    fun askHealth() { askedAt = SystemClock.elapsedRealtime(); ask.launch(Health.permissions) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { to ->
        if (to != null) scope.launch { say(if (Backup.write(ctx, to)) "Backup saved" else "The backup couldn't be saved there") }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { from ->
        if (from != null) scope.launch { Backup.open(ctx, from).let { if (it == null) say("That file isn't a Pixel Widgets backup") else backup = it } }
    }

    val data = remember(visit) { Health.saved(ctx) }
    val update by Updates.state.collectAsStateWithLifecycle()
    val placed = remember(visit) { Placed.all(ctx) }
    val extras = extras()
    AppScreen(
        page, { page = it; looks = false }, bar, update = update !is UpdateState.Unknown && update !is UpdateState.Checking && update != UpdateState.Newest,
        trouble = placed.any { it.trouble != null },
    ) {
        when {
            page == Page.ALL -> AllTab(data?.takeIf { !it.isEmpty }, extras)
            page == Page.HOME -> HomeTab(
                placed, data, remember(visit) { Waiting.all(ctx) },
                onChange = { visit++ }, onAll = { page = Page.ALL },
                onFix = { one, fix ->
                    when (fix) {
                        Fix.ASK_HEALTH -> askHealth()
                        Fix.SETTINGS -> page = Page.SETTINGS
                        Fix.APP_INFO -> openAppInfo(ctx)
                        Fix.EDIT -> openEditor(ctx, one.kind, one.id)
                        Fix.MUSIC -> Music.openAccess(ctx)
                    }
                },
                onAddKept = { key, _ -> if (Placing.tells(ctx)) returning = key else bringBack(key) },
                say = ::say,
            )
            looks -> LooksPage({ looks = false }, ::say)
            else -> SettingsTab(
                HealthState(
                    granted, data, remember(visit) { Health.sharing(ctx) }, remember(visit) { Health.others(ctx) },
                    remember(visit) { Health.failure(ctx) }, remember(visit) { data?.let { Health.gaps(ctx, it) } ?: emptyList() },
                ),
                usage = remember(visit) { Usage.allowed(ctx) },
                update = {
                    UpdateCard(
                        update, remember { Updates.installed(ctx).second }, remember(visit) { Updates.mayInstall(ctx) },
                        onCheck = { Updates.check(ctx, asked = true) },
                        onAllow = { ctx.startActivity(Updates.permission(ctx)) },
                        onUpdate = { Updates.install(ctx, it) },
                    )
                },
                updating = update is UpdateState.Ready || update is UpdateState.Loading || update is UpdateState.Installing,
                onConnect = ::openHealth, onAsk = ::askHealth,
                onUsage = { Usage.openAccess(ctx) }, onInfo = { openAppInfo(ctx) },
                onSave = { save.launch("pixel-widgets-${LocalDate.now()}.json") },
                onLoad = { load.launch(arrayOf("*/*")) },
                onLooks = { looks = true },
            )
        }
    }
    returning?.let { key -> PlaceDialog({ returning = null }, { Placing.tellNoMore(ctx) }) { returning = null; bringBack(key) } }
    backup?.let { b ->
        val day = DateUtils.formatDateTime(ctx, b.time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME)
        Sure(
            "Restore this backup?", "It is from $day. Widgets that are still on your Home screen go back to how they were then. " +
                "The others wait on the On Home screen tab, ready to add. Saved looks and settings of the same name are replaced.",
            "Restore", { backup = null },
        ) {
            val gone = b.restore(ctx)
            scope.launch { Widgets.refresh(ctx); visit++ }
            visit++
            if (gone > 0) page = Page.HOME
            say(if (gone == 0) "Everything is back" else if (gone == 1) "1 widget is ready to add" else "$gone widgets are ready to add")
        }
    }
}

/** What All widgets offers beside the widgets themselves. */
@Composable
private fun extras(): List<Extra> = listOf(speedExtra(), cursorExtra())
