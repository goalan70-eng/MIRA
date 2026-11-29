package com.aislebyte.mira.ui

import androidx.compose.ui.text.font.FontFamily
import com.aislebyte.mira.appearance.AppearanceSettings
import com.aislebyte.mira.appearance.FontChoice
import org.junit.Assert.assertEquals
import org.junit.Test

class TerminalChromeTest {
    @Test fun terminalUsesMonospaceUnlessUserExplicitlySelectsSerif() {
        assertEquals(FontFamily.Monospace, terminalFontFamily(AppearanceSettings(font = FontChoice.SANS, terminalChat = true)))
        assertEquals(FontFamily.Monospace, terminalFontFamily(AppearanceSettings(font = FontChoice.MONO, terminalChat = true)))
        assertEquals(FontFamily.Serif, terminalFontFamily(AppearanceSettings(font = FontChoice.SERIF, terminalChat = true)))
        assertEquals(FontFamily.SansSerif, terminalFontFamily(AppearanceSettings(font = FontChoice.SANS, terminalChat = false)))
    }

    @Test fun spinnerRespectsReducedMotionAndWrapsFrames() {
        assertEquals("⋯", terminalSpinnerFrame(3, reducedMotion = true))
        assertEquals(TERMINAL_SPINNER_FRAMES[0], terminalSpinnerFrame(0, reducedMotion = false))
        assertEquals(TERMINAL_SPINNER_FRAMES[1], terminalSpinnerFrame(TERMINAL_SPINNER_FRAMES.size + 1, reducedMotion = false))
    }
}
