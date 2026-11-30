package com.aislebyte.mira

import android.content.ClipboardManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aislebyte.core.*
import com.aislebyte.mira.horror.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Explicit scripted providers, synthetic conversation and dedicated test clipboard only. */
@RunWith(AndroidJUnit4::class)
class HorrorVarietyUiTest {
    val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules:org.junit.rules.TestRule = org.junit.rules.RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)
    private val vm get()=ViewModelProvider(compose.activity)[MiraViewModel::class.java]
    private val app get()=compose.activity.application as MiraApplication
    private var oldMotion:Boolean?=null
    private var copied=false
    private fun ready() { compose.waitUntil(10_000) { vm.state.value.loaded && compose.activity.hasWindowFocus() } }
    @After fun restore() {
        oldMotion?.let { runBlocking { app.appearanceStore.setReduceMotion(it) } }
        if (copied) compose.runOnUiThread { app.getSystemService(ClipboardManager::class.java).clearPrimaryClip() }
        compose.runOnUiThread { vm.setHorrorAtmosphere(false);vm.setHorrorNotifications(false) }
    }
    private fun beginEvent(reduced:Boolean) {
        ready();oldMotion=app.appearanceStore.state.value.reduceMotion
        runBlocking { app.appearanceStore.setReduceMotion(reduced) }
        compose.runOnUiThread { vm.setDemo(true);vm.setHorrorUnicode(true);vm.setHorrorTextStyle(HorrorTextStyle.ECHO) }
        if (vm.state.value.data.stage==Stage.ASSISTANT) {
            compose.runOnUiThread { vm.setStage(Stage.COMPANION) }
            compose.waitUntil(5000) { vm.state.value.data.stage==Stage.COMPANION }
        }
        compose.runOnUiThread { vm.setStage(Stage.OBSESSION);vm.setConsent(ConsentScope.HORROR,true);vm.setIntensity(2) }
        compose.waitUntil(5000) { vm.state.value.demo && vm.state.value.data.stage==Stage.OBSESSION && vm.state.value.data.consent.horror && vm.state.value.data.intensity==2 }
        // These checks cover the scene without the director that Glitch mode turns on.
        compose.runOnUiThread { vm.setAutoDirector(false);vm.setHorrorAtmosphere(true) }
        compose.waitUntil(5000) { !vm.state.value.directorPreferences.enabled }
        assertTrue("Arm optional artifacts after stage transitions revoke them",vm.horrorOptions.value.atmosphere)
        // Submit through the keyboard action, without racing the IME/large-font layout transition.
        compose.onNodeWithTag("chat_input").performTextInput("다른 AI와 이야기했어")
        compose.onNodeWithTag("chat_input").performImeAction()
        try { compose.waitUntil(5000) { vm.state.value.effect!=null } }
        catch (failure: Throwable) {
            val s=vm.state.value
            throw AssertionError("Synthetic event not observed: notice=${s.notice}, busy=${s.busy}, records=${s.data.messages.size}, stage=${s.data.stage}, intensity=${s.data.intensity}",failure)
        }
    }
    @Test fun styleAndAtmosphereSettingsPreservePermissionsAndConversation() {
        ready();val before=vm.state.value.data
        assertFalse(vm.horrorOptions.value.atmosphere)
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("settings_conversation").performScrollTo().performClick()
        compose.onNodeWithTag("horror_style_ECHO").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithTag("horror_atmosphere_option").performScrollTo().assertIsOff().performClick().assertIsOn()
        assertEquals(HorrorTextStyle.ECHO,vm.horrorOptions.value.textStyle);assertTrue(vm.horrorOptions.value.atmosphere)
        assertEquals(before,vm.state.value.data)
    }
    @Test fun activeArtifactsRecoverAndClipboardAndAccessibilityKeepCanonicalText() {
        beginEvent(false)
        compose.waitUntil(5000) { compose.onAllNodesWithTag("horror_atmosphere").fetchSemanticsNodes().isNotEmpty() }
        val original=vm.state.value.data.messages
        val target=original.last()
        compose.onAllNodesWithTag("message_MIRA").onLast().assertTextEquals(target.text)
        compose.onAllNodesWithTag("copy_response").onLast().performScrollTo().assertIsDisplayed().performClick();copied=true
        compose.waitUntil(3000) {
            var matches=false
            compose.runOnUiThread { matches=app.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString()==target.text }
            matches
        }
        compose.onNodeWithTag("mode_button").assertIsDisplayed().assertHasClickAction()
        compose.waitUntil(5000) { vm.state.value.effect==null }
        compose.onNodeWithTag("horror_atmosphere").assertDoesNotExist()
        assertEquals(original,vm.state.value.data.messages)
        assertEquals(original.map { it.id }.toSet().size,original.size)
    }
    @Test fun reducedMotionSuppressesEnabledArtifactsAndImmediateRecoveryWorks() {
        beginEvent(true)
        val original=vm.state.value.data.messages
        compose.onNodeWithTag("horror_atmosphere").assertDoesNotExist()
        compose.onAllNodesWithTag("message_MIRA").onLast().assertTextEquals(original.last().text)
        compose.onNodeWithTag("stop_effect").performClick()
        compose.waitUntil(5000) { vm.state.value.effect==null }
        assertEquals(original,vm.state.value.data.messages)
    }
}
