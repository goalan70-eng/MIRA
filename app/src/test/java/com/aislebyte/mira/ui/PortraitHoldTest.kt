package com.aislebyte.mira.ui

import org.junit.Assert.*
import org.junit.Test

class PortraitHoldTest {
    private var endings = 0
    private val hold = PortraitHold { endings++ }

    @Test fun oneSceneHoldsOnceAndEndsOnce() {
        hold.show(null)
        assertFalse(hold.active)
        hold.show("first")
        assertTrue(hold.active)
        hold.release(); hold.release()
        assertFalse(hold.active)
        assertEquals(1, endings)
        hold.show("first") // The same scene cannot bring a recovered portrait back.
        assertFalse(hold.active)
        hold.show("second")
        assertTrue(hold.active)
        hold.show("third") // The held picture is done with as soon as another scene takes over.
        assertTrue(hold.active)
        assertEquals(2, endings)
    }

    @Test fun theUsualPortraitReturnsAfterFiveSeconds() = assertEquals(5_000L, PORTRAIT_HOLD_MS)
}
