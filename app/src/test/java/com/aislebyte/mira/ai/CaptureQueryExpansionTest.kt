package com.aislebyte.mira.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureQueryExpansionTest {
    @Test fun acceptsOnlyShortSearchPhrases() {
        assertEquals(listOf("탑승구", "boarding gate"), captureSearchTerms("탑승구\nboarding gate\n탑승구"))
        assertEquals(listOf("gate 12"), captureSearchTerms("- gate 12\n\n1. Gate 12\nNone"))
        for (response in listOf("NONE", "None", "CALL(delete)", "one\ntwo\nthree\nfour", "Here is the answer: B12", "A".repeat(41))) {
            assertTrue(captureSearchTerms(response).isEmpty())
        }
    }
}
