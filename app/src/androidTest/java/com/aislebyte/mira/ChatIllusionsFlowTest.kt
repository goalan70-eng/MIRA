package com.aislebyte.mira

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.aislebyte.core.ChatMode
import com.aislebyte.core.Role
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

class ChatIllusionsFlowTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: org.junit.rules.TestRule = RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)

    @Test fun typingSceneInGlitchChatNeverWritesTheGhostToHistory() {
        val vm = ViewModelProvider(compose.activity)[MiraViewModel::class.java]
        compose.waitUntil(20000) { vm.state.value.loaded && compose.activity.hasWindowFocus() }
        compose.runOnUiThread { vm.setDemo(true); vm.setChatMode(ChatMode.GLITCH) }
        compose.waitUntil(8000) { vm.state.value.demo && vm.state.value.data.chatMode == ChatMode.GLITCH }
        compose.runOnUiThread { vm.setIntensity(2); vm.setAutoDirector(false); vm.setHorrorUnicode(true) }
        compose.waitUntil(5000) { vm.state.value.data.intensity == 2 }
        val count = vm.state.value.data.messages.size
        compose.runOnUiThread { vm.send("Hello MIRA") }
        compose.waitUntil(15000) { !vm.state.value.busy && vm.state.value.data.messages.size >= count + 2 && vm.state.value.data.messages.lastOrNull()?.role == Role.MIRA }
        val before = vm.state.value.data.messages.toList()
        val field = compose.onNodeWithTag("chat_input")
        field.performClick()
        field.performTextReplacement("my")
        field.assertTextEquals("my")
        compose.waitForIdle()
        compose.runOnIdle {
            assertTrue(vm.state.value.effect == null)
            assertFalse(vm.state.value.directorPreferences.enabled)
            assertTrue(vm.horrorOptions.value.unicode)
            assertFalse(vm.appearance.value.reduceMotion)
            assertTrue(compose.activity.hasWindowFocus())
        }
        try {
            compose.mainClock.autoAdvance = false
            field.performTextInput(" own words")
            compose.mainClock.advanceTimeBy(96)
            compose.onNodeWithTag("phantom_draft",useUnmergedTree = true).assertExists()
            assertEquals(before, vm.state.value.data.messages)
            compose.mainClock.advanceTimeBy(1200)
            compose.onNodeWithTag("phantom_draft",useUnmergedTree = true).assertDoesNotExist()
        } finally { compose.mainClock.autoAdvance = true }
        field.assertTextEquals("my own words")
        compose.onNodeWithTag("send_button").performClick()
        compose.waitUntil(15000) { !vm.state.value.busy && vm.state.value.data.messages.size >= before.size + 2 }
        val added = vm.state.value.data.messages.drop(before.size)
        assertEquals(listOf("my own words"), added.filter { it.role == Role.USER }.map { it.text })
        assertEquals(before, vm.state.value.data.messages.take(before.size))
    }
}
