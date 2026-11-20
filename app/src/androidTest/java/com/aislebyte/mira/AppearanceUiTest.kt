package com.aislebyte.mira

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aislebyte.core.Language
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.mira.appearance.AppearanceStyle
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppearanceUiTest {
    val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules:org.junit.rules.TestRule = org.junit.rules.RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)
    @After fun restoreDefaults() = runBlocking {
        (InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MiraApplication).appearanceStore.reset()
    }
    private fun openAppearance() {
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("mode_button").fetchSemanticsNodes().any { SemanticsProperties.Disabled !in it.config } }
        compose.waitUntil(10_000) { compose.activity.hasWindowFocus() }
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("open_appearance").performScrollTo().performClick()
    }
    private fun selected(tag: String) { compose.waitUntil(5000) { compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Selected] } }
    @Test fun curatedStylesKeepReadingSizeAndReflectManualChanges() {
        val store = (InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MiraApplication).appearanceStore
        runBlocking { store.reset(); store.setSize(140) }
        openAppearance()
        AppearanceStyle.entries.forEach { style ->
            compose.onNodeWithTag("style_${style.name}").performScrollTo().performClick()
            selected("style_${style.name}")
            compose.onNodeWithTag("font_size_value").performScrollTo().assertTextEquals("140%")
            compose.onNodeWithTag("font_${style.font.name}").performScrollTo().assertIsSelected()
            compose.onNodeWithTag("background_hex").performScrollTo().assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(style.backgroundHex)))
        }
        compose.onNodeWithTag("style_PAPER").performScrollTo().performClick(); selected("style_PAPER")
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("settings_back").assertIsDisplayed()
        compose.onNodeWithTag("style_PAPER").performScrollTo().assertIsSelected()
        compose.onNodeWithTag("font_size_value").performScrollTo().assertTextEquals("140%")
        compose.onNodeWithTag("font_MONO").performScrollTo().performClick(); selected("font_MONO")
        AppearanceStyle.entries.forEach { compose.onNodeWithTag("style_${it.name}").assertIsNotSelected() }
        val korean = ViewModelProvider(compose.activity)[MiraViewModel::class.java].state.value.data.language == Language.KO
        compose.onNodeWithTag("appearance_style_status").performScrollTo()
            .assertTextEquals(if (korean) "직접 조정한 스타일을 사용 중이에요." else "Using your custom combination.")
    }
    @Test fun appearanceSurvivesRecreationAndResetKeepsConversation() {
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("mode_button").fetchSemanticsNodes().any { SemanticsProperties.Disabled !in it.config } }
        compose.waitUntil(10_000) { compose.activity.hasWindowFocus() }
        compose.onNodeWithTag("mode_button").performClick(); compose.onNodeWithTag("demo_switch").performClick()
        compose.onNodeWithTag("chat_input").performTextInput("합성 화면 설정 테스트"); compose.onNodeWithTag("send_button").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithTag("message_MIRA").fetchSemanticsNodes().isNotEmpty() }
        openAppearance()
        compose.onNodeWithTag("font_SERIF").performScrollTo().performClick(); selected("font_SERIF")
        compose.onNodeWithTag("font_larger").performScrollTo().performClick()
        compose.waitUntil(5000) { compose.onNodeWithTag("font_size_value").fetchSemanticsNode().config[SemanticsProperties.Text].single().text == "105%" }
        compose.onNodeWithTag("background_CREAM").performScrollTo().performClick(); selected("background_CREAM")
        compose.onNodeWithTag("background_hex").performScrollTo().performTextReplacement("#XYZXYZ")
        compose.onNodeWithTag("apply_background").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("background_hex").performScrollTo().performTextReplacement("#123456")
        compose.onNodeWithTag("apply_background").performScrollTo().performClick()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("settings_back").assertIsDisplayed()
        compose.onNodeWithTag("font_SERIF").performScrollTo().assertIsSelected()
        compose.onNodeWithTag("font_size_value").performScrollTo().assertTextEquals("105%")
        compose.onNodeWithTag("background_hex").performScrollTo().assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("#123456")))
        compose.onNodeWithTag("reset_appearance").performClick(); selected("font_SANS")
        compose.onNodeWithTag("background_INK").performScrollTo().assertIsSelected()
        compose.onNodeWithTag("font_size_value").performScrollTo().assertTextEquals("100%")
        compose.onNodeWithTag("settings_back").performClick()
        compose.onNodeWithTag("settings_home").assertExists()
        compose.onNodeWithTag("settings_close").performClick()
        compose.onNodeWithTag("message_USER").assertTextEquals("합성 화면 설정 테스트")
    }
}
