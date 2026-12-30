package com.baldeep.pixelwidgets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val bright = Brush.linearGradient(listOf(Color(0xFF12B5C9), Color(0xFF2E7DD7), Color(0xFFD33A5B), Color(0xFFF08A24), Color(0xFFE2BC22)))
private val dark = Brush.linearGradient(listOf(Color(0xFF0B1220), Color(0xFF1D2B45), Color(0xFF0E1A17)))
private val pale = Brush.linearGradient(listOf(Color(0xFFF4EFE6), Color(0xFFDDE7EC)))

/** The widget itself, made by the same code as on the Home screen, on a stand-in for a wallpaper. */
@Composable
fun WidgetPreview(kind: Kind, style: Style, data: FitData?, w: Float, h: Float, ground: Int = 0, power: Power? = null) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(listOf(bright, dark, pale)[ground]).padding(horizontal = 12.dp, vertical = 20.dp), contentAlignment = Alignment.Center) {
        // A slim folder is taller than the settings have room for
        WidgetPicture(kind, style, data, w, h, if (kind == Kind.FOLDER || kind == Kind.BATTERY || kind == Kind.MUSIC) 230f else h, power, example = false)
    }
}
