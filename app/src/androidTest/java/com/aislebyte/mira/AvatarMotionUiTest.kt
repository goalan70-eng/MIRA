package com.aislebyte.mira

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.mira.appearance.AppearanceStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AvatarMotionUiTest {
    val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules:org.junit.rules.TestRule = org.junit.rules.RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MiraApplication

    @After fun restoreAppearance() = runBlocking { app.appearanceStore.reset() }

    private fun openAppearance() {
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("mode_button").fetchSemanticsNodes().any { SemanticsProperties.Disabled !in it.config } }
        compose.waitUntil(10_000) { compose.activity.hasWindowFocus() }
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("open_appearance").performClick()
    }

    @Test fun reducedMotionPreferencePersistsAndStyleChangesPreserveIt() {
        runBlocking { app.appearanceStore.reset() }
        openAppearance()
        compose.onNodeWithTag("reduce_motion").performScrollTo().assertIsOff().performClick()
        compose.waitUntil(5000) { app.appearanceStore.state.value.reduceMotion }
        compose.onNodeWithTag("style_PAPER").performScrollTo().performClick()
        compose.waitUntil(5000) { app.appearanceStore.state.value.backgroundHex == "#F5F0E7" }
        assertTrue(AppearanceStore(app).state.value.reduceMotion)
        compose.activityRule.scenario.recreate()
        // The appearance dialog is restored and owns focus after recreation.
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("reduce_motion").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("reduce_motion").performScrollTo().assertIsOn().performClick()
        compose.waitUntil(5000) { !app.appearanceStore.state.value.reduceMotion }
        assertFalse(AppearanceStore(app).state.value.reduceMotion)
    }
}
