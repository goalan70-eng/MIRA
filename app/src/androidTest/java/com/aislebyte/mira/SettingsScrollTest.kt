package com.aislebyte.mira

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Synthetic UI checks only. Never run this class against a user's private phone data. */
@RunWith(AndroidJUnit4::class)
class SettingsScrollTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: org.junit.rules.TestRule = org.junit.rules.RuleChain
        .outerRule(CompletedAvatarOnboardingRule()).around(compose)
    private val vm get() = ViewModelProvider(compose.activity)[MiraViewModel::class.java]

    private fun open() {
        compose.waitUntil(10_000) { vm.state.value.loaded && compose.activity.hasWindowFocus() }
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("settings_home").assertIsDisplayed()
    }

    private fun homeOffset() = compose.onNodeWithTag("settings_home")
        .fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

    @Test fun returningFromLinkedPanelPreservesSettingsScrollPosition() {
        open()
        compose.onNodeWithTag("open_usage").performScrollTo()
        compose.onNodeWithTag("settings_home").performMouseInput { moveTo(center); scroll(60f) }
        compose.waitForIdle()
        val before = homeOffset()
        assertTrue("The test must begin below the top of settings", before > 0f)
        compose.onNodeWithTag("open_usage").performClick()
        compose.onNodeWithTag("settings_back").performClick()
        compose.onNodeWithTag("settings_home").assertIsDisplayed()
        assertEquals("Returning from a panel must not jump to the top", before, homeOffset(), 1f)
    }

    @Test fun pullingAtTheTopOfAppearanceScrollDoesNotCloseSettings() {
        open()
        compose.onNodeWithTag("open_appearance").performScrollTo().performClick()
        compose.onNodeWithTag("settings_back").assertIsDisplayed()
        compose.onNode(hasScrollAction() and hasAnyDescendant(hasTestTag("reduce_motion")))
            .performTouchInput { swipeDown(durationMillis = 500) }
        compose.waitForIdle()
        compose.onNodeWithTag("settings_back").assertIsDisplayed()
        compose.onNodeWithTag("settings_back").performClick()
        compose.onNodeWithTag("settings_home").assertIsDisplayed()
    }

    @Test fun mouseWheelScrollsSettingsAndKeepsTheWindowOpen() {
        open()
        val before = vm.state.value.data
        compose.onNodeWithTag("settings_home").performMouseInput { moveTo(center); scroll(30f) }
        compose.waitForIdle()
        compose.onNodeWithTag("settings_home").assertIsDisplayed()
        assertTrue("Real mouse-wheel input should scroll the list", homeOffset() > 0f)
        val closeBounds = compose.onNodeWithTag("settings_close").fetchSemanticsNode().boundsInRoot
        repeat(10) {
            compose.onNodeWithTag("settings_home").performMouseInput { moveTo(center); scroll(60f) }
            compose.waitForIdle()
            assertEquals("The settings header must remain stationary at the scroll boundary",
                closeBounds, compose.onNodeWithTag("settings_close").fetchSemanticsNode().boundsInRoot)
        }
        val bottom = homeOffset()
        repeat(3) { compose.onNodeWithTag("settings_home").performMouseInput { moveTo(center); scroll(60f) } }
        compose.waitForIdle()
        assertEquals("Repeated wheel input at the bottom must not oscillate the scroll position", bottom, homeOffset(), 1f)
        compose.onNodeWithTag("settings_home").performMouseInput { moveTo(center); scroll(-100f) }
        compose.waitForIdle()
        compose.onNodeWithTag("settings_close").assertIsDisplayed().performClick()
        assertEquals("Scrolling must not change conversation or consent", before, vm.state.value.data)
    }
}


