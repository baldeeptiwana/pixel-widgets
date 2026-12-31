package com.baldeep.pixelwidgets

import android.app.Application
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.swipe
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.AnnotatedString
import androidx.core.view.children
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h917dp-night-420dpi")
class TabsTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    @get:Rule(order = 0)
    val host = object : ExternalResource() {
        override fun before() { shadowOf(ctx.packageManager).addActivityIfNotPresent(ComponentName(ctx, ComponentActivity::class.java)) }
    }

    @get:Rule(order = 1)
    val ui = createComposeRule()

    @After
    fun back() {
        AppColors.choose(ctx, Mode.PHONE)
        Weather.sample = null
    }

    private val sky = Style.clock.withSky().copy(layout = ClockLayout.BIG, font = WidgetFont.FREDOKA, weight = 1, corner = 40, fahrenheit = false, tempPlace = Place.BOTTOM_LEFT, tempSize = 40, words = true, difference = true)
    private val olive = Style.fit.copy(scheme = Scheme.CUSTOM, customColor = 0xFF1B1A10.toInt(), miles = false, stats = listOf(Stat.DISTANCE, Stat.SLEEP, Stat.RESTING))
    private val off = Trouble("Background access is off, so numbers wait until you open the app", Fix.ASK_HEALTH)

    private fun apps(n: Int) = FolderTest().install(n)

    private fun screen(): List<Placed> {
        Weather.sample = { Reading(0, if (it.name == "Patiala") 8.0 else 14.0, 9.0) }
        val folder = Style.folder.copy(apps = apps(8))
        fun one(kind: Kind, id: Int, name: String, s: Style, w: Float, h: Float, t: Trouble? = null) = Placed(kind, id, name, Placed.about(kind, s), s, w, h, t)
        return listOf(
            one(Kind.CLOCK, 1, "Big clock", sky, 374f, 203f), one(Kind.FIT, 2, "Fitbit today", olive, 374f, 203f, off),
            one(Kind.FOLDER, 3, "Daily apps", folder, 80f, 260f), one(Kind.FOLDER, 4, "Work apps", folder, 180f, 200f),
        )
    }

    private var last = 40

    private fun widget(kind: Kind, style: Style): Int {
        val m = AppWidgetManager.getInstance(ctx)
        val id = ++last
        shadowOf(m).addBoundWidget(id, AppWidgetProviderInfo().apply { provider = ComponentName(ctx, Widgets.provider(kind)) })
        Styles.save(ctx, kind, id, style)
        return id
    }

    private fun shoot(name: String) = ui.onRoot().captureRoboImage("build/pictures/$name.png")

    /** Moves the clock on until [done], however slow the machine is. */
    private fun framesUntil(what: String, done: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
        while (!done()) {
            assertTrue("Waited too long: $what", System.nanoTime() < end)
            ui.mainClock.advanceTimeByFrame()
            shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS)
            Thread.sleep(2)
        }
    }

    /** What stands in the open dialog. */
    private fun inDialog(): List<SemanticsNode> {
        fun roots(v: View): List<RootForTest> = listOfNotNull(v as? RootForTest) + ((v as? ViewGroup)?.children?.flatMap { roots(it) }?.toList() ?: emptyList())
        return roots(ShadowDialog.getLatestDialog()?.window?.decorView ?: return emptyList()).flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true) }
    }

    /**
     * Types a new name into the real dialog. A text field in any dialog keeps Compose's test rule waiting for ever under
     * Robolectric, so the clock is moved by hand and the dialog's own actions are called.
     */
    private fun rename(name: String) {
        fun field() = inDialog().singleOrNull { SemanticsActions.SetText in it.config }
        fun save() = inDialog().singleOrNull { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Save" } }
        ui.mainClock.autoAdvance = false
        ui.onNodeWithText("Rename").performClick()
        framesUntil("the dialog opens") { field() != null && save() != null }
        field()!!.config[SemanticsActions.SetText].action!!(AnnotatedString(name))
        framesUntil("the name is in the field") { field()?.config?.getOrNull(SemanticsProperties.EditableText)?.text == name }
        assertTrue(SemanticsProperties.Disabled !in save()!!.config)
        save()!!.config[SemanticsActions.OnClick].action!!()
        framesUntil("the dialog closes") { !ShadowDialog.getLatestDialog().isShowing }
        ui.mainClock.autoAdvance = true
        ui.waitForIdle()
    }

    private fun see(v: Shown) {
        ui.onNodeWithContentDescription("Change the view").performScrollTo().performClick()
        ui.waitForIdle()
        ui.onNodeWithText(v.label).performClick()
        ui.waitForIdle()
    }

    private val speed = speedExtra(SpeedStyle(on = true), null, {}, {})
    private val cursor = cursorExtra(CursorStyle(on = true), true, true, {}, {})

    @Test
    fun onHomeScreen() {
        val all = screen()
        ui.setContent { AppTheme { AppScreen(Page.HOME, {}, trouble = true, update = true) { HomeTab(all, FitData.sample) } } }
        Shown.entries.forEach { v ->
            see(v)
            assertEquals(v, Shown.of(ctx))
            shoot("tab-home-${v.name.lowercase()}")
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h1300dp-notnight-420dpi")
    fun byDay() {
        val all = screen()
        ui.setContent { AppTheme { AppScreen(Page.HOME, {}, trouble = true) { HomeTab(all, FitData.sample) } } }
        shoot("tab-home-day")
    }

    @Test
    @Config(qualifiers = "w411dp-h1500dp-night-420dpi")
    fun settings() {
        var now by mutableStateOf(HealthState(Health.permissions, FitData.sample))
        ui.setContent { AppTheme { AppScreen(Page.SETTINGS, {}) { SettingsTab(now, update = { UpdateCard(UpdateState.Newest, "1.25", true, {}, {}, {}) }) } } }
        shoot("tab-settings")
        now = HealthState(Health.permissions - androidx.health.connect.client.permission.HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND, FitData.sample)
        ui.onNodeWithText("Background access is off").assertExists()
        now = HealthState(emptySet(), null)
        ui.onNodeWithText("Allow access").assertExists()
        ui.onNodeWithText("Background access is off").assertDoesNotExist()
        // The choice changes the app at once
        ui.onNodeWithText("Light").performClick()
        ui.waitForIdle()
        assertEquals(Mode.LIGHT, AppColors.mode(ctx))
        shoot("tab-settings-light")
    }

    @Test
    fun theHoldMenu() {
        val p = screen()[3]
        ui.setContent { AppTheme { Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) { Box { HoldActions(p, 1, null, {}, {}, {}, {}, {}) } } } }
        shoot("hold-menu")
    }

    @Test
    fun holdingAWidgetRenamesIt() {
        val id = widget(Kind.CLOCK, Style.clock)
        var visit by mutableStateOf(0)
        ui.setContent { AppTheme { AppScreen(Page.HOME, {}) { androidx.compose.runtime.key(visit) { HomeTab(Placed.all(ctx), null, onChange = { visit++ }) } } } }
        ui.onNodeWithContentDescription("Big clock").assertExists()
        see(Shown.LIST)
        ui.onNodeWithText("Big clock").performTouchInput { longClick() }
        rename("  Family clock ")
        assertEquals("Family clock", Names.of(ctx, Kind.CLOCK, id))
        ui.onNodeWithText("Family clock").assertExists()
        Names.set(ctx, id, " ")
        assertEquals("Big clock", Names.of(ctx, Kind.CLOCK, id))
    }

    @Test
    fun aLookGoesToTheOtherFolderAlone() {
        val one = widget(Kind.FOLDER, Style.folder.copy(apps = listOf("a/.B"), iconColors = IconColors.ORIGINAL))
        val two = widget(Kind.FOLDER, Style.folder.copy(apps = listOf("c/.D")))
        val clock = widget(Kind.CLOCK, Style.clock)
        assertEquals("Smart folder 2", Names.of(ctx, Kind.FOLDER, two))
        ui.setContent { AppTheme { AppScreen(Page.HOME, {}) { HomeTab(Placed.all(ctx), null) } } }
        see(Shown.LIST)
        ui.onAllNodesWithContentDescription("More for Smart folder 1").onFirst().performClick()
        ui.onNodeWithText("Copy its look to your other folder").performClick()
        ui.onNodeWithText("Copy").performClick()
        ui.waitForIdle()
        val now = Styles.load(ctx, Kind.FOLDER, two)
        assertEquals(IconColors.ORIGINAL, now.iconColors)
        assertEquals(listOf("c/.D"), now.apps)
        assertEquals(Style.clock, Styles.load(ctx, Kind.CLOCK, clock))
        assertEquals(listOf("a/.B"), Styles.load(ctx, Kind.FOLDER, one).apps)
    }

    @Test
    fun aTapOnTheListOpensTheSettingsAndFixIsHanded() {
        val fixes = mutableListOf<Fix>()
        val all = screen()
        ui.setContent { AppTheme { AppScreen(Page.HOME, {}) { HomeTab(all, null, onFix = { _, f -> fixes += f }) } } }
        ui.onNodeWithText("Fix").performScrollTo().performClick()
        assertEquals(listOf(Fix.ASK_HEALTH), fixes)
        see(Shown.LIST)
        ui.onNodeWithText("Big clock").performClick()
        assertEquals(1, shadowOf(ctx).nextStartedActivity.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0))
        // On the picture beside the words
        ui.onNodeWithText("Work apps").performTouchInput { click(androidx.compose.ui.geometry.Offset(100f, 90f)) }
        val next = shadowOf(ctx).nextStartedActivity
        assertEquals(4, next.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0))
    }

    @Test
    fun whatAWidgetOpens() {
        assertEquals(Page.SETTINGS, MainActivity.pageOf(Intent(Intent.ACTION_VIEW_PERMISSION_USAGE)))
        assertEquals(Page.SETTINGS, MainActivity.pageOf(shadowOf(Tap.intent(ctx, Tap.SETTINGS)).savedIntent))
        assertNull(MainActivity.pageOf(Intent(Intent.ACTION_MAIN)))
    }

    @Test
    fun narrowOnesShareARow() {
        val (clock, fit, slim, work) = screen()
        assertEquals(listOf(listOf(clock), listOf(fit), listOf(slim, work)), inRows(listOf(clock, fit, slim, work)))
        assertEquals(listOf(listOf(slim, work), listOf(slim)), inRows(listOf(slim, work, slim)))
        assertEquals(listOf(listOf(slim), listOf(clock), listOf(work)), inRows(listOf(slim, clock, work)))
    }

    @Test
    fun allWidgetsLeadsToTheirPages() {
        apps(8)
        ui.setContent { AppTheme { AppScreen(Page.ALL, {}, trouble = true, update = true) { AllTab(null, listOf(speed, cursor)) } } }
        shoot("tab-all")
        ui.onNodeWithText("Add", substring = true).assertDoesNotExist()
        Kind.entries.forEach {
            ui.onNodeWithText(it.title).performScrollTo().performClick()
            val next = shadowOf(ctx).nextStartedActivity
            assertEquals(it.name, next.getStringExtra("kind"))
            assertEquals(0, next.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1))
        }
    }

    @Test
    fun aNewWidgetIsAddedFromItsPage() {
        var added = 0
        ui.setContent { AppTheme { Scene { Editor(Kind.CLOCK, sky, null, 360f, 92f, false, 0, {}, { added++ }) } } }
        shoot("editor-new")
        ui.onNodeWithText("Done").assertDoesNotExist()
        ui.onNodeWithText("Add to Home screen").performClick()
        assertEquals(1, added)
    }

    @Test
    fun aTapChoosesAWidgetOnTheScene() {
        val all = screen()
        ui.setContent { AppTheme { AppScreen(Page.HOME, {}) { HomeTab(all, FitData.sample) } } }
        ui.onNodeWithText("Edit").assertDoesNotExist()
        ui.onNodeWithContentDescription("Fitbit today").performClick()
        ui.waitForIdle()
        shoot("tab-home-chosen")
        assertNull(shadowOf(ctx).nextStartedActivity)
        ui.onNodeWithText("Edit").performClick()
        assertEquals(2, shadowOf(ctx).nextStartedActivity.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0))
        ui.onNodeWithContentDescription("Copy the look of Fitbit today").assertDoesNotExist()
        ui.onNodeWithContentDescription("More for Fitbit today").performClick()
        ui.onNodeWithText("Restore saved settings").assertExists()
    }

    @Test
    @Config(qualifiers = "w411dp-h917dp-notnight-420dpi")
    fun allByDay() {
        ui.setContent { AppTheme { AppScreen(Page.ALL, {}) { AllTab(FitData.sample, listOf(speed, cursor)) } } }
        shoot("tab-all-day")
    }

    @Test
    fun aMissingAppIsNamed() {
        val (a) = apps(1)
        assertNull(Placed.trouble(ctx, Kind.FOLDER, Style.folder.copy(apps = listOf(a))))
        assertEquals(Trouble("1 of its apps isn't on this phone", Fix.EDIT), Placed.trouble(ctx, Kind.FOLDER, Style.folder.copy(apps = listOf(a, "gone/.App"))))
        assertEquals(Fix.ASK_HEALTH, Placed.trouble(ctx, Kind.FIT, Style.fit)!!.fix)
        assertNull(Placed.trouble(ctx, Kind.CLOCK, Style.clock))
    }

    // --- The backup

    private fun clear() = listOf("styles", "looks", "setups", "names", "app").forEach { ctx.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit() }

    @Test
    fun aBackupBringsWidgetsOfTheSamePhoneBack() {
        val folder = Style.folder.copy(apps = listOf("a/.B", "c/.D"), iconShape = IconShape.CIRCLE)
        val id = widget(Kind.FOLDER, folder)
        Names.set(ctx, id, "Work \"apps\"")
        Looks.save(ctx, "Mine", olive)
        Setups.save(ctx, Kind.FIT, "Olive", olive)
        Styles.save(ctx, Kind.CLOCK, 0, sky)
        AppColors.choose(ctx, Mode.DARK)
        val text = Backup.make(ctx).toJson()
        val saved = Backup.read(text)!!
        assertEquals(Backup.make(ctx, saved.time), saved.copy(setups = saved.setups.map { (k, s) -> k to s.copy(id = "FIT:own:Olive") }))

        Styles.save(ctx, Kind.FOLDER, id, Style.folder)
        Names.set(ctx, id, "")
        Looks.delete(ctx, "Mine")
        AppColors.choose(ctx, Mode.LIGHT)
        assertEquals(0, saved.restore(ctx))
        assertEquals(folder, Styles.load(ctx, Kind.FOLDER, id))
        assertEquals("Work \"apps\"", Names.of(ctx, Kind.FOLDER, id))
        assertEquals(listOf("Mine"), Looks.all(ctx).map { it.first })
        assertEquals(Mode.DARK, AppColors.mode(ctx))
        assertEquals(sky, Styles.load(ctx, Kind.CLOCK, 0))
        assertTrue(Setups.all(ctx, Kind.FIT).any { it.name == "Olive" && it.style == olive })
    }

    @Test
    fun onANewPhoneWidgetsWaitAndTakeTheirSettings() {
        val folder = Style.folder.copy(apps = listOf("a/.B"))
        val id = widget(Kind.FOLDER, folder)
        Names.set(ctx, id, "Work apps")
        val text = Backup.make(ctx).toJson()
        clear()
        // The same number, but on another installation: it is another widget
        Styles.save(ctx, Kind.FOLDER, id, Style.folder)
        assertEquals(1, Backup.read(text)!!.restore(ctx))
        assertEquals(Style.folder, Styles.load(ctx, Kind.FOLDER, id))
        val (key, kept) = Waiting.all(ctx).single()
        assertEquals("Work apps", kept.name)
        // A widget of another kind is left alone
        val clock = widget(Kind.CLOCK, Style.clock)
        PinnedReceiver().onReceive(ctx, Intent().setData(Uri.fromParts("waiting", key, null)).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, clock))
        assertEquals(1, Waiting.all(ctx).size)
        val added = widget(Kind.FOLDER, Style.folder)
        PinnedReceiver().onReceive(ctx, Intent().setData(Uri.fromParts("waiting", key, null)).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, added))
        assertEquals(folder, Styles.load(ctx, Kind.FOLDER, added))
        assertEquals("Work apps", Names.of(ctx, Kind.FOLDER, added))
        assertTrue(Waiting.all(ctx).isEmpty())
    }

    @Test
    fun aBackupHoldsNoHealthNumbersAndOtherFilesAreRefused() {
        ctx.getSharedPreferences("health", Context.MODE_PRIVATE).edit().putString("data", FitData.sample.copy(steps = 987654).toJson()).commit()
        widget(Kind.FIT, Style.fit)
        assertTrue("987654" !in Backup.make(ctx).toJson())
        assertNull(Backup.read("hello"))
        assertNull(Backup.read("{}"))
        assertNull(Backup.read("[1]"))
        assertNull(Backup.read("""{"app":"pixel-widgets"}"""))
    }

    @Test
    fun theWaitingList() {
        val kept = listOf("x" to Kept(Kind.FOLDER, 7, "Work apps", Style.folder.copy(apps = listOf("a/.B"))), "y" to Kept(Kind.CLOCK, 8, "", sky))
        val all = screen()
        val added = mutableListOf<String>()
        ui.setContent { AppTheme { AppScreen(Page.HOME, {}) { HomeTab(all, FitData.sample, kept, onAddKept = { k, _ -> added += k }) } } }
        shoot("tab-home-waiting")
        ui.onAllNodesWithText("Add").assertCountEquals(2)
        ui.onAllNodesWithText("Add").onLast().performClick()
        assertEquals(listOf("y"), added)
    }

    @Test
    fun savedLooks() {
        Looks.save(ctx, "Olive", Style.clock.copy(scheme = Scheme.CUSTOM, customColor = 0xFF353004.toInt(), cardOpacity = 100, font = WidgetFont.FREDOKA))
        widget(Kind.CLOCK, Style.clock)
        ui.setContent { AppTheme { Scene(calm = true) { LooksPage({}, {}) } } }
        shoot("saved-looks")
        rename("Moss")
        assertEquals(listOf("Moss"), Looks.all(ctx).map { it.first })
    }

    @Test
    fun aPadCanBeDraggedToAnotherEdgeAndMoreAdded() {
        var s by mutableStateOf(CursorStyle(on = true))
        ui.setContent { AppTheme { Scene(calm = true) { CursorScreen(s, true, {}, {}, {}, {}) { s = it } } } }
        ui.onNodeWithContentDescription("Where the pads are").performScrollTo().performTouchInput { swipe(centerLeft, Offset(right - 2f, height * .2f), 300) }
        ui.runOnIdle { assertEquals(PadEdge.RIGHT to 20, s.pads.single().let { it.edge to it.place }) }
        ui.onNodeWithText("Flashlight").performScrollTo().performClick()
        ui.runOnIdle { assertEquals(PadAct.LIGHT, s.pads.single().act) }
        ui.onNodeWithText("Add another pad").performScrollTo().performClick()
        ui.runOnIdle { assertEquals(listOf(PadAct.LIGHT, PadAct.SCREENSHOT), s.pads.map { it.act }) }
        repeat(2) {
            if (it == 1) ui.onNodeWithText("Change").performScrollTo().performClick()
            ui.onNodeWithText("Remove this pad").performScrollTo().performClick()
        }
        ui.runOnIdle { assertTrue(s.pads.isEmpty()) }
        ui.onNodeWithText("Add a pad").assertExists()
    }
}
