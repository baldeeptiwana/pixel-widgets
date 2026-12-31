package com.baldeep.pixelwidgets

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color as Tint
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
fun BarColors(onWallpaper: Boolean = false) {
    val activity = LocalContext.current as? ComponentActivity ?: return
    val dark = AppColors.dark()
    // On the wallpaper it is that which counts. Android tells whether it is light, without the picture itself
    val hints = remember(onWallpaper) { if (onWallpaper) WallpaperManager.getInstance(activity).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)?.colorHints else null }
    val darkTop = if (hints != null) hints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT == 0 else dark
    DisposableEffect(dark, darkTop) {
        activity.enableEdgeToEdge(
            SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkTop },
            SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
        )
        // The scene goes on under the phone's own buttons
        activity.window.isNavigationBarContrastEnforced = false
        onDispose {}
    }
}

/** Cream on olive, as on the scene at dusk. What is chosen and the main buttons are cream. */
private val duskColors = darkColorScheme(
    primary = Tint(0xFFF4EED3), onPrimary = Tint(0xFF1D1E10), primaryContainer = Tint(0xFFF4EED3), onPrimaryContainer = Tint(0xFF1D1E10), inversePrimary = Tint(0xFF4A5028),
    secondary = Tint(0xFFE3DFC6), onSecondary = Tint(0xFF1D1E10), secondaryContainer = Tint(0x2EF7F2DC), onSecondaryContainer = Tint(0xFFF7F2DC),
    tertiary = Tint(0xFFF2CF63), onTertiary = Tint(0xFF1D1E10), tertiaryContainer = Tint(0xFF5B4B12), onTertiaryContainer = Tint(0xFFFFE9A8),
    background = Tint(0xFF4D5236), onBackground = Tint(0xFFFFFBEA), surface = Tint(0xFF2A2D1B), onSurface = Tint(0xFFF7F2DC),
    surfaceVariant = Tint(0xFF4A4D37), onSurfaceVariant = Tint(0xFFE3DFC6), surfaceTint = Tint(0xFFF4EED3), inverseSurface = Tint(0xFFF4EED3), inverseOnSurface = Tint(0xFF1D1E10),
    error = Tint(0xFFFFB59C), onError = Tint(0xFF4A1505), errorContainer = Tint(0xFF6B2F1D), onErrorContainer = Tint(0xFFFFE3D8),
    outline = Tint(0xFFA9A78E), outlineVariant = Tint(0x33F7F2DC),
    surfaceBright = Tint(0xFF4A4D37), surfaceDim = Tint(0xFF1D1E10), surfaceContainerLowest = Tint(0x1CF7F2DC), surfaceContainerLow = Tint(0xFF2A2D1B),
    surfaceContainer = Tint(0xFF2F321F), surfaceContainerHigh = Tint(0xFF343723), surfaceContainerHighest = Tint(0xFF45483A),
)

/** The same by day: dark olive on a pale morning. */
private val morningColors = lightColorScheme(
    primary = Tint(0xFF343A1C), onPrimary = Tint(0xFFFFFBEA), primaryContainer = Tint(0xFF343A1C), onPrimaryContainer = Tint(0xFFFFFBEA), inversePrimary = Tint(0xFFD8D5A8),
    secondary = Tint(0xFF55593A), onSecondary = Tint(0xFFFFFFFF), secondaryContainer = Tint(0x24343A1C), onSecondaryContainer = Tint(0xFF1D1E10),
    tertiary = Tint(0xFF7A5B00), onTertiary = Tint(0xFFFFFFFF), tertiaryContainer = Tint(0xFFFFE08A), onTertiaryContainer = Tint(0xFF251A00),
    background = Tint(0xFFEFEACB), onBackground = Tint(0xFF1D1E10), surface = Tint(0xFFFBF8E9), onSurface = Tint(0xFF1D1E10),
    surfaceVariant = Tint(0xFFE4E1C8), onSurfaceVariant = Tint(0xFF44462F), surfaceTint = Tint(0xFF343A1C), inverseSurface = Tint(0xFF2D331B), inverseOnSurface = Tint(0xFFF7F2DC),
    error = Tint(0xFF9A3412), onError = Tint(0xFFFFFFFF), errorContainer = Tint(0xFFFFDBCD), onErrorContainer = Tint(0xFF3A0B00),
    outline = Tint(0xFF75775C), outlineVariant = Tint(0x331D1E10),
    surfaceBright = Tint(0xFFFFFDF3), surfaceDim = Tint(0xFFDCD9C0), surfaceContainerLowest = Tint(0x141D1E10), surfaceContainerLow = Tint(0xFFFBF8E9),
    surfaceContainer = Tint(0xFFF6F3E1), surfaceContainerHigh = Tint(0xFFF4F1DC), surfaceContainerHighest = Tint(0xFFDFDCC4),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val t = Typography()
    MaterialTheme(
        colorScheme = if (AppColors.dark()) duskColors else morningColors,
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
    ) {
        // Without this, words that lie on neither the scene nor a panel would be black
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface, content = content)
    }
}
