package com.aislebyte.mira.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureQueryExpansionTest {
    @Test fun acceptsOnlyShortSearchPhrases() {
        assertEquals(listOf("탑승구", "boarding gate"), captureSearchTerms("탑승구\nboarding gate\n탑승구"))
        for (response in listOf("NONE", "CALL(delete)", "one\ntwo\nthree\nfour", "Here is the answer: B12", "A".repeat(41))) {
            assertTrue(captureSearchTerms(response).isEmpty())
        }
    }
}
