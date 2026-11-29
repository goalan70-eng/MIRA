package com.aislebyte.mira

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.Language
import com.aislebyte.mira.appearance.AppearanceStore
import kotlinx.coroutines.runBlocking
import org.junit.After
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
    private val app get() = compose.activity.application as MiraApplication

    @After fun restoreAppearance() {
        runBlocking { AppearanceStore(compose.activity).reset() }
    }

    private fun awaitTag(tag: String) {
        compose.waitUntil(15_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun checkSaved(language: Language) {
        compose.waitUntil(10_000) {
            vm.state.value.data.language == language && app.applicationLanguage() == language
        }
    }

    @Test fun selectsKoreanThenClassicChatbotAndPersistsAcrossRecreation() {
        assumeFalse(BuildConfig.COMPETITION_ENGLISH)
        awaitTag("greeting_KO")
        compose.onNodeWithTag("greeting_KO").performClick()
        awaitTag("setup_layout_chat")
        compose.onNodeWithTag("setup_layout_chat").performClick()
        awaitTag("onboarding_skip")
        checkSaved(Language.KO)
        compose.waitUntil(10_000) { !app.appearanceStore.state.value.terminalChat }
        assertFalse(app.appearanceStore.state.value.terminalChat)

        compose.activityRule.scenario.recreate()
        awaitTag("onboarding_skip")
        compose.onNodeWithTag("greeting_KO").assertDoesNotExist()
        compose.onNodeWithTag("onboarding_skip").performClick()
        awaitTag("chat_input")
        compose.onNodeWithText("미라에게 메시지 보내기", useUnmergedTree = true).assertExists()
    }

    @Test fun selectsEnglishThenCanGoBackAndChooseTerminalMode() {
        assumeFalse(BuildConfig.COMPETITION_ENGLISH)
        awaitTag("greeting_EN")
        compose.onNodeWithTag("greeting_EN").performClick()
        awaitTag("setup_back")
        compose.onNodeWithTag("setup_back").performClick()
        awaitTag("greeting_EN")
        compose.onNodeWithTag("greeting_EN").performClick()
        awaitTag("setup_layout_terminal")
        compose.onNodeWithTag("setup_layout_terminal").performClick()
        awaitTag("onboarding_skip")
        checkSaved(Language.EN)
        compose.waitUntil(10_000) { app.appearanceStore.state.value.terminalChat }
        assertTrue(app.appearanceStore.state.value.terminalChat)

        compose.onNodeWithTag("onboarding_skip").performClick()
        awaitTag("chat_input")
        compose.onNodeWithTag("chat_input").performTextReplacement("한글로 대화하고 싶어")
        compose.onNodeWithTag("send_button").performClick()
        checkSaved(Language.KO)
    }

    @Test fun rapidLanguageChangesKeepTheLastSelection() {
        assumeFalse(BuildConfig.COMPETITION_ENGLISH)
        awaitTag("greeting_KO")
        compose.onNodeWithTag("greeting_KO").performClick()
        awaitTag("setup_layout_terminal")
        compose.onNodeWithTag("setup_layout_terminal").performClick()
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
}
