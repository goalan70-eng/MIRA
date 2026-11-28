package com.aislebyte.mira

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aislebyte.core.Availability
import com.aislebyte.mira.appearance.AppearanceSettings
import com.aislebyte.mira.ui.ChatAiReadiness
import com.aislebyte.mira.ui.MiraCopy
import com.aislebyte.mira.ui.MiraTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatAiReadinessPresentationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun actionsFollowReadinessAndRequireATap() {
        val status = mutableStateOf(Availability.NOT_CONFIGURED)
        val checking = mutableStateOf(true)
        val replyFailed = mutableStateOf(false)
        val actions = mutableListOf<String>()
        compose.setContent {
            MiraTheme(AppearanceSettings()) {
                ChatAiReadiness(status.value, checking.value, MiraCopy(false),
                    { actions += "download" }, { actions += "retry" }, { actions += "diagnostics" }, demo = { actions += "demo" },
                    unanswered = replyFailed.value, replyFailed = replyFailed.value)
            }
        }
        compose.onNodeWithText("Checking on-device AI…").assertIsDisplayed()
        compose.onNodeWithTag("chat_ai_diagnostics").assertDoesNotExist()
        compose.onNodeWithTag("chat_ai_try_demo").assertDoesNotExist()
        compose.runOnIdle { checking.value = false }
        compose.onNodeWithText("Try chat with scripted replies").performClick()
        compose.onNodeWithTag("chat_ai_diagnostics").performClick()
        compose.runOnIdle { status.value = Availability.DOWNLOADABLE }
        compose.onNodeWithTag("chat_ai_download").performClick()
        compose.runOnIdle { status.value = Availability.DOWNLOADING }
        compose.onNodeWithTag("chat_ai_download").assertDoesNotExist()
        compose.runOnIdle { status.value = Availability.FAILED }
        compose.onNodeWithTag("chat_ai_retry").performClick()
        compose.runOnIdle { status.value = Availability.AVAILABLE }
        compose.onNodeWithTag("chat_ai_readiness").assertDoesNotExist()
        compose.runOnIdle { replyFailed.value = true }
        compose.onNodeWithText("On-device AI couldn’t answer this message.").assertIsDisplayed()
        compose.onNodeWithText("Try a scripted reply to this message").performClick()
        compose.runOnIdle { assertEquals(listOf("demo", "diagnostics", "download", "retry", "demo"), actions) }
    }
}
