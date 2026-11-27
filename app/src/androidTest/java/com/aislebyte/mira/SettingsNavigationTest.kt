package com.aislebyte.mira

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.accessibilityservice.AccessibilityService
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inspector.WindowInspector
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.*
import com.aislebyte.mira.appearance.AppearanceStyle
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** UI navigation and consent tests; no real or mocked model calls are needed. */
@RunWith(AndroidJUnit4::class)
class SettingsNavigationTest {
    @Test fun chatLogRequestPreviewsMaskedTextWithoutWritingItToConversation() {
        compose.waitUntil(10_000) { vm.state.value.loaded && compose.activity.hasWindowFocus() }
        val before = vm.state.value.data.messages
        compose.onNodeWithTag("chat_input").performTextReplacement("로그에서 개인정보를 가려줘")
        compose.onNodeWithTag("chat_input").performImeAction()
        compose.onNodeWithTag("log_input").performScrollTo().performTextInput("line 12 test@example.org")
        compose.onNodeWithTag("log_review").performScrollTo().performClick()
        compose.waitUntil(30_000) {
            compose.onAllNodesWithTag("rewrite_preview").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("rewrite_preview").assertTextContains("line 12", substring = true)
        compose.onNodeWithTag("rewrite_preview").assert(hasText("test@example.org", substring = true).not())
        assertEquals(before, vm.state.value.data.messages)
    }

    @Test fun notificationBriefingOpensWithoutGrantingAccessOrReadingAlerts() {
        open()
        compose.onNodeWithTag("open_briefing").performScrollTo().performClick()
        compose.onNodeWithTag("briefing_disclosure").assertExists()
        compose.onNodeWithTag("briefing_enable").assertExists()
        compose.onNodeWithTag("settings_back").performClick()
        compose.onNodeWithTag("settings_home").assertExists()
    }

    @Test fun nestedPrivacyReturnsToDataAndPreservesParentAcrossMemorySheet() {
        open()
        compose.onNodeWithTag("settings_data").performScrollTo().performClick()
        compose.onNodeWithTag("data_privacy_settings").performScrollTo().performClick()
        val korean = vm.state.value.data.language == Language.KO
        compose.onNodeWithTag("consent_history").assertTextContains(
            if (korean) "끄면 대화·기억 삭제" else "turning off deletes chat and memories", substring = true)
        compose.onNodeWithTag("consent_memory").assertTextContains(
            if (korean) "끄면 저장된 기억 삭제" else "turning off deletes saved memories", substring = true)
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.waitForIdle(250, 5000)
        assertTrue(automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
        compose.waitUntil(5000) { compose.onAllNodesWithTag("connection_inference_status").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("data_manage_memories").performScrollTo().performClick()
        compose.onNodeWithTag("settings_back").performClick()
        compose.onNodeWithTag("data_privacy_settings").performScrollTo().performClick()
        compose.onNodeWithTag("settings_back").performClick()
        compose.onNodeWithTag("connection_inference_status").assertExists()
        compose.onNodeWithTag("settings_back").performClick()
        compose.onNodeWithTag("settings_home").assertExists()
    }
    val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules:org.junit.rules.TestRule = org.junit.rules.RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)
    private val vm get() = ViewModelProvider(compose.activity)[MiraViewModel::class.java]
    private fun open() {
        compose.waitUntil(10_000) { vm.state.value.loaded && compose.activity.hasWindowFocus() }
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("settings_home").assertExists()
    }

    @Test fun restoredCloudSceneClockBlocksPlaybackAfterReopening() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "test-cloud-spacing-" + java.util.UUID.randomUUID()
        val isolated = object : android.content.ContextWrapper(base) {
            override fun getSharedPreferences(ignored: String, mode: Int) = base.getSharedPreferences(name, mode)
        }
        try {
            val first = com.aislebyte.mira.horror.cloudSceneSpacing(isolated)
            assertEquals(5, first.minutes.value)
            assertTrue(first.tryStart())
            first.setMinutes(30)
            val reopened = com.aislebyte.mira.horror.cloudSceneSpacing(isolated)
            assertEquals(30, reopened.minutes.value)
            assertFalse(reopened.tryStart())
        } finally {
            base.deleteSharedPreferences(name)
        }
    }

    @Test fun cloudSceneIntervalCanBeSelectedAndRestored() {
        open()
        val old = vm.cloudSceneInterval.value
        val minutes = if (old == 15) 30 else 15
        try {
            compose.onNodeWithTag("settings_conversation").performScrollTo().performClick()
            val option = compose.onNodeWithTag("cloud_scene_interval_$minutes")
            option.performScrollTo().performClick()
            option.assertIsSelected()
            val restored = com.aislebyte.mira.horror.cloudSceneSpacing(compose.activity)
            assertEquals(minutes, restored.minutes.value)
        } finally {
            compose.runOnUiThread { vm.setCloudSceneInterval(old) }
        }
    }

    @Test fun browsingAndSystemBackPreserveTheDraftAndConversation() {
        compose.waitUntil(10_000) { vm.state.value.loaded && compose.activity.hasWindowFocus() }
        compose.onNodeWithTag("chat_input").performTextInput("전송하지 않은 합성 초안")
        val before = vm.state.value.data
        open()
        compose.onNodeWithTag("settings_conversation").performScrollTo().performClick()
        compose.onNodeWithTag("chat_mode_${before.chatMode.name}").assertIsSelected()
        // Compose idleness does not imply that the native dialog has focus or the IME hide animation has finished.
        compose.waitUntil(10_000) {
            var ready=false
            compose.runOnUiThread {
                ready=WindowInspector.getGlobalWindowViews().any { view ->
                    view !== compose.activity.window.decorView && view.hasWindowFocus() &&
                        view.rootWindowInsets?.isVisible(WindowInsets.Type.ime())==false
                }
            }
            ready
        }
        // Request one native Back only after it will navigate the dialog instead of dismissing the IME.
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.waitForIdle(250, 5000)
        assertTrue(automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
        compose.waitUntil(5000) { compose.onAllNodesWithTag("settings_home").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("settings_home").assertExists()
        compose.onNodeWithTag("settings_close").performClick()
        compose.onNodeWithTag("chat_input").assertTextContains("전송하지 않은 합성 초안")
        assertEquals(before, vm.state.value.data)
    }

    @Test fun linkedSettingsUseTheSameHeaderAndBackToSettings() {
        open()
        val korean = vm.state.value.data.language == Language.KO
        val pages = listOf(
            "open_appearance" to if (korean) "화면 및 글꼴" else "Appearance",
            "open_avatar" to if (korean) "MIRA 아바타" else "MIRA avatar",
            "settings_voice" to if (korean) "음성 대화" else "Voice chat",
            "open_memories" to if (korean) "기억 관리" else "Manage memories",
            "open_usage" to if (korean) "다른 AI 앱 사용정보" else "Other AI app usage",
        )
        pages.forEach { (entry, title) ->
            val row = compose.onNodeWithTag(entry).performScrollTo().fetchSemanticsNode()
            val openPage = requireNotNull(row.config[SemanticsActions.OnClick].action)
            compose.runOnIdle {
                openPage()
                openPage() // Both taps can arrive before the destination is drawn.
            }
            compose.onNodeWithTag("settings_title").assertTextEquals(title)
            compose.onNodeWithTag("settings_close").assertIsDisplayed()
            compose.onNodeWithTag("settings_back").assertIsDisplayed().performClick()
            compose.onNodeWithTag("settings_home").assertExists()
            compose.onNodeWithTag(entry).assertIsDisplayed()
        }
    }

    @Test fun voiceSettingsSurviveRecreationAndChatVoiceClosesToChat() {
        open()
        compose.onNodeWithTag("settings_voice").performScrollTo().performClick()
        compose.onNodeWithTag("settings_back").assertIsDisplayed()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("settings_back").assertIsDisplayed().performClick()
        compose.onNodeWithTag("settings_home").assertExists()
        compose.onNodeWithTag("settings_close").performClick()
        compose.onNodeWithTag("open_voice").performClick()
        compose.onNodeWithTag("voice_close").performClick()
        compose.onNodeWithTag("settings_home").assertDoesNotExist()
        compose.onNodeWithTag("chat_input").assertIsDisplayed()
    }

    @Test fun diagnosticsCanSelectAndRestoreTheLocalModelForThisSession() {
        compose.waitUntil(15000) { vm.state.value.loaded && compose.activity.hasWindowFocus() && !vm.availabilityChecking.value }
        open()
        compose.onNodeWithTag("settings_diagnostics").performScrollTo().performClick()
        compose.onNodeWithTag("model_preview").assertIsSelected()
        compose.onNodeWithTag("model_stable").performClick()
        compose.waitUntil(10000) { vm.stableLocalModel.value && !vm.availabilityChecking.value }
        compose.onNodeWithTag("model_stable").assertIsSelected()
        compose.onNodeWithTag("model_preview").performClick()
        compose.waitUntil(10000) { !vm.stableLocalModel.value }
        compose.onNodeWithTag("settings_close").performClick()
    }

    @Test fun glitchModeDistortsThenRestoresTheChatHeaderWithoutSendingAMessage() {
        compose.waitUntil(10000) { vm.state.value.loaded && compose.activity.hasWindowFocus() }
        compose.runOnUiThread { vm.setChatMode(ChatMode.NORMAL); vm.setReduceMotion(false) }
        compose.waitUntil(5000) { vm.state.value.data.chatMode == ChatMode.NORMAL }
        val original = vm.state.value.data.messages
        open()
        compose.onNodeWithTag("settings_conversation").performScrollTo().performClick()
        compose.onNodeWithTag("chat_mode_GLITCH").performClick()
        compose.waitUntil(5000) { vm.state.value.data.chatMode == ChatMode.GLITCH }
        // Hold the Compose clock while the settings window gives focus back to the chat.
        // A busy emulator may otherwise advance past the entire 900 ms effect in one idle wait.
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithTag("settings_close").performClick()
            val tags = listOf("glitch_header_shift", "glitch_title_roll", "glitch_divider_slip", "glitch_composer_echo")
            fun visible() = tags.any { compose.onAllNodesWithTag(it, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            compose.waitUntil(5000) {
                compose.mainClock.advanceTimeBy(32)
                visible()
            }
            compose.mainClock.advanceTimeBy(1000)
            compose.waitForIdle()
            assertFalse(visible())
        } finally {
            compose.mainClock.autoAdvance = true
        }
        assertEquals(original, vm.state.value.data.messages)
        compose.onNodeWithTag("chat_input").assertIsEnabled()
        compose.onNodeWithTag("mode_button").assertIsDisplayed().assertHasClickAction()
        compose.runOnUiThread { vm.setChatMode(ChatMode.NORMAL) }
        compose.waitUntil(5000) { vm.state.value.data.chatMode == ChatMode.NORMAL }
    }

    @Test fun chatModeAndPrivacyDependenciesStayUnderUserControl() {
        compose.waitUntil(10_000) { vm.state.value.loaded && compose.activity.hasWindowFocus() }
        compose.runOnUiThread { vm.setStage(Stage.ASSISTANT); vm.setConsent(ConsentScope.HISTORY, false) }
        compose.waitUntil(5000) { vm.state.value.data.stage == Stage.ASSISTANT && !vm.state.value.data.consent.history }
        open()
        compose.onNodeWithTag("settings_conversation").performScrollTo().performClick()
        compose.onNodeWithTag("chat_mode_NORMAL").assertIsSelected()
        compose.onNodeWithTag("chat_mode_GLITCH").assertIsEnabled().performClick()
        compose.waitUntil(5000) { vm.state.value.data.chatMode == ChatMode.GLITCH }
        compose.onNodeWithTag("chat_mode_NORMAL").performClick()
        compose.waitUntil(5000) { vm.state.value.data.chatMode == ChatMode.NORMAL }
        compose.onNodeWithTag("settings_back").performClick()
        compose.onNodeWithTag("settings_privacy").performScrollTo().performClick()
        compose.onNodeWithTag("consent_memory").performScrollTo().assertIsOff().assertIsNotEnabled()
        compose.onNodeWithTag("consent_recall").performScrollTo().assertIsOff().assertIsNotEnabled()
        compose.onNodeWithTag("consent_history").performScrollTo().performClick()
        compose.waitUntil(5000) { vm.state.value.data.consent.history }
        compose.onNodeWithTag("consent_memory").performScrollTo().assertIsEnabled().performClick()
        compose.waitUntil(5000) { vm.state.value.data.consent.memory }
        compose.onNodeWithTag("consent_recall").performScrollTo().assertIsEnabled().performClick()
        compose.waitUntil(5000) { vm.state.value.data.consent.recall }
        val beforeDelete = vm.state.value.data
        compose.onNodeWithTag("delete_all").performScrollTo().performClick()
        compose.onNodeWithTag("delete_all_cancel").performClick()
        assertEquals(beforeDelete, vm.state.value.data)
        compose.onNodeWithTag("consent_history").performScrollTo().performClick()
        compose.waitUntil(5000) { !vm.state.value.data.consent.history && !vm.state.value.data.consent.memory && !vm.state.value.data.consent.recall }
        compose.onNodeWithTag("consent_memory").performScrollTo().assertIsOff().assertIsNotEnabled()
        compose.onNodeWithTag("consent_recall").performScrollTo().assertIsOff().assertIsNotEnabled()
    }

    @Test fun languagePageUpdatesLabelsAndKeepsTheDraft() {
        open()
        val before = vm.state.value.data.language
        try {
            compose.onNodeWithTag("settings_close").performClick()
            compose.onNodeWithTag("chat_input").performTextInput("Bilingual draft · 미전송")
            open()
            compose.onNodeWithTag("settings_language").performScrollTo().performClick()
            compose.onNodeWithTag("settings_title").assertTextEquals(if (before == Language.KO) "언어" else "Language")
            compose.onNodeWithTag("language_${before.name}").assertIsSelected()
            compose.onNodeWithTag("language_EN").performClick()
            compose.waitUntil(5000) { vm.state.value.data.language == Language.EN }
            compose.onNodeWithTag("settings_title").assertTextEquals("Language")
            compose.onNodeWithTag("language_EN").assertIsSelected()
            compose.onNodeWithTag("settings_back").performClick()
            compose.onNodeWithTag("settings_language").assertTextContains("English", substring = true)
            compose.onNodeWithTag("settings_voice").performScrollTo().performClick()
            compose.onNodeWithTag("voice_language").assertTextContains("English", substring = true)
            compose.onNodeWithTag("settings_back").assertContentDescriptionEquals("Back").performClick()
            compose.onNodeWithTag("settings_language").performScrollTo().performClick()
            compose.onNodeWithTag("language_KO").performClick()
            compose.waitUntil(5000) { vm.state.value.data.language == Language.KO }
            compose.onNodeWithTag("settings_title").assertTextEquals("언어")
            compose.onNodeWithTag("language_KO").assertIsSelected()
            compose.onNodeWithTag("settings_back").performClick()
            compose.onNodeWithTag("settings_language").assertTextContains("한국어", substring = true)
            compose.onNodeWithTag("settings_voice").performScrollTo().performClick()
            compose.onNodeWithTag("voice_language").assertTextContains("한국어", substring = true)
            compose.onNodeWithTag("settings_back").assertContentDescriptionEquals("뒤로").performClick()
            compose.onNodeWithTag("settings_close").performClick()
            compose.onNodeWithTag("chat_input").assertTextContains("Bilingual draft · 미전송")
        } finally {
            compose.runOnUiThread { vm.setLanguage(before) }
            compose.waitUntil(5000) { vm.state.value.data.language == before }
        }
    }

    @Test fun returningFromMemoryManagementKeepsThePrivacyParent() {
        open()
        compose.onNodeWithTag("settings_privacy").performScrollTo().performClick()
        compose.onNodeWithTag("privacy_memories").performScrollTo().performClick()
        compose.onNodeWithTag("settings_back").performClick()
        compose.onNodeWithTag("settings_detail").assertExists()
        compose.onNodeWithTag("consent_history").assertExists()
        compose.onNodeWithTag("settings_home").assertDoesNotExist()
        compose.onNodeWithTag("settings_back").performClick()
        compose.onNodeWithTag("settings_home").assertExists()
    }

    @Test fun settingsWindowSystemBarsFollowLightAndDarkAppearance() {
        val app = compose.activity.application as MiraApplication
        val flags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        fun focusedBars(): Int {
            var appearance = -1
            compose.runOnUiThread {
                assertFalse("Read the settings window, not the Activity behind it", compose.activity.hasWindowFocus())
                appearance = WindowInspector.getGlobalWindowViews().lastOrNull { it.hasWindowFocus() }?.windowInsetsController?.systemBarsAppearance ?: -1
            }
            return appearance
        }
        try {
            runBlocking { app.appearanceStore.setStyle(AppearanceStyle.PAPER) }
            open()
            compose.waitUntil(5000) { !compose.activity.hasWindowFocus() }
            compose.waitUntil(5000) { focusedBars() and flags == flags }
            assertEquals(flags, focusedBars() and flags)
            runBlocking { app.appearanceStore.setStyle(AppearanceStyle.CLASSIC) }
            compose.waitUntil(5000) { focusedBars() and flags == 0 }
        } finally { runBlocking { app.appearanceStore.reset() } }
    }
}
