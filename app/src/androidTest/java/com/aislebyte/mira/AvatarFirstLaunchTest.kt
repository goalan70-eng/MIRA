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
    @get:Rule val rules:org.junit.rules.TestRule=org.junit.rules.RuleChain.outerRule(InitialLanguageRule("EN")).around(CompletedAvatarOnboardingRule(false)).around(compose)
    private val vm get()=ViewModelProvider(compose.activity)[MiraViewModel::class.java]
    @Test fun competitionKeepsOnboardingChatAndSettingsInEnglishAfterRecreation() {
        org.junit.Assume.assumeTrue(BuildConfig.COMPETITION_ENGLISH)
        val app = compose.activity.application as MiraApplication
        val prefs = app.getSharedPreferences("mira-language", android.content.Context.MODE_PRIVATE)
        val original = prefs.getString("language", null)
        try {
            prefs.edit().putString("language", "KO").commit()
            compose.activityRule.scenario.recreate()
            compose.waitUntil(15000) { vm.state.value.loaded && compose.activity.hasWindowFocus() }
            org.junit.Assert.assertEquals(Language.EN, vm.state.value.data.language)
            org.junit.Assert.assertEquals("en", compose.activity.resources.configuration.locales[0].language)
            compose.onNodeWithTag("onboarding_language").assertDoesNotExist()
            compose.onNodeWithTag("onboarding_skip").performClick()
            compose.onNodeWithText("Message MIRA", useUnmergedTree = true).assertExists()
            compose.onNodeWithTag("settings_button").performClick()
            compose.onNodeWithTag("settings_language").assertDoesNotExist()
            compose.onNodeWithTag("settings_close").performClick()
            compose.onNodeWithTag("mode_button").performClick()
            compose.onNodeWithTag("demo_switch").performClick()
            compose.onNodeWithTag("chat_input").performTextInput("How can I start?")
            compose.onNodeWithTag("send_button").performClick()
            compose.waitUntil(10000) { vm.state.value.data.messages.lastOrNull()?.role == com.aislebyte.core.Role.MIRA }
            val reply = vm.state.value.data.messages.last().text
            org.junit.Assert.assertTrue(reply.any { it in 'a'..'z' } && reply.none { it in '가'..'힣' })
            org.junit.Assert.assertEquals("KO", prefs.getString("language", null))
        } finally {
            prefs.edit().putString("language", original).commit()
        }
    }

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

    @Test fun firstChatOffersTwoActionsAndAppearancePreviewRequiresSeparateOptIn() {
        compose.waitUntil(15000) { vm.state.value.loaded && compose.activity.hasWindowFocus() }
        compose.runOnUiThread { vm.setChatMode(com.aislebyte.core.ChatMode.NORMAL) }
        val cloudBefore = vm.state.value.data.consent.cloudStory
        if (BuildConfig.AVATAR_CLOUD_ENABLED) compose.onNodeWithTag("onboarding_skip").performClick()
        else compose.onNodeWithTag("onboarding_start_chat").performClick()
        compose.onNodeWithTag("starter_check_in").assertIsDisplayed()
        compose.onNodeWithTag("starter_redact_photo").assertIsDisplayed()
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("open_appearance").performScrollTo().performClick()
        val outside = vm.horrorOptions.value
        val before = vm.state.value.data
        compose.onNodeWithTag("preview_toggle_glitch").assertDoesNotExist()
        compose.onNodeWithTag("preview_glitch").performScrollTo()
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithTag("preview_glitch").performClick()
            compose.mainClock.advanceTimeBy(500)
            compose.onNodeWithTag("preview_afterimage", useUnmergedTree = true).assertIsDisplayed()
            compose.mainClock.advanceTimeBy(2700)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.onNodeWithTag("preview_toggle_glitch").assertExists()
        compose.onNodeWithTag("preview_afterimage", useUnmergedTree = true).assertDoesNotExist()
        org.junit.Assert.assertEquals(before, vm.state.value.data)
        compose.onNodeWithTag("preview_toggle_glitch").performScrollTo().performClick()
        compose.waitUntil(5000) { vm.state.value.data.chatMode == com.aislebyte.core.ChatMode.GLITCH }
        org.junit.Assert.assertEquals(cloudBefore, vm.state.value.data.consent.cloudStory)
        // Glitch mode brings its automatic effects and leaves the opt-in ones alone.
        val automatic = com.aislebyte.mira.horror.HorrorEffectsPolicy.glitchEffects(outside, true)
        compose.waitUntil(5000) { vm.horrorOptions.value == automatic }
        compose.onNodeWithTag("preview_toggle_glitch").performClick()
        compose.waitUntil(5000) { vm.state.value.data.chatMode == com.aislebyte.core.ChatMode.NORMAL }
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
