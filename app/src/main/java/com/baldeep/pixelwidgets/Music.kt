package com.baldeep.pixelwidgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadata
import android.media.Rating
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt

enum class Thumb { NONE, UP, DOWN }

/** What a player plays, or played last. [live]: the player is there and can be controlled. */
data class Song(
    val app: String, val title: String, val artist: String, val length: Long = 0,
    /** How far it was, at [at] on the clock that runs since the phone started. */
    val position: Long = 0, val at: Long = 0, val speed: Float = 1f,
    val playing: Boolean = false, val live: Boolean = false,
    val thumb: Thumb = Thumb.NONE, val canUp: Boolean = false, val canDown: Boolean = false,
) {
    fun now(clock: Long = SystemClock.elapsedRealtime()): Long {
        val p = if (playing && at > 0) position + ((clock - at) * speed).toLong() else position
        return if (length > 0) p.coerceIn(0, length) else max(0, p)
    }

    /** From 0 to 1. Null for a stream, which has no end. */
    fun share(clock: Long = SystemClock.elapsedRealtime()): Float? = if (length > 0) now(clock) / length.toFloat() else null

    /** All that is drawn, but for how far the song is. */
    fun still() = copy(position = 0, at = 0, speed = 1f)

    fun toJson(): String = JSONObject().put("app", app).put("title", title).put("artist", artist).put("length", length).put("position", now()).put("thumb", thumb.name).toString()

    companion object {
        /** For previews, with a cover that is drawn by [MusicArt]. */
        val sample = Song("", "Slow Orange Evening", "Marigold Station", 220_000, 92_000, live = true, playing = true, canUp = true, canDown = true)

        /** A saved song waits: whether its player still runs is seen from the player alone. */
        fun fromJson(text: String): Song? = try {
            val o = JSONObject(text)
            Song(o.getString("app"), o.getString("title"), o.optString("artist"), o.optLong("length"), o.optLong("position"), thumb = Thumb.entries.firstOrNull { it.name == o.optString("thumb") } ?: Thumb.NONE)
        } catch (e: JSONException) {
            null
        }
    }
}

/** What a button does. */
enum class Act(val says: String) { PREVIOUS("Previous"), PLAY("Play"), NEXT("Next"), UP("Thumbs up"), DOWN("Thumbs down") }

/** Reads and controls the phone's music players. Android allows it only to an app with notification access. */
object Music {
    const val YOUTUBE_MUSIC = "com.google.android.apps.youtube.music"
    /** In place of an app's name: whichever plays. */
    const val ANY = ""

    fun listener(ctx: Context) = ComponentName(ctx, MusicService::class.java)

    fun allowed(ctx: Context): Boolean =
        ctx.getSystemService(android.app.NotificationManager::class.java).isNotificationListenerAccessGranted(listener(ctx))

    /** Android's page with this app's switch. */
    fun openAccess(ctx: Context) {
        val one = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, listener(ctx).flattenToString())
        try {
            ctx.startActivity(one.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: android.content.ActivityNotFoundException) {
            ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun sessions(ctx: Context): List<MediaController> = if (!allowed(ctx)) emptyList() else try {
        ctx.getSystemService(MediaSessionManager::class.java).getActiveSessions(listener(ctx))
    } catch (e: SecurityException) {
        emptyList()
    }

    private fun plays(c: MediaController) = when (c.playbackState?.state) {
        PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING, PlaybackState.STATE_CONNECTING,
        PlaybackState.STATE_SKIPPING_TO_NEXT, PlaybackState.STATE_SKIPPING_TO_PREVIOUS, PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM -> true
        else -> false
    }

    /** The player that a widget for [app] shows: of several, the one that plays, else the one Android puts first. */
    fun choose(all: List<MediaController>, app: String): MediaController? =
        all.filter { (app == ANY || it.packageName == app) && it.metadata != null }.let { some -> some.firstOrNull(::plays) ?: some.firstOrNull() }

    // YouTube Music's own buttons have names such as "thumbs_up_action". Other players say like, heart or favorite.
    private fun action(c: MediaController, up: Boolean): PlaybackState.CustomAction? = c.playbackState?.customActions?.firstOrNull { isThumb(it.action, up) }

    fun isThumb(name: String, up: Boolean): Boolean {
        val n = name.substringAfterLast('.').lowercase()
        val down = listOf("dislike", "thumbs_down", "thumbsdown", "thumb_down", "thumbdown").any { it in n }
        return if (up) !down && listOf("like", "thumbs_up", "thumbsup", "thumb_up", "thumbup", "favorite", "favourite", "heart").any { it in n } else down
    }

    private fun rates(c: MediaController) = c.ratingType == Rating.RATING_THUMB_UP_DOWN || c.ratingType == Rating.RATING_HEART

    private fun thumb(m: MediaMetadata): Thumb {
        val r = m.getRating(MediaMetadata.METADATA_KEY_USER_RATING) ?: return Thumb.NONE
        return when {
            !r.isRated -> Thumb.NONE
            r.ratingStyle == Rating.RATING_THUMB_UP_DOWN -> if (r.isThumbUp) Thumb.UP else Thumb.DOWN
            r.ratingStyle == Rating.RATING_HEART -> if (r.hasHeart()) Thumb.UP else Thumb.NONE
            else -> Thumb.NONE
        }
    }

    fun read(c: MediaController): Song? {
        val m = c.metadata ?: return null
        fun text(vararg keys: String) = keys.firstNotNullOfOrNull { m.getText(it)?.toString()?.takeIf(String::isNotBlank) } ?: ""
        val s = c.playbackState
        return Song(
            c.packageName, text(MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
            text(MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE),
            max(0, m.getLong(MediaMetadata.METADATA_KEY_DURATION)), max(0, s?.position ?: 0), s?.lastPositionUpdateTime ?: 0, s?.playbackSpeed?.takeIf { it > 0 } ?: 1f,
            plays(c), true, thumb(m),
            canUp = rates(c) || action(c, true) != null, canDown = c.ratingType == Rating.RATING_THUMB_UP_DOWN || action(c, false) != null,
        )
    }

    fun cover(ctx: Context, c: MediaController): Bitmap? {
        val m = c.metadata ?: return null
        val keys = listOf(MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        keys.firstNotNullOfOrNull { m.getBitmap(it) }?.let { return it }
        // Some players only say where the picture is. From the internet it is not fetched.
        return listOf(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
            .firstNotNullOfOrNull { k -> m.getString(k)?.let(Uri::parse)?.takeIf { it.scheme == "content" } }?.let { uri ->
                try {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
                        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        d.setTargetSampleSize(max(1, max(info.size.width, info.size.height) / MOST))
                    }
                } catch (e: IOException) {
                    null
                } catch (e: SecurityException) {
                    null
                }
            }
    }

    /** Does what a button says. Whether the player is one that can do it was asked when the button was drawn. */
    fun act(ctx: Context, app: String, act: Act) {
        val c = choose(sessions(ctx), app) ?: return
        val t = c.transportControls
        when (act) {
            Act.PREVIOUS -> t.skipToPrevious()
            Act.NEXT -> t.skipToNext()
            Act.PLAY -> if (plays(c)) t.pause() else t.play()
            Act.UP, Act.DOWN -> {
                val up = act == Act.UP
                // The player's own button does what it does in its notification: a second tap takes the thumb back
                val own = action(c, up)
                if (own != null) return t.sendCustomAction(own, own.extras)
                val on = c.metadata?.let(::thumb) == if (up) Thumb.UP else Thumb.DOWN
                if (c.ratingType == Rating.RATING_HEART) { if (up) t.setRating(Rating.newHeartRating(!on)) }
                else if (c.ratingType == Rating.RATING_THUMB_UP_DOWN) t.setRating(if (on) Rating.newUnratedRating(Rating.RATING_THUMB_UP_DOWN) else Rating.newThumbRating(up))
            }
        }
    }

    // --- The last song, which stays on the widget when its player is gone. It never leaves the phone.

    const val MOST = 640
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("music", Context.MODE_PRIVATE)
    private fun key(app: String) = app.ifEmpty { "any" }
    private fun file(ctx: Context, app: String) = File(ctx.filesDir, "cover-${key(app)}.webp")
    private val covers = HashMap<String, Bitmap?>()

    fun saved(ctx: Context, app: String): Song? = prefs(ctx).getString(key(app), null)?.let(Song::fromJson)

    @Synchronized
    fun savedCover(ctx: Context, app: String): Bitmap? = covers.getOrPut(app) { file(ctx, app).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) } }

    @Synchronized
    fun save(ctx: Context, app: String, song: Song, cover: Bitmap?, newCover: Boolean) {
        prefs(ctx).edit().putString(key(app), song.toJson()).apply()
        if (!newCover) return
        val small = cover?.let(::small)
        covers[app] = small
        val f = file(ctx, app)
        try {
            if (small == null) f.delete() else f.outputStream().use { small.compress(Bitmap.CompressFormat.WEBP_LOSSY, 90, it) }
        } catch (e: IOException) {
            f.delete()
        }
    }

    /** No larger than a widget needs, and with points that can be read. */
    private fun small(b: Bitmap): Bitmap {
        val soft = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b
        val k = MOST / max(soft.width, soft.height).toFloat()
        return if (k >= 1) soft else Bitmap.createScaledBitmap(soft, max(1, (soft.width * k).roundToInt()), max(1, (soft.height * k).roundToInt()), true)
    }

    /** What a widget for [app] shows right now, with its cover. The song is null before the first one. */
    fun shown(ctx: Context, app: String): Pair<Song?, Bitmap?> {
        val c = choose(sessions(ctx), app)
        val song = c?.let(::read)?.takeIf { it.title.isNotEmpty() } ?: return saved(ctx, app) to savedCover(ctx, app)
        val before = saved(ctx, app)
        val cover = cover(ctx, c)
        val other = before?.title != song.title || before.artist != song.artist
        // A new song often comes a moment before its cover. Until then the old one must not stand for it.
        if (cover != null && (other || savedCover(ctx, app) == null || stamp(cover) != prefs(ctx).getInt("stamp_" + key(app), 0))) {
            save(ctx, app, song, cover, true)
            prefs(ctx).edit().putInt("stamp_" + key(app), stamp(cover)).apply()
        } else save(ctx, app, song, null, other)
        return song to savedCover(ctx, app)
    }

    /** Tells one cover from another, as players hand out a new copy each time. */
    private fun stamp(b: Bitmap): Int {
        val tiny = Bitmap.createScaledBitmap(if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b, 12, 12, true)
        return IntArray(144).also { tiny.getPixels(it, 0, 12, 0, 0, 12, 12) }.contentHashCode()
    }

    // --- The taps

    /** Opens the player where it is, or starts it. */
    fun open(ctx: Context, app: String): PendingIntent {
        choose(sessions(ctx), app)?.sessionActivity?.let { return it }
        val pkg = app.ifEmpty { saved(ctx, app)?.app ?: YOUTUBE_MUSIC }
        return Tap.intent(ctx, pkg)
    }

    fun tap(ctx: Context, app: String, act: Act): PendingIntent = PendingIntent.getBroadcast(
        ctx, act.ordinal, Intent(ctx, MusicReceiver::class.java).setData(Uri.fromParts("music", "$app/${act.name}", null)).addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** The players that could be chosen by name: those that play or wait now, and YouTube Music. */
    fun players(ctx: Context): List<String> = (listOf(YOUTUBE_MUSIC) + sessions(ctx).map { it.packageName }).distinct().filter {
        try {
            ctx.packageManager.getApplicationInfo(it, 0).enabled
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }
}

/** A tap on one of the widget's buttons. */
class MusicReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val (app, name) = (intent.data?.schemeSpecificPart ?: return).split("/").takeIf { it.size == 2 } ?: return
        Music.act(ctx, app, Act.entries.firstOrNull { it.name == name } ?: return)
        // The player tells of the change by itself. This is for the case that nobody listens.
        if (MusicService.running == null) inBackground { kotlinx.coroutines.delay(600); MusicViews.updateAll(ctx.applicationContext) }
    }
}

/**
 * Keeps the music widgets up to date. Android lets only a notification listener see the players, but this one is
 * declared to get no notification of any kind (see the manifest), and it does not read any.
 */
class MusicService : NotificationListenerService() {
    private val thread = HandlerThread("music")
    private lateinit var work: Handler
    private var watched = mapOf<MediaController, MediaController.Callback>()
    private var drawn = mapOf<Int, String>()
    private var listening = false

    private val changed = MediaSessionManager.OnActiveSessionsChangedListener { watch(it ?: emptyList()) }
    private val refresh = Runnable { draw() }
    private val step = Runnable { moveOn() }
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) = soon()
    }

    override fun onCreate() {
        super.onCreate()
        thread.start()
        work = Handler(thread.looper)
    }

    override fun onListenerConnected() {
        running = this
        work.post { check() }
    }

    override fun onListenerDisconnected() {
        running = null
        // Without the access, the widgets say so
        work.post { stop(); MusicViews.updateAll(this) }
    }

    override fun onDestroy() {
        running = null
        work.post { stop() }
        thread.quitSafely()
        super.onDestroy()
    }

    /** Listens to the players only while there is a widget to show them on. */
    private fun check() {
        val wanted = Widgets.ids(this, Kind.MUSIC).isNotEmpty()
        if (!wanted) return stop()
        if (!listening) try {
            val m = getSystemService(MediaSessionManager::class.java)
            m.addOnActiveSessionsChangedListener(changed, Music.listener(this), work)
            registerReceiver(screen, IntentFilter(Intent.ACTION_SCREEN_ON))
            listening = true
        } catch (e: SecurityException) {
            return // the access was taken back a moment ago
        }
        watch(Music.sessions(this))
    }

    private fun stop() {
        work.removeCallbacks(refresh)
        work.removeCallbacks(step)
        watched.forEach { (c, back) -> c.unregisterCallback(back) }
        watched = emptyMap()
        drawn = emptyMap()
        if (!listening) return
        listening = false
        getSystemService(MediaSessionManager::class.java).removeOnActiveSessionsChangedListener(changed)
        unregisterReceiver(screen)
    }

    private fun watch(all: List<MediaController>) {
        watched.forEach { (c, back) -> c.unregisterCallback(back) }
        watched = all.associateWith { c ->
            object : MediaController.Callback() {
                override fun onMetadataChanged(m: MediaMetadata?) = soon()
                override fun onPlaybackStateChanged(s: PlaybackState?) = soon()
                override fun onSessionDestroyed() = soon()
            }.also { c.registerCallback(it, work) }
        }
        soon()
    }

    /** A new song comes as several changes, one after the other. */
    private fun soon() {
        work.removeCallbacks(refresh)
        work.postDelayed(refresh, 120)
    }

    private fun draw() {
        drawn = Widgets.ids(this, Kind.MUSIC).associateWith { id ->
            val s = Styles.load(this, Kind.MUSIC, id)
            val (song, _) = Music.shown(this, s.musicApp)
            val state = "${song?.still()} ${getSharedPreferences("music", MODE_PRIVATE).getInt("stamp_" + s.musicApp.ifEmpty { "any" }, 0)}"
            if (drawn[id] == state) MusicViews.updateProgress(this, id) else Widgets.update(this, Kind.MUSIC, id)
            state
        }
        next()
    }

    private fun moveOn() {
        drawn.keys.forEach { MusicViews.updateProgress(this, it) }
        next()
    }

    /** The next step of the ring or line. None while nothing plays or the screen is off. */
    private fun next() {
        work.removeCallbacks(step)
        if (!getSystemService(PowerManager::class.java).isInteractive) return
        val moving = drawn.keys.map { Styles.load(this, Kind.MUSIC, it) }.filter { it.songProgress }.mapNotNull { Music.choose(watched.keys.toList(), it.musicApp)?.let(Music::read) }.filter { it.playing && it.length > 0 }
        if (moving.isNotEmpty()) work.postDelayed(step, moving.minOf { (it.length / 60).coerceIn(3_000, 10_000) })
    }

    companion object {
        @Volatile var running: MusicService? = null
            private set

        /** After a widget was added or taken away, or its settings were changed. */
        fun check(ctx: Context) {
            val one = running
            if (one != null) one.work.post { one.check() }
            else if (Music.allowed(ctx) && Widgets.ids(ctx, Kind.MUSIC).isNotEmpty()) NotificationListenerService.requestRebind(Music.listener(ctx))
        }
    }
}
