package com.aislebyte.mira

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import com.aislebyte.mira.appearance.EditorTheme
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
    @Test fun switchingChatLayoutPreservesDraftMessagesAndMode() {
        val app = compose.activity.application as MiraApplication
        runBlocking { app.appearanceStore.setTerminalChat(true) }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("mode_button").fetchSemanticsNodes().any { SemanticsProperties.Disabled !in it.config } }
        compose.onNodeWithTag("mode_button").performClick()
        compose.onNodeWithTag("demo_switch").performClick()
        compose.onNodeWithTag("chat_input").performTextInput("Layout test")
        compose.onNodeWithTag("send_button").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("message_MIRA").fetchSemanticsNodes().isNotEmpty() }
        val vm = ViewModelProvider(compose.activity)[MiraViewModel::class.java]
        val before = vm.state.value.data
        fun assertConversationPreserved() {
            val current = vm.state.value.data
            org.junit.Assert.assertTrue("The conversation changed", before.messages == current.messages)
            org.junit.Assert.assertEquals(before.nextTurn, current.nextTurn)
            org.junit.Assert.assertEquals(before.chatMode, current.chatMode)
            org.junit.Assert.assertEquals(before.consent, current.consent)
        }
        val draft = "Keep my draft"
        compose.onNodeWithTag("chat_input").performTextInput(draft)
        openAppearance()
        compose.onNodeWithTag("layout_chat").performClick()
        selected("layout_chat")
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("layout_chat").assertIsSelected()
        org.junit.Assert.assertFalse(com.aislebyte.mira.appearance.AppearanceStore(compose.activity).state.value.terminalChat)
        compose.onNodeWithTag("settings_close").performClick()
        compose.onNodeWithText("MIRA ›").assertDoesNotExist()
        compose.onNodeWithTag("chat_input").assertTextEquals(draft)
        compose.onNodeWithText("Layout test").assertExists()
        assertConversationPreserved()
        openAppearance()
        compose.onNodeWithTag("layout_terminal").performClick()
        selected("layout_terminal")
        compose.onNodeWithTag("settings_close").performClick()
        compose.onAllNodesWithText("MIRA ›").onFirst().assertExists()
        compose.onNodeWithTag("chat_input").assertTextEquals(draft)
        assertConversationPreserved()
    }

    @Test fun editorThemePreviewCanBeCancelledAndAppliedAcrossRecreation() {
        val store = (compose.activity.application as MiraApplication).appearanceStore
        runBlocking { store.reset(); store.setBackground("#17453D"); store.setFont(com.aislebyte.mira.appearance.FontChoice.MONO); store.setSize(115) }
        val custom = store.state.value
        openAppearance()
        fun open() = compose.onNodeWithTag("open_editor_themes").performScrollTo().performClick()
        fun choose(name: String) = compose.onNodeWithTag("editor_theme_$name").performScrollTo().performClick()
        fun sampleBackground(tag: String): Int {
            val pixels = compose.onNodeWithTag(tag, useUnmergedTree = true).captureToImage().toPixelMap()
            return pixels[pixels.width * 3 / 4, pixels.height / 12].toArgb()
        }
        fun assertPreview(expected: Int, tag: String) {
            val actual = sampleBackground(tag)
            // The emulator can round an opaque color by one step during screenshot capture.
            for (shift in listOf(0, 8, 16, 24)) {
                val expectedChannel = (expected ushr shift) and 0xff
                val actualChannel = (actual ushr shift) and 0xff
                org.junit.Assert.assertTrue(
                    "Unexpected background for $tag: ${actual.toUInt().toString(16)}",
                    kotlin.math.abs(expectedChannel - actualChannel) <= 1,
                )
            }
        }
        open()
        choose("LIGHT_MODERN")
        assertPreview(EditorTheme.LIGHT_MODERN.colors.background, "candidate_preview")
        compose.onNodeWithTag("editor_theme_LIGHT_MODERN").assertIsSelected()
        org.junit.Assert.assertEquals(custom, store.state.value)
        compose.onNodeWithTag("cancel_editor_theme").performClick()
        open()
        compose.onNodeWithTag("editor_theme_CUSTOM").assertIsSelected()
        choose("MIDNIGHT")
        compose.onNodeWithTag("apply_editor_theme").performClick()
        val chosen = custom.copy(editorTheme = EditorTheme.MIDNIGHT)
        compose.waitUntil(5000) { store.state.value == chosen }
        assertPreview(EditorTheme.MIDNIGHT.colors.background, "appearance_preview")
        compose.activityRule.scenario.recreate()
        org.junit.Assert.assertEquals(chosen, com.aislebyte.mira.appearance.AppearanceStore(compose.activity).state.value)
        open()
        compose.onNodeWithTag("editor_theme_MIDNIGHT").assertIsSelected()
        choose("CUSTOM")
        compose.onNodeWithTag("apply_editor_theme").performClick()
        compose.waitUntil(5000) { store.state.value == custom }
    }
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
