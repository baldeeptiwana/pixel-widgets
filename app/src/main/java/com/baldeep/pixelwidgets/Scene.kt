package com.baldeep.pixelwidgets

import android.app.Activity
import android.view.WindowManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlin.math.roundToInt

// The wallpaper that every screen of the app lies on, and what lies on it: frosted panels, round buttons, tabs

/** The colors of the scene: dusk in the dark app, a morning in the light one. The hills go from the far one to the near one. */
private class SceneColors(val sky: List<Pair<Float, Color>>, val sun: Color, val hills: List<Color>, val calm: Color, val frost: Color)

private val dusk = SceneColors(
    listOf(0f to Color(0xFF4D5236), .34f to Color(0xFF77774A), .56f to Color(0xFFD9C582)), Color(0xFFF7E7AE),
    listOf(Color(0xFF77733F), Color(0xFF5D5F37), Color(0xFF444A28), Color(0xFF2D331B)), Color(0xFF2D331B), Color(0x941B1D10),
)
private val morning = SceneColors(
    listOf(0f to Color(0xFFDCE2C4), .34f to Color(0xFFEFEACB), .56f to Color(0xFFFCEBB6)), Color(0xFFFFFBEA),
    listOf(Color(0xFFD9D3A0), Color(0xFFC6C68E), Color(0xFFB1B67C), Color(0xFF9CA56A)), Color(0xFFF4F1DC), Color(0xA6FFFDF3),
)

/** In a picture of 412 x 892, as it was designed. */
private val hills by lazy {
    listOf(
        "M0 470 C60 430 110 410 170 446 C230 480 280 420 340 430 C370 434 395 446 412 456 V892 H0Z",
        "M0 540 C70 500 150 520 220 548 C290 574 350 520 412 512 V892 H0Z",
        "M0 640 C80 590 170 610 240 640 C310 668 370 630 412 606 V892 H0Z",
        "M0 742 C90 700 160 730 236 748 C310 764 360 736 412 716 V892 H0Z",
    ).map { PathParser().parsePathString(it).toPath() }
}

private fun DrawScope.scene(c: SceneColors) {
    drawRect(Brush.verticalGradient(*c.sky.toTypedArray()))
    val x = size.width / 412
    val y = size.height / 892
    drawCircle(c.sun, 54 * min(x, y), Offset(300 * x, 432 * y))
    scale(x, y, Offset.Zero) { hills.forEachIndexed { i, hill -> drawPath(hill, c.hills[i]) } }
}

/** [calm]: how far the scene steps back, so that words can stand anywhere on it. */
@Stable
class SceneState(val soft: ImageBitmap, internal val frost: Color, internal val veil: Color) {
    var calm by mutableStateOf(false)

    /** Nothing is drawn, so that what lies behind the window can be seen. */
    var clear by mutableStateOf(false)
    internal var veiled by mutableFloatStateOf(0f)
    internal var size by mutableStateOf(IntSize.Zero)
}

val LocalScene = compositionLocalOf<SceneState?> { null }

/** Whether this already lies on a frosted panel. */
private val LocalOnFrost = compositionLocalOf { false }

/** The wallpaper over the whole window, with [content] on it. */
@Composable
fun Scene(calm: Boolean = false, content: @Composable BoxScope.() -> Unit) {
    val colors = if (AppColors.dark()) dusk else morning
    val state = remember(colors) {
        // So small that it is a blur once it is drawn large. Panels show this one, which costs nothing while they move
        val soft = ImageBitmap(16, 36)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(soft), Size(16f, 36f)) { scene(colors) }
        SceneState(soft, colors.frost, colors.calm).also { it.calm = calm }
    }
    val veil by animateFloatAsState(if (state.calm) .56f else 0f, label = "calm")
    state.veiled = veil
    Box(Modifier.fillMaxSize().onGloballyPositioned { state.size = it.size }) {
        Canvas(Modifier.matchParentSize()) {
            if (state.clear) return@Canvas
            scene(colors)
            drawRect(colors.calm, alpha = state.veiled)
        }
        CompositionLocalProvider(LocalScene provides state, LocalOnFrost provides false, LocalContentColor provides MaterialTheme.colorScheme.onBackground) { content() }
    }
}

/** Frosted glass over the scene. On a panel that is frosted itself, only a little lighter than that. */
@Composable
fun Modifier.frost(shape: Shape): Modifier {
    if (LocalOnFrost.current) return clip(shape).background(wash())
    val scene = LocalScene.current ?: return clip(shape).background(MaterialTheme.colorScheme.surfaceContainer)
    var at by remember { mutableStateOf(Offset.Zero) }
    return clip(shape).onGloballyPositioned { at = it.positionInRoot() }.drawBehind {
        drawImage(scene.soft, dstOffset = IntOffset(-at.x.roundToInt(), -at.y.roundToInt()), dstSize = scene.size, filterQuality = FilterQuality.Medium)
        drawRect(scene.veil, alpha = scene.veiled)
        drawRect(scene.frost)
    }
}

/** What sets something apart on a panel. */
@Composable
fun wash() = MaterialTheme.colorScheme.onSurface.copy(alpha = .11f)

/** Marks what is inside as lying on a panel, also one with a color of its own. */
@Composable
fun OnPanel(ink: Color = MaterialTheme.colorScheme.onSurface, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalOnFrost provides true, LocalContentColor provides ink, content = content)

/** A frosted panel, or one that warns. */
@Composable
fun Frosted(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(28.dp), warn: Boolean = false, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val c = MaterialTheme.colorScheme
    val ground = if (warn) Modifier.clip(shape).background(c.errorContainer) else Modifier.frost(shape)
    OnPanel(if (warn) c.onErrorContainer else c.onSurface) {
        Column(modifier.fillMaxWidth().then(ground).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier), content = content)
    }
}

/** What scrolls goes out softly under the phone's own bar, not at a hard edge. */
fun Modifier.fadeTop(over: Dp = 14.dp) = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), 0f, over.toPx()), size = Size(size.width, over.toPx()), blendMode = BlendMode.DstIn)
}

// --- Buttons

@Composable
fun RoundButton(icon: Int, says: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(
    modifier.size(52.dp).frost(CircleShape).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center,
) { Icon(painterResource(icon), says, Modifier.size(24.dp)) }

/** Large, for what a screen is about. [main]: the one in cream. */
@Composable
fun BigButton(text: String, main: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val ground = if (main) Modifier.clip(CircleShape).background(c.primary) else Modifier.frost(CircleShape)
    Box(modifier.heightIn(min = 56.dp).then(ground).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 22.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        Text(text, color = if (main) c.onPrimary else c.onSurface, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

/** What lies on the scene by itself and has words on it. Not frosted, as the sky there can be as light as they are. */
@Composable
private fun solid() = MaterialTheme.colorScheme.surfaceContainerHigh

/** A small button beside a widget. */
@Composable
fun PillButton(text: String, on: Boolean = false, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Box(
        Modifier.heightIn(min = 46.dp).clip(CircleShape).background(if (on) c.primary else solid()).toggleable(on, role = Role.Switch) { onClick() }.padding(horizontal = 18.dp), contentAlignment = Alignment.Center,
    ) { Text(text, color = if (on) c.onPrimary else c.onSurface, style = MaterialTheme.typography.titleSmall, maxLines = 1) }
}

/** A few words that lie on the scene by themselves. */
@Composable
fun SceneNote(text: String) = Text(
    text, Modifier.clip(RoundedCornerShape(18.dp)).background(solid()).padding(horizontal = 16.dp, vertical = 8.dp), MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
)

/** While [show], the phone's own wallpaper takes the place of the scene. Android puts it behind the window, and the app never gets to read it. */
@Composable
fun OwnWallpaper(show: Boolean) {
    val scene = LocalScene.current
    val window = (LocalContext.current as? Activity)?.window
    DisposableEffect(show, scene, window) {
        if (show) window?.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        scene?.clear = show
        onDispose {
            scene?.clear = false
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        }
    }
}

/** One of a few, side by side, with the chosen one in cream. */
@Composable
fun <T> Segments(all: List<T>, label: (T) -> String, on: T, modifier: Modifier = Modifier, pick: (T) -> Unit) = Row(modifier.fillMaxWidth().selectableGroup(), Arrangement.spacedBy(4.dp)) {
    val c = MaterialTheme.colorScheme
    all.forEach {
        // As wide as its word needs, and what is left is shared
        Box(
            Modifier.weight(label(it).length + 4f).heightIn(min = 46.dp).clip(CircleShape).background(if (it == on) c.primary else Color.Transparent)
                .selectable(it == on, role = Role.Tab) { pick(it) }.padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) { Text(label(it), color = if (it == on) c.onPrimary else c.onSurface, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
fun PickChip(on: Boolean, pick: () -> Unit, label: @Composable () -> Unit, leadingIcon: (@Composable () -> Unit)? = null) {
    val c = MaterialTheme.colorScheme
    val ground = if (LocalOnFrost.current || LocalScene.current == null) wash() else solid()
    FilterChip(
        on, pick, label, leadingIcon = leadingIcon, shape = CircleShape, border = null,
        colors = FilterChipDefaults.filterChipColors(containerColor = ground, labelColor = c.onSurface, selectedContainerColor = c.primary, selectedLabelColor = c.onPrimary, selectedLeadingIconColor = c.onPrimary),
    )
}

/** A thin line with a round knob. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThinSlider(value: Float, range: ClosedFloatingPointRange<Float>, says: String, set: (Float) -> Unit) {
    val c = MaterialTheme.colorScheme
    Slider(
        value = value, onValueChange = set, valueRange = range, modifier = Modifier.height(40.dp).semantics { contentDescription = says },
        interactionSource = remember { MutableInteractionSource() },
        thumb = { Box(Modifier.size(26.dp).background(c.primary, CircleShape)) },
        track = { state ->
            Canvas(Modifier.fillMaxWidth().height(8.dp)) {
                val part = ((state.value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
                drawRoundRect(c.onSurface.copy(alpha = .22f), cornerRadius = CornerRadius(size.height / 2))
                drawRoundRect(c.primary, size = Size(size.width * part, size.height), cornerRadius = CornerRadius(size.height / 2))
            }
        },
    )
}

// --- Screens

/** The way back, the title in the middle, and what stands at the [end]. */
@Composable
fun BackBar(title: String, onBack: () -> Unit, end: @Composable () -> Unit = { Box(Modifier.size(52.dp)) }) = Row(
    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    RoundButton(R.drawable.ic_back, "Back", onClick = onBack)
    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
        val ground = if (LocalScene.current?.clear == true) Modifier.frost(CircleShape).padding(horizontal = 18.dp, vertical = 8.dp) else Modifier
        Text(title, ground.semantics { heading() }, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    end()
}

/** A screen of its own with a way back, and [content] that scrolls. */
@Composable
fun SubScreen(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        BackBar(title, onBack)
        val foot = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()
        Column(Modifier.fadeTop().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp + foot), Arrangement.spacedBy(16.dp), content = content)
    }
