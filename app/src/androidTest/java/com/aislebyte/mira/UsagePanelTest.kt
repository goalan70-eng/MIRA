package com.aislebyte.mira

import android.accessibilityservice.AccessibilityService
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UsagePanelTest {
    val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules:org.junit.rules.TestRule = org.junit.rules.RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)
    private fun open() {
        compose.waitUntil(10_000) { compose.activity.hasWindowFocus() }
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("open_usage").performScrollTo().performClick()
    }
    private fun toggled(on: Boolean) {
        compose.waitUntil(5000) { compose.onNodeWithTag("consent_app_usage").fetchSemanticsNode().config[SemanticsProperties.ToggleableState] == if(on) ToggleableState.On else ToggleableState.Off }
    }
    @Test fun usageIsOptInAndPersistsAfterSystemSettingsRoundTrip() {
        open()
        compose.onNodeWithTag("consent_app_usage").performScrollTo().assertIsOff()
        compose.onNodeWithTag("open_usage_settings").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("consent_app_usage").performScrollTo().performClick(); toggled(true)
        compose.onNodeWithTag("open_usage_settings").performScrollTo().performClick()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val automation = instrumentation.uiAutomation
        compose.waitUntil(10_000) {
            automation.rootInActiveWindow?.packageName?.toString() == "com.android.settings"
        }
        check(automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
        compose.waitUntil(10_000) {
            automation.rootInActiveWindow?.packageName?.toString() == instrumentation.targetContext.packageName
        }
        compose.onNodeWithTag("consent_app_usage").performScrollTo().assertIsOn().performClick()
        toggled(false)
        compose.onNodeWithTag("settings_back").performClick()
        compose.onNodeWithTag("settings_close").performClick()
        compose.activityRule.scenario.recreate()
        open()
        compose.onNodeWithTag("consent_app_usage").performScrollTo().assertIsOff()
    }
}
