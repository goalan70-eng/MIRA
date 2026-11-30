package com.aislebyte.mira

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.*
import com.aislebyte.mira.horror.HorrorOptions
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Public synthetic conversations and explicit scripted providers only. */
@RunWith(AndroidJUnit4::class)
class Stage3HorrorUiTest {
    val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules:org.junit.rules.TestRule = org.junit.rules.RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)
    private val vm get()=ViewModelProvider(compose.activity)[MiraViewModel::class.java]
    private val app get()=compose.activity.application as MiraApplication
    private var originalMotion:Boolean?=null
    private fun ready() { compose.waitUntil(10_000) { vm.state.value.loaded && compose.activity.hasWindowFocus() } }
    @After fun restore() { originalMotion?.let { runBlocking { app.appearanceStore.setReduceMotion(it) } };compose.runOnUiThread { vm.setHorrorNotifications(false) } }
    @Test fun sessionOptionsDefaultOffAndTheAutomaticOnesHaveNoSwitch() {
        ready();assertEquals(HorrorOptions(),vm.horrorOptions.value)
        val before=vm.state.value.data
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("settings_conversation").performScrollTo().performClick()
        compose.onNodeWithTag("horror_automatic_summary").performScrollTo().assertIsDisplayed()
        for (removed in listOf("horror_close_up", "horror_auto_portraits", "horror_unicode", "horror_auto_director"))
            compose.onNodeWithTag(removed).assertDoesNotExist()
        compose.onNodeWithTag("horror_notifications").performScrollTo().assertIsOff()
        assertEquals(before,vm.state.value.data)
    }
    @Test fun horrorSettingsShowInactiveHintsForNormalModeAndReducedMotion() {
        ready()
        originalMotion = app.appearanceStore.state.value.reduceMotion
        runBlocking { app.appearanceStore.setReduceMotion(true) }
        compose.runOnUiThread { vm.setChatMode(ChatMode.NORMAL); vm.setHorrorCloseUp(true) }
        compose.waitUntil(5_000) { vm.state.value.data.chatMode == ChatMode.NORMAL && vm.horrorOptions.value.closeUp && vm.state.value.directorPreferences.reducedMotion }
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("settings_conversation").performScrollTo().performClick()
        compose.onNodeWithTag("horror_requires_glitch_hint").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("horror_reduced_motion_hint").performScrollTo().assertIsDisplayed()

        compose.runOnUiThread { vm.setChatMode(ChatMode.GLITCH) }
        runBlocking { app.appearanceStore.setReduceMotion(false) }
        compose.waitUntil(5_000) { vm.state.value.data.chatMode == ChatMode.GLITCH && !vm.state.value.directorPreferences.reducedMotion }
        compose.onNodeWithTag("horror_requires_glitch_hint").assertDoesNotExist()
        compose.onNodeWithTag("horror_reduced_motion_hint").assertDoesNotExist()
    }
    @Test fun reducedMotionSuppressesCloseUpAndUnicodeOffKeepsCanonicalDialogue() {
        ready();originalMotion=app.appearanceStore.state.value.reduceMotion
        runBlocking { app.appearanceStore.setReduceMotion(true) }
        compose.runOnUiThread { vm.setDemo(true);vm.setHorrorCloseUp(true);vm.setHorrorUnicode(false) }
        compose.waitUntil(5000) { vm.state.value.demo }
        if (vm.state.value.data.stage==Stage.ASSISTANT) {
            compose.runOnUiThread { vm.setStage(Stage.COMPANION) }
            compose.waitUntil(5000) { vm.state.value.data.stage==Stage.COMPANION }
        }
        compose.runOnUiThread { vm.setStage(Stage.OBSESSION);vm.setConsent(ConsentScope.HORROR,true);vm.setIntensity(2) }
        compose.waitUntil(5000) { vm.state.value.data.stage==Stage.OBSESSION && vm.state.value.data.consent.horror && vm.state.value.data.intensity==2 }
        compose.runOnUiThread { vm.setAutoDirector(false);vm.setHorrorUnicode(false) }
        compose.waitUntil(5000) { !vm.state.value.directorPreferences.enabled }
        compose.onNodeWithTag("chat_input").performTextInput("다른 AI와 이야기했어")
        compose.onNodeWithTag("send_button").performClick()
        compose.waitUntil(5000) { vm.state.value.effect!=null }
        val original=vm.state.value.data.messages
        compose.onNodeWithTag("avatar_close_up").assertDoesNotExist()
        compose.onAllNodesWithTag("message_MIRA").onLast().assertTextEquals(original.last().text)
        compose.waitUntil(5000) { vm.state.value.effect==null }
        assertEquals(original,vm.state.value.data.messages)
        compose.onNodeWithTag("mode_button").assertIsDisplayed().assertHasClickAction()
    }
    @Test fun stopControlsRevokeExtraEffectsBeforeAsyncStorageCompletes() {
        assumeTrue("Dedicated notification test device required",InstrumentationRegistry.getArguments().getString("verifyHorrorNotifications")=="true")
        if (android.os.Build.VERSION.SDK_INT>=33) InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(app.packageName,android.Manifest.permission.POST_NOTIFICATIONS)
        ready()
        compose.runOnUiThread {
            fun arm() { vm.setHorrorCloseUp(true);vm.setHorrorNotifications(true);vm.setHorrorAtmosphere(true);vm.setAutoDirector(true);assertTrue(vm.horrorOptions.value.outsideNotifications);assertTrue(vm.horrorOptions.value.atmosphere);assertTrue(vm.horrorOptions.value.autoDirector) }
            fun stopped() { assertFalse(vm.horrorOptions.value.closeUp);assertFalse(vm.horrorOptions.value.outsideNotifications);assertFalse(vm.horrorOptions.value.atmosphere);assertFalse(vm.horrorOptions.value.autoDirector) }
            arm();vm.setConsent(ConsentScope.HORROR,false);stopped()
            arm();vm.setStage(Stage.ASSISTANT);stopped()
            arm();vm.setIntensity(0);stopped()
            arm();vm.clear();stopped()
        }
        compose.waitUntil(5000) { vm.state.value.data.stage==Stage.ASSISTANT && !vm.state.value.data.consent.horror && vm.state.value.data.intensity==0 && vm.state.value.data.messages.isEmpty() }
    }
}
