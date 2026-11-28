package com.aislebyte.mira

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import android.net.ConnectivityManager
import com.aislebyte.core.*
import com.aislebyte.mira.ui.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class PocketGenreUiTest {
    @get:Rule val ui = createComposeRule()
    private fun start(theme: String, mode: String, digits: String) {
        ui.setContent { MaterialTheme { PocketGamePanel(theme, MiraCopy(true), { prompt ->
            check(prompt.contains(mode))
            "$mode\nNight Shift\nRover|Beacon\n$digits"
        }) {} } }
    }
    private fun click(tag: String) = ui.onNodeWithTag(tag).performScrollTo().performClick()

    @Test fun manuallyChosenPuzzleStillPlaysThroughWithNativeControls() {
        start("", "LIGHTS", "123456")
        ui.onNodeWithTag("game_create").assertIsNotEnabled()
        ui.onNodeWithTag("game_theme").performScrollTo().performTextInput("달 기지")
        click("genre_LIGHTS")
        click("game_create")
        (0..5).forEach { click("tile_$it") }
        ui.onNodeWithTag("arcade_won").assertExists()
        click("arcade_restart")
        ui.onNodeWithTag("tile_0").assertExists()
        click("arcade_new")
        ui.onNodeWithTag("genre_FREE").assertIsSelected()
        ui.onNodeWithTag("game_create").assertIsEnabled()
    }

    @Test fun generatedDuelCanBePlayedToVictory() {
        start("슬라임 턴제 전투 모드로 만들어줘", "DUEL", "123123")
        listOf("GUARD", "GUARD", "ATTACK", "GUARD", "GUARD").forEach { click("duel_" + it) }
        ui.onNodeWithTag("arcade_won").assertExists()
    }

    @Test fun platformerRunsFallsAndCanRestart() {
        start("달 플랫포머 모드로 만들어줘", "PLATFORM", "123123")
        ui.onNodeWithTag("arcade_jump").assertIsNotEnabled()
        click("arcade_start")
        click("arcade_jump")
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("arcade_lost").fetchSemanticsNodes().isNotEmpty() }
        click("arcade_restart")
        ui.onNodeWithTag("arcade_start").assertExists()
    }

    @Test fun survivorSupportsMovementAndPause() {
        start("유령 뱀서라이크 모드로 만들어줘", "SURVIVOR", "112233")
        click("arcade_start")
        click("arcade_left")
        ui.onNodeWithTag("arcade_left").assertIsNotEnabled()
        click("arcade_start")
        ui.onNodeWithTag("arcade_right").assertIsNotEnabled()
        click("arcade_start")
        click("arcade_right")
        ui.onNodeWithTag("arcade_left").assertIsEnabled()
    }

    @Test fun wrongGenreCannotRunAndRetryRemainsAvailable() {
        var calls = 0
        ui.setContent { MaterialTheme { PocketGamePanel("플랫포머 모드로 만들어줘", MiraCopy(true), {
            calls++
            "DUEL\nNight\nCat|Mouse\n123123"
        }) {} } }
        ui.onNodeWithTag("game_notice").assertExists()
        ui.onNodeWithTag("game_create").assertIsEnabled()
        assertEquals(2, calls)
    }
}

class PocketGenreRealModelTest {
    @Test fun installedModelCreatesTheFourNewGenresOffline() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("verifyRealPocketGenres") == "true")
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MiraApplication
        assertNull(app.getSystemService(ConnectivityManager::class.java).activeNetwork)
        assertEquals(Availability.AVAILABLE, app.localEngine.status())
        for (genre in PocketGenre.entries.filter { it !in setOf(PocketGenre.ESCAPE, PocketGenre.QUIZ, PocketGenre.STORY) }) {
            withTimeout(90_000) {
                val prompt = arcadeDesignPrompt(genre, "달 기지에서 놀기", true)
                val spec = parseArcadeDesign(genre, app.localEngine.gameText(prompt)) ?:
                    parseArcadeDesign(genre, app.localEngine.gameText(prompt + "\nReturn only the four requested lines."))
                assertNotNull(genre.name, spec)
            }
        }
    }
}
