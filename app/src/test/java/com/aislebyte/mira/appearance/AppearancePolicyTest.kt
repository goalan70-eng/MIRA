package com.aislebyte.mira.appearance

import org.junit.Assert.*
import org.junit.Test

class AppearancePolicyTest {
    @Test fun normalizesOpaqueHexWithOrWithoutHash() {
        assertEquals("#A1B2C3", AppearancePolicy.normalizeHex(" #a1b2c3 "))
        assertEquals("#112233", AppearancePolicy.normalizeHex("112233"))
    }
    @Test fun rejectsInvalidAndTransparentColors() {
        listOf("", "#123", "#12345678", "#GG1234", "red", "#12 3456").forEach { assertNull(it, AppearancePolicy.normalizeHex(it)) }
    }
    @Test fun boundsFontSizeAndRecoversInvalidStoredColor() {
        assertEquals(90, AppearanceSettings(fontSizePercent = -1).normalized().fontSizePercent)
        assertEquals(140, AppearanceSettings(fontSizePercent = 900).normalized().fontSizePercent)
        assertEquals(BackgroundPreset.INK.hex, AppearanceSettings(backgroundHex = "corrupted").normalized().backgroundHex)
    }
    @Test fun presetsAndCustomMidtonesHaveReadableForegrounds() {
        (BackgroundPreset.entries.map { it.hex } + AppearanceStyle.entries.map { it.backgroundHex } + listOf("#777777", "#808080", "#747474", "#FF0000", "#00FF00", "#0000FF")).forEach(::assertReadable)
    }
    @Test fun editorThemesMaintainContrastAndKeepCustomColorsRecoverable() {
        val custom = AppearanceSettings(FontChoice.MONO, 125, "#17453D", true)
        for (theme in EditorTheme.entries) {
            val chosen = custom.copy(editorTheme = theme).normalized()
            val colors = AppearancePolicy.colors(chosen)
            for (bg in listOf(colors.background, colors.panel, colors.elevated, colors.userBubble)) {
                for (fg in listOf(colors.text, colors.muted, colors.sage, colors.lavender, colors.rose)) {
                    assertTrue(theme.name, AppearancePolicy.contrast(fg, bg) >= 4.5)
                }
            }
            assertEquals(theme.colors, colors)
            assertEquals(custom, chosen.copy(editorTheme = null))
        }
    }
    @Test fun contrastRemainsReadableAcrossRgbBoundaries() {
        for (r in listOf(0, 51, 102, 153, 204, 255)) for (g in listOf(0, 51, 102, 153, 204, 255)) for (b in listOf(0, 51, 102, 153, 204, 255)) assertReadable("#%02X%02X%02X".format(r, g, b))
    }
    @Test fun whiteAndBlackBackgroundsSelectOppositeInk() {
        assertEquals(21.0, AppearancePolicy.contrast(AppearancePolicy.argb("#FFFFFF"), AppearancePolicy.argb("#000000")), .000001)
        assertEquals(1.0, AppearancePolicy.contrast(AppearancePolicy.argb("#777777"), AppearancePolicy.argb("#777777")), .000001)
        val dark = AppearancePolicy.colors(AppearanceSettings(backgroundHex = "#000000"))
        val light = AppearancePolicy.colors(AppearanceSettings(backgroundHex = "#FFFFFF"))
        assertTrue(dark.dark); assertFalse(light.dark)
        assertTrue(AppearancePolicy.luminance(dark.text) > .8)
        assertTrue(AppearancePolicy.luminance(light.text) < .1)
    }
    @Test fun inkIsDarkInBothChatModesAndAnExplicitLightPaletteHasReadableContrast() {
        val terminal = AppearancePolicy.colors(AppearanceSettings(terminalChat = true))
        val classic = AppearancePolicy.colors(AppearanceSettings(terminalChat = false, backgroundHex = "#FFFFFF"))
        assertTrue(AppearancePolicy.colors(AppearanceSettings(terminalChat = false)).dark)
        assertTrue(terminal.dark)
        assertFalse(classic.dark)
        assertEquals(AppearancePolicy.argb("#FFFFFF"), classic.background)
        listOf(terminal, classic).forEach { palette ->
            for (bg in listOf(palette.background, palette.panel, palette.elevated, palette.userBubble)) {
                for (fg in listOf(palette.text, palette.muted, palette.sage, palette.lavender, palette.rose)) {
                    assertTrue(AppearancePolicy.contrast(bg, fg) >= 4.5)
                }
            }
        }
    }
    private fun assertReadable(hex: String) {
        val p = AppearancePolicy.colors(AppearanceSettings(backgroundHex = hex))
        for (bg in listOf(p.background, p.panel, p.elevated, p.userBubble)) for (fg in listOf(p.text, p.muted, p.sage, p.lavender, p.rose))
            assertTrue("$hex foreground=${fg.toUInt().toString(16)} background=${bg.toUInt().toString(16)}", AppearancePolicy.contrast(bg, fg) >= 4.5)
    }
}
