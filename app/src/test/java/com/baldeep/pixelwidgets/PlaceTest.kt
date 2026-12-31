package com.baldeep.pixelwidgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.GridView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** From a new widget's page to the Home screen. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h917dp-night-480dpi")
class PlaceTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private val manager get() = AppWidgetManager.getInstance(ctx)

    private fun page(kind: Kind) = ActivityScenario.launch<EditActivity>(Intent(ctx, EditActivity::class.java).putExtra("kind", kind.name))
    private fun adding() = org.json.JSONObject(ctx.getSharedPreferences("app", Context.MODE_PRIVATE).getString("adding", "{}")!!)

    /** The Home screen says that it placed the widget that was asked for last. */
    private fun placed(id: Int, provider: Class<*>, key: String = adding().getString("key")) {
        shadowOf(manager).addBoundWidget(id, AppWidgetProviderInfo().apply { this.provider = ComponentName(ctx, provider) })
        PinnedReceiver().onReceive(ctx, Intent().setData(Uri.fromParts("adding", key, null)).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        rule.waitForIdle()
    }

    @Test
    fun aNewFolderStartsEmpty() {
        val apps = FolderTest().install(4)
        // As an earlier version left it: the last folder's apps, for the next one
        ctx.getSharedPreferences("styles", Context.MODE_PRIVATE).edit().putString("new_FOLDER", Style.folder.copy(apps = apps, corner = 9).toJson()).commit()
        assertEquals(Style.folder.copy(corner = 9), Styles.load(ctx, Kind.FOLDER, 0))
        assertEquals(Style.folder.copy(corner = 9), Styles.load(ctx, Kind.FOLDER, 31))
        // The folders that are there keep theirs
        Styles.save(ctx, Kind.FOLDER, 32, Style.folder.copy(apps = apps))
        assertEquals(apps, Styles.load(ctx, Kind.FOLDER, 32).apps)
    }

    @Test
    fun aFolderIsAddedInItsSizeWithItsApps() {
        shadowOf(manager).setRequestPinAppWidgetSupported(true)
        val apps = FolderTest().install(4)
        val s = page(Kind.FOLDER)
        rule.onRoot().captureRoboImage("build/pictures/new-folder.png")
        rule.onNodeWithText("2 by 2").performScrollTo().performClick()
        rule.onNodeWithText("Choose apps").performScrollTo()
        rule.onRoot().captureRoboImage("build/pictures/new-folder-2x2.png")
        rule.onNodeWithText("Add to Home screen").performClick()
        rule.onNodeWithText("Choose its place").assertIsDisplayed()
        rule.onNode(isDialog()).captureRoboImage("build/pictures/new-folder-place.png")
        rule.onNodeWithText("Continue").performClick()
        rule.waitForIdle()
        val asked = Kept.fromJson(adding())!!
        assertEquals(FolderSize.SQUARE, asked.style.folderSize)
        assertEquals(FolderSize.SQUARE.provider, Widgets.provider(Kind.FOLDER, asked.style))

        // The apps come with it, and the next folder is empty again
        val key = Placing.add(ctx, Kind.FOLDER, asked.style.copy(apps = apps))!!
        placed(41, FolderSquareProvider::class.java, key)
        assertEquals(apps, Styles.load(ctx, Kind.FOLDER, 41).apps)
        assertEquals(emptyList<String>(), Styles.load(ctx, Kind.FOLDER, 0).apps)
        assertEquals(Kind.FOLDER, Widgets.kindOf(ctx, 41))
        assertTrue(41 in Widgets.ids(ctx, Kind.FOLDER))
        s.close()
    }

    /** Every kind goes the same way. The page stays until the widget is on the Home screen. */
    @Test
    fun thePageStaysUntilTheWidgetIsPlaced() {
        shadowOf(manager).setRequestPinAppWidgetSupported(true)
        for ((i, kind) in Kind.entries.withIndex()) {
            Placing.placed.value = null
            val s = page(kind)
            rule.onNodeWithText("Add to Home screen").performClick()
            rule.onNodeWithText("Continue").performClick()
            rule.waitForIdle()
            val kept = Kept.fromJson(adding())
            if (kept != null) {
                assertEquals(kind, kept.kind)
                s.onActivity { assertFalse("$kind", it.isFinishing) }
                placed(50 + i, Widgets.provider(kind, kept.style))
            }
            assertTrue("$kind", s.state == Lifecycle.State.DESTROYED || run { var f = false; s.onActivity { f = it.isFinishing }; f })
            s.close()
        }
    }

    @Test
    fun theHintCanBeTurnedOff() {
        shadowOf(manager).setRequestPinAppWidgetSupported(true)
        page(Kind.CLOCK)
        rule.onNodeWithText("Add to Home screen").performClick()
        rule.onNodeWithText("Don't show this again").performClick()
        rule.onNodeWithText("Continue").performClick()
        rule.waitForIdle()
        assertFalse(Placing.tells(ctx))
    }

    @Test
    fun aClockIsAddedInItsSize() {
        shadowOf(manager).setRequestPinAppWidgetSupported(true)
        page(Kind.CLOCK).use {
            rule.onNodeWithText("4 by 2").performScrollTo().performClick()
            rule.onNodeWithText("Add to Home screen").performClick()
            rule.onNodeWithText("Continue").performClick()
            rule.waitForIdle()
            val asked = Kept.fromJson(adding())!!
            assertEquals(Clock4x2Provider::class.java, Widgets.provider(Kind.CLOCK, asked.style))
            placed(42, Clock4x2Provider::class.java)
        }
        assertEquals(Kind.CLOCK, Widgets.kindOf(ctx, 42))
        assertTrue(42 in Widgets.ids(ctx, Kind.CLOCK))
    }

    @Test
    fun everySizeIsAWidgetOfItsOwn() {
        val all = FolderSize.entries.map { it.label to it.provider } + ClockSize.entries.map { it.label to it.provider }
        assertEquals(all.size, all.map { it.second }.distinct().size)
        val pm = ctx.packageManager
        val dir = ctx.resources
        all.forEach { (label, provider) ->
            val info = pm.getReceiverInfo(ComponentName(ctx, provider), android.content.pm.PackageManager.GET_META_DATA)
            val x = dir.getXml(info.metaData.getInt("android.appwidget.provider"))
            while (x.next() != org.xmlpull.v1.XmlPullParser.START_TAG) Unit
            val ns = "http://schemas.android.com/apk/res/android"
            assertEquals(label, "${x.getAttributeValue(ns, "targetCellWidth")} by ${x.getAttributeValue(ns, "targetCellHeight")}")
        }
    }
}
