package com.aislebyte.mira

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aislebyte.core.*
import com.aislebyte.mira.appearance.AppearanceSettings
import com.aislebyte.mira.ui.*
import com.aislebyte.mira.voice.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Synthetic presentation tests; these never claim microphone or model inference. */
@RunWith(AndroidJUnit4::class)
class VoicePresentationTest {
    @get:Rule val compose = createComposeRule()
    @Test fun recheckingVoicesClearsOldPlaybackAndShowsTimeout() {
        var readiness = VoiceReadiness.READY
        val speech = object : LocalSpeechOutput {
            override suspend fun prepareEngine(language: Language) = readiness == VoiceReadiness.READY
            override suspend fun checkReadiness(language: Language) = readiness
            override fun speak(text: String, utteranceId: String, emit: (VoiceOutputEvent) -> Unit): Boolean {
                emit(VoiceOutputEvent.AudioGenerated(48))
                emit(VoiceOutputEvent.Started)
                emit(VoiceOutputEvent.Finished)
                return true
            }
            override fun stop() = Unit
            override fun close() = Unit
        }
        val engine = com.aislebyte.mira.ai.FirebasePrivateDialogueEngine { false }
        compose.setContent {
            MiraTheme(AppearanceSettings()) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    com.aislebyte.mira.diagnostics.DeviceDiagnosticsContent(false, engine) { speech }
                }
            }
        }
        val check = compose.onNodeWithTag("diagnostics_tts_check")
        check.performScrollTo().performClick()
        compose.onNodeWithTag("diagnostics_tts_play_en").performScrollTo().performClick()
        val result = compose.onNodeWithTag("diagnostics_tts_play_result_en")
        result.assertTextContains("First audio", substring = true)
        result.assertTextContains("Playback started", substring = true)
        result.assertTextContains("Playback finished", substring = true)
        compose.runOnIdle { readiness = VoiceReadiness.TIMED_OUT }
        check.performScrollTo().performClick()
        result.assertDoesNotExist()
        compose.onAllNodesWithText("The voice engine timed out. Check again.").onFirst().assertExists()
        compose.onNodeWithTag("diagnostics_tts_play_en").assertIsNotEnabled()
    }

    @Test fun recognizedTextRequiresExplicitDraftActionAndNeverSendsItself() {
        var draft = "작성하던 초안"; var uses = 0
        var voice by mutableStateOf(VoiceState(enabled = true, transcript = "합성 인식 발언"))
        compose.setContent { MiraTheme(AppearanceSettings()) {
            VoiceControls(voice, true, false, {}, {}, {}, {}, {}, {
                draft = VoiceDraftPolicy.append(draft, voice.transcript!!)!!; uses++; voice = voice.copy(transcript = null)
            }, {}, currentDraft = draft)
        } }
        compose.onNodeWithTag("voice_transcript").performScrollTo().assertTextEquals("합성 인식 발언")
        assertEquals("작성하던 초안", draft); assertEquals(0, uses)
        compose.onNodeWithTag("voice_use_draft").performScrollTo().performClick()
        assertEquals("작성하던 초안\n합성 인식 발언", draft); assertEquals(1, uses)
        compose.onNodeWithTag("voice_use_draft").assertDoesNotExist()
    }
    @Test fun vectorMouthOpensDuringPlaybackAndClosesForFreezeOrReducedMotion() {
        compose.mainClock.autoAdvance = false
        var opening by mutableFloatStateOf(0f); var frozen by mutableStateOf(false); var reduced by mutableStateOf(false)
        compose.setContent { MiraTheme(AppearanceSettings()) { CompositionLocalProvider(LocalSpeechOpening provides opening) {
            MiraAvatar(Stage.ASSISTANT, Emotion.CALM, frozen, "synthetic speech avatar", Modifier.size(200.dp).testTag("voice_avatar"), reducedMotion = reduced)
        } } }
        fun mouthPixels(): List<Int> {
            val pixels = compose.onNodeWithTag("voice_avatar").captureToImage().toPixelMap()
            return (120..132).flatMap { y -> (95..111).map { x -> pixels[(x * pixels.width / 200).coerceAtMost(pixels.width - 1), (y * pixels.height / 200).coerceAtMost(pixels.height - 1)].hashCode() } }
        }
        val closed = mouthPixels()
        compose.runOnIdle { opening = .8f }; compose.mainClock.advanceTimeByFrame()
        assertNotEquals(closed, mouthPixels())
        compose.runOnIdle { frozen = true }; compose.mainClock.advanceTimeByFrame()
        assertEquals(closed, mouthPixels())
        compose.runOnIdle { frozen = false; reduced = true }; compose.mainClock.advanceTimeByFrame()
        assertEquals(closed, mouthPixels())
    }
    @Test fun stoppingRemainsVisibleAfterScrollingVoiceSettings() {
        var stops = 0
        compose.setContent { MiraTheme(AppearanceSettings()) {
            VoiceControls(VoiceState(enabled = true, phase = VoicePhase.SPEAKING), true, false,
                {}, {}, {}, {}, { stops++ }, {}, {})
        } }
        compose.onNodeWithTag("voice_enable").performScrollTo()
        compose.onNodeWithTag("voice_stop").assertIsDisplayed()
        val before = compose.onNodeWithTag("voice_stop").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("voice_refresh").performScrollTo()
        assertEquals(before, compose.onNodeWithTag("voice_stop").fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithTag("voice_stop").assertIsDisplayed().performClick()
        assertEquals(1, stops)
    }
    @Test fun anOversizedCombinedDraftStaysInPreviewAndCannotBeImported() {
        var uses = 0
        val original = "가".repeat(999)
        compose.setContent { MiraTheme(AppearanceSettings()) {
            VoiceControls(VoiceState(enabled = true, transcript = "추가 발언"), true, false,
                {}, {}, {}, {}, {}, { uses++ }, {}, currentDraft = original)
        } }
        compose.onNodeWithTag("voice_use_draft").performScrollTo().assertIsNotEnabled().performClick()
        compose.onNodeWithTag("voice_transcript").assertTextEquals("추가 발언")
        compose.onNodeWithTag("voice_draft_hint").assertTextContains("1,000", substring = true)
        assertEquals(0, uses)
    }
    @Test fun compactComposerKeepsStopAndFollowUpAvailableDuringAReply() {
        var state by mutableStateOf(ChatState(loaded = true))
        var draft by mutableStateOf("")
        var sends = 0
        var stops = 0
        compose.setContent { MiraTheme(AppearanceSettings()) {
            ChatComposer(draft, { draft = it }, state, MiraCopy(false),
                send = { sends++ }, cancel = { stops++ }, voice = {}, onAttachImage = {})
        } }
        compose.onNodeWithTag("open_voice").assertIsDisplayed()
        compose.onNodeWithTag("chat_input").performTextInput("One more detail")
        compose.runOnIdle { state = state.copy(busy = true, interactionPhase = InteractionPhase.REPLYING) }
        compose.onNodeWithTag("open_voice").assertDoesNotExist()
        compose.onNodeWithTag("chat_input").assertTextEquals("One more detail")
        compose.onNodeWithTag("send_button").assertIsEnabled().performClick()
        compose.onNodeWithTag("cancel_button").assertIsDisplayed().performClick()
        assertEquals(1, sends)
        assertEquals(1, stops)
    }

    @Test fun chatVoiceIndicatorTracksEveryActivePhaseAndDisappearsOnStop() {
        var phase by mutableStateOf(VoicePhase.IDLE)
        var stops = 0
        compose.setContent { MiraTheme(AppearanceSettings()) {
            VoiceActivityBar(phase, false, { stops++; phase = VoicePhase.IDLE }, stopTag = "voice_chat_stop", phaseTag = "voice_chat_phase")
        } }
        compose.onNodeWithTag("voice_chat_stop").assertDoesNotExist()
        listOf(VoicePhase.LISTENING to "Listening…", VoicePhase.RECOGNIZING to "Recognizing…",
            VoicePhase.SPEECH_PENDING to "Preparing speech…", VoicePhase.SPEAKING to "MIRA is reading aloud").forEach { (active, label) ->
            compose.runOnIdle { phase = active }
            compose.onNodeWithTag("voice_chat_phase").assertTextEquals(label)
            compose.onNodeWithTag("voice_chat_stop").assertIsDisplayed().performClick()
            compose.onNodeWithTag("voice_chat_stop").assertDoesNotExist()
        }
        assertEquals(4, stops)
    }
}
