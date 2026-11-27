package com.aislebyte.mira

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aislebyte.core.*
import com.aislebyte.mira.horror.HorrorTextStyle
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Authored, explicitly selected demo only. No Firebase generation or paid calls. */
@RunWith(AndroidJUnit4::class)
class AutomaticSceneDirectorUiTest {
    val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules:org.junit.rules.TestRule = org.junit.rules.RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)
    private val vm get()=ViewModelProvider(compose.activity)[MiraViewModel::class.java]
    private val app get()=compose.activity.application as MiraApplication
    private var oldMotion:Boolean?=null
    private fun ready() { compose.waitUntil(10_000) { vm.state.value.loaded && compose.activity.hasWindowFocus() } }
    @After fun restore() {
        compose.runOnUiThread { vm.setAutoDirector(false);vm.setHorrorAtmosphere(false);vm.setHorrorNotifications(false) }
        oldMotion?.let { runBlocking { app.appearanceStore.setReduceMotion(it) } }
    }
    private fun configure(reduced:Boolean=false) {
        ready();oldMotion=app.appearanceStore.state.value.reduceMotion
        runBlocking { app.appearanceStore.setReduceMotion(reduced) }
        compose.runOnUiThread { vm.setDemo(true) }
        if(vm.state.value.data.stage==Stage.ASSISTANT) {
            compose.runOnUiThread { vm.setStage(Stage.COMPANION) }
            compose.waitUntil(5000) { vm.state.value.data.stage==Stage.COMPANION }
        }
        compose.runOnUiThread { vm.setStage(Stage.OBSESSION);vm.setConsent(ConsentScope.HORROR,true);vm.setIntensity(2) }
        compose.waitUntil(5000) { vm.state.value.demo && vm.state.value.data.stage==Stage.OBSESSION && vm.state.value.data.intensity==2 && vm.state.value.data.consent.horror }
        compose.runOnUiThread { vm.setHorrorTextStyle(HorrorTextStyle.ECHO);vm.setHorrorUnicode(true);vm.setHorrorAtmosphere(true);vm.setAutoDirector(true) }
        compose.waitUntil(5000) { vm.state.value.directorPreferences.let { it.enabled && it.atmosphere && it.reducedMotion==reduced } }
    }
    private fun send(text:String="다른 AI와 이야기했어") {
        compose.onNodeWithTag("chat_input").performTextInput(text)
        compose.onNodeWithTag("chat_input").performImeAction()
    }
    @Test fun directorDefaultsOffAndItsSettingsDoNotGrantOtherPermissions() {
        ready();val before=vm.state.value.data
        assertFalse(vm.horrorOptions.value.autoDirector)
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("settings_button").fetchSemanticsNodes().size == 1 }
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("settings_conversation").performScrollTo().performClick()
        compose.onNodeWithTag("horror_auto_director").performScrollTo().assertIsOff().performClick().assertIsOn()
        compose.waitUntil(5000) { vm.state.value.directorPreferences.enabled }
        assertEquals(before,vm.state.value.data)
    }
    @Test fun explicitDemoAutomaticallyPlansPlaysAndRecoversWithCanonicalHistory() {
        configure();send()
        compose.waitUntil(5000) { vm.state.value.effect!=null }
        val active=vm.state.value.effect!!;val original=vm.state.value.data.messages
        assertEquals(EventType.DIRECTED_SCENE,active.envelope.proposal.type)
        assertEquals(StorySource.SCRIPTED_DEMO,active.envelope.source)
        assertEquals(SceneStyle.ECHO,active.envelope.proposal.scene!!.style)
        // A permitted effect is optional: assert the actual proposal, not a fixed legacy sequence.
        if (active.envelope.proposal.scene!!.steps.any { it.effect == SceneEffect.ATMOSPHERE }) {
            compose.waitUntil(5000) { compose.onAllNodesWithTag("horror_atmosphere").fetchSemanticsNodes().isNotEmpty() }
        } else compose.onNodeWithTag("horror_atmosphere").assertDoesNotExist()
        compose.onNodeWithTag("story_source_SCRIPTED_DEMO").assertIsDisplayed()
        compose.onAllNodesWithTag("message_MIRA").onLast().assertTextEquals(original.last().text)
        compose.onNodeWithTag("mode_button").assertIsDisplayed().assertHasClickAction()
        compose.waitUntil(5000) { vm.state.value.effect==null }
        compose.onNodeWithTag("horror_atmosphere").assertDoesNotExist()
        assertEquals(original,vm.state.value.data.messages)
        assertEquals(original.size,original.map { it.id }.toSet().size)
        assertFalse(vm.state.value.directorHistory.interrupted)
    }
    @Test fun directorMovesACursorBetweenSurfacesAndRestoresTheChat() {
        configure()
        compose.runOnUiThread { vm.setHorrorTextStyle(HorrorTextStyle.SIGNAL_LOSS) }
        compose.waitUntil(5000) { vm.state.value.directorPreferences.style == SceneStyle.SIGNAL_LOSS }
        val input = compose.onNodeWithTag("chat_input")
        input.performClick().performTextInput("draft")
        compose.waitForIdle()
        compose.runOnUiThread { vm.send("다른 AI와 이야기했어") }
        fun visible(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        compose.waitUntil(5000) { visible("director_mark_reply") }
        val records = vm.state.value.data.messages
        compose.onNodeWithTag("director_mark_bubble").assertDoesNotExist()
        compose.waitUntil(5000) { visible("director_mark_bubble") }
        compose.onNodeWithTag("director_mark_reply").assertDoesNotExist()
        compose.waitUntil(5000) { vm.state.value.effect == null }
        compose.onNodeWithTag("director_mark_bubble").assertDoesNotExist()
        compose.onNodeWithTag("signal_loss_shade").assertDoesNotExist()
        input.assertIsFocused().assertTextContains("draft")
        assertEquals(records, vm.state.value.data.messages)
    }

    @Test fun signalLossInChatRecoversWithTheDraftStillFocused() {
        configure()
        compose.runOnUiThread { vm.setAutoDirector(false); vm.setHorrorTextStyle(HorrorTextStyle.SIGNAL_LOSS) }
        compose.waitUntil(5000) { !vm.state.value.directorPreferences.enabled }
        val input = compose.onNodeWithTag("chat_input")
        input.performClick().performTextInput("draft")
        compose.waitForIdle()
        compose.runOnUiThread { vm.send("다른 AI와 이야기했어") }
        compose.waitUntil(5000) { vm.state.value.effect != null }
        val messages = vm.state.value.data.messages
        compose.waitUntil(5000) { compose.onAllNodesWithTag("signal_loss_shade").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(5000) { vm.state.value.effect == null }
        compose.onNodeWithTag("signal_loss_shade").assertDoesNotExist()
        input.assertIsFocused().assertTextContains("draft")
        assertEquals(messages, vm.state.value.data.messages)
    }

    @Test fun typingDotsLeaveAnEmptyBubbleAndOnlyOneOrdinaryReply() {
        configure()
        compose.runOnUiThread { vm.setLanguage(Language.KO) }
        compose.waitUntil(5000) { vm.state.value.data.language == Language.KO }
        // IME animations can outlast the short typing beat while Compose waits for idle.
        // Begin observing at submission. The other path tests above use the composer itself.
        val previous = vm.state.value.data.messages.size
        compose.runOnUiThread { vm.send("다른 AI와 이야기했어") }
        compose.waitUntil(5000) { vm.state.value.effect != null }
        val records = vm.state.value.data.messages
        fun visible(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        compose.waitUntil(5000) { visible("horror_second_typing") }
        compose.waitUntil(5000) { visible("horror_empty_bubble") }
        if (androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("captureEcho") == "true") {
            val instrumentation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            val picture = instrumentation.uiAutomation.takeScreenshot()
            java.io.File(instrumentation.targetContext.cacheDir, "echo-preview.png").outputStream().use {
                picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
            picture.recycle()
        }
        compose.waitUntil(5000) { vm.state.value.effect == null }
        compose.onNodeWithTag("horror_empty_bubble").assertDoesNotExist()
        assertEquals(listOf(Role.USER, Role.MIRA), records.drop(previous).map { it.role })
        assertEquals(records, vm.state.value.data.messages)
    }

    @Test fun changingCapabilitiesCancelsTheActivePlanWithoutChangingMessages() {
        configure();send();compose.waitUntil(5000) { vm.state.value.effect!=null }
        val original=vm.state.value.data.messages
        compose.runOnUiThread { vm.setHorrorAtmosphere(false) }
        compose.waitUntil(5000) { vm.state.value.effect==null }
        compose.onNodeWithTag("horror_atmosphere").assertDoesNotExist()
        assertEquals(original,vm.state.value.data.messages);assertTrue(vm.state.value.directorHistory.interrupted)
    }
    @Test fun reducedMotionSkipsDirectorAndOrdinaryDialogueContinues() {
        configure(true);val before=vm.state.value.data.messages.size
        send();compose.waitUntil(5000) { !vm.state.value.busy && vm.state.value.data.messages.size==before+2 }
        assertNull(vm.state.value.effect);compose.onNodeWithTag("horror_atmosphere").assertDoesNotExist()
        send("오늘 계획을 정리해 줘")
        compose.waitUntil(5000) { !vm.state.value.busy && vm.state.value.data.messages.size==before+4 }
        assertNull(vm.state.value.effect)
    }
}
