package com.aislebyte.mira.voice

import org.junit.Assert.*
import org.junit.Test

class LipSyncTest {
    @Test fun activeSpeechHasBoundedChangingMotion() {
        val values = (0L..1000L step 40).map { LipSync.opening(true, it) }
        assertTrue(values.all { it in 0f..1f }); assertTrue(values.distinct().size > 3)
    }
    @Test fun stopFreezeAndReducedMotionCloseTheMouth() {
        assertEquals(0f, LipSync.opening(false, 100)); assertEquals(0f, LipSync.opening(true, 100, frozen = true))
        assertEquals(0f, LipSync.opening(true, 100, reducedMotion = true))
    }
    @Test fun rangeCueResynchronizesMotionWithoutReadingAudio() {
        assertEquals(LipSync.opening(true, 80), LipSync.opening(true, 500, sinceRangeMs = 80))
    }
}
