package com.aislebyte.mira

import android.net.ConnectivityManager
import android.provider.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.*
import com.aislebyte.mira.ui.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

private fun fieldOfflineApp(): MiraApplication {
    val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MiraApplication
    assertEquals(1, Settings.Global.getInt(app.contentResolver, Settings.Global.AIRPLANE_MODE_ON))
    assertNull(app.getSystemService(ConnectivityManager::class.java).activeNetwork)
    return app
}

class InventedFieldUiTest {
    @get:Rule val ui = createComposeRule()
    private val run = "FIELD\n달 기지\n수정|유령\nRUN EXIT 0 24\nMOVE PUSH 2 STILL\n........\n........\nS.....E.\n##..####"
    private val roam = "FIELD\n마지막 불빛\n수정|유령\nROAM CLEAR 1 36\nIDLE REMOVE 2 STILL\n......\nS.X...\n......"
    private fun click(tag: String) = ui.onNodeWithTag(tag).performScrollTo().performClick()
    private fun wait(tag: String) = ui.waitUntil(12_000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    @Test fun freeCreationRunsGeneratedMovementWinReplayAndRegenerationOffline() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("verifyOfflineGame") == "true")
        fieldOfflineApp()
        val calls = mutableListOf<String>()
        ui.setContent { MaterialTheme { PocketGamePanel("유령을 없애는 뱀서라이크 게임 만들어줘",MiraCopy(true), {
            calls += it
            if (calls.size == 1) roam else roam.replace("마지막 불빛","밤의 등대").replace("IDLE REMOVE 2","MOVE REMOVE 2")
        }) {} } }
        wait("field_board")
        ui.onNodeWithTag("field_RIGHT").assertIsNotEnabled()
        click("field_start")
        click("field_RIGHT")
        wait("field_won")
        click("field_replay")
        ui.onNodeWithTag("field_RIGHT").assertIsNotEnabled()
        click("field_regenerate")
        wait("field_board")
        ui.onNodeWithText("밤의 등대").assertExists()
        assertEquals(2,calls.size)
        fieldOfflineApp()
    }

    @Test fun freePlatformerRejectsTheWrongPhysicsAndAllowsReplayAfterAFall() {
        var calls = 0
        ui.setContent { MaterialTheme { PocketGamePanel("달에서 점프하는 게임 만들어줘",MiraCopy(false), {
            calls++
            if (calls == 1) roam else run
        }) {} } }
        wait("field_board")
        ui.onNodeWithTag("field_JUMP").assertIsNotEnabled()
        assertEquals(2,calls)
        click("field_start")
        wait("field_lost")
        click("field_replay")
        ui.onNodeWithTag("field_start").assertExists()
        assertEquals(2,calls)
    }
}

class InventedFieldRealNanoTest {
    @Test fun physicalDeviceInventsTwoPlayableActionGamesWithoutANetwork() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("verifyRealInventedField") == "true")
        val app = fieldOfflineApp()
        assertEquals(Availability.AVAILABLE,app.localEngine.status())
        for ((request,motion) in listOf("달에서 점프하는 플랫포머 만들어줘" to FieldMotion.RUN,
            "손전등으로 유령을 밀어내는 뱀서라이크 만들어줘" to FieldMotion.ROAM)) {
            val result = withTimeout(90_000) { createPocketGame(request,true,null,app.localEngine::gameText) }
            assertTrue("No validated local field for " + motion.name,result is PocketCreation.Field)
            assertEquals(motion,(result as PocketCreation.Field).design.motion)
        }
        fieldOfflineApp()
        Unit
    }
}
