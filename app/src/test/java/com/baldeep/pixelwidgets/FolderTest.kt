package com.baldeep.pixelwidgets

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h917dp-480dpi")
class FolderTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()

    /** Puts [n] apps on the phone. By turns: with a one-color icon, without one, with an old icon that has a shape of its own. */
    fun install(n: Int): List<String> {
        val pm = shadowOf(ctx.packageManager)
        val drawings = listOf(R.drawable.ic_steps, R.drawable.ic_heart, R.drawable.ic_sleep, R.drawable.ic_distance, R.drawable.ic_active, R.drawable.ic_floors, R.drawable.ic_clock)
        val grounds = listOf(0xFFC5402F, 0xFF2E7D4F, 0xFFFFFFFF, 0xFF2563C9, 0xFF1F2937, 0xFFFFC107).map { it.toInt() }
        val names = listOf("Mail", "Maps", "Music", "Calendar", "Chat", "Wallet", "Video", "Shopping list", "Rides", "Files")
        return List(n) { i ->
            val c = ComponentName("com.example.app$i", "com.example.app$i.Main")
            val info = ActivityInfo().apply {
                packageName = c.packageName; name = c.className; exported = true; nonLocalizedLabel = names[i % names.size] + if (i < names.size) "" else " $i"
                applicationInfo = ApplicationInfo().apply { packageName = c.packageName; flags = ApplicationInfo.FLAG_INSTALLED }
            }
            pm.installPackage(PackageInfo().apply { packageName = c.packageName; applicationInfo = info.applicationInfo; activities = arrayOf(info); lastUpdateTime = 1 })
            pm.addResolveInfoForIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), ResolveInfo().apply { activityInfo = info; nonLocalizedLabel = info.nonLocalizedLabel })
            val ground = grounds[i % grounds.size]
            fun drawing(color: Int): Drawable = InsetDrawable(ctx.getDrawable(drawings[i % drawings.size])!!.mutate().apply { setTint(color) }, 0.3f)
            val front = drawing(if (Color.luminance(ground) > 0.5f) 0xFF2563C9.toInt() else Color.WHITE)
            pm.addActivityIcon(c, when (i % 3) {
                0 -> AdaptiveIconDrawable(ColorDrawable(ground), front, drawing(Color.BLACK))
                1 -> AdaptiveIconDrawable(ColorDrawable(ground), front)
                else -> old(ground, ctx.getDrawable(drawings[i % drawings.size])!!)
            })
            c.flattenToShortString()
        }
    }

    private fun old(ground: Int, d: Drawable): Drawable {
        val b = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawCircle(96f, 96f, 90f, android.graphics.Paint(1).apply { color = ground })
        d.setTint(if (Color.luminance(ground) > 0.5f) 0xFFC5402F.toInt() else Color.WHITE)
        d.setBounds(46, 46, 146, 146)
        d.draw(c)
        return BitmapDrawable(ctx.resources, b)
    }

    private fun all(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()

    private fun show(s: Style, w: Float, h: Float): FrameLayout {
        val d = ctx.resources.displayMetrics.density
        val box = android.appwidget.AppWidgetHostView(ctx)
        box.addView(FolderViews.build(ctx, 7, s, w, h).apply(ctx, box))
        box.measure(View.MeasureSpec.makeMeasureSpec((w * d).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((h * d).toInt(), View.MeasureSpec.EXACTLY))
        box.layout(0, 0, box.measuredWidth, box.measuredHeight)
        return box
    }

    @Test
    fun settingsSurviveSaving() {
        val s = Style.folder.copy(apps = listOf("b/.B", "a/.A"), iconColors = IconColors.CUSTOM, iconBack = 0xFF123456.toInt(), iconFront = FROM_WALLPAPER, iconShape = IconShape.CIRCLE, iconSize = 60, appNames = true, plus = false)
        assertEquals(s, Style.fromJson(s.toJson(), Style.folder))
        Setups.save(ctx, Kind.FOLDER, "Mine", s)
        assertEquals(listOf(s.copy(apps = emptyList())), Setups.all(ctx, Kind.FOLDER).map { it.style })
    }

    @Test
    fun aLookGoesToAllFoldersAndNothingElse() {
        val to = Style.folder.copy(apps = listOf("b/.B"), iconSize = 40)
        Styles.save(ctx, Kind.FOLDER, 0, to)
        val from = Style.folder.copy(apps = listOf("a/.A"), scheme = Scheme.ROSE, iconColors = IconColors.ORIGINAL, iconShape = IconShape.CIRCLE)
        val clock = Styles.load(ctx, Kind.CLOCK, 0)
        val fit = Styles.load(ctx, Kind.FIT, 0)
        Looks.useOnAll(ctx, Kind.FOLDER, from)
        assertEquals(to.copy(scheme = Scheme.ROSE, iconColors = IconColors.ORIGINAL, iconShape = IconShape.CIRCLE), Styles.load(ctx, Kind.FOLDER, 0))
        assertEquals(clock, Styles.load(ctx, Kind.CLOCK, 0))
        assertEquals(fit, Styles.load(ctx, Kind.FIT, 0))
    }

    @Test
    fun columnsFollowTheWidth() {
        fun columns(w: Float, names: Boolean = false) = FolderPlan.of(Style.folder.copy(appNames = names), 30, w, 200f).columns
        assertEquals(listOf(1, 2, 3, 4, 5), listOf(67.5f, 145f, 222.5f, 300f, 377.5f).map { columns(it) })
        assertEquals(listOf(1, 2, 3, 4, 5), listOf(67.5f, 145f, 222.5f, 300f, 377.5f).map { columns(it, true) })
        assertEquals(1, columns(40f))
        assertEquals(false, FolderPlan.of(Style.folder.copy(appNames = true), 30, 67f, 400f).names)
    }

    /** When there is more to scroll to, the last row in sight is cut, whatever the height. */
    @Test
    fun moreAppsShow() {
        for (h in 130..700 step 3) for (size in listOf(40, 50, 60)) for (names in listOf(false, true)) {
            val p = FolderPlan.of(Style.folder.copy(iconSize = size, appNames = names), 200, 300f, h.toFloat())
            if (h < 2 * p.rowHeight + 14) continue
            val cut = (h - p.top) % (p.rowHeight + p.gap) / size
            assertTrue("$h $size $names: $cut", cut in 0.3f..(p.rowHeight - 4) / size)
        }
    }

    @Test
    fun fewAppsAreCentered() {
        val p = FolderPlan.of(Style.folder, 4, 145f, 200f)
        assertEquals(p.top, p.bottom, 0f)
        assertEquals(200f, p.top + p.bottom + 2 * p.rowHeight + p.gap, 0.01f)
    }

    @Test
    fun orderChanges() {
        assertEquals(listOf("b", "a", "c"), moved(listOf("a", "b", "c"), 0, 1))
        assertEquals(listOf("c", "a", "b"), moved(listOf("a", "b", "c"), 2, 0))
        assertEquals(listOf("a"), moved(listOf("a"), 0, 1))
    }

    @Test
    fun theFolderScrollsAndSkipsAppsThatAreGone() {
        val apps = install(18)
        val v = show(Style.folder.copy(apps = listOf("com.gone/.Main") + apps), 67.5f, 414f)
        val grid = all(v).filterIsInstance<GridView>().single()
        assertEquals(1, grid.numColumns)
        assertEquals(19, grid.adapter.count) // with the plus
        assertTrue(grid.childCount in 6..8)
        assertTrue(grid.canScrollVertically(1))
        assertTrue(all(v).none { it is TextView })
        assertTrue(!all(show(Style.folder.copy(apps = apps.take(3)), 67.5f, 414f)).filterIsInstance<GridView>().single().canScrollVertically(1))
    }

    @Test
    fun aTapOpensTheApp() {
        val app = install(3)[1]
        val edit = Robolectric.buildActivity(OpenActivity::class.java, Intent().putExtra(OpenActivity.APP, app)).create().get()
        assertEquals(ComponentName.unflattenFromString(app), shadowOf(edit).nextStartedActivity.component)
        assertTrue(edit.isFinishing)
        assertTrue(Robolectric.buildActivity(OpenActivity::class.java, Intent()).create().get().isFinishing)
    }

    /** Tapping the picture in the grid itself, as on the Home screen. */
    @Test
    fun aTapOnAnIconCarriesItsApp() {
        val apps = install(3)
        val v = show(Style.folder.copy(apps = apps), 222f, 100f)
        val grid = all(v).filterIsInstance<GridView>().single()
        all(grid.getChildAt(2)).first { it.id == R.id.app }.performClick()
        val sent = shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>()).nextStartedActivity
        assertEquals(OpenActivity::class.java.name, sent.component?.className)
        assertEquals(apps[2], sent.getStringExtra(OpenActivity.APP))
    }

    /** Android drops a widget whose pictures take more than one and a half screens. */
    @Test
    fun manyAppsStayWithinAndroidsLimit() {
        val apps = install(150)
        for (s in listOf(Style.folder.copy(apps = apps), Style.folder.copy(apps = apps, appNames = true, iconSize = 64))) {
            val views = FolderViews.build(ctx, 7, s, 374f, 414f)
            val used = views.javaClass.getMethod("estimateMemoryUsage").invoke(views) as Number
            assertTrue("$used of ${Ticker.room(ctx)}", used.toLong() in 1..Ticker.room(ctx))
        }
    }

    @Test
    fun aRefreshLeavesAnUnchangedFolderAlone() {
        val s = Style.folder.copy(apps = install(2))
        val state = FolderViews.state(ctx, s, 67f, 400f)
        FolderViews.drawn(ctx, 7, state)
        assertTrue(FolderViews.isDrawn(ctx, 7, FolderViews.state(ctx, s, 67f, 400f)))
        assertTrue(!FolderViews.isDrawn(ctx, 7, FolderViews.state(ctx, s, 145f, 400f)))
        assertTrue(!FolderViews.isDrawn(ctx, 7, FolderViews.state(ctx, s.copy(apps = s.apps.reversed()), 67f, 400f)))
    }

    /** A drawing in one color, neither a full tile nor nothing, from each sort of icon. */
    @Test
    fun everyIconBecomesADrawing() {
        install(18).forEach { id ->
            val g = FolderIcon.glyph(ctx.packageManager.getActivityIcon(ComponentName.unflattenFromString(id)!!))
            val solid = (0 until g.width).sumOf { x -> (0 until g.height).count { y -> Color.alpha(g.getPixel(x, y)) > 128 } } / (g.width * g.height).toFloat()
            assertTrue("$id: $solid", solid in 0.02f..0.5f)
        }
    }

    @Test
    @Config(qualifiers = "+night")
    fun folders() {
        val s = Style.folder.copy(apps = install(18))
        captureRoboImage("build/pictures/folder-sizes.png") { AppTheme { Surface { Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(67.5f to 220f, 145f to 202f, 222f to 202f).forEach { (w, h) -> Column(Modifier.width(120.dp)) { WidgetPreview(Kind.FOLDER, s, null, w, h, 1) } }
            }
            WidgetPreview(Kind.FOLDER, s, null, 300f, 96f, 1)
            WidgetPreview(Kind.FOLDER, s.copy(apps = s.apps.take(5)), null, 222f, 202f, 1)
            WidgetPreview(Kind.FOLDER, s.copy(appNames = true), null, 300f, 202f, 1)
        } } } }
        captureRoboImage("build/pictures/folder-colors.png") { AppTheme { Surface { Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WidgetPreview(Kind.FOLDER, s.copy(iconColors = IconColors.WALLPAPER, scheme = Scheme.WALLPAPER), null, 300f, 140f, 1)
            WidgetPreview(Kind.FOLDER, s.copy(iconColors = IconColors.ORIGINAL, iconShape = IconShape.CIRCLE), null, 300f, 140f, 1)
            WidgetPreview(Kind.FOLDER, s.copy(iconColors = IconColors.CUSTOM, iconBack = 0xFFCFC88A.toInt(), iconFront = 0xFF353004.toInt(), iconShape = IconShape.SQUARE, cardOpacity = 0), null, 300f, 140f, 1)
            WidgetPreview(Kind.FOLDER, s.copy(cardOpacity = 40, iconSize = 60, appNames = true, font = WidgetFont.FREDOKA), null, 374f, 202f, 0)
        } } } }
    }

    @Test
    @Config(qualifiers = "+night")
    fun editor() {
        val s = Style.folder.copy(apps = install(10).take(8))
        listOf("apps", "look", "saved").forEachIndexed { i, n ->
            captureRoboImage("build/pictures/editor-folder-$n.png") { AppTheme { Surface { Editor(Kind.FOLDER, s, null, 67.5f, 414f, true, i, {}, {}) } } }
        }
        captureRoboImage("build/pictures/folder-home.png") { AppTheme { Surface { HomeContent(Health.permissions, FitData.sample, emptyList(), {}, {}) } } }
    }
}
