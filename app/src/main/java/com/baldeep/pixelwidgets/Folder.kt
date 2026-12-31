package com.baldeep.pixelwidgets

import android.app.Activity
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Where a folder's icons go, in dp. */
data class FolderPlan(val columns: Int, val gap: Float, val top: Float, val bottom: Float, val rowHeight: Float, val names: Boolean) {
    companion object {
        const val SIDE = 6f
        const val NAME = 18f

        fun of(s: Style, count: Int, w: Float, h: Float): FolderPlan {
            val cell = s.iconSize + if (s.appNames) 14f else 12f
            val columns = max(1, ((w - 2 * SIDE) / cell).toInt())
            // One column is too narrow for names
            val names = s.appNames && columns > 1
            val row = s.iconSize + if (names) NAME else 0f
            val rows = max(1, ceil(count / columns.toFloat()).toInt())
            val best = 14f
            val edge = 10f
            // Room for one row only: each swipe brings the next, with nothing cut
            if (h < 2 * row + best) return max(4f, (h - row) / 2).let { FolderPlan(columns, 2 * it, it, it, row, names) }
            val all = rows * row + (rows - 1) * best
            if (all <= h - 2 * edge) return ((h - all) / 2).let { FolderPlan(columns, best, it, it, row, names) }
            // The last row in sight should be cut, best through its icon, to show that there is more
            val gap = (12..80).map { it / 2f }.minBy { g ->
                val cut = (h - edge) % (row + g) / s.iconSize
                (if (cut in 0.35f..0.75f) 0f else if (cut in 0.35f..(row - 5f) / s.iconSize) 50f else 100f) + abs(g - best)
            }
            return FolderPlan(columns, gap, edge, edge, row, names)
        }
    }
}

/** Sizes to add a folder in. An app can't resize a widget, so each size is a widget of its own to Android. */
enum class FolderSize(val columns: Int, val rows: Int, val w: Float, val h: Float, val provider: Class<out FolderProvider>) {
    SLIM2(1, 2, 80f, 203f, FolderSlim2Provider::class.java),
    SLIM3(1, 3, 80f, 310f, FolderSlim3Provider::class.java),
    SLIM(1, 4, 80f, 414f, FolderProvider::class.java),
    SQUARE(2, 2, 180f, 203f, FolderSquareProvider::class.java),
    TALL(2, 3, 180f, 310f, FolderTallProvider::class.java),
    BIG(3, 3, 277f, 310f, FolderBigProvider::class.java),
    ROW(4, 1, 374f, 96f, FolderRowProvider::class.java),
    WIDE(4, 2, 374f, 203f, FolderWideProvider::class.java);

    val label get() = cells(columns, rows)
}

fun cells(columns: Int, rows: Int) = "$columns by $rows"

/** Sizes to add a clock in. */
enum class ClockSize(val columns: Int, val rows: Int, val w: Float, val h: Float, val provider: Class<out ClockProvider>) {
    SHORT(2, 1, 180f, 96f, Clock2x1Provider::class.java),
    STRIP3(3, 1, 277f, 96f, Clock3x1Provider::class.java),
    STRIP(4, 1, 374f, 96f, ClockProvider::class.java),
    SQUARE(2, 2, 180f, 203f, Clock2x2Provider::class.java),
    WIDE3(3, 2, 277f, 203f, Clock3x2Provider::class.java),
    WIDE(4, 2, 374f, 203f, Clock4x2Provider::class.java),
    BIG3(3, 3, 277f, 310f, Clock3x3Provider::class.java),
    BIG(4, 3, 374f, 310f, Clock4x3Provider::class.java);

    val label get() = cells(columns, rows)
}

object FolderViews {
    /** [sample]: with no app chosen yet, show the first ones on the phone. */
    fun build(ctx: Context, id: Int, s: Style, w: Float, h: Float, sample: Boolean = false): RemoteViews {
        val root = RemoteViews(ctx.packageName, R.layout.folder_root)
        val pal = palette(ctx, s)
        root.setInt(android.R.id.background, "setBackgroundColor", pal.card)
        root.setViewOutlinePreferredRadius(android.R.id.background, min(s.corner.toFloat(), min(w, h) / 2), TypedValue.COMPLEX_UNIT_DIP)

        var apps = s.apps.mapNotNull { FolderApps.find(ctx, it) }
        if (apps.isEmpty() && sample) apps = FolderApps.all(ctx).take(12)
        root.setViewVisibility(R.id.grid, if (apps.isEmpty()) View.GONE else View.VISIBLE)
        root.setViewVisibility(R.id.empty, if (apps.isEmpty()) View.VISIBLE else View.GONE)
        val density = ctx.resources.displayMetrics.density
        if (apps.isEmpty()) {
            val side = min(56f, min(w, h) * 0.6f)
            root.setInt(R.id.empty, "setColorFilter", pal.ink)
            root.setViewLayoutWidth(R.id.empty, side, TypedValue.COMPLEX_UNIT_DIP)
            root.setViewLayoutHeight(R.id.empty, side, TypedValue.COMPLEX_UNIT_DIP)
            val edit = Intent(ctx, FolderPanelActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            root.setOnClickPendingIntent(R.id.empty, PendingIntent.getActivity(ctx, id, edit, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            return root
        }

        val plan = FolderPlan.of(s, apps.size + if (s.plus) 1 else 0, w, h)
        fun px(dp: Float) = (dp * density).toInt()
        root.setInt(R.id.grid, "setNumColumns", plan.columns)
        root.setInt(R.id.grid, "setVerticalSpacing", px(plan.gap))
        root.setViewPadding(R.id.grid, px(FolderPlan.SIDE), px(plan.top), px(FolderPlan.SIDE), px(plan.bottom))

        // Android drops a widget whose pictures take too much, so many apps make for slightly softer icons
        val cell = if (plan.names) (w - 2 * FolderPlan.SIDE) / plan.columns else s.iconSize.toFloat()
        val bytes = (apps.size + 1) * cell * plan.rowHeight * density * density * 4
        val sharp = min(1f, sqrt(Ticker.room(ctx) * 0.6f / bytes))
        val pen = Pen(ctx, s)
        val items = RemoteViews.RemoteCollectionItems.Builder().setViewTypeCount(1).setHasStableIds(true)
        fun add(id: String, name: String, draw: (android.graphics.Canvas) -> Unit) {
            val picture = pen.bitmap(cell, plan.rowHeight, sharp)
            draw(pen.canvas(picture, sharp))
            val item = RemoteViews(ctx.packageName, R.layout.folder_item)
            item.setImageViewBitmap(R.id.app, picture)
            item.setViewLayoutHeight(R.id.app, plan.rowHeight, TypedValue.COMPLEX_UNIT_DIP)
            item.setContentDescription(R.id.app, name)
            item.setOnClickFillInIntent(R.id.app, Intent().putExtra(OpenActivity.APP, id))
            items.addItem(id.hashCode().toLong(), item)
        }
        apps.forEach { app -> add(app.id, app.name) { c ->
            val icon = FolderIcon.draw(ctx, s, app.id, px(s.iconSize.toFloat()))
            val x = (cell - s.iconSize) / 2
            c.drawBitmap(icon, null, android.graphics.RectF(x, 0f, x + s.iconSize, s.iconSize.toFloat()), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
            if (plan.names) {
                val size = 12f * s.scale / 100f
                val name = shorten(app.name) { pen.width(it, s.weight, size) <= cell - 4f }
                pen.text(c, name, (cell - pen.width(name, s.weight, size)) / 2, s.iconSize + 14f, size, pal.ink, s.weight)
            }
        } }
        if (s.plus) add(OpenActivity.PLUS, ctx.getString(R.string.folder_empty)) { plus(it, cell / 2, s.iconSize.toFloat(), pal.soft) }
        root.setRemoteAdapter(R.id.grid, items.build())
        // Each item adds its app to this, so it must be mutable. It names the one activity that it can start.
        val open = Intent(ctx, OpenActivity::class.java).setData(Uri.parse("folder:$id")).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        root.setPendingIntentTemplate(R.id.grid, PendingIntent.getActivity(ctx, id, open, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        return root
    }

    /** A plus in a dashed ring, in the middle of an icon's place. */
    private fun plus(c: android.graphics.Canvas, x: Float, size: Float, color: Int) {
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color; style = android.graphics.Paint.Style.STROKE; strokeWidth = 2f; strokeCap = android.graphics.Paint.Cap.ROUND
        }
        val arm = size * 0.16f
        c.drawLine(x - arm, size / 2, x + arm, size / 2, p)
        c.drawLine(x, size / 2 - arm, x, size / 2 + arm, p)
        val r = size * 0.42f
        val dash = (2 * Math.PI * r / 24).toFloat()
        c.drawCircle(x, size / 2, r, p.apply { pathEffect = android.graphics.DashPathEffect(floatArrayOf(dash, dash), 0f) })
    }

    fun shorten(name: String, fits: (String) -> Boolean): String {
        if (fits(name)) return name
        var n = name.length - 1
        while (n > 1 && !fits(name.take(n).trimEnd() + "…")) n--
        return name.take(n).trimEnd() + "…"
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("folders", Context.MODE_PRIVATE)

    /** All that a folder's picture depends on: when this stays, the regular refresh leaves the folder, and where it is scrolled to, alone. */
    fun state(ctx: Context, s: Style, w: Float, h: Float): String = listOf(
        s.toJson(), w, h, s.apps.map { FolderApps.stamp(ctx, it) }, FolderIcon.colors(ctx, s), palette(ctx, s).let { listOf(it.card, it.ink) },
        ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK,
    ).joinToString("|").hashCode().toString()

    fun isDrawn(ctx: Context, id: Int, state: String) = prefs(ctx).getString("w$id", null) == state
    fun drawn(ctx: Context, id: Int, state: String) = prefs(ctx).edit().putString("w$id", state).apply()
}

/** Opens the app whose icon was tapped, and is gone before it can be seen. */
class OpenActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getStringExtra(APP) == PLUS) {
            startActivity(
                Intent(this, FolderPanelActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).also { it.sourceBounds = intent.sourceBounds }
            )
            return finish()
        }
        val app = intent.getStringExtra(APP)?.let { ComponentName.unflattenFromString(it) }
        // Only what the phone's app list has
        if (app != null) try {
            startActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(app)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            )
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "This app isn't installed any more", Toast.LENGTH_LONG).show()
        } catch (e: SecurityException) {
            Toast.makeText(this, "Android doesn't let this app be opened from here", Toast.LENGTH_LONG).show()
        }
        finish()
    }

    companion object {
        const val APP = "app"
        /** In place of an app: the plus at the folder's end. */
        const val PLUS = "+"
    }
}
