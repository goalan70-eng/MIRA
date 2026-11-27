package com.aislebyte.mira.appearance

/** Named palettes are independent of the user's custom background and reading preferences. */
enum class EditorTheme(val colors: AppearanceColors) {
    DARK_MODERN(palette(true, 0x1F1F1F, 0x181818, 0x2B2B2B, 0xE2E2E2, 0xAFAFAF,
        0x555555, 0x75BEFF, 0xCBA6E7, 0xFFA8A8, 0x283443)),
    LIGHT_MODERN(palette(false, 0xFFFFFF, 0xF8F8F8, 0xEEEEEE, 0x242424, 0x565C65,
        0xACB1B9, 0x005A9C, 0x663E8D, 0x94354A, 0xE7EFF7)),
    MIDNIGHT(palette(true, 0x191827, 0x201F31, 0x2A293C, 0xEEEAFB, 0xBAB6CD,
        0x56516F, 0xC4ACFF, 0x86DCDF, 0xFFAFBA, 0x322D47)),
    TERMINAL_GREEN(palette(true, 0x08120D, 0x101C14, 0x182A1D, 0xCEF9D7, 0xA4C4AD,
        0x365642, 0x75FA9A, 0xB1ECA8, 0xFFB5AA, 0x193522)),
    HIGH_CONTRAST(palette(true, 0x000000, 0x080808, 0x141414, 0xFFFFFF, 0xDBDBDB,
        0xA0A0A0, 0xFFDF63, 0x83EAFF, 0xFFB4CE, 0x191919)),
}

private fun palette(dark: Boolean, bg: Int, panel: Int, elevated: Int, text: Int, muted: Int,
    line: Int, accent: Int, secondary: Int, alert: Int, bubble: Int): AppearanceColors {
    fun opaque(rgb: Int) = rgb or 0xFF000000.toInt()
    return AppearanceColors(opaque(bg), opaque(panel), opaque(elevated), opaque(text), opaque(muted),
        opaque(line), opaque(accent), opaque(secondary), opaque(alert), opaque(bubble), dark)
}
