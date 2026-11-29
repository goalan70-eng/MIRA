package com.aislebyte.mira.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InstalledSpeechLanguageTest {
    @Test fun prefersExactInstalledTagThenAnInstalledRegionOfTheSameLanguage() {
        assertEquals("en-US", selectInstalledSpeechTag("en-US", listOf("en-GB", "en_US")))
        assertEquals("en-AU", selectInstalledSpeechTag("en-US", listOf("ko-KR", "en-AU")))
        assertNull(selectInstalledSpeechTag("en-US", listOf("ko-KR", "fr-FR")))
    }
}
