package com.aislebyte.mira

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aislebyte.core.Language
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AvatarFirstLaunchTest {
    val compose=createAndroidComposeRule<MainActivity>()
    @get:Rule val rules:org.junit.rules.TestRule=org.junit.rules.RuleChain.outerRule(CompletedAvatarOnboardingRule(false)).around(compose)
    private val vm get()=ViewModelProvider(compose.activity)[MiraViewModel::class.java]
    @Test fun firstLaunchAsksPreferencesAndSkippingSurvivesActivityRecreation() {
        compose.waitUntil(15_000) { vm.state.value.loaded && compose.activity.hasWindowFocus() && compose.onAllNodesWithTag("avatar_onboarding").fetchSemanticsNodes().isNotEmpty() }
        val originalLanguage=vm.state.value.data.language
        try {
            compose.onNodeWithTag("onboarding_language").assertIsDisplayed()
            if(originalLanguage==Language.KO) compose.onNodeWithTag("onboarding_language").performClick()
            compose.onNodeWithText("Feminine").assertIsDisplayed()
            compose.onNodeWithTag("onboarding_gender_MAN").performClick()
            compose.onNodeWithTag("onboarding_next").performClick()
            compose.onNodeWithTag("onboarding_mood_CALM").performClick()
            compose.activityRule.scenario.recreate()
            compose.waitUntil(10_000) { compose.activity.hasWindowFocus() }
            compose.onNodeWithTag("onboarding_mood_CALM").assertIsSelected()
            compose.onNodeWithText("Calm & thoughtful").assertIsDisplayed()
            compose.onNodeWithTag("onboarding_skip").performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithTag("avatar_onboarding").fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithTag("settings_button").assertIsDisplayed()
            compose.activityRule.scenario.recreate()
            compose.waitUntil(10_000) { compose.activity.hasWindowFocus() && compose.onAllNodesWithTag("mode_button").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("avatar_onboarding").assertDoesNotExist()
            compose.onNodeWithTag("settings_button").performClick()
            compose.onNodeWithTag("open_avatar").performClick()
            compose.onNodeWithTag("avatar_questionnaire").performClick()
            compose.onNodeWithTag("onboarding_gender_MAN").assertIsDisplayed()
        } finally {
            compose.runOnUiThread { vm.setLanguage(originalLanguage) }
            compose.waitUntil(5000) { vm.state.value.data.language==originalLanguage }
        }
    }

    @Test fun firstChatLinksToModeChoiceWithoutEnablingGlitchesOrCloud() {
        compose.waitUntil(15000) { vm.state.value.loaded && compose.activity.hasWindowFocus() }
        compose.runOnUiThread { vm.setChatMode(com.aislebyte.core.ChatMode.NORMAL) }
        val cloudBefore = vm.state.value.data.consent.cloudStory
        if (BuildConfig.AVATAR_CLOUD_ENABLED) compose.onNodeWithTag("onboarding_skip").performClick()
        else compose.onNodeWithTag("onboarding_start_chat").performClick()
        compose.onNodeWithTag("welcome_chat_modes").performScrollTo().performClick()
        compose.onNodeWithTag("chat_mode_NORMAL").assertIsSelected()
        compose.onNodeWithTag("chat_mode_GLITCH").performClick().assertIsSelected()
        org.junit.Assert.assertEquals(cloudBefore, vm.state.value.data.consent.cloudStory)
        compose.onNodeWithTag("chat_mode_NORMAL").performClick()
        compose.onNodeWithTag("settings_close").performClick()
        compose.onNodeWithTag("chat_input").assertIsDisplayed()
    }

    @Test fun settingsQuestionnaireResumesItsPageAndAnswersAfterRecreation() {
        compose.waitUntil(15_000) { vm.state.value.loaded && compose.activity.hasWindowFocus() && compose.onAllNodesWithTag("avatar_onboarding").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("onboarding_skip").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("avatar_onboarding").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("open_avatar").performClick()
        compose.onNodeWithTag("avatar_questionnaire").performClick()
        compose.onNodeWithTag("onboarding_gender_MAN").performClick()
        compose.onNodeWithTag("onboarding_next").performClick()
        compose.onNodeWithTag("onboarding_mood_CALM").performClick()
        compose.activityRule.scenario.recreate()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("onboarding_mood_CALM").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("onboarding_mood_CALM").assertIsSelected()
        compose.onNodeWithTag("onboarding_skip").performClick()
        compose.onNodeWithTag("avatar_questionnaire").assertIsDisplayed()
        compose.onNodeWithTag("settings_back").performClick()
        compose.onNodeWithTag("settings_home").assertIsDisplayed()
    }
}
