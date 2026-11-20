package com.aislebyte.mira

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aislebyte.core.*
import java.text.Normalizer
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Uses public synthetic statements with the disclosed scripted provider, never a model API. */
@RunWith(AndroidJUnit4::class)
class DataUsabilityUiTest {
    val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules:org.junit.rules.TestRule = org.junit.rules.RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)
    private val vm get() = ViewModelProvider(compose.activity)[MiraViewModel::class.java]
    private fun ready() {
        compose.waitUntil(10_000) { vm.state.value.loaded && compose.activity.hasWindowFocus() }
    }
    private fun configure() {
        ready()
        compose.runOnUiThread { vm.setDemo(true) }
        compose.waitUntil(5000) { vm.state.value.demo }
        if (vm.state.value.data.consent.history) {
            compose.runOnUiThread { vm.setConsent(ConsentScope.HISTORY, false) }
            compose.waitUntil(5000) { !vm.state.value.data.consent.history }
        }
        if (vm.state.value.data.consent.appUsage) {
            compose.runOnUiThread { vm.setConsent(ConsentScope.APP_USAGE, false) }
            compose.waitUntil(5000) { !vm.state.value.data.consent.appUsage }
        }
    }
    private fun openMemories() {
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("open_memories").performScrollTo().performClick()
    }
    private fun saveStatement(text: String): Memory {
        val count = vm.state.value.data.memories.size
        compose.runOnUiThread { vm.send(text) }
        compose.waitUntil(10_000) { !vm.state.value.busy && vm.state.value.data.messages.any { it.role == Role.USER && it.text == text } }
        val id = vm.state.value.data.messages.last { it.role == Role.USER && it.text == text }.id
        compose.runOnUiThread { vm.remember(id) }
        compose.waitUntil(5000) { vm.state.value.data.memories.size == count + 1 }
        return vm.state.value.data.memories.last { it.sourceMessageId == id }
    }
    private fun seed(): Pair<Memory, Memory> {
        configure()
        compose.runOnUiThread { vm.setConsent(ConsentScope.HISTORY, true) }
        compose.waitUntil(5000) { vm.state.value.data.consent.history }
        compose.runOnUiThread { vm.setConsent(ConsentScope.MEMORY, true) }
        compose.waitUntil(5000) { vm.state.value.data.consent.memory }
        assertFalse(vm.state.value.data.consent.recall)
        return saveStatement("COFFEE는 오전에 마셔요") to saveStatement("화요일에는 운동해요")
    }
    @After fun clearSyntheticRecords() {
        if (vm.state.value.data.consent.history || vm.state.value.data.memories.isNotEmpty()) {
            compose.runOnUiThread { vm.setConsent(ConsentScope.HISTORY, false) }
            compose.waitUntil(5000) { !vm.state.value.data.consent.history && vm.state.value.data.memories.isEmpty() }
        }
    }

    @Test fun dataOverviewShowsPermissionsAndDemoHonestlyWithoutChangingThem() {
        configure()
        val before = vm.state.value.data
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("settings_data").performScrollTo().performClick()
        compose.onNodeWithTag("connection_inference_status").assertTextContains("스크립트 데모", substring = true)
        compose.onNodeWithTag("data_refresh_ai").performClick()
        compose.waitUntil(6000) { !vm.availabilityChecking.value }
        compose.onNodeWithTag("connection_memory_status").performScrollTo().assertTextContains("꺼짐", substring = true)
        compose.onNodeWithTag("connection_usage_status").performScrollTo().assertTextContains("앱 동의 꺼짐", substring = true)
        compose.onNodeWithTag("data_manage_memories").performScrollTo().performClick()
        compose.onNodeWithTag("settings_back").performClick()
        compose.onNodeWithTag("connection_inference_status").assertExists()
        assertEquals(before, vm.state.value.data)
        assertFalse(vm.voiceState.value.enabled)
    }

    @Test fun localMemorySearchWorksWithoutRecallConsentAndPreservesRecords() {
        val (coffee, exercise) = seed()
        val before = vm.state.value.data
        openMemories()
        compose.onNodeWithTag("memory_search").performTextInput("coffee")
        compose.onNodeWithTag("memory_${coffee.id}").assertExists()
        compose.onNodeWithTag("memory_${exercise.id}").assertDoesNotExist()
        compose.onNodeWithTag("memory_search").performTextReplacement(Normalizer.normalize("화요일", Normalizer.Form.NFD))
        compose.onNodeWithTag("memory_${exercise.id}").assertExists()
        compose.onNodeWithTag("memory_${coffee.id}").assertDoesNotExist()
        compose.onNodeWithTag("memory_search_clear").performClick()
        compose.onNodeWithTag("memory_${coffee.id}").assertExists()
        compose.onNodeWithTag("memory_${exercise.id}").assertExists()
        assertEquals(before, vm.state.value.data)
        assertFalse(vm.state.value.data.consent.recall)
    }

    @Test fun deletingAFilteredMemoryDeletesOnlyItsRecordAndKeepsOriginalChat() {
        val (coffee, exercise) = seed()
        val original = vm.state.value.data.messages
        openMemories()
        compose.onNodeWithTag("memory_search").performTextInput("coffee")
        compose.onNodeWithTag("forget_memory_${coffee.id}").performScrollTo().performClick()
        compose.waitUntil(5000) { vm.state.value.data.memories.none { it.id == coffee.id } }
        compose.onNodeWithTag("memory_search_empty").assertExists()
        compose.onNodeWithTag("memory_search_clear").performClick()
        compose.onNodeWithTag("memory_${exercise.id}").assertExists()
        assertEquals(listOf(exercise), vm.state.value.data.memories)
        assertEquals(original, vm.state.value.data.messages)
    }

    @Test fun correctingMemoryClosesEditorOnlyAfterCommittedSourceIsVisible() {
        val (coffee, exercise) = seed()
        openMemories()
        compose.onNodeWithTag("correct_memory_${coffee.id}").performScrollTo().performClick()
        compose.onNodeWithTag("memory_correction_input").performTextReplacement("보리차는 오후에 마셔요")
        compose.onNodeWithTag("memory_correction_save").performClick()
        compose.waitUntil(5000) { vm.state.value.data.memories.any { it.supersedes == coffee.id } }
        compose.onNodeWithTag("memory_correction_input").assertDoesNotExist()
        val data = vm.state.value.data
        val corrected = data.memories.single { it.supersedes == coffee.id }
        assertEquals("보리차는 오후에 마셔요", corrected.text)
        assertEquals(corrected.text, data.messages.single { it.id == corrected.sourceMessageId }.text)
        assertTrue(data.memories.contains(exercise))
    }
}
