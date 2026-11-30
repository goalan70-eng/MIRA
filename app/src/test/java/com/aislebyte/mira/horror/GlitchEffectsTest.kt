package com.aislebyte.mira.horror

import com.aislebyte.core.ChatMode
import org.junit.Assert.*
import org.junit.Test

class GlitchEffectsTest {
    @Test fun onlyAnAllowedGlitchModeIsActive() {
        assertTrue(HorrorEffectsPolicy.glitchActive(true, ChatMode.GLITCH, true, 1))
        assertFalse(HorrorEffectsPolicy.glitchActive(false, ChatMode.GLITCH, true, 2))
        assertFalse(HorrorEffectsPolicy.glitchActive(true, ChatMode.NORMAL, true, 2))
        assertFalse(HorrorEffectsPolicy.glitchActive(true, ChatMode.GLITCH, false, 2))
        assertFalse(HorrorEffectsPolicy.glitchActive(true, ChatMode.GLITCH, true, 0))
    }

    @Test fun fourEffectsFollowTheModeAndTheOthersStayTheUsersChoice() {
        val chosen = HorrorOptions(unicode = false, atmosphere = true, sound = true)
        val on = HorrorEffectsPolicy.glitchEffects(chosen, true)
        assertEquals(chosen.copy(closeUp = true, unicode = true, autoDirector = true, autoPortraits = true), on)
        assertFalse(on.outsideFace || on.outsideNotifications)
        val off = HorrorEffectsPolicy.glitchEffects(on, false)
        assertFalse(off.closeUp || off.autoDirector || off.autoPortraits)
        assertTrue(off.atmosphere && off.sound)
    }
}
