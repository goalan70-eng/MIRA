package com.aislebyte.mira

import android.media.MediaPlayer
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.*
import com.aislebyte.mira.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ChatIllusionsUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun terminalRecoversToChatWithoutChangingItsContent() {
        val cue = mutableStateOf<SceneEffect?>(SceneEffect.TERMINAL_RESET)
        compose.setContent {
            androidx.compose.foundation.layout.Box {
                androidx.compose.material3.Text("Original reply")
                IllusionOverlay(cue.value, .8f, false, MiraCopy(true), androidx.compose.ui.Modifier.matchParentSize())
            }
        }
        compose.onNodeWithTag("mira_terminal", useUnmergedTree = true).assertIsDisplayed()
        compose.runOnIdle { cue.value = null }
        compose.onNodeWithTag("mira_terminal", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("Original reply").assertIsDisplayed()
    }

    @Test fun phantomDraftCanBeEditedAndOnlyRealUserActionSends() {
        val draft = mutableStateOf("original")
        val cue = mutableStateOf<SceneEffect?>(SceneEffect.DRAFT_TAKEOVER)
        val sent = mutableListOf<String>()
        compose.setContent {
            Column {
                ChatComposer(input = draft.value, onChange = { draft.value = it }, state = ChatState(loaded = true),
                    t = MiraCopy(false), send = { sent += draft.value }, cancel = {}, voice = {},
                    draftProjection = if (cue.value != null) "Stay here" else null)
                IllusionOverlay(cue.value, .9f, false, MiraCopy(false))
            }
        }
        fun tag(name: String) = compose.onNodeWithTag(name, useUnmergedTree = true)
        tag("phantom_draft").assertExists()
        tag("illusion_caption").assertExists()
        tag("chat_input").performTextReplacement("my own draft")
        compose.runOnIdle { assertTrue(sent.isEmpty()); cue.value = null }
        tag("phantom_draft").assertDoesNotExist()
        tag("illusion_caption").assertDoesNotExist()
        tag("chat_input").assertTextEquals("my own draft").performImeAction()
        compose.runOnIdle { assertEquals(listOf("my own draft"), sent) }
    }

    @Test fun fictionalButtonMovesAndRealBackStillRecoversTheChat() {
        val active = mutableStateOf(true)
        compose.setContent {
            androidx.activity.compose.BackHandler(enabled = active.value) { active.value = false }
            Column {
                if (active.value) PhantomDismiss(0f, MiraCopy(false))
                androidx.compose.material3.Text("Original reply")
            }
        }
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Continue").assertExists()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag("phantom_dismiss").assertDoesNotExist()
        compose.onNodeWithText("Original reply").assertIsDisplayed()
    }

    @Test fun bothSoundAssetsDecodeLocally() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        for (clip in listOf(R.raw.mira_static_cut, R.raw.mira_scratch_keys)) {
            val player = requireNotNull(MediaPlayer.create(app, clip))
            try { assertTrue(player.duration in 620..680); player.setVolume(0f, 0f); player.start() }
            finally { player.release() }
        }
    }
}
