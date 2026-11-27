package com.aislebyte.mira

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VoiceUiTest {
    val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules:org.junit.rules.TestRule = org.junit.rules.RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)
    private val vm get() = ViewModelProvider(compose.activity)[MiraViewModel::class.java]
    private fun open() {
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("mode_button").fetchSemanticsNodes().any { SemanticsProperties.Disabled !in it.config } }
        compose.waitUntil(10_000) { compose.activity.hasWindowFocus() }
        compose.onNodeWithTag("open_voice").performClick()
    }
    @Test fun voiceIsOffByDefaultAndEnablingNeverStartsRecordingOrPlayback() {
        open()
        compose.onNodeWithTag("voice_enable").assertIsOff()
        compose.onNodeWithTag("voice_start").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("voice_auto_read").performScrollTo().assertIsOff().assertIsNotEnabled()
        compose.onNodeWithTag("voice_enable").performScrollTo().performClick()
        compose.waitUntil(15_000) { !vm.voiceState.value.checking }
        compose.onNodeWithTag("voice_auto_read").performScrollTo().assertIsOff()
        assertEquals(com.aislebyte.mira.voice.VoicePhase.IDLE, vm.voiceState.value.phase)
        assertNull(vm.voiceState.value.transcript)
        compose.onNodeWithTag("voice_enable").performScrollTo().performClick()
        assertFalse(vm.voiceState.value.enabled)
        compose.onNodeWithTag("voice_close").performClick()
        compose.onNodeWithTag("chat_input").assertIsEnabled()
        compose.onNodeWithTag("mode_button").assertIsDisplayed().assertHasClickAction()
    }
    @Test fun voiceEntryAlsoAvailableFromSettingsAndNoCanonicalRecordsChange() {
        open(); val before = vm.state.value.data.messages
        compose.onNodeWithTag("voice_close").performClick()
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("settings_voice").performScrollTo().performClick()
        compose.onNodeWithTag("voice_enable").assertIsOff()
        compose.onNodeWithTag("settings_back").performClick()
        assertEquals(before, vm.state.value.data.messages)
    }
}
