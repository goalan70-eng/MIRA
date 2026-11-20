package com.aislebyte.mira

import android.os.ParcelFileDescriptor
import android.provider.Settings
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IntegratedMotionTest {
    val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules:org.junit.rules.TestRule = org.junit.rules.RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MiraApplication
    private val vm by lazy { ViewModelProvider(compose.activity)[MiraViewModel::class.java] }
    @After fun resetMotion() = runBlocking { app.appearanceStore.setReduceMotion(false) }
    private fun prepareDemo() {
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("mode_button").fetchSemanticsNodes().any { SemanticsProperties.Disabled !in it.config } }
        compose.waitUntil(10_000) { compose.activity.hasWindowFocus() }
        compose.onNodeWithTag("mode_button").performClick(); compose.onNodeWithTag("demo_switch").performClick()
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("settings_conversation").performScrollTo().performClick()
        compose.onNodeWithTag("stage_COMPANION").performClick()
        compose.waitUntil(5000) { compose.onNodeWithTag("stage_COMPANION").fetchSemanticsNode().config[SemanticsProperties.Selected] }
        compose.onNodeWithTag("stage_OBSESSION").performClick()
        compose.onNodeWithTag("intensity_1").performScrollTo().performClick()
        val horror = compose.onNodeWithTag("consent_horror").performScrollTo()
        if (horror.fetchSemanticsNode().config[SemanticsProperties.ToggleableState] != ToggleableState.On) horror.performClick()
        compose.waitUntil(5000) {
            val state = vm.state.value
            state.demo && state.data.stage == Stage.OBSESSION && state.data.intensity == 1 && state.data.consent.horror
        }
        compose.onNodeWithTag("settings_close").performClick()
    }
    private fun trigger() {
        compose.onNodeWithTag("chat_input").performTextInput("다른 AI와 이야기했어")
        compose.onNodeWithTag("chat_input").performImeAction()
        compose.waitUntil(5000) { vm.state.value.effect != null }
        compose.onNodeWithTag("stop_effect").assertIsDisplayed()
    }
    private fun assertReadableReducedEvent() {
        val data = vm.state.value.data
        val original = data.messages.last().text
        val description = if (data.language == Language.KO) "허구의 이야기 연출 중 · 모션 감소"
            else "Fictional story event · reduced motion"
        compose.onNodeWithTag("mira_avatar", useUnmergedTree = true).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, description)
        )
        compose.onAllNodesWithTag("message_MIRA").onLast().assertTextEquals(original)
        compose.waitUntil(5000) { compose.onAllNodesWithTag("stop_effect").fetchSemanticsNodes().isEmpty() }
        compose.onAllNodesWithTag("message_MIRA").onLast().assertTextEquals(original)
        assertTrue(vm.state.value.data.messages.none { it.text.contains("⟦̷") })
    }
    @Test fun userReducedMotionKeepsReactionReadableAndAutomaticallyRecovers() {
        runBlocking { app.appearanceStore.setReduceMotion(true) }
        prepareDemo(); trigger(); assertReadableReducedEvent()
    }
    @Test fun stageControlsRemainUsableDuringAnEvent() {
        prepareDemo()
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("settings_conversation").performScrollTo().performClick()
        val stage = compose.onNodeWithTag("stage_COMPANION").assertIsDisplayed()
        // Open the controls first so time spent navigating menus cannot consume the 2.4 s scene.
        compose.runOnUiThread { vm.send("다른 AI와 이야기했어") }
        compose.waitUntil(5000) { vm.state.value.effect != null }
        val original = vm.state.value.data.messages
        stage.performSemanticsAction(SemanticsActions.OnClick) { click ->
            assertNotNull("The scene must still be active when switching stage", vm.state.value.effect)
            assertTrue(click())
        }
        compose.waitUntil(5000) { vm.state.value.data.stage == Stage.COMPANION && vm.state.value.effect == null }
        compose.onNodeWithTag("settings_close").performClick()
        assertEquals(original, vm.state.value.data.messages)
        compose.onNodeWithTag("chat_input").assertIsEnabled()
        compose.onNodeWithTag("exit_button").assertIsDisplayed()
    }
    @Test fun androidAnimationOffIsObservedWithoutChangingTheUserPreference() {
        val originalScale = Settings.Global.getFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        fun setScale(value: Float) {
            val command = "settings put global animator_duration_scale $value"
            ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)).use { it.readBytes() }
        }
        runBlocking { app.appearanceStore.setReduceMotion(false) }
        try {
            prepareDemo(); setScale(0f); trigger(); assertReadableReducedEvent()
            assertFalse(app.appearanceStore.state.value.reduceMotion)
        } finally { setScale(originalScale) }
    }
}
