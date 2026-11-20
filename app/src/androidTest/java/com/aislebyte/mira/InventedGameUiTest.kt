package com.aislebyte.mira

import android.net.ConnectivityManager
import android.provider.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.*
import com.aislebyte.mira.ui.MiraCopy
import com.aislebyte.mira.ui.PocketGamePanel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

private fun verifyFlightMode(app: MiraApplication) {
    assertEquals(1, Settings.Global.getInt(app.contentResolver, Settings.Global.AIRPLANE_MODE_ON))
    assertNull(app.getSystemService(ConnectivityManager::class.java).activeNetwork)
}

class InventedGameUiTest {
    @get:Rule val ui = createComposeRule()
    private fun click(tag: String) = ui.onNodeWithTag(tag).performScrollTo().performClick()
    private fun waitFor(tag: String) = ui.waitUntil(8_000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private val rescue = "RULES\n마지막 신호\n산소|신호\n6 0 6\nB>=6\nA<=0\n2 -1 0\n송신|A>=2|-2 3\n충전|*|2 0"
    private val orbit = "RULES\n궤도 정렬\n열|연료\n2 6 5\nA=5\nB<=0\n0 0 0\n추진|*|2 -1\n정렬|A>=3|1 -2\n냉각|*|-1 1"

    @Test fun sameOfflineRequestBuildsTwoDifferentPlayableRuleSetsFromInjectedModelOutputs() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MiraApplication
        assumeTrue(InstrumentationRegistry.getArguments().getString("verifyOfflineGame") == "true")
        verifyFlightMode(app)
        val calls = mutableListOf<String>()
        ui.setContent { MaterialTheme { PocketGamePanel("달 기지 게임 만들어줘", MiraCopy(true), { prompt ->
            calls += prompt
            if (calls.size == 1) rescue else orbit
        }) {} } }
        waitFor("rules_meters")
        click("rules_move_0")
        click("rules_move_0")
        ui.onNodeWithTag("rules_won").assertExists()
        click("rules_replay")
        ui.onNodeWithTag("rules_meters").assertTextContains("산소 6", substring = true)
        assertEquals(1, calls.size)
        click("rules_regenerate")
        waitFor("rules_move_2")
        ui.onNodeWithTag("rules_move_1").assertIsNotEnabled()
        click("rules_move_0")
        click("rules_move_1")
        ui.onNodeWithTag("rules_won").assertExists()
        assertEquals(2, calls.size)
        assertEquals(calls[0], calls[1])
        verifyFlightMode(app)
    }

    @Test fun invalidFreeRulesNeverOpenAnExistingGenre() {
        var calls = 0
        ui.setContent { MaterialTheme { PocketGamePanel("아무 게임 만들어줘", MiraCopy(true), {
            calls++
            if (calls == 1) rescue.replace("B>=6","B>=0") else "DUEL\nNight\nCat|Mouse\n123123"
        }) {} } }
        waitFor("game_notice")
        ui.onNodeWithTag("game_create").assertIsEnabled()
        ui.onNodeWithTag("rules_meters").assertDoesNotExist()
        ui.onNodeWithTag("duel_ATTACK").assertDoesNotExist()
        assertEquals(2, calls)
    }
}

class InventedGameRealNanoTest {
    @Test fun supportedDeviceAuthorsAPlayableRuleSetInFlightMode() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("verifyRealInventedGame") == "true")
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MiraApplication
        verifyFlightMode(app)
        assertEquals(Availability.AVAILABLE, app.localEngine.status())
        val made = withTimeout(90_000) {
            createPocketGame("바닷물이 차기 전에 등대에 연료를 모으는 게임", true, null, app.localEngine::gameText)
        }
        assertTrue("No playable model-authored design", made is PocketCreation.Rules)
        val game = (made as PocketCreation.Rules).design
        var frontier = setOf(game.start)
        var won = false
        for (turn in 1..game.turnLimit) {
            frontier = frontier.filter { game.outcome(it) == RuleOutcome.PLAY }.flatMap { state ->
                game.actions.indices.filter { game.enabled(state,it) }.map { game.play(state,it) }
            }.toSet()
            if (frontier.any { game.outcome(it) == RuleOutcome.WON }) { won = true; break }
        }
        assertTrue(won)
        verifyFlightMode(app)
    }
}
