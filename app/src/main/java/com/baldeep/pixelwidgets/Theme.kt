package com.baldeep.pixelwidgets

import android.content.Context
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

private val family = FontFamily(
    Font(R.font.google_l, FontWeight.Light),
    Font(R.font.google_m, FontWeight.Medium),
    Font(R.font.google_m, FontWeight.Normal),
    Font(R.font.google_b, FontWeight.Bold),
)

/** Whether the app itself is light or dark. The widgets follow the phone, as they lie on its Home screen. */
enum class Mode(val label: String) { PHONE("Like phone"), LIGHT("Light"), DARK("Dark") }

object AppColors {
    private var chosen by mutableStateOf<Mode?>(null)
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)

    fun mode(ctx: Context): Mode = chosen ?: Mode.entries.firstOrNull { it.name == prefs(ctx).getString("mode", null) } ?: Mode.PHONE

    fun choose(ctx: Context, mode: Mode) {
        prefs(ctx).edit().putString("mode", mode.name).apply()
        chosen = mode
    }

    @Composable
    fun dark(): Boolean = when (mode(LocalContext.current)) {
        Mode.PHONE -> isSystemInDarkTheme()
        Mode.LIGHT -> false
        Mode.DARK -> true
    }
}

/** Gives the phone's own bars icons that can be seen on the app's colors. */
@Composable
fun BarColors() {
    val activity = LocalContext.current as? ComponentActivity ?: return
    val dark = AppColors.dark()
    DisposableEffect(dark) {
        activity.enableEdgeToEdge(
            SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
            SystemBarStyle.auto(0xE6FFFFFF.toInt(), 0x801B1B1B.toInt()) { dark },
        )
        onDispose {}
    }
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val t = Typography()
    MaterialTheme(
        colorScheme = if (AppColors.dark()) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx),
        typography = Typography(
            headlineLarge = t.headlineLarge.copy(fontFamily = family, fontWeight = FontWeight.Bold),
            titleLarge = t.titleLarge.copy(fontFamily = family, fontWeight = FontWeight.Bold),
            titleMedium = t.titleMedium.copy(fontFamily = family, fontWeight = FontWeight.Bold),
            titleSmall = t.titleSmall.copy(fontFamily = family, fontWeight = FontWeight.Bold),
            bodyLarge = t.bodyLarge.copy(fontFamily = family),
            bodyMedium = t.bodyMedium.copy(fontFamily = family),
            bodySmall = t.bodySmall.copy(fontFamily = family),
            labelLarge = t.labelLarge.copy(fontFamily = family),
            labelMedium = t.labelMedium.copy(fontFamily = family),
        ),
        content = content,
    )
}
