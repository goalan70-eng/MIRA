package com.aislebyte.mira.voice

import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class OfflineVoicePolicyTest {
    private fun voice(name: String, locale: Locale = Locale.US, network: Boolean = false, installed: Boolean = true) =
        OfflineVoiceDescriptor(name, locale, network, installed)

    @Test fun acceptsAnInstalledOfflineVoice() {
        val local = voice("local")
        assertEquals(local, OfflineVoicePolicy.select(listOf(local), Locale.US))
    }
    @Test fun rejectsNetworkVoicesEvenWhenCountryMatches() {
        assertNull(OfflineVoicePolicy.select(listOf(voice("cloud", network = true)), Locale.US))
    }
    @Test fun rejectsDataThatIsNotInstalled() {
        assertNull(OfflineVoicePolicy.select(listOf(voice("missing", installed = false)), Locale.US))
    }
    @Test fun rejectsAnotherLanguage() {
        assertNull(OfflineVoicePolicy.select(listOf(voice("english")), Locale.KOREA))
    }
    @Test fun prefersTheExactCountryOverAnotherMatchingLanguage() {
        val exact = voice("us")
        assertEquals(exact, OfflineVoicePolicy.select(listOf(voice("uk", Locale.UK), exact), Locale.US))
    }
    @Test fun acceptsMatchingLanguageWhenExactCountryIsUnavailable() {
        val alternate = voice("uk", Locale.UK)
        assertEquals(alternate, OfflineVoicePolicy.select(listOf(alternate), Locale.US))
    }
    @Test fun rejectsUnsafeExactCountryBeforeChoosingOfflineAlternate() {
        val alternate = voice("uk", Locale.UK)
        assertEquals(alternate, OfflineVoicePolicy.select(listOf(voice("cloud", network = true), alternate), Locale.US))
    }
    @Test fun koreanSelectionRequiresKoreanLanguage() {
        val korean = voice("ko", Locale.KOREA)
        assertEquals(korean, OfflineVoicePolicy.select(listOf(voice("en"), korean), Locale.KOREA))
    }
    @Test fun emptyInventoryIsUnavailable() {
        assertNull(OfflineVoicePolicy.select(emptyList(), Locale.US))
    }
}
