package com.baldeep.pixelwidgets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.launch

/** Behind small pictures of the widget, which can be light, dark or see-through. */
private val ground = Color(0xFF56636B)

/** Draws the small pictures with the song that plays, or with a made-up one. */
@Composable
private fun rememberDrawer(app: String): (Style, Float, Float) -> MusicRenderer {
    val ctx = LocalContext.current
    return remember(app) {
        val (song, cover) = if (Music.allowed(ctx)) Music.shown(ctx, app) else null to null
        val draw = { s: Style, w: Float, h: Float -> if (song == null) MusicRenderer(ctx, s, Song.sample, MusicArt.sample, null, w, h, 0.7f) else MusicRenderer(ctx, s, song, cover, null, w, h, 0.7f) }
        draw
    }
}

/** The size comes first, as the looks depend on it. [now]: null for the size that a placed widget has. */
@Composable
fun MusicSizes(now: MusicSize?, placed: Boolean, pick: (MusicSize?) -> Unit) = Section(if (placed) "Preview in another size" else "Size", now?.label ?: "As on your Home screen", first = true) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (if (placed) listOf(null) + MusicSize.entries else MusicSize.entries).forEach { size ->
            val on = size == now
            val ink = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest)
                    .clickable { pick(size) }.semantics { selected = on }.padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.height(24.dp), contentAlignment = Alignment.Center) {
                    if (size == null) Icon(painterResource(R.drawable.ic_music), null, Modifier.size(22.dp), tint = ink)
                    else Box(Modifier.size((size.w / 8.5f).dp, (size.h / 8.5f).dp).background(ink, RoundedCornerShape(5.dp)))
                }
                Text(size?.label ?: "Now", style = MaterialTheme.typography.labelLarge, color = ink)
            }
        }
    }
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    if (!placed) Text("Columns by rows. The looks below are shown in this size, and the widget is added in it.", style = MaterialTheme.typography.bodyMedium, color = quiet)
    else if (now != null) Text("Android lets only you resize a widget. To make yours ${now.label}, touch and hold it on the Home screen and drag its edges.", style = MaterialTheme.typography.bodyMedium, color = quiet)
}

/** The ready-made looks, each as it would be in a widget of the size [at]. */
@Composable
fun MusicTiles(s: Style, at: Pair<Float, Float>, set: (Style) -> Unit) {
    val draw = rememberDrawer(s.musicApp)
    val (w, h) = at
    // A strip needs the whole width to be seen
    val columns = if (w > h * 3) 1 else 2
    val high = ((if (columns == 1) 330f else 140f) * h / w).coerceIn(50f, 100f) + 16
    val looks = remember(s, at) { looksAt(s, w, h) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        looks.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { one ->
                    val look = one.apply(s)
                    val on = look == s
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest)
                            .clickable { set(look) }.semantics { selected = on }.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val picture = remember(look, w, h, draw) { draw(look, w, h).whole().asImageBitmap() }
                        Box(Modifier.fillMaxWidth().height(high.dp).clip(RoundedCornerShape(14.dp)).background(ground).padding(8.dp), contentAlignment = Alignment.Center) { Image(picture, null) }
                        val ink = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                        Text(one.label, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge, color = ink)
                    }
                }
                if (row.size < columns) Box(Modifier.weight(1f))
            }
        }
    }
}

/** One choice at a time, to swipe through. What it comes to rest on is chosen. */
@Composable
fun <T> Slides(title: String, all: List<T>, now: T, label: (T) -> String, modifier: Modifier = Modifier, pick: (T) -> Unit, picture: @Composable (T) -> Unit) {
    val at = all.indexOf(now).coerceAtLeast(0)
    val pager = rememberPagerState(at) { all.size }
    val scope = rememberCoroutineScope()
    val current by rememberUpdatedState(now)
    val picked by rememberUpdatedState(pick)
    // A ready-made look or the slider beside it can change the choice too
    LaunchedEffect(at) { if (pager.settledPage != at) pager.scrollToPage(at) }
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { if (all[it] != current) picked(all[it]) } }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleSmall)
        HorizontalPager(pager, Modifier.fillMaxWidth().height(132.dp).clip(RoundedCornerShape(18.dp)).background(ground).semantics { contentDescription = title; stateDescription = label(now) }) { i ->
            Box(Modifier.fillMaxSize().padding(10.dp), contentAlignment = Alignment.Center) { picture(all[i]) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            @Composable
            fun arrow(says: String, by: Int) = IconButton(
                onClick = { scope.launch { pager.animateScrollToPage((pager.targetPage + by).coerceIn(all.indices)) } }, Modifier.size(40.dp), enabled = pager.targetPage + by in all.indices,
            ) { Icon(painterResource(R.drawable.ic_expand), "$says: $title", Modifier.rotate(if (by > 0) -90f else 90f)) }
            arrow("Previous", -1)
            Text(label(all[pager.targetPage]), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, minLines = 2, maxLines = 2)
            arrow("Next", 1)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            all.indices.forEach { Box(Modifier.size(6.dp).clip(CircleShape).background(if (it == pager.targetPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)) }
        }
    }
}

/** What only the music widget has on the Look tab, under the ready-made looks. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MusicLookSections(s: Style, at: Pair<Float, Float>, set: (Style) -> Unit) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val draw = rememberDrawer(s.musicApp)
    val coverName = { f: Form -> if (f == Form.NONE) "No cover" else f.label }
    Section("Customize", sum(coverName(s.coverShape), s.musicLayout.label), first = true) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Slides("Cover design", Form.covers, s.coverShape, coverName, Modifier.weight(1f), { set(s.copy(coverShape = it)) }) { f ->
                Image(remember(f, draw) { draw(s, 186f, 186f).coverAlone(f, 108f).asImageBitmap() }, null)
            }
            val (w, h) = at
            val places = remember(s, at) { placementsAt(s, w, h) }
            // Which there are changes with the size and the cover, and a slider keeps to its own
            key(places) { Slides("Button placement", places, s.musicLayout, { it.label }, Modifier.weight(1f), { set(s.copy(musicLayout = it)) }) { l ->
                val look = s.copy(musicLayout = l)
                Image(remember(look, w, h, draw) { draw(look, w, h).whole().asImageBitmap() }, null)
            } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Slides("Play button", Form.entries, s.playShape, { it.label }, Modifier.weight(1f), { set(s.copy(playShape = it)) }) { f ->
                val look = s.copy(playShape = f)
                Image(remember(look, draw) { draw(look, 186f, 186f).buttonAlone(Act.PLAY, 76f).asImageBitmap() }, null)
            }
            Slides("Other buttons", Form.entries, s.buttonShape, { it.label }, Modifier.weight(1f), { set(s.copy(buttonShape = it)) }) { f ->
                val look = s.copy(buttonShape = f)
                Image(remember(look, draw) { draw(look, 186f, 186f).buttonAlone(Act.PREVIOUS, 76f).asImageBitmap() }, null)
            }
        }
    }
    val card = s.musicLayout == MusicLayout.CARD || s.musicLayout == MusicLayout.BLOCK || s.musicLayout == MusicLayout.OVER && s.coverShape == Form.NONE
    val ready = MusicReady.entries.firstOrNull { it.on(s) == s }
    Section("Colors", when (s.musicColors) { MusicColors.COVER -> "Match the artwork"; MusicColors.WALLPAPER -> "Wallpaper"; MusicColors.CUSTOM -> ready?.label ?: "My own" }, first = true) {
        var picking by remember { mutableStateOf(false) }
        fun palette(look: Style) = draw(look, 186f, 186f).pal
        val matched = remember(draw) { palette(s.copy(musicColors = MusicColors.COVER)) }
        val wall = remember(draw) { palette(s.copy(musicColors = MusicColors.WALLPAPER)) }
        FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(12.dp), maxItemsInEachRow = 5) {
            Dot("Artwork", matched.main, matched.other, s.musicColors == MusicColors.COVER) { set(s.copy(musicColors = MusicColors.COVER)) }
            Dot("Wallpaper", wall.main, wall.other, s.musicColors == MusicColors.WALLPAPER) { set(s.copy(musicColors = MusicColors.WALLPAPER)) }
            MusicReady.entries.forEach { c -> Dot(c.label, c.main, c.other, c == ready) { set(c.on(s)) } }
            val own = s.musicColors == MusicColors.CUSTOM && ready == null
            Dot("Pick", s.musicMain, s.musicOther, own, rainbow = !own) { picking = true }
        }
        if (picking) ColorDialog(palette(s).main, { picking = false }) { set(s.withColor(it)) }
        Text("Artwork matches the cover and changes with every song. Pick opens a color picker, and the other buttons get a shade of your color.", style = MaterialTheme.typography.bodyMedium, color = quiet)
        if (card) Slide("Card opacity", s.cardOpacity, 0..100, { if (it == 0) "Invisible" else "$it%" }) { set(s.copy(cardOpacity = it)) }
        if (card || s.musicLayout == MusicLayout.OVER) Slide("Roundness", s.corner, 0..48, { "$it" }) { set(s.copy(corner = it)) }
    }
    Section("Thumbs and song details", sum("Thumbs up".takeIf { s.thumbsUp }, "Thumbs down".takeIf { s.thumbsDown }, "Song name".takeIf { s.showsText }, "Progress".takeIf { s.songProgress && s.canShowProgress }).ifEmpty { "None" }) {
        Toggle("Thumbs up", null, s.thumbsUp) { set(s.copy(thumbsUp = it)) }
        Toggle("Thumbs down", null, s.thumbsDown) { set(s.copy(thumbsDown = it)) }
        Text("A second tap takes the thumb back. In a small widget with little room, the thumbs are left out first.", style = MaterialTheme.typography.bodyMedium, color = quiet)
        if (s.musicLayout !in listOf(MusicLayout.CORNERS, MusicLayout.BELOW, MusicLayout.BUTTONS)) Toggle("Song and artist", null, s.songText) { set(s.copy(songText = it)) }
        if (s.canShowProgress) Toggle("How far the song is", when (s.musicLayout) { MusicLayout.CARD, MusicLayout.OVER -> "As a wavy line"; MusicLayout.BLOCK -> "The block fills up"; else -> "As a ring around the cover" }, s.songProgress) { set(s.copy(songProgress = it)) }
    }
}

/** A pair of colors to tap: the play button's, and the other buttons' below it. [rainbow]: any color. */
@Composable
private fun Dot(name: String, main: Int, other: Int, on: Boolean, rainbow: Boolean = false, pick: () -> Unit) = Column(
    Modifier.width(62.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = pick).semantics { selected = on }.padding(vertical = 2.dp),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
) {
    Canvas(Modifier.size(48.dp).clip(CircleShape).border(if (on) 4.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)) {
        if (rainbow) return@Canvas drawRect(Brush.sweepGradient((0..6).map { Color.hsv(it * 60f % 360, 0.75f, 1f) }))
        drawRect(Color(main))
        drawRect(Color(other), topLeft = Offset(0f, size.height * 0.68f))
    }
    Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
}

@Composable
fun MusicPlayer(s: Style, set: (Style) -> Unit) {
    val ctx = LocalContext.current
    var visit by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { visit++; MusicService.check(ctx) }
    val allowed = remember(visit) { Music.allowed(ctx) }
    if (!allowed) Panel {
        Text("Allow notification access", style = MaterialTheme.typography.titleMedium)
        Text(
            "Android asks for this before an app may see what plays and press the buttons for you. This app is set to be handed no notifications, and what plays stays on your phone.\n\n" +
                "If Android says it's restricted, open App info, tap the three dots at the top, then Allow restricted settings.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { Music.openAccess(ctx) }) { Text("Allow") }
            FilledTonalButton(onClick = { openAppInfo(ctx) }) { Text("App info") }
        }
    }
    val players = remember(visit) { (Music.players(ctx) + s.musicApp).filter { it != Music.ANY }.distinct() }
    Section("Player", if (s.musicApp == Music.ANY) "Whichever plays" else Tap.label(ctx, s.musicApp), first = true) {
        Group("Show and control") {
            Chips(players + Music.ANY, { if (it == Music.ANY) "Whichever plays" else Tap.label(ctx, it) }, { s.musicApp == it }) { set(s.copy(musicApp = it)) }
            Text("Another player appears here while it plays.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (allowed) Panel {
        // Which buttons a player takes from other apps differs, and changes with its updates
        val song = remember(visit, s.musicApp) { Music.choose(Music.sessions(ctx), s.musicApp)?.let(Music::read) }
        Text(
            if (song == null) "Nothing plays right now, so play opens the player. Start a song there, and the buttons work from then on."
            else "Now: ${song.title.ifEmpty { "a song without a name" }}\nThumbs up: ${if (song.canUp) "works with this player" else "not offered by this player"}\nThumbs down: ${if (song.canDown) "works with this player" else "not offered by this player"}",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}
