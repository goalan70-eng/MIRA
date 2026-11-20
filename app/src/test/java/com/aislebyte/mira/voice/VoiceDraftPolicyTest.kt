package com.aislebyte.mira.voice

import org.junit.Assert.*
import org.junit.Test

class VoiceDraftPolicyTest {
    @Test fun anEmptyDraftKeepsTheExactTranscript() {
        assertEquals("  안녕 👋\n", VoiceDraftPolicy.append("", "  안녕 👋\n"))
    }
    @Test fun appendingPreservesExistingWhitespaceAndUnicode() {
        assertEquals("초안 👩‍💻\n음성", VoiceDraftPolicy.append("초안 👩‍💻", "음성"))
        assertEquals("초안\n\n음성", VoiceDraftPolicy.append("초안\n", "\n음성"))
    }
    @Test fun blankRecognitionCannotReplaceOrConsumeADraft() {
        assertNull(VoiceDraftPolicy.append("초안", " \n"))
    }
    @Test fun acceptsTheInputLimitAndRejectsOverflowWithoutTruncation() {
        assertEquals(1000, VoiceDraftPolicy.append("가".repeat(997), "나나")!!.length)
        assertNull(VoiceDraftPolicy.append("가".repeat(998), "나나"))
        assertNull(VoiceDraftPolicy.append("", "가".repeat(1001)))
    }
}
