package com.aislebyte.mira

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.ViewModelProvider
import com.aislebyte.core.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatSmokeTest {
    val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules:org.junit.rules.TestRule = org.junit.rules.RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)
    private fun waitForChat() {
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("mode_button").fetchSemanticsNodes().any { SemanticsProperties.Disabled !in it.config } }
        compose.waitUntil(10_000) { compose.activity.hasWindowFocus() }
    }
    private fun enableDemo() {
        waitForChat()
        val vm = ViewModelProvider(compose.activity)[MiraViewModel::class.java]
        compose.runOnUiThread { vm.setLanguage(Language.KO) }
        compose.waitUntil(5000) { vm.state.value.data.language == Language.KO }
        compose.onNodeWithTag("mode_button").performClick()
        compose.onNodeWithTag("demo_switch").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("스크립트 데모 · 실제 AI 추론 아님").fetchSemanticsNodes().isNotEmpty() }
    }
    @Test fun explicitDemoCanSendAndIsLabeled() {
        enableDemo()
        compose.onNodeWithTag("chat_input").performTextInput("합성 UI 테스트")
        compose.onNodeWithText("스크립트 데모 · 실제 AI 추론 아님").assertIsDisplayed()
        compose.onNodeWithTag("send_button").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithTag("provider_SCRIPTED_DEMO").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("provider_SCRIPTED_DEMO").assertIsDisplayed()
        compose.onAllNodesWithTag("message_USER").onLast().assertTextEquals("합성 UI 테스트")
        val answer = compose.onAllNodesWithTag("message_MIRA").onLast().fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("") { it.text }
        compose.onAllNodesWithTag("copy_response").onLast().performScrollTo().performClick()
        compose.waitUntil(5000) { compose.activity.hasWindowFocus() }
        compose.runOnUiThread {
            val clipboard = compose.activity.getSystemService(android.content.ClipboardManager::class.java)
            val clip = clipboard.primaryClip
            org.junit.Assert.assertNotNull("The copied response should be available while the app is focused", clip)
            org.junit.Assert.assertEquals(answer, clip!!.getItemAt(0).text.toString())
        }
    }
    @Test fun demoDisclaimerStaysReadableInBothLayoutsAndLanguages() {
        enableDemo()
        val activity = compose.activity
        val app = activity.application as MiraApplication
        val vm = ViewModelProvider(activity)[MiraViewModel::class.java]
        try {
            for (terminal in listOf(true, false)) for (language in Language.entries) {
                runBlocking { app.appearanceStore.setTerminalChat(terminal) }
                compose.runOnUiThread { vm.setLanguage(language) }
                val label = if (language == Language.KO) "스크립트 데모 · 실제 AI 추론 아님" else "Scripted demo · no AI inference"
                val pane = if (terminal) "terminal_pinned_avatar_pane" else "classic_pinned_avatar_bar"
                compose.waitUntil(5000) {
                    compose.onAllNodesWithTag(pane).fetchSemanticsNodes().isNotEmpty() &&
                        compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
                }
                val node = compose.onNodeWithText(label).assertIsDisplayed()
                val results = mutableListOf<TextLayoutResult>()
                node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
                val layout = results.single()
                val case = "terminal=$terminal $language"
                assertFalse("Clipped vertically: $case", layout.didOverflowHeight)
                assertTrue("Ellipsized: $case", (0 until layout.lineCount).none { layout.isLineEllipsized(it) })
                assertEquals("Truncated: $case", label.length, layout.getLineEnd(layout.lineCount - 1))
                assertTrue("Hidden by its container: $case", node.fetchSemanticsNode().boundsInRoot.height >= layout.size.height - 1)
            }
        } finally {
            runBlocking { app.appearanceStore.setTerminalChat(true) }
            compose.runOnUiThread { vm.setLanguage(Language.KO) }
        }
    }

    @Test fun retryReplacesTheLatestAnswerWithoutDuplicatingTheQuestion() {
        enableDemo()
        val vm = ViewModelProvider(compose.activity)[MiraViewModel::class.java]
        compose.onNodeWithTag("chat_input").performTextInput("합성 질문 다시 답변")
        compose.onNodeWithTag("send_button").performClick()
        compose.waitUntil(5000) { vm.state.value.replyRetryTarget?.previousReplyId != null }
        val before = vm.state.value.data.messages
        compose.onNodeWithTag("retry_reply").performScrollTo().performClick()
        compose.waitUntil(5000) {
            !vm.state.value.busy && vm.state.value.data.messages.lastOrNull()?.id != before.last().id
        }
        assertEquals(before.size, vm.state.value.data.messages.size)
        assertEquals(before.dropLast(1), vm.state.value.data.messages.dropLast(1))
        assertEquals(before.last().turn, vm.state.value.data.messages.last().turn)
        assertEquals(Provider.SCRIPTED_DEMO, vm.state.value.data.messages.last().provider)
        assertNull(vm.state.value.effect)
    }

    @Test fun jealousyDemoSequenceAutomaticallyRecovers() {
        enableDemo()
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("settings_conversation").performScrollTo().performClick()
        val glitch = compose.onNodeWithTag("chat_mode_GLITCH")
        glitch.performClick()
        compose.waitUntil(5000) { glitch.fetchSemanticsNode().config[SemanticsProperties.Selected] }
        compose.onNodeWithTag("intensity_1").performScrollTo().performClick()
        compose.onNodeWithTag("settings_close").performClick()
        compose.onNodeWithTag("chat_input").performTextInput("다른 AI와 이야기했어")
        compose.onNodeWithTag("send_button").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithTag("stop_effect").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("story_source_SCRIPTED_DEMO").assertIsDisplayed()
        lateinit var original: List<Message>
        compose.runOnIdle {
            original = ViewModelProvider(compose.activity)[MiraViewModel::class.java].state.value.data.messages
            assertEquals(listOf(Role.USER, Role.MIRA), original.map { it.role })
            assertEquals(2, original.map { it.id }.distinct().size)
            assertTrue(original.none { it.text.contains("⟦̷") })
        }
        compose.waitUntil(5000) { compose.onAllNodesWithTag("stop_effect").fetchSemanticsNodes().isEmpty() }
        compose.onAllNodesWithTag("message_MIRA").onLast().assertTextEquals("그래? 써 보니까 어땠어?")
        compose.onNodeWithTag("chat_input").performTextInput("오늘 할 일을 같이 정리하자")
        compose.onNodeWithTag("send_button").performClick()
        compose.waitUntil(5000) { ViewModelProvider(compose.activity)[MiraViewModel::class.java].state.value.data.messages.size == 4 }
        compose.runOnIdle {
            val state = ViewModelProvider(compose.activity)[MiraViewModel::class.java].state.value
            assertEquals(original, state.data.messages.take(2))
            val firstTurn = original.first().turn
            assertEquals(listOf(firstTurn, firstTurn, firstTurn + 1, firstTurn + 1), state.data.messages.map { it.turn })
            assertEquals(4, state.data.messages.map { it.id }.distinct().size)
            assertNull(state.effect)
        }
    }
    @Test fun anIncomingReplyKeepsOlderMessagesInViewUntilJumpToLatest() {
        waitForChat()
        val vm = ViewModelProvider(compose.activity)[MiraViewModel::class.java]
        compose.runOnUiThread {
            vm.setStage(Stage.ASSISTANT)
            vm.setDemo(true)
        }
        compose.waitUntil(5000) { vm.state.value.demo && vm.state.value.data.stage == Stage.ASSISTANT }
        fun appendSample(text: String) {
            val size = vm.state.value.data.messages.size
            compose.runOnUiThread { vm.send(text) }
            compose.waitUntil(5000) {
                vm.state.value.data.messages.size == size + 2 && !vm.state.value.busy
            }
        }
        val portrait = compose.onNodeWithTag("mira_avatar", useUnmergedTree = true)
        val timeline = compose.onNodeWithTag("conversation_list")
        val initialBounds = portrait.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(initialBounds.bottom <= timeline.fetchSemanticsNode().boundsInRoot.top)
        repeat(17) { appendSample("Sample turn ${it + 1}") }
        compose.onNodeWithText("Sample turn 17").assertIsDisplayed()
        assertEquals(initialBounds, portrait.assertIsDisplayed().fetchSemanticsNode().boundsInRoot)
        repeat(2) { timeline.performTouchInput { swipeDown(durationMillis = 420) } }
        compose.onNodeWithText("Sample turn 17").assertIsNotDisplayed()
        assertEquals(initialBounds, portrait.assertIsDisplayed().fetchSemanticsNode().boundsInRoot)

        compose.onNodeWithTag("chat_input").performClick()
        appendSample("A newly arriving reply")
        compose.onNodeWithText("A newly arriving reply").assertIsNotDisplayed()
        compose.onNodeWithTag("scroll_to_latest").assertIsDisplayed().performClick()
        compose.onNodeWithText("A newly arriving reply").assertIsDisplayed()
        compose.onNodeWithTag("scroll_to_latest").assertDoesNotExist()
    }

    @Test fun starterPromptFillsDraftWithoutSending() {
        waitForChat()
        val vm = ViewModelProvider(compose.activity)[MiraViewModel::class.java]
        val expectedDraft = when (vm.state.value.data.language) {
            Language.KO -> "오늘 하루를 정리하고 싶어"
            Language.EN -> "I'd like to talk about my day"
        }
        compose.onNodeWithTag("starter_check_in").performScrollTo().performClick()
        compose.onNodeWithTag("chat_input").assertTextEquals(expectedDraft)
        compose.onNodeWithTag("starter_check_in").assertDoesNotExist()
        compose.onNodeWithTag("send_button").assertIsEnabled()
        compose.onAllNodesWithTag("message_USER").assertCountEquals(0)
        compose.onAllNodesWithTag("message_MIRA").assertCountEquals(0)
    }

    @Test fun draftLimitFeedbackPreservesUnicodeAndNeverSendsAutomatically() {
        waitForChat()
        compose.onNodeWithTag("draft_counter").assertDoesNotExist()
        val draft = "가".repeat(988) + "🙂"
        compose.onNodeWithTag("chat_input").performTextInput(draft)
        compose.onNodeWithTag("draft_counter").assertTextEquals("990 / 1000")
        compose.onNodeWithTag("chat_input").performTextInput("나".repeat(10))
        compose.onNodeWithTag("draft_counter").assertTextEquals("1000 / 1000")
        compose.onNodeWithTag("chat_input").performTextInput("다")
        compose.onNodeWithTag("chat_input").assertTextEquals(draft + "나".repeat(10))
        compose.onNodeWithTag("send_button").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("settings_close").performClick()
        compose.onNodeWithTag("chat_input").assertTextEquals(draft + "나".repeat(10))
        compose.onAllNodesWithTag("message_USER").assertCountEquals(0)
        compose.onAllNodesWithTag("message_MIRA").assertCountEquals(0)
    }
    @Test fun settingsLanguageAndKeyboardKeepControlsUsable() {
        waitForChat()
        val vm = ViewModelProvider(compose.activity)[MiraViewModel::class.java]
        val originalLanguage = vm.state.value.data.language
        try {
            compose.onNodeWithTag("settings_button").performClick()
            compose.onNodeWithTag("settings_language").performScrollTo().performClick()
            compose.onNodeWithTag("language_EN").performClick()
            compose.waitUntil(5000) { vm.state.value.data.language == Language.EN }
            compose.onNodeWithTag("settings_close").performClick()
            compose.onNodeWithTag("settings_button").assertContentDescriptionEquals("Settings")
            compose.onNodeWithTag("chat_input").performClick().performTextInput("Hello MIRA")
            compose.onNodeWithTag("chat_input").assertIsDisplayed().assertTextEquals("Hello MIRA")
            compose.onNodeWithTag("mira_avatar", useUnmergedTree = true).assertIsDisplayed()
            compose.onNodeWithTag("send_button").assertIsDisplayed().assertIsEnabled()
            compose.onNodeWithTag("settings_button").assertIsDisplayed()
            compose.onNodeWithTag("exit_button").assertDoesNotExist()
            compose.onNodeWithTag("mode_button").performClick()
            compose.onNodeWithTag("menu_exit").assertIsDisplayed().assertHasClickAction()
        } finally {
            compose.runOnUiThread {
                compose.activity.window.insetsController?.hide(android.view.WindowInsets.Type.ime())
                vm.setLanguage(originalLanguage)
            }
            compose.waitUntil(5000) { vm.state.value.data.language == originalLanguage }
        }
    }
}
