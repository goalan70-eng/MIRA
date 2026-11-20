package com.aislebyte.mira

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aislebyte.mira.appearance.AppearanceSettings
import com.aislebyte.mira.shortcut.*
import com.aislebyte.mira.ui.HomeShortcutControls
import com.aislebyte.mira.ui.MiraTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeShortcutUiTest {
    @get:Rule val compose=createComposeRule()
    @Test fun missingPortraitPreventsPinAndExplainsTheRequirement() {
        compose.setContent {MiraTheme(AppearanceSettings()){Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            HomeShortcutControls(HomeShortcutState(checked=true,supported=true),false,true,{}, {}, {}, {})
        }}}
        compose.onNodeWithTag("home_shortcut_pin").assertIsNotEnabled()
        compose.onNodeWithTag("home_shortcut_status").assertTextContains("먼저 MIRA 외형을 선택",substring=true)
    }
    @Test fun pendingRequestDoesNotClaimSuccessAndRecoveryStaysAvailableAfterWithdrawal() {
        var restored=0
        compose.setContent {MiraTheme(AppearanceSettings()){Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            HomeShortcutControls(HomeShortcutState(checked=true,supported=true,pinned=true,restorePending=true,
                notice=HomeShortcutNotice.RECOVERY_PENDING),false,true,{}, {}, {}, {restored++})
        }}}
        compose.onNodeWithTag("home_shortcut_status").assertTextContains("복구를 아직 확인",substring=true)
        compose.onNodeWithTag("home_shortcut_horror").assertIsOff().assertIsNotEnabled()
        compose.onNodeWithTag("home_shortcut_restore").performScrollTo().assertIsEnabled().performClick()
        assertEquals(1,restored)
    }
    @Test fun nativeConfirmationAndLocalPreviewAreClearlyLabeled() {
        compose.setContent {MiraTheme(AppearanceSettings()){Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            HomeShortcutControls(HomeShortcutState(checked=true,supported=true,notice=HomeShortcutNotice.CONFIRM_ON_HOME),true,true,{}, {}, {}, {})
        }}}
        compose.onNodeWithTag("home_shortcut_status").assertTextContains("추가 확인",substring=true)
        compose.onNodeWithTag("home_shortcut_preview").performScrollTo().assertTextContains("AI 호출 없음",substring=true).assertIsNotEnabled()
    }
    @Test fun stopAndOptOutRemainAvailableWhileTheLauncherIsBusy() {
        var restored=0;var optedOut=false
        compose.setContent {MiraTheme(AppearanceSettings()){Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            HomeShortcutControls(HomeShortcutState(checked=true,supported=true,pinned=true,busy=true,allowed=true),true,true,
                {}, {optedOut=!it}, {}, {restored++})
        }}}
        compose.onNodeWithTag("home_shortcut_horror").performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithTag("home_shortcut_restore").performScrollTo().assertIsEnabled().performClick()
        assertTrue(optedOut);assertEquals(1,restored)
    }
    @Test fun cooldownExplainsWhyThePreviewIsUnavailable() {
        compose.setContent {MiraTheme(AppearanceSettings()){Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            HomeShortcutControls(HomeShortcutState(checked=true,supported=true,pinned=true,allowed=true,ready=true,cooldownSeconds=29),true,true,{}, {}, {}, {})
        }}}
        compose.onNodeWithTag("home_shortcut_preview").performScrollTo().assertIsNotEnabled().assertTextContains("29초",substring=true)
    }
    @Test fun acceptedStopIsVisibleWhileWaitingForTheLauncher() {
        compose.setContent {MiraTheme(AppearanceSettings()){Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            HomeShortcutControls(HomeShortcutState(checked=true,supported=true,pinned=true,busy=true,allowed=true,stopping=true),true,true,{}, {}, {}, {})
        }}}
        compose.onNodeWithTag("home_shortcut_status").assertTextContains("복구를 요청했어요",substring=true)
        compose.onNodeWithTag("home_shortcut_preview").performScrollTo().assertIsNotEnabled()
    }

}
