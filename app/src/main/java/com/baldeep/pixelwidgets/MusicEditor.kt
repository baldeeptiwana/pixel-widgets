package com.baldeep.pixelwidgets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/** Shapes to pick from, each drawn as it is. */
@Composable
fun Forms(title: String, all: List<Form>, now: Form, pick: (Form) -> Unit) = Group(title) {
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        all.forEach { f ->
            val on = f == now
            val color = if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
            Column(
                Modifier.clip(RoundedCornerShape(16.dp)).background(if (on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .border(1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                    .clickable { pick(f) }.semantics { contentDescription = "$title: ${f.label}"; selected = on }.padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Canvas(Modifier.size(46.dp, 36.dp)) {
                    val r = android.graphics.RectF(1f, 1f, size.width - 1, size.height - 1)
                    // The pill is told from the rounded square by its width, and the rounded square by being one
                    if (f == Form.SQUARE) r.inset((size.width - size.height) / 2, 0f)
                    if (f == Form.PILL) r.inset(0f, size.height * 0.12f)
                    if (f == Form.NONE) r.inset(size.height * 0.2f, size.height * 0.2f)
                    drawPath(f.path(r).asComposePath(), color, style = if (f == Form.NONE) Stroke(2.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 8f))) else androidx.compose.ui.graphics.drawscope.Fill)
                }
                Text(f.label, style = MaterialTheme.typography.labelMedium, color = if (on) MaterialTheme.colorScheme.onSecondaryContainer else color)
            }
        }
    }
}

/** What only the music widget has on the Look tab. */
@Composable
fun MusicLookSections(s: Style, set: (Style) -> Unit) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Section("Cover and arrangement", sum(s.coverShape.label, s.musicLayout.label)) {
        Forms("Cover shape", Form.covers, s.coverShape) { set(s.copy(coverShape = it)) }
        Group("Arrangement") {
            Chips(MusicLayout.entries, { it.label }, { s.musicLayout == it }) { set(s.copy(musicLayout = it)) }
            Text("Looks best at ${s.musicLayout.cells} on the Home screen, and fits itself to other sizes.", style = MaterialTheme.typography.bodyMedium, color = quiet)
        }
        val words = s.musicLayout !in listOf(MusicLayout.CORNERS, MusicLayout.BELOW, MusicLayout.BUTTONS)
        if (words) Toggle("Song and artist", null, s.songText) { set(s.copy(songText = it)) }
        Toggle("How far the song is", when (s.musicLayout) { MusicLayout.CARD, MusicLayout.OVER -> "As a wavy line"; MusicLayout.BLOCK -> "The block fills up"; else -> "As a ring around the cover" }, s.songProgress) { set(s.copy(songProgress = it)) }
    }
    val card = s.musicLayout == MusicLayout.CARD || s.musicLayout == MusicLayout.BLOCK
    Section("Colors", s.musicColors.label) {
        Group("Colors") {
            Chips(MusicColors.entries, { it.label }, { s.musicColors == it }) { set(s.copy(musicColors = it)) }
            if (s.musicColors == MusicColors.COVER) Text("They change with every song.", style = MaterialTheme.typography.bodyMedium, color = quiet)
        }
        if (s.musicColors == MusicColors.CUSTOM) {
            var picking by remember { mutableIntStateOf(0) }
            val all = listOfNotNull(Triple(1, "Play", s.musicMain), Triple(2, "Buttons", s.musicOther), Triple(3, "Card", s.musicCard).takeIf { card })
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { all.forEach { (n, name, color) -> Swatch(name, Color(color), false) { picking = n } } }
            all.firstOrNull { it.first == picking }?.let { (n, _, color) ->
                ColorDialog(color, { picking = 0 }) { set(if (n == 1) s.copy(musicMain = it) else if (n == 2) s.copy(musicOther = it) else s.copy(musicCard = it)); picking = 0 }
            }
        }
        if (card) Slide("Card opacity", s.cardOpacity, 0..100, { if (it == 0) "Invisible" else "$it%" }) { set(s.copy(cardOpacity = it)) }
        if (card || s.musicLayout == MusicLayout.OVER) Slide("Roundness", s.corner, 0..48, { "$it" }) { set(s.copy(corner = it)) }
    }
}

@Composable
fun MusicButtons(s: Style, set: (Style) -> Unit) {
    Section("Button shapes", sum("Play: " + s.playShape.label.lowercase(), "Others: " + s.buttonShape.label.lowercase()), first = true) {
        Forms("Play button", Form.entries, s.playShape) { set(s.copy(playShape = it)) }
        Forms("Other buttons", Form.entries, s.buttonShape) { set(s.copy(buttonShape = it)) }
    }
    Panel {
        Toggle("Thumbs up", null, s.thumbsUp) { set(s.copy(thumbsUp = it)) }
        Toggle("Thumbs down", null, s.thumbsDown) { set(s.copy(thumbsDown = it)) }
        Text(
            "A second tap takes the thumb back. In a small widget with little room, the thumbs are left out first.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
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
