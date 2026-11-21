package com.aislebyte.mira

import android.net.ConnectivityManager
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModelProvider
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
import org.junit.rules.RuleChain

class PocketEscapeUiTest {
    @get:Rule val ui = createComposeRule()
    private val design = "마지막 열차\n객차|운전실\n승차권|뒷면이 닳았다\n전등|덮개에 흔적이 있다\n시계|바늘이 멈췄다\n312"

    @Test fun injectedModelResponseCanBePlayedThroughIncludingAFreeQuestion() {
        val prompts = mutableListOf<String>()
        ui.setContent {
            MaterialTheme { PocketGamePanel("야간열차 방탈출 모드로 만들어줘", MiraCopy(true), { prompt ->
                prompts.add(prompt)
                if (prompts.size == 1) design else "승차권 뒷면을 살펴봐."
            }) {} }
        }
        fun click(tag: String) = ui.onNodeWithTag(tag).performScrollTo().performClick()
        click("game_object_0")
        ui.onNodeWithTag("game_object_2").assertDoesNotExist()
        ui.onNodeWithTag("game_question").performScrollTo().performTextInput("아까 승차권에는 뭐가 있었지?")
        click("game_ask")
        ui.onNodeWithTag("game_reply").assertTextEquals("승차권 뒷면을 살펴봐.")
        assertEquals(2, prompts.size)
        assertTrue(prompts[0].contains("야간열차"))
        assertFalse(prompts[1].contains("바늘이 멈췄다"))
        click("game_object_1")
        click("game_object_2")
        val code = listOf(2, 0, 1).joinToString("") {
            ui.onNodeWithTag("game_digit_" + it).fetchSemanticsNode().config[SemanticsProperties.Text].single().text.takeLast(1)
        }
        ui.onNodeWithTag("game_code").performScrollTo().performTextReplacement("000")
        click("game_unlock")
        ui.onNodeWithTag("game_won").assertDoesNotExist()
        ui.onNodeWithTag("game_code").performScrollTo().performTextReplacement(code)
        click("game_unlock")
        ui.onNodeWithTag("game_won").assertExists()
    }

    @Test fun invalidDesignHasOneRetryAndNeverStartsAFabricatedGame() {
        var calls = 0
        ui.setContent { MaterialTheme { PocketGamePanel("방탈출 모드로 만들어줘", MiraCopy(true), { calls++; "bad output" }) {} } }
        ui.onNodeWithTag("game_notice").assertExists()
        ui.onNodeWithTag("game_object_0").assertDoesNotExist()
        ui.runOnIdle { assertEquals(2, calls) }
    }
}

class PocketEscapeEntryTest {
    private val ui = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(ui)

    @Test fun namedGenreRequestKeepsFreeCreationAsDefaultOffline() {
        val app = ui.activity.application as MiraApplication
        val vm = ViewModelProvider(ui.activity)[MiraViewModel::class.java]
        ui.waitUntil(15_000) { vm.state.value.loaded }
        assumeTrue(InstrumentationRegistry.getArguments().getString("verifyOfflineGame") == "true")
        assertNull(app.getSystemService(ConnectivityManager::class.java).activeNetwork)
        assumeTrue(runBlocking { app.localEngine.status() } != Availability.AVAILABLE)
        val messages = vm.state.value.data.messages
        for (request in listOf("유령 뱀서라이크 만들어줘", "레이싱 만들어줘", "반딧불이 우편 배달 게임 만들어줘")) {
            ui.onNodeWithTag("chat_input").performTextReplacement(request)
            ui.onNodeWithTag("chat_input").performImeAction()
            ui.waitUntil(30_000) { ui.onAllNodesWithTag("game_notice").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag("genre_FREE").assertIsSelected()
            ui.onNodeWithTag("game_theme").assertTextContains(request)
            ui.onNodeWithTag("game_close").performClick()
        }
        assertEquals(messages, vm.state.value.data.messages)
    }

    @Test fun offlineRequestOpensGameAndExplainsMissingLocalModel() {
        val app = ui.activity.application as MiraApplication
        val vm = ViewModelProvider(ui.activity)[MiraViewModel::class.java]
        ui.waitUntil(15_000) { vm.state.value.loaded }
        assumeTrue(InstrumentationRegistry.getArguments().getString("verifyOfflineGame") == "true")
        assertNull(app.getSystemService(ConnectivityManager::class.java).activeNetwork)
        assumeTrue(runBlocking { app.localEngine.status() } != Availability.AVAILABLE)
        val snapshot = vm.state.value.data.messages
        ui.onNodeWithTag("chat_input").performTextReplacement("야간열차 방탈출 만들어줘")
        ui.onNodeWithTag("chat_input").performImeAction()
        ui.waitUntil(30_000) { ui.onAllNodesWithTag("game_notice").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("game_object_0").assertDoesNotExist()
        ui.onNodeWithTag("game_close").performClick()
        ui.onNodeWithTag("chat_tools").performClick()
        ui.onNodeWithTag("chat_open_game").performScrollTo().performClick()
        ui.onNodeWithTag("game_create").assertIsNotEnabled()
        ui.onNodeWithTag("game_close").performClick()
        assertEquals(snapshot, vm.state.value.data.messages)
    }
}

class PocketEscapeRealModelTest {
    @Test fun installedNanoCreatesAndAnswersAnOfflineGame() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("verifyRealPocketGame") == "true")
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MiraApplication
        assertNull(app.getSystemService(ConnectivityManager::class.java).activeNetwork)
        assertEquals(Availability.AVAILABLE, app.localEngine.status())
        withTimeout(180_000) {
            val prompt = escapeDesignPrompt("야간열차", true)
            val design = parseEscapeGame(app.localEngine.gameText(prompt))
                ?: requireNotNull(parseEscapeGame(app.localEngine.gameText(prompt)))
            var play = EscapeRound(design).inspect(0)
            assertTrue(app.localEngine.gameText(play.guidePrompt("무엇을 발견했어?", true)).isNotBlank())
            play = play.inspect(1).inspect(2)
            assertTrue(play.unlock(design.order.joinToString("") { play.mark(it).toString() }).won)
        }
    }
}
