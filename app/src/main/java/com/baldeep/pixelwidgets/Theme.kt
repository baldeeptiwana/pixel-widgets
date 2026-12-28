package com.baldeep.pixelwidgets

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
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

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val t = Typography()
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx),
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
