package com.baldeep.pixelwidgets

/** The bundled fonts. Lists hold light, medium and bold. */
enum class WidgetFont(val label: String, val fonts: List<Int>, val layouts: List<Int>, val shadowLayouts: List<Int>) {
    GOOGLE(
        "Google Sans",
        listOf(R.font.google_l, R.font.google_m, R.font.google_b),
        listOf(R.layout.tc_google_l, R.layout.tc_google_m, R.layout.tc_google_b),
        listOf(R.layout.tc_google_l_s, R.layout.tc_google_m_s, R.layout.tc_google_b_s),
    ),
    OUTFIT(
        "Outfit",
        listOf(R.font.outfit_l, R.font.outfit_m, R.font.outfit_b),
        listOf(R.layout.tc_outfit_l, R.layout.tc_outfit_m, R.layout.tc_outfit_b),
        listOf(R.layout.tc_outfit_l_s, R.layout.tc_outfit_m_s, R.layout.tc_outfit_b_s),
    ),
    POPPINS(
        "Poppins",
        listOf(R.font.poppins_l, R.font.poppins_m, R.font.poppins_b),
        listOf(R.layout.tc_poppins_l, R.layout.tc_poppins_m, R.layout.tc_poppins_b),
        listOf(R.layout.tc_poppins_l_s, R.layout.tc_poppins_m_s, R.layout.tc_poppins_b_s),
    ),
    GROTESK(
        "Space Grotesk",
        listOf(R.font.grotesk_l, R.font.grotesk_m, R.font.grotesk_b),
        listOf(R.layout.tc_grotesk_l, R.layout.tc_grotesk_m, R.layout.tc_grotesk_b),
        listOf(R.layout.tc_grotesk_l_s, R.layout.tc_grotesk_m_s, R.layout.tc_grotesk_b_s),
    ),
    FREDOKA(
        "Fredoka",
        listOf(R.font.fredoka_l, R.font.fredoka_m, R.font.fredoka_b),
        listOf(R.layout.tc_fredoka_l, R.layout.tc_fredoka_m, R.layout.tc_fredoka_b),
        listOf(R.layout.tc_fredoka_l_s, R.layout.tc_fredoka_m_s, R.layout.tc_fredoka_b_s),
    ),
    BEBAS(
        "Bebas Neue",
        listOf(R.font.bebas_x, R.font.bebas_x, R.font.bebas_x),
        listOf(R.layout.tc_bebas_x, R.layout.tc_bebas_x, R.layout.tc_bebas_x),
        listOf(R.layout.tc_bebas_x_s, R.layout.tc_bebas_x_s, R.layout.tc_bebas_x_s),
    ),
    ANTON(
        "Anton",
        listOf(R.font.anton_x, R.font.anton_x, R.font.anton_x),
        listOf(R.layout.tc_anton_x, R.layout.tc_anton_x, R.layout.tc_anton_x),
        listOf(R.layout.tc_anton_x_s, R.layout.tc_anton_x_s, R.layout.tc_anton_x_s),
    ),
    SERIF(
        "DM Serif",
        listOf(R.font.serif_x, R.font.serif_x, R.font.serif_x),
        listOf(R.layout.tc_serif_x, R.layout.tc_serif_x, R.layout.tc_serif_x),
        listOf(R.layout.tc_serif_x_s, R.layout.tc_serif_x_s, R.layout.tc_serif_x_s),
    ),
}
