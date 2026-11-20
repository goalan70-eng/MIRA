package com.aislebyte.mira

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aislebyte.core.ChatState
import com.aislebyte.core.InteractionPhase
import com.aislebyte.core.Message
import com.aislebyte.core.Role
import com.aislebyte.core.StoredData
import com.aislebyte.mira.ui.ChatComposer
import com.aislebyte.mira.ui.MiraCopy
import com.aislebyte.mira.ui.MiraTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FollowUpComposerTest {
    @get:Rule val compose = createComposeRule()

    @Test fun inFlightChatKeepsFollowUpSendAndCancelAvailable() {
        val state = ChatState(
            data = StoredData(messages = listOf(Message("active", 1, Role.USER, "first question"))),
            loaded = true,
            busy = true,
            activeRequestId = "active",
            interactionPhase = InteractionPhase.REPLYING,
        )
        var sent = 0
        var cancelled = 0
        compose.setContent {
            MiraTheme {
                ChatComposer("extra detail", {}, state, MiraCopy(false), { sent++ }, { cancelled++ }, {})
            }
        }
        compose.onNodeWithTag("send_button").assertIsEnabled().performClick()
        compose.onNodeWithTag("cancel_button").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(1, sent)
            assertEquals(1, cancelled)
        }
    }
}
