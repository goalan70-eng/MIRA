package com.aislebyte.mira

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.Language
import com.aislebyte.core.Role
import org.junit.Assert.*
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

internal class InitialLanguageRule(private val language: String?) : TestRule {
    override fun apply(base: Statement, description: Description) = object : Statement() {
        override fun evaluate() {
            val prefs = InstrumentationRegistry.getInstrumentation().targetContext
                .getSharedPreferences("mira-language", Context.MODE_PRIVATE)
            val original = prefs.getString("language", null)
            prefs.edit().putString("language", language).commit()
            try { base.evaluate() } finally { prefs.edit().putString("language", original).commit() }
        }
    }
}

class TerminalGreetingTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: TestRule = RuleChain.outerRule(InitialLanguageRule(null))
        .around(CompletedAvatarOnboardingRule(false)).around(compose)
    private val vm get() = ViewModelProvider(compose.activity)[MiraViewModel::class.java]
    private fun awaitTag(tag: String) {
        compose.waitUntil(15_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }
    private fun start() {
        assumeFalse(BuildConfig.COMPETITION_ENGLISH)
        awaitTag("greeting_input")
        compose.runOnUiThread { vm.setDemo(true) }
        compose.waitUntil(5_000) { vm.state.value.demo }
    }
    private fun enter(tag: String, value: String) = compose.onNodeWithTag(tag).performTextReplacement(value)
    private fun checkSaved(language: Language) {
        compose.waitUntil(10_000) {
            vm.state.value.data.language == language &&
                (compose.activity.application as MiraApplication).applicationLanguage() == language
        }
    }

    @Test fun unavailableFirstGreetingCanGetOneExplicitScriptedReply() {
        assumeFalse(BuildConfig.COMPETITION_ENGLISH)
        awaitTag("greeting_input")
        compose.waitUntil(10_000) { !vm.availabilityChecking.value }
        assumeFalse(vm.availability.value == com.aislebyte.core.Availability.AVAILABLE)
        val greeting = "안녕 미라, 오늘은 여기서 시작하자!"
        enter("greeting_input", greeting)
        compose.onNodeWithTag("greeting_send").performClick()
        awaitTag("onboarding_skip")
        compose.onNodeWithTag("onboarding_skip").performClick()
        awaitTag("chat_ai_try_demo")
        assertFalse(vm.state.value.demo)
        val before = vm.state.value.data.messages
        val question = before.last { it.role == Role.USER }
        assertEquals(greeting, question.text)
        compose.onNodeWithTag("chat_ai_try_demo").performClick()
        compose.waitUntil(10_000) { vm.state.value.data.messages.size > before.size }
        val after = vm.state.value.data.messages
        assertEquals(before, after.dropLast(1))
        assertEquals(question.turn, after.last().turn)
        assertEquals(com.aislebyte.core.Provider.SCRIPTED_DEMO, after.last().provider)
        compose.onNodeWithTag("chat_ai_try_demo").assertDoesNotExist()
        compose.onAllNodesWithTag("provider_SCRIPTED_DEMO").onLast().assertIsDisplayed()
    }

    @Test fun koreanGreetingThenEnglishCommandThenKoreanSettings() {
        start()
        val greeting = "안녕 미라!"
        fun greetingCount() = vm.state.value.data.messages.count { it.role == Role.USER && it.text == greeting }
        val before = greetingCount()
        enter("greeting_input", greeting)
        compose.onNodeWithTag("greeting_send").performClick()
        awaitTag("onboarding_skip")
        checkSaved(Language.KO)
        assertEquals(before + 1, greetingCount())
        compose.activityRule.scenario.recreate()
        awaitTag("onboarding_skip")
        compose.onNodeWithTag("greeting_input").assertDoesNotExist()
        compose.onNodeWithTag("onboarding_skip").performClick()
        awaitTag("chat_input")
        enter("chat_input", "Hi there")
        compose.onNodeWithTag("send_button").performClick()
        compose.waitUntil(10_000) { vm.state.value.data.messages.lastOrNull { it.role == Role.USER }?.text == "Hi there" }
        checkSaved(Language.KO)
        enter("chat_input", "영어로 대화하고 싶어")
        compose.onNodeWithTag("send_button").performClick()
        checkSaved(Language.EN)
        compose.onNodeWithText("We’ll chat in English.").assertExists()
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("settings_language").performScrollTo().performClick()
        compose.onNodeWithTag("language_KO").performClick()
        checkSaved(Language.KO)
        assertEquals(before + 1, greetingCount())
    }

    @Test fun rapidLanguageChangesKeepTheLastSelection() {
        start()
        compose.onNodeWithTag("greeting_KO").performClick()
        awaitTag("onboarding_skip")
        val applied = mutableListOf<Language>()
        compose.runOnUiThread {
            vm.changeLanguage(Language.EN) { applied += Language.EN }
            vm.changeLanguage(Language.KO) { applied += Language.KO }
        }
        compose.waitUntil(5000) { compose.runOnUiThread { applied.size == 2 } }
        assertEquals(listOf(Language.EN, Language.KO), applied)
        checkSaved(Language.KO)
    }

    @Test fun englishGreetingPersistsAndKoreanCommandWorksInEnglish() {
        start()
        enter("greeting_input", "Hello MIRA!")
        compose.onNodeWithTag("greeting_send").performClick()
        awaitTag("onboarding_skip")
        checkSaved(Language.EN)
        compose.onNodeWithTag("onboarding_skip").performClick()
        awaitTag("chat_input")
        enter("chat_input", "한글로 대화하고 싶어")
        compose.onNodeWithTag("send_button").performClick()
        checkSaved(Language.KO)
        compose.activityRule.scenario.recreate()
        awaitTag("chat_input")
        compose.onNodeWithText("미라에게 메시지 보내기", useUnmergedTree = true).assertExists()
    }

    @Test fun choosingOnlyALanguageKeepsUnsentTextInTheComposer() {
        start()
        val before = vm.state.value.data.messages.count { it.role == Role.USER }
        val draft = "아직 보내지 않은 첫 문장"
        enter("greeting_input", draft)
        compose.onNodeWithTag("greeting_EN").performClick()
        awaitTag("onboarding_skip")
        compose.activityRule.scenario.recreate()
        awaitTag("onboarding_skip")
        compose.onNodeWithTag("onboarding_skip").performClick()
        awaitTag("chat_input")
        compose.onNodeWithTag("chat_input").assertTextContains(draft)
        checkSaved(Language.EN)
        assertEquals(before, vm.state.value.data.messages.count { it.role == Role.USER })
    }

    @Test fun explicitFirstLanguageRequestDoesNotCreateAChatTurn() {
        start()
        val before = vm.state.value.data.messages.count { it.role == Role.USER }
        enter("greeting_input", "Let's speak Korean!")
        compose.onNodeWithTag("greeting_send").performClick()
        awaitTag("onboarding_skip")
        checkSaved(Language.KO)
        assertEquals(before, vm.state.value.data.messages.count { it.role == Role.USER })
    }

    @Test fun ambiguousGreetingOffersBothLanguagesAndKeepsTheDraft() {
        start()
        enter("greeting_input", "MIRA 👋")
        compose.onNodeWithTag("greeting_send").performClick()
        compose.onNodeWithText("언어를 선택해 주세요 · Choose a language").assertExists()
        compose.activityRule.scenario.recreate()
        awaitTag("greeting_input")
        compose.onNodeWithTag("greeting_input").assertTextContains("MIRA 👋")
        compose.onNodeWithText("언어를 선택해 주세요 · Choose a language").assertExists()
        compose.onNodeWithTag("greeting_EN").performClick()
        awaitTag("onboarding_skip")
        checkSaved(Language.EN)
        assertEquals("MIRA 👋", vm.state.value.data.messages.last { it.role == Role.USER }.text)
    }
}
