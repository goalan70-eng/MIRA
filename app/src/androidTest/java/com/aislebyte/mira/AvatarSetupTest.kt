package com.aislebyte.mira

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AvatarSetupTest {
    val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules:org.junit.rules.TestRule = org.junit.rules.RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)
    @Test fun unconfiguredAppShowsSetupAndCannotGenerateAnImage() {
        compose.waitUntil(10_000) { compose.activity.hasWindowFocus() }
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("open_avatar").performClick()
        compose.onNodeWithTag("avatar_setup_notice").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("avatar_description").assertDoesNotExist()
        compose.onNodeWithTag("avatar_style_ANIME").performScrollTo().performClick()
        compose.onNodeWithTag("avatar_consent").performScrollTo().performClick()
        compose.onNodeWithTag("avatar_generate").performScrollTo().assertIsNotEnabled()
    }
}
