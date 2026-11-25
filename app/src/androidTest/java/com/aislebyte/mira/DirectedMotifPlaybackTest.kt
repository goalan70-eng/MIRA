package com.aislebyte.mira

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.test.*
import com.aislebyte.mira.ui.SignalLossShade
import com.aislebyte.mira.horror.HorrorVisualFrame
import com.aislebyte.mira.horror.ScreenArtifact
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.aislebyte.core.*
import com.aislebyte.mira.horror.HorrorVisualPolicy
import com.aislebyte.mira.ui.HorrorAtmosphere
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Synthetic director response; render its asymmetric pixel motif in the production Compose canvas. */
class DirectedMotifPlaybackTest {
    @get:Rule val ui = createComposeRule()

    @Test fun dimmingKeepsDraftFocusAndAllowsImmediateRecoveryByTouch() {
        val draft = mutableStateOf("")
        val opacity = mutableStateOf(0f)
        val frame = mutableStateOf(HorrorVisualFrame(artifact = ScreenArtifact.SCANLINES))
        ui.setContent {
            Box(Modifier.size(200.dp).background(Color.White).testTag("screen")) {
                BasicTextField(draft.value, { draft.value = it }, Modifier.testTag("draft"))
                Box(Modifier.align(Alignment.BottomEnd).size(48.dp).testTag("recover").clickable { opacity.value = 0f })
                SignalLossShade(frame.value, opacity.value, Modifier.fillMaxSize())
            }
        }
        fun brightness(): Float {
            val pixels = ui.onNodeWithTag("screen").captureToImage().toPixelMap()
            return pixels[pixels.width / 2, pixels.height / 2].red
        }
        val input = ui.onNodeWithTag("draft")
        input.performClick().performTextInput("draft")
        ui.runOnIdle { opacity.value = .96f }
        assertTrue(brightness() < .1f)
        input.assertIsFocused().performTextInput(" kept")
        input.assertTextEquals("draft kept")
        ui.onNodeWithTag("recover").performTouchInput { click() }
        assertTrue(brightness() > .95f)
        ui.onNodeWithTag("signal_loss_shade").assertDoesNotExist()
        input.assertIsFocused().assertTextEquals("draft kept")
        ui.runOnIdle { frame.value = HorrorVisualFrame(); opacity.value = .96f }
        assertTrue(brightness() > .95f)
    }

    @Test fun authoredPixelsAppearWithTheBeatAndClearAtRecovery() {
        val elapsed = mutableLongStateOf(0)
        val message = Message("m", 1, Role.MIRA, "Synthetic reply", Provider.SCRIPTED_DEMO)
        val prefs = DirectorPreferences(enabled = true, atmosphere = true, reducedMotion = false)
        val data = StoredData(stage = Stage.OBSESSION, consent = Consent(horror = true), intensity = 2,
            messages = listOf(message), nextEventSequence = 2)
        val plan = ScenePlan(SceneStyle.ECHO, listOf(SceneStep(SceneEffect.PAUSE, 600, SceneFace.SMILE, backdrop = true),
            SceneStep(SceneEffect.AVATAR_FREEZE, 600, SceneFace.STARE)), SceneDelivery.BRIGHT, "X" + "O".repeat(24))
        val proposal = StoryProposal(EventType.DIRECTED_SCENE, 1500, 2, plan)
        val envelope = EventEnvelope("scene", proposal, data.revision, 1, StorySource.SCRIPTED_DEMO,
            director = SceneRules.context(prefs, 2, EventTrigger.CHAT))
        val state = ChatState(data = data, loaded = true, effect = ActiveEffect(envelope, message.id), directorPreferences = prefs)
        ui.setContent {
            val moment = SceneTimeline.at(plan, proposal.durationMs, elapsed.longValue)
            val frame = HorrorVisualPolicy.frame(state, moment.phase, atmosphere = true, sceneEffect = moment.effect)
            Box(Modifier.size(180.dp).background(Color.Black).testTag("screen")) { HorrorAtmosphere(frame) }
        }
        val cell = with(ui.density) { 6.dp.toPx() }
        fun sample(col: Int): Color {
            val pixels = ui.onNodeWithTag("screen").captureToImage().toPixelMap()
            return pixels[(pixels.width - (6.5f - col) * cell).toInt(), (2.5f * cell).toInt()]
        }
        assertNotEquals(Color.Black, sample(0))
        assertEquals(Color.Black, sample(1))
        for (time in listOf(600L, 1200L, 1500L)) {
            ui.runOnIdle { elapsed.longValue = time }
            assertEquals(Color.Black, sample(0))
        }
    }
}
