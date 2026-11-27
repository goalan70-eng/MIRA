package com.aislebyte.mira

import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.*
import com.aislebyte.mira.voice.VoiceNotice
import com.aislebyte.mira.voice.VoicePhase
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Run explicitly on a test device with airplane mode on and Wi-Fi/mobile data off.
 * Dialogue is disclosed SCRIPTED_DEMO; TTS is the actual installed offline engine.
 * This suite never opens a microphone or calls a Gemini model.
 */
@RunWith(AndroidJUnit4::class)
class VoiceOfflineFlowTest {
    val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules:org.junit.rules.TestRule = org.junit.rules.RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)
    private val vm by lazy { ViewModelProvider(compose.activity)[MiraViewModel::class.java] }
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val language get() = if (InstrumentationRegistry.getArguments().getString("voiceLanguage") == "ko") Language.KO else Language.EN

    private fun prepare(autoRead: Boolean) {
        assumeTrue("Explicit opt-in: verifyOfflineVoice=true and an isolated offline test device",
            InstrumentationRegistry.getArguments().getString("verifyOfflineVoice") == "true")
        assertEquals("Run this explicit offline suite with airplane mode on", 1,
            Settings.Global.getInt(instrumentation.targetContext.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0))
        compose.waitUntil(10_000) { vm.state.value.loaded && compose.activity.hasWindowFocus() }
        compose.runOnUiThread { vm.setLanguage(language); vm.setDemo(true) }
        compose.waitUntil(5000) { vm.state.value.data.language == language && vm.state.value.demo }
        compose.onNodeWithTag("open_voice").performClick()
        compose.onNodeWithTag("voice_enable").performScrollTo().assertIsOff().performClick()
        compose.waitUntil(15_000) { !vm.voiceState.value.checking }
        assertTrue("This positive suite requires an already installed offline voice for $language", vm.voiceState.value.ttsReady)
        compose.onNodeWithTag("voice_auto_read").performScrollTo().assertIsOff()
        if (autoRead) compose.onNodeWithTag("voice_auto_read").performClick()
        compose.onNodeWithTag("voice_close").performClick()
        assertEquals(VoicePhase.IDLE, vm.voiceState.value.phase)
    }

    private fun sendPublicDemoInput() {
        compose.onNodeWithTag("chat_input").performTextInput(if (language == Language.KO) "안녕 미라. 오늘 하루를 정리하고 싶어." else "Hello MIRA. Help me organize my day.")
        compose.onNodeWithTag("send_button").performClick()
        compose.waitUntil(10_000) { vm.state.value.data.messages.any { it.role == Role.MIRA } && !vm.state.value.busy }
        assertTrue(vm.state.value.data.messages.filter { it.role == Role.MIRA }.all { it.provider == Provider.SCRIPTED_DEMO })
    }

    private fun awaitPlaybackAndMotion() {
        val responseId = vm.state.value.data.messages.last { it.role == Role.MIRA }.id
        val stop = compose.onNodeWithTag("voice_chat_stop")
        compose.waitUntil(10_000) { vm.voiceState.value.phase == VoicePhase.SPEAKING }
        // The Android engine and the Compose frame showing its controls advance independently.
        // Observe the rendered button during this utterance while sampling its lip movement.
        var stopVisible = false
        val samples = mutableSetOf<Float>()
        compose.waitUntil(5000) {
            val voice = vm.voiceState.value
            if (voice.phase == VoicePhase.SPEAKING && voice.speakingMessageId == responseId) {
                samples += voice.mouthOpen
                if (!stopVisible) stopVisible = stop.isDisplayed()
            }
            stopVisible && samples.size >= 3 && samples.any { it > 0f } &&
                vm.voiceState.value.speakingMessageId == responseId
        }
    }

    @Test fun explicitAutoReadConnectsDemoReplyToRealOfflinePlaybackAndLipState() {
        prepare(autoRead = true)
        sendPublicDemoInput(); awaitPlaybackAndMotion()
        val canonical = vm.state.value.data.messages
        compose.waitUntil(30_000) { vm.voiceState.value.phase == VoicePhase.IDLE }
        assertEquals(0f, vm.voiceState.value.mouthOpen)
        assertNull(vm.voiceState.value.speakingMessageId)
        assertEquals(canonical, vm.state.value.data.messages)
        instrumentation.sendStatus(0, Bundle().apply {
            putString("offline_demo_language", language.name)
            putBoolean("offline_demo_auto_read_real_tts", true)
            putBoolean("offline_demo_lip_state_changed", true)
            putBoolean("offline_demo_canonical_preserved", true)
            putBoolean("offline_demo_gemini_called", false)
        })
    }

    @Test fun normalReplyIsAutoReadOnlyAfterTheHorrorSceneFinishes() {
        verifySceneRead(1)
    }

    @Test fun highIntensityReadsOnlyTheCanonicalReplyAfterRecovery() {
        verifySceneRead(2)
    }

    @Test fun manualHorrorReadStaysSilentUntilTappedAndCanStop() {
        verifySceneRead(2, autoRead = false)
    }

    private fun verifySceneRead(intensity: Int, autoRead: Boolean = true) {
        prepare(autoRead)
        compose.runOnUiThread { vm.setStage(Stage.COMPANION) }
        compose.waitUntil(5000) { vm.state.value.data.stage == Stage.COMPANION }
        compose.runOnUiThread {
            vm.setStage(Stage.OBSESSION)
            vm.setConsent(ConsentScope.HORROR, true)
            vm.setIntensity(intensity)
        }
        compose.waitUntil(5000) {
            val data = vm.state.value.data
            data.stage == Stage.OBSESSION && data.consent.horror && data.intensity == intensity
        }
        compose.onNodeWithTag("chat_input").performTextInput(if (language == Language.KO)
            "다른 AI와 이야기했어" else "I talked with another AI")
        compose.onNodeWithTag("send_button").performClick()
        compose.waitUntil(5000) { vm.state.value.effect != null }
        assertEquals(VoicePhase.IDLE, vm.voiceState.value.phase)
        val effect = checkNotNull(vm.state.value.effect)
        val original = vm.state.value.data.messages
        val userTurn = original.last { it.role == Role.USER }.turn
        val expectedId = original.single { it.role == Role.MIRA && it.turn == userTurn }.id
        assertEquals(expectedId, effect.targetMessageId)
        if (!autoRead) {
            compose.waitUntil(10_000) { vm.state.value.effect == null }
            assertEquals(VoicePhase.IDLE, vm.voiceState.value.phase)
            compose.onAllNodesWithTag("read_response").onLast().performClick()
        }
        compose.waitUntil(10_000) {
            vm.state.value.effect == null && vm.voiceState.value.speakingMessageId == expectedId
        }
        compose.waitUntil(10_000) { vm.voiceState.value.phase == VoicePhase.SPEAKING }
        assertFalse(vm.voiceState.value.performancePause)
        if (!autoRead) {
            compose.runOnUiThread { vm.stopVoice() }
            assertEquals(VoiceNotice.STOPPED, vm.voiceState.value.notice)
        }
        compose.waitUntil(15_000) { vm.voiceState.value.phase == VoicePhase.IDLE }
        assertEquals(0f, vm.voiceState.value.mouthOpen)
        assertEquals(original, vm.state.value.data.messages)
    }

    @Test fun manualPlaybackStopsOnActualActivityBackgroundAndDeletion() {
        prepare(autoRead = false)
        sendPublicDemoInput()
        assertEquals(VoicePhase.IDLE, vm.voiceState.value.phase)
        val canonical = vm.state.value.data.messages
        compose.onAllNodesWithTag("read_response").onLast().performClick(); awaitPlaybackAndMotion()
        compose.onNodeWithTag("voice_chat_stop").performTouchInput { click() }
        compose.waitUntil(5000) { vm.voiceState.value.phase == VoicePhase.IDLE }
        assertEquals(VoiceNotice.STOPPED, vm.voiceState.value.notice)
        assertEquals(canonical, vm.state.value.data.messages)
        compose.onNodeWithTag("voice_chat_stop").assertDoesNotExist()
        compose.onAllNodesWithTag("read_response").onLast().performClick(); awaitPlaybackAndMotion()
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        assertEquals(VoicePhase.IDLE, vm.voiceState.value.phase)
        assertEquals(0f, vm.voiceState.value.mouthOpen)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitUntil(15_000) { !vm.voiceState.value.checking && vm.voiceState.value.ttsReady }
        SystemClock.sleep(250)
        assertEquals(VoicePhase.IDLE, vm.voiceState.value.phase)
        assertEquals(canonical, vm.state.value.data.messages)
        compose.onAllNodesWithTag("read_response").onLast().performClick(); awaitPlaybackAndMotion()
        compose.runOnUiThread { vm.clear(); assertEquals(VoicePhase.IDLE, vm.voiceState.value.phase) }
        compose.waitUntil(5000) { vm.state.value.data.messages.isEmpty() }
        SystemClock.sleep(250)
        assertEquals(VoicePhase.IDLE, vm.voiceState.value.phase)
        assertEquals(0f, vm.voiceState.value.mouthOpen)
        compose.onNodeWithTag("chat_input").assertIsEnabled()
        compose.onNodeWithTag("mode_button").assertIsDisplayed().assertHasClickAction()
        instrumentation.sendStatus(0, Bundle().apply {
            putString("offline_demo_language", language.name)
            putBoolean("offline_demo_manual_real_tts", true)
            putBoolean("offline_demo_activity_background_stopped", true)
            putBoolean("offline_demo_no_resume_autoplay", true)
            putBoolean("offline_demo_delete_stopped", true)
        })
    }
}
