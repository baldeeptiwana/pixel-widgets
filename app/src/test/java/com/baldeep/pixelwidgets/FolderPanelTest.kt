package com.baldeep.pixelwidgets

import android.app.AppOpsManager
import android.app.Application
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The panel as it opens from the Home screen, with a finger on it. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h917dp-night-480dpi")
class FolderPanelTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private val id = 7

    private fun usage(mode: Int) = shadowOf(ctx.getSystemService(AppOpsManager::class.java)).setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName, mode)

    private fun bind(w: Int, h: Int) {
        val m = AppWidgetManager.getInstance(ctx)
        shadowOf(m).addBoundWidget(id, AppWidgetProviderInfo().apply { provider = ComponentName(ctx, FolderProvider::class.java) })
        m.updateAppWidgetOptions(id, Bundle().apply { putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, w); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, h) })
    }

    private fun open(apps: List<String>, w: Int = 145, h: Int = 202, look: (Style) -> Style = { it }): ActivityScenario<FolderPanelActivity> {
        usage(AppOpsManager.MODE_DEFAULT)
        bind(w, h)
        Styles.save(ctx, Kind.FOLDER, id, look(Style.folder.copy(apps = apps)))
        val s = ActivityScenario.launch<FolderPanelActivity>(Intent(ctx, FolderPanelActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        rule.waitUntil(5000) { rule.onAllNodes(hasAnyAncestor(hasTestTag("panel")) and hasText("Calendar")).fetchSemanticsNodes().isNotEmpty() }
        return s
    }

    private fun saved() = Styles.load(ctx, Kind.FOLDER, id).apps
    private fun inPanel(name: String) = rule.onNode(hasAnyAncestor(hasTestTag("panel")) and hasText(name))
    private fun inFolder(name: String) = rule.onNode(hasAnyAncestor(hasTestTag("folder")) and androidx.compose.ui.test.hasContentDescription("$name, in the folder"))
    private fun middle(n: SemanticsNodeInteraction): Offset = n.fetchSemanticsNode().boundsInRoot.center
    private fun done() { rule.onNodeWithText("Done").performClick(); rule.waitForIdle() }

    private fun drag(from: Offset, to: Offset, picture: String? = null) {
        rule.onRoot().performTouchInput { down(from) }
        rule.mainClock.advanceTimeBy(700)
        rule.waitForIdle()
        for (i in 1..10) rule.onRoot().performTouchInput { moveTo(from + (to - from) * (i / 10f), 30) }
        rule.waitForIdle()
        picture?.let { rule.onRoot().captureRoboImage("build/pictures/$it.png") }
        rule.onRoot().performTouchInput { up() }
        rule.waitForIdle()
    }

    @Test
    fun aTapAddsAndRemoves() {
        val apps = FolderTest().install(10)
        open(apps.take(2))
        inPanel("Calendar").performClick()
        inPanel("Mail").performClick()
        done()
        assertEquals(listOf(apps[1], apps[3]), saved())
    }

    @Test
    fun anAppIsDraggedToAPlaceInTheFolder() {
        val apps = FolderTest().install(10)
        open(apps.take(4))
        drag(middle(inPanel("Chat")), middle(inFolder("Maps")), "panel-drag")
        done()
        assertEquals(listOf(apps[0], apps[4], apps[1], apps[2], apps[3]), saved())
    }

    @Test
    fun anAppIsDraggedWithinTheFolderAndOut() {
        val apps = FolderTest().install(10)
        open(apps.take(4))
        drag(middle(inFolder("Mail")), middle(inFolder("Calendar")))
        drag(middle(inFolder("Maps")), middle(inPanel("Chat")))
        done()
        assertEquals(listOf(apps[2], apps[3], apps[0]), saved())
    }

    @Test
    fun lettingGoOutsideTheFolderChangesNothing() {
        val apps = FolderTest().install(10)
        open(apps.take(3))
        drag(middle(inPanel("Mail")), middle(inPanel("Files")))
        drag(middle(inPanel("Chat")), middle(inPanel("Files")))
        done()
        assertEquals(apps.take(3), saved())
    }

    @Test
    fun anEmptyFolderTakesTheFirstApp() {
        val apps = FolderTest().install(10)
        open(emptyList(), 67, 414)
        drag(middle(inPanel("Maps")), middle(rule.onNodeWithTag("folder")))
        done()
        assertEquals(listOf(apps[1]), saved())
    }

    /** Held at the lower edge of a full folder, it scrolls to its end. */
    @Test
    fun aFullFolderScrollsWhileAnAppIsHeld() {
        val apps = FolderTest().install(30)
        open(apps.take(20))
        val box = rule.onNodeWithTag("folder").fetchSemanticsNode().boundsInRoot
        drag(middle(inPanel("Calendar 23")), Offset(box.right - 60f, box.bottom - 20f))
        done()
        assertEquals(21, saved().size)
        assertTrue(saved().toString(), saved().indexOf(apps[23]) >= 18)
    }

    /** A quick swipe scrolls, and picks nothing up. */
    @Test
    fun aSwipeScrollsThePanel() {
        val apps = FolderTest().install(60)
        open(apps.take(3))
        val before = inPanel("Calendar").getUnclippedBoundsInRoot().top
        rule.onNodeWithTag("panel").performTouchInput { swipeUp(centerY, centerY - 120f, 100) }
        rule.waitForIdle()
        assertTrue(inPanel("Calendar").getUnclippedBoundsInRoot().top < before - 10.dp)
        done()
        assertEquals(apps.take(3), saved())
    }

    @Test
    fun closingAsksOnlyAfterAChange() {
        val apps = FolderTest().install(10)
        val s = open(apps.take(2))
        inPanel("Chat").performClick()
        s.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        rule.onNodeWithText("Discard").assertIsDisplayed().performClick()
        rule.waitForIdle()
        assertEquals(apps.take(2), saved())
    }

    @Test
    fun usageIsAskedForOnceAndSortsThePanel() {
        val apps = FolderTest().install(10)
        val s = open(apps.take(4))
        Thread.sleep(500) // the icons are drawn aside
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/pictures/panel-ask.png")
        rule.onNodeWithText("Turn on").performClick()
        s.onActivity { assertEquals(Settings.ACTION_USAGE_ACCESS_SETTINGS, shadowOf(it).nextStartedActivity.action) }
        rule.onNodeWithText("App info").assertIsDisplayed()
        rule.onNodeWithText("No thanks").performClick()
        rule.onNodeWithText("Turn on").assertDoesNotExist()

        assertTrue(!Usage.allowed(ctx))
        usage(AppOpsManager.MODE_ALLOWED)
        assertTrue(Usage.allowed(ctx))
        val all = FolderApps.all(ctx)
        val first = Usage.sort(all, mapOf("com.example.app5" to 9L, "com.example.app1" to 90L))
        assertEquals(listOf("Maps", "Wallet", "Calendar"), first.take(3).map { it.name })
        assertEquals(all.size, first.size)
    }

    /** Also from settings that an earlier version saved with the apps in them. */
    @Test
    fun restoringSettingsLeavesTheAppsAlone() {
        val first = Style.folder.copy(apps = listOf("a/.A"), scheme = Scheme.ROSE, iconSize = 60)
        fun old(name: String?, time: Long) = org.json.JSONObject().apply { name?.let { put("name", it) }; put("time", time); put("style", first.toJson()) }.toString()
        ctx.getSharedPreferences("setups", Context.MODE_PRIVATE).edit().putString("FOLDER:own:Mine", old("Mine", 1)).putString("FOLDER:auto:2", old(null, 2)).commit()
        assertEquals(listOf(emptyList<String>(), emptyList()), Setups.all(ctx, Kind.FOLDER).map { it.style.apps })

        val apps = FolderTest().install(6)
        bind(145, 202)
        val second = Style.folder.copy(apps = apps.take(4))
        Styles.save(ctx, Kind.FOLDER, id, second)
        ActivityScenario.launch<EditActivity>(Intent(ctx, EditActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        rule.onNodeWithText("Look").performClick()
        rule.onNodeWithText("Use on all folders").performScrollTo().performClick()
        rule.onNodeWithText("Use this look on all folders?").assertIsDisplayed()
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithText("Saved").performClick()
        rule.onRoot().captureRoboImage("build/pictures/editor-folder-restore.png")
        rule.onAllNodesWithText("Restore")[0].performScrollTo().performClick()
        rule.onAllNodesWithText("In use")[0].assertExists()
        done()
        assertEquals(first.copy(apps = second.apps), Styles.load(ctx, Kind.FOLDER, id))

        // What was replaced is kept, but a change of the apps alone is nothing to keep
        assertEquals(3, Setups.all(ctx, Kind.FOLDER).size)
        Setups.keep(ctx, Kind.FOLDER, second.copy(corner = 1), second.copy(corner = 1, apps = emptyList()))
        assertEquals(3, Setups.all(ctx, Kind.FOLDER).size)
    }

    @Test
    fun thePlusOpensThePanel() {
        val a = Robolectric.buildActivity(OpenActivity::class.java, Intent().putExtra(OpenActivity.APP, OpenActivity.PLUS).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)).create().get()
        val sent = shadowOf(ApplicationProvider.getApplicationContext<Application>()).nextStartedActivity
        assertEquals(FolderPanelActivity::class.java.name, sent.component?.className)
        assertEquals(id, sent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0))
        assertTrue(a.isFinishing)
    }

    @Test
    fun wide() {
        open(FolderTest().install(24).take(14), 374, 202) { it.copy(appNames = true, iconColors = IconColors.ORIGINAL) }
        rule.onNodeWithText("No thanks").performClick()
        rule.onRoot().captureRoboImage("build/pictures/panel-wide.png")
    }
}
