package com.aislebyte.mira

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aislebyte.mira.appearance.AppearanceStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DrawerAndTerminalCommandsUiTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)

    @After fun restoreDefaults() {
        val store = AppearanceStore(compose.activity)
        runBlocking { store.reset() }
    }

    private fun ready() {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("mode_button").fetchSemanticsNodes().any { SemanticsProperties.Disabled !in it.config }
        }
    }

    @Test fun terminalCommandsAutocompleteAndModeDrawersWorkEndToEnd() {
        val app = compose.activity.application as MiraApplication
        runBlocking { app.appearanceStore.reset() }
        ready()

        // Slash autocomplete appears when typing '/'
        compose.onNodeWithTag("chat_input").performTextInput("/")
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("terminal_command_suggestions").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("terminal_suggest_status").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("terminal_command_output").fetchSemanticsNodes().isNotEmpty()
        }

        // /clear empties transient terminal command output
        compose.onNodeWithTag("chat_input").performTextReplacement("/clear")
        compose.onNodeWithTag("send_button").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("terminal_command_output").fetchSemanticsNodes().isEmpty()
        }

        // Up-arrow history button recalls recent commands
        compose.onNodeWithTag("terminal_history_prev").assertIsDisplayed().performClick()
        compose.onNodeWithTag("chat_input").assertTextEquals("/clear")
        compose.onNodeWithTag("terminal_history_prev").performClick()
        compose.onNodeWithTag("chat_input").assertTextEquals("/status")

        // /chat switches to classic chatbot mode and opens classic drawer via menu button
        compose.onNodeWithTag("chat_input").performTextReplacement("/chat")
        compose.onNodeWithTag("send_button").performClick()
        compose.waitUntil(10_000) { !app.appearanceStore.state.value.terminalChat }
        assertFalse(app.appearanceStore.state.value.terminalChat)

        compose.onNodeWithTag("conversation_rooms_button").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("conversation_rooms").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("drawer_toggle_dark_mode").assertIsDisplayed().performClick()
        compose.waitUntil(10_000) { app.appearanceStore.state.value.editorTheme != null }

        compose.onNodeWithTag("drawer_switch_terminal").performClick()
        compose.waitUntil(10_000) { app.appearanceStore.state.value.terminalChat }
        assertTrue(app.appearanceStore.state.value.terminalChat)
    }
}
