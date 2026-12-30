package com.baldeep.pixelwidgets

import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import android.media.MediaMetadata
import android.media.Rating
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.layout.requiredSize
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h1500dp-420dpi")
class MusicTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private val music = Style.music
    private fun preset(n: Int) = musicPresets[n].apply(music)

    @Test
    fun settingsSurviveSaving() {
        val s = music.copy(
            musicSize = MusicSize.STRIP, musicLayout = MusicLayout.LOOSE, coverShape = Form.CLOVER, playShape = Form.FLOWER, buttonShape = Form.NONE, thumbsUp = false, thumbsDown = true, songText = false,
            songProgress = false, musicColors = MusicColors.CUSTOM, musicMain = 1234, musicOther = -5, musicCard = -77, musicApp = Music.ANY,
        )
        assertEquals(s, Style.fromJson(s.toJson(), music))
    }

    /** Whatever the size and choices: all inside, none over another, and large enough to hit. */
    @Test
    fun buttonsAreApartAndInside() {
        val sizes = listOf(60f to 60f, 80f to 90f, 84f to 200f, 84f to 414f, 186f to 84f, 186f to 186f, 180f to 202f, 280f to 84f, 280f to 186f, 374f to 84f, 374f to 96f, 374f to 186f, 374f to 203f, 280f to 300f, 374f to 414f, 186f to 414f)
        for (l in MusicLayout.entries) for ((w, h) in sizes) for (up in listOf(false, true)) for (down in listOf(false, true)) for (words in listOf(false, true)) for (ring in listOf(false, true)) for (cover in Form.covers) {
            val s = music.copy(musicLayout = l, thumbsUp = up, thumbsDown = down, songText = words, songProgress = ring, coverShape = cover)
            val p = MusicPlan.of(s, w, h)
            val what = "$l $w x $h up $up down $down words $words ring $ring $cover"
            assertTrue(what, Act.PLAY in p.buttons)
            if (!up) assertFalse(what, Act.UP in p.buttons)
            if (!down) assertFalse(what, Act.DOWN in p.buttons)
            val all = p.buttons.toList()
            val room = RectF(-0.6f, -0.6f, w + 0.6f, h + 0.6f)
            (all.map { it.second } + listOfNotNull(p.cover, p.text, p.card, p.block, p.pill, p.moving)).forEach { assertTrue("$what: $it", room.contains(it) && it.width() > 0 && it.height() > 0) }
            all.forEach { (a, r) -> assertTrue("$what $a is small: $r", r.width() >= 25 && r.height() >= 25) }
            for (i in all.indices) for (j in 0 until i) assertFalse("$what: ${all[i]} on ${all[j]}", RectF(all[i].second).apply { inset(0.5f, 0.5f) }.intersect(all[j].second))
            p.text?.let { t -> all.forEach { (a, r) -> assertFalse("$what: words on $a", RectF(t).apply { inset(1f, 1f) }.intersect(r)) } }
        }
        // At the usual sizes no button is left out
        for ((n, one) in musicPresets.withIndex()) for ((up, down) in listOf(true to true, true to false, false to false)) {
            val s = one.apply(music).copy(thumbsUp = up, thumbsDown = down)
            val (w, h) = s.musicLayout.size
            assertEquals("$n $up $down", 3 + listOf(up, down).count { it }, MusicPlan.of(s, w, h).buttons.size)
        }
    }

    /** Baldeep's: in a square widget, the buttons alone still had a round cover behind them. */
    @Test
    fun noCoverMeansNoCover() {
        val sizes = listOf(80f to 80f, 84f to 260f, 186f to 84f, 186f to 186f, 180f to 202f, 374f to 84f, 374f to 186f, 374f to 414f)
        for ((w, h) in sizes) {
            assertNull("$w x $h", MusicPlan.of(preset(6), w, h).cover)
            for (l in MusicLayout.entries) assertNull("$l $w x $h", MusicPlan.of(music.copy(musicLayout = l, coverShape = Form.NONE), w, h).cover)
        }
        // Those saved with a cover before lose it, and a cover chosen since stays
        val old = org.json.JSONObject(preset(6).copy(coverShape = Form.CIRCLE).toJson()).apply { remove("musicForm") }.toString()
        assertEquals(Form.NONE, Style.fromJson(old, music).coverShape)
        val small = preset(6).copy(coverShape = Form.CIRCLE)
        assertEquals(small, Style.fromJson(small.toJson(), music))
    }

    /** In a square widget too, each look is one of its own. */
    @Test
    fun looksDifferInASquare() {
        assertEquals(musicPresets.size, musicPresets.map { it.apply(music) }.distinct().size)
        val plans = (0..6).map { n -> MusicPlan.of(preset(n), 186f, 186f).let { p -> listOf(p.cover, p.buttons, p.text, p.card, p.block, p.pill) } }
        assertEquals(plans.size, plans.distinct().size)
        // Nor do two placements come out the same, whatever the cover, or without one
        for (cover in Form.covers) for ((up, down) in listOf(true to true, true to false, false to true)) {
            val all = MusicLayout.entries.associateWith { l -> MusicPlan.of(music.copy(musicLayout = l, coverShape = cover, thumbsUp = up, thumbsDown = down), 186f, 186f).let { p -> listOf(p.cover, p.buttons, p.text, p.card, p.block) } }
            all.keys.forEach { a -> all.keys.forEach { b -> if (a < b) assertFalse("$cover $up $down: $a is $b", all[a] == all[b]) } }
        }
    }

    @Test
    fun aPickedColorCanBeRead() {
        for (c in listOf(0xFF000000, 0xFFFFFFFF, 0xFF808080, 0xFF0000FF, 0xFFFFFF00, 0xFF3A1010, 0xFFE91E63).map { it.toInt() }) {
            val s = music.withColor(c)
            val p = MusicPalette.of(ctx, s, MusicArt.sample)
            fun far(a: Int, b: Int, least: Double) = assertTrue("%08x: %08x on %08x".format(c, a, b), androidx.core.graphics.ColorUtils.calculateContrast(a or 0xFF000000.toInt(), b) >= least)
            assertEquals(c, p.main)
            far(p.onMain, p.main, 4.5); far(p.onOther, p.other, 4.5); far(p.text, p.card, 4.5); far(p.main, p.card, 2.0); far(p.main, p.other, 1.5)
        }
    }

    @Test
    fun thumbsAreToldApart() {
        listOf("thumbs_up_action", "com.google.THUMBS_UP", "like", "ACTION_FAVORITE").forEach { assertTrue(it, Music.isThumb(it, true)); assertFalse(it, Music.isThumb(it, false)) }
        listOf("thumbs_down_action", "dislike").forEach { assertFalse(it, Music.isThumb(it, true)); assertTrue(it, Music.isThumb(it, false)) }
        listOf("shuffle", "com.likewise.player.repeat").forEach { assertFalse(it, Music.isThumb(it, true) || Music.isThumb(it, false)) }
    }

    @Test
    fun theSongMovesOnByItself() {
        val s = Song("a", "T", "A", 100_000, 10_000, at = 1000, playing = true)
        assertEquals(15_000, s.now(6000))
        assertEquals(100_000, s.now(900_000))
        assertEquals(10_000, s.copy(playing = false).now(6000))
        assertNull(s.copy(length = 0).share(6000))
        assertEquals(s.still(), s.copy(position = 50_000, at = 9).still())
    }

    private fun player(pkg: String, title: String, playing: Boolean, art: Bitmap?, thumb: Rating? = null): MediaController {
        val c = MediaSession(ctx, pkg).controller
        shadowOf(c).apply {
            setPackageName(pkg)
            setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).putString(MediaMetadata.METADATA_KEY_ARTIST, "Someone").putLong(MediaMetadata.METADATA_KEY_DURATION, 200_000)
                .apply { art?.let { putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it) }; thumb?.let { putRating(MediaMetadata.METADATA_KEY_USER_RATING, it) } }.build())
            setPlaybackState(PlaybackState.Builder().setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, 50_000, 1f, 1).addCustomAction("thumbs_up_action", "Like", R.drawable.ic_heart).build())
        }
        return c
    }

    private fun allow() = shadowOf(ctx.getSystemService(NotificationManager::class.java)).setNotificationListenerAccessGranted(Music.listener(ctx), true)
    private fun solid(c: Int) = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(c) }

    @Test
    fun readsThePlayerAndKeepsTheLastSong() {
        val m = shadowOf(ctx.getSystemService(MediaSessionManager::class.java))
        val one = player(Music.YOUTUBE_MUSIC, "First", false, solid(Color.RED), Rating.newThumbRating(true))
        val two = player("com.example.radio", "Second", true, null)
        m.addController(one); m.addController(two)
        assertEquals(null, Music.shown(ctx, Music.YOUTUBE_MUSIC).first) // not allowed yet
        allow()
        val (song, cover) = Music.shown(ctx, Music.YOUTUBE_MUSIC)
        assertEquals("First", song!!.title)
        assertEquals(Thumb.UP, song.thumb)
        assertTrue(song.live && song.canUp && !song.canDown && !song.playing)
        assertEquals(Color.RED, cover!!.getPixel(5, 5))
        assertEquals("Second", Music.shown(ctx, Music.ANY).first!!.title)
        assertNull(Music.shown(ctx, Music.ANY).second)
        // A new song without its cover yet must not show the old one's
        shadowOf(one).setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Third").build())
        assertNull(Music.shown(ctx, Music.YOUTUBE_MUSIC).second)
        shadowOf(one).setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Third").putBitmap(MediaMetadata.METADATA_KEY_ART, solid(Color.BLUE)).build())
        assertEquals(Color.BLUE, Music.shown(ctx, Music.YOUTUBE_MUSIC).second!!.getPixel(5, 5))
        val kept = Music.saved(ctx, Music.YOUTUBE_MUSIC)!!
        assertEquals("Third", kept.title)
        assertFalse(kept.live)
    }

    private fun all(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()

    /** The places to tap lie where the buttons are drawn. */
    @Test
    fun tapsMeetTheButtons() {
        val d = ctx.resources.displayMetrics.density
        for (n in musicPresets.indices) {
            val s = preset(n).copy(thumbsDown = true)
            val (w, h) = s.musicLayout.size
            val box = FrameLayout(ctx)
            box.addView(MusicViews.build(ctx, s, w, h, Song.sample, MusicArt.sample, null, true).apply(ctx, box))
            box.measure(View.MeasureSpec.makeMeasureSpec((w * d).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((h * d).toInt(), View.MeasureSpec.EXACTLY))
            box.layout(0, 0, box.measuredWidth, box.measuredHeight)
            val r = MusicPlan.of(s, w, h).buttons[Act.NEXT]!!
            val v = all(box).first { it.id == R.id.tap_next }
            assertEquals(View.VISIBLE, v.visibility)
            assertTrue(v.hasOnClickListeners())
            assertEquals(r.left * d, v.left.toFloat(), 2f)
            assertEquals(r.top * d, v.top.toFloat(), 2f)
            assertEquals(r.width() * d, v.width.toFloat(), 2f)
            assertEquals("Pause", all(box).first { it.id == R.id.tap_play }.contentDescription)
        }
    }

    // --- Pictures

    @Composable
    private fun One(s: Style, w: Float, h: Float, song: Song? = Song.sample, cover: Bitmap? = MusicArt.sample, note: Pair<String, String>? = null) = AndroidView(
        factory = { c -> FrameLayout(c).also { it.addView(MusicViews.build(c, s, w, h, song, cover, note, true).apply(c, it)) } }, modifier = Modifier.requiredSize(w.dp, h.dp),
    )

    @OptIn(ExperimentalLayoutApi::class)
    private fun shoot(name: String, content: @Composable () -> Unit) = captureRoboImage("build/pictures/music-$name.png") {
        AppTheme { FlowRow(Modifier.background(androidx.compose.ui.graphics.Color(0xFF4A6152)).padding(10.dp), Arrangement.spacedBy(14.dp), Arrangement.spacedBy(16.dp)) { content() } }
    }

    @Test
    fun looks() = shoot("looks") { (0..6).forEach { n -> preset(n).let { s -> One(s, s.musicLayout.size.first, s.musicLayout.size.second) } } }

    @Test
    fun bothThumbs() = shoot("thumbs") {
        musicPresets.indices.forEach { n -> preset(n).copy(thumbsDown = true, musicColors = MusicColors.CUSTOM).let { s -> One(s, s.musicLayout.size.first, s.musicLayout.size.second, Song.sample.copy(thumb = Thumb.UP, playing = false)) } }
    }

    @Test
    fun shapes() = shoot("shapes") {
        One(preset(0).copy(coverShape = Form.CLOVER, playShape = Form.CLOVER, buttonShape = Form.CLOVER), 186f, 186f)
        One(preset(0).copy(coverShape = Form.CLOVER), 186f, 186f)
        One(preset(0).copy(coverShape = Form.FLOWER, playShape = Form.FLOWER, buttonShape = Form.FLOWER, thumbsUp = false), 186f, 186f)
        One(preset(2).copy(coverShape = Form.LEAF, playShape = Form.LEAF, buttonShape = Form.LEAF, songProgress = true), 186f, 186f)
        One(preset(1).copy(coverShape = Form.CIRCLE, songProgress = true), 186f, 186f)
        One(preset(1).copy(songProgress = true, buttonShape = Form.NONE, playShape = Form.NONE, thumbsDown = true), 186f, 186f)
        One(preset(0).copy(coverShape = Form.SQUARE, buttonShape = Form.NONE), 186f, 186f)
        One(preset(2).copy(musicColors = MusicColors.WALLPAPER, coverShape = Form.FLOWER, playShape = Form.CLOVER), 186f, 186f)
    }

    @Test
    fun sizes() = shoot("sizes") {
        One(preset(0), 84f, 84f); One(preset(3), 280f, 84f)
        One(preset(5), 186f, 84f); One(preset(1), 186f, 84f)
        One(preset(3), 186f, 186f); One(preset(5), 186f, 186f)
        One(preset(4), 280f, 186f); One(preset(6), 84f, 260f)
        One(preset(1), 374f, 186f); One(preset(6), 374f, 186f)
    }

    @Test
    fun oddSongs() = shoot("odd") {
        val punjabi = Song.sample.copy(title = "ਇੱਕ ਬਹੁਤ ਲੰਮਾ ਗੀਤ ਦਾ ਨਾਮ ਇੱਥੇ", artist = "ਕੋਈ ਗਾਇਕ", canUp = false)
        One(preset(3), 374f, 186f, punjabi)
        One(preset(5), 374f, 84f, Song.sample.copy(title = "A very long name of a song that never seems to end", length = 0))
        One(preset(3), 374f, 186f, Song.sample.copy(artist = ""), null)
        One(preset(0), 186f, 186f, null, null, "Allow access" to "Tap to set it up")
        One(preset(1), 186f, 186f, null, null, "Nothing yet" to "Tap to play a song")
        One(preset(5), 374f, 84f, null, null, "Allow access" to "Tap to set it up")
    }

    @Test
    fun colorsOfCovers() = shoot("colors") {
        fun two(a: Int, b: Int) = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(a); android.graphics.Canvas(this).drawCircle(100f, 100f, 60f, android.graphics.Paint().apply { color = b }) }
        listOf(0xFFFFFFFF to 0xFF111111, 0xFF000000 to 0xFFE53935, 0xFFFFEB3B to 0xFF1565C0, 0xFF00C853 to 0xFF00C853, 0xFFF3E2C0 to 0xFF2F8088, 0xFFFF00AA to 0xFF00FFFF).forEach { (a, b) -> One(preset(0), 170f, 170f, Song.sample, two(a.toInt(), b.toInt())) }
    }

    @Test
    fun editor() {
        listOf(preset(0) to 0, preset(3) to 1).forEach { (s, tab) ->
            captureRoboImage("build/pictures/editor-music-$tab.png") { AppTheme { Surface { Editor(Kind.MUSIC, s, null, 186f, 186f, true, tab, {}, {}) } } }
        }
        captureRoboImage("build/pictures/editor-music-look.png") {
            AppTheme { Surface { Column(Modifier.requiredSize(411.dp, 1100.dp).padding(16.dp), Arrangement.spacedBy(12.dp)) { MusicLookSections(preset(0).withColor(0xFF1DB6A8.toInt()), 186f to 186f) {} } } }
        }
    }

    @Test
    fun square() = shoot("square") {
        musicPresets.indices.forEach { One(preset(it), 186f, 186f) }
    }

    /** Baldeep's: a placement must not change the cover's shape. On the cover, a flower became a rounded square. */
    @Test
    fun theCoverKeepsItsShape() {
        for (l in MusicLayout.entries) for (f in Form.covers - Form.NONE) for ((w, h) in listOf(186f to 186f, 180f to 202f, 374f to 186f, 374f to 84f)) {
            val s = music.copy(musicLayout = l, coverShape = f, thumbsUp = false, songProgress = false)
            val out = MusicRenderer(ctx, s, Song.sample, MusicArt.sample, null, w, h).top()
            val r = MusicPlan.of(s, w, h).cover!!
            val k = out.width / w
            // Just inside the upper right corner of its box only a leaf's near-square corners and a filled one's could have paint
            val drawn = Color.alpha(out.getPixel(((r.right - r.width() * 0.035f) * k).toInt(), ((r.top + r.height() * 0.035f) * k).toInt()))
            val inShape = f.path(RectF(r), if (l == MusicLayout.OVER) s.corner.toFloat() else r.width() * 0.26f).let { path ->
                android.graphics.Region().run { setPath(android.graphics.Path(path).apply { transform(android.graphics.Matrix().apply { setScale(10f, 10f) }) }, android.graphics.Region(0, 0, 9000, 9000)); contains(((r.right - r.width() * 0.035f) * 10).toInt(), ((r.top + r.height() * 0.035f) * 10).toInt()) }
            }
            assertEquals("$l $f $w x $h", inShape, drawn > 128)
        }
    }

    /** Every size has looks of its own, those made for it first, and widgets of every size are found. */
    @Test
    fun sizesHaveTheirLooks() {
        for (size in MusicSize.entries) {
            val all = looksAt(music, size.w, size.h)
            assertTrue("$size ${all.size}", all.size >= 6)
            MusicLayout.entries.forEach { l -> assertTrue("$size $l", l in placementsAt(music.copy(musicLayout = l), size.w, size.h)) }
        }
        assertEquals(musicPresets, looksAt(music, 186f, 186f).let { a -> musicPresets.filter { it in a } })
        assertEquals("Card", looksAt(music, 374f, 186f)[0].label)
        assertEquals("Filled block", looksAt(music, 374f, 84f)[0].label)
        val m = shadowOf(android.appwidget.AppWidgetManager.getInstance(ctx))
        MusicSize.entries.forEachIndexed { i, size ->
            m.addBoundWidget(40 + i, android.appwidget.AppWidgetProviderInfo().apply { provider = android.content.ComponentName(ctx, size.provider) })
            assertEquals(Kind.MUSIC, Widgets.kindOf(ctx, 40 + i))
            assertEquals(size.provider, Widgets.provider(Kind.MUSIC, music.copy(musicSize = size)))
        }
        assertEquals(listOf(40, 41, 42, 43), Widgets.ids(ctx, Kind.MUSIC).toList())
    }

    @Test
    fun tiles() = MusicSize.entries.forEach { size ->
        captureRoboImage("build/pictures/music-tiles-${size.name}.png") {
            AppTheme { Surface { Column(Modifier.requiredSize(411.dp, 1500.dp).padding(16.dp), Arrangement.spacedBy(12.dp)) { MusicSizes(size, false) {}; MusicTiles(preset(7), size.w to size.h) {} } } }
        }
    }

    /** Each placement with one cover, and without any. */
    @Test
    fun placements() = shoot("placements") {
        for (cover in listOf(Form.FLOWER, Form.CLOVER, Form.LEAF)) MusicLayout.entries.forEach { One(preset(0).copy(coverShape = cover, musicLayout = it), 186f, 186f) }
    }
}
