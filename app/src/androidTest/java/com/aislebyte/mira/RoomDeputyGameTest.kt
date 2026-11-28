package com.aislebyte.mira

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.aislebyte.core.*
import com.aislebyte.mira.ui.DirectedSceneGamePlayer
import com.aislebyte.mira.ui.MiraCopy
import org.junit.Rule
import org.junit.Test

class RoomDeputyGameTest {
    @get:Rule val ui = createComposeRule()

    @Test fun freeActionUsesLocalDeputyAndOnlyScoresOneAuthoredChoice() {
        val game = GameScenes("Harbor", listOf(
            GameScene("Fog gathers.", null, listOf(GameChoice("Light the beacon", 1, 3), GameChoice("Wait", 2, 0))),
            GameScene("The ship sees you.", null, emptyList()), GameScene("Silence.", null, emptyList())))
        ui.setContent {
            MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) {
                DirectedSceneGamePlayer(game, null, MiraCopy(false), { prompt ->
                    if (prompt.contains("send a signal")) "1" else "0"
                }) {}
            } }
        }
        val input = ui.onNodeWithTag("deputy_game_input")
        input.performTextInput("sleep")
        ui.onNodeWithTag("deputy_game_act").performScrollTo().performClick()
        ui.onNodeWithText("That action couldn't be matched. You can continue with a choice above.").assertExists()
        input.performTextReplacement("send a signal")
        ui.onNodeWithTag("deputy_game_act").performScrollTo().performClick()
        ui.onNodeWithTag("director_game_line").assertTextContains("The ship sees you.", substring = true)
        ui.onNodeWithTag("director_game_score").assertTextContains("3", substring = true)
    }
}
