package com.baldeep.pixelwidgets

/** The bundled fonts. Lists hold light, medium and bold. */
enum class WidgetFont(val label: String, val fonts: List<Int>) {
    GOOGLE(
        "Google Sans",
        listOf(R.font.google_l, R.font.google_m, R.font.google_b),
    ),
    OUTFIT(
        "Outfit",
        listOf(R.font.outfit_l, R.font.outfit_m, R.font.outfit_b),
    ),
    POPPINS(
        "Poppins",
        listOf(R.font.poppins_l, R.font.poppins_m, R.font.poppins_b),
    ),
    GROTESK(
        "Space Grotesk",
        listOf(R.font.grotesk_l, R.font.grotesk_m, R.font.grotesk_b),
    ),
    FREDOKA(
        "Fredoka",
        listOf(R.font.fredoka_l, R.font.fredoka_m, R.font.fredoka_b),
    ),
    BEBAS(
        "Bebas Neue",
        listOf(R.font.bebas_x, R.font.bebas_x, R.font.bebas_x),
    ),
    ANTON(
        "Anton",
        listOf(R.font.anton_x, R.font.anton_x, R.font.anton_x),
    ),
    SERIF(
        "DM Serif",
        listOf(R.font.serif_x, R.font.serif_x, R.font.serif_x),
    ),
}
