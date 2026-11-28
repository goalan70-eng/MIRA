package com.aislebyte.mira

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.*
import com.aislebyte.mira.ui.MiraCopy
import com.aislebyte.mira.ui.PocketGamePanel
import com.google.firebase.FirebaseApp
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class CloudPocketGameTest {
    @get:Rule val ui = createComposeRule()
    private fun click(tag: String) = ui.onNodeWithTag(tag).performScrollTo().performClick()

    @Test fun quizSendsOnlyEditedBriefAndPlaysToScoreWithoutFurtherCalls() {
        val sent = mutableListOf<String>()
        var localCalls = 0
        ui.setContent {
            MaterialTheme {
                PocketGamePanel("클라우드로 비공개 예시 퀴즈 만들어줘", MiraCopy(true), { localCalls++; "" },
                    cloudCreate = { brief, ko, genre ->
                        sent += brief
                        assertTrue(ko)
                        assertEquals(PocketGenre.QUIZ, genre)
                        createPocketGame(brief, ko, genre) {
                            """우주 여행
                               |붉은 행성은?|화성|금성|지구|1|화성은 붉어요.
                               |지구의 위성은?|태양|달|화성|2|달은 지구를 돌아요.
                               |별은 어느 것일까요?|금성|수성|태양|3|태양은 별이에요.""".trimMargin()
                        }
                    }) {}
            }
        }
        ui.onNodeWithTag("game_cloud").assertIsSelected()
        ui.onNodeWithTag("game_create").assertIsNotEnabled()
        ui.onNodeWithText("클라우드로 비공개 예시 퀴즈 만들어줘").assertDoesNotExist()
        ui.onNodeWithTag("game_theme").performScrollTo().performTextReplacement("우주 퀴즈")
        ui.waitForIdle()
        assertTrue(sent.isEmpty())
        click("game_create")
        for (answer in listOf(0, 0, 2)) {
            click("trivia_choice_$answer")
            ui.onNodeWithTag("trivia_choice_0").assertIsNotEnabled()
            ui.onNodeWithTag("trivia_explanation").assertExists()
            click("trivia_next")
        }
        ui.onNodeWithTag("trivia_score").assertTextContains("2 / 3", substring = true)
        click("trivia_replay")
        ui.onNodeWithTag("trivia_question").assertTextEquals("붉은 행성은?")
        assertEquals(listOf("우주 퀴즈"), sent)
        assertEquals(0, localCalls)
    }

    @Test fun cloudFailureLeavesBriefEditableAndLocalRetryIsExplicit() {
        var localCalls = 0
        var cloudCalls = 0
        ui.setContent {
            PocketGamePanel("Make a cloud duel game", MiraCopy(false), { localCalls++; "DUEL\nCastle\nKnight|Dragon\n123123" },
                cloudCreate = { _, _, _ -> cloudCalls++; error("offline") }) {}
        }
        ui.onNodeWithTag("game_theme").performScrollTo().performTextInput("Castle duel")
        click("genre_DUEL")
        click("game_create")
        ui.onNodeWithTag("game_notice").assertTextContains("connection", substring = true)
        ui.onNodeWithTag("game_theme").assertTextContains("Castle duel")
        assertEquals(0, localCalls)
        click("game_local")
        click("game_create")
        click("duel_ATTACK")
        assertEquals(1, localCalls)
        assertEquals(1, cloudCalls)
    }

    @Test fun structuredAdventureUsesTheSameBoundsAndGraphChecks() {
        val json = """{"title":"Ship","cover":{"ink":"ICE","points":[{"x":1,"y":2},{"x":6,"y":8}]},
            "scenes":[{"line":"Land?","choices":[{"label":"Dock","target":1,"points":1},{"label":"Sail","target":2,"points":-1}]},
            {"line":"At port","choices":[]},{"line":"At sea","choices":[]}]}"""
        fun parse(text: String) = com.aislebyte.mira.ai.CloudAdventureFormat.parse(text, "harbor")
        assertTrue(parse(json)?.content is PocketCreation.Scenes)
        assertNull(parse(json.replace("\"target\":1","\"target\":0")))
        assertNull(parse(json.replace("\"target\":2","\"target\":3")))
        assertNull(parse(json.replace("\"x\":6","\"x\":11")))
        assertNull(parse(json.replace("Dock","Door|END")))
    }

    @Test fun cloudDirectorSandboxDrawsAndExecutesTheAuthoredRoutesOffline() {
        var calls = 0
        ui.setContent {
            PocketGamePanel("클라우드로 대화형 모험 만들어줘", MiraCopy(true), { error("unexpected local call") },
                cloudCreate = { brief, ko, genre ->
                    directPocketGame(brief, ko, genre) {
                        calls++
                        "FORMAT|SCENES\nART|ICE|0X0P7X9\n탑의 신호\nNODE|0|문을 열까요?\nPICK|열기|1|2\nPICK|기다리기|2|-1\nEND|1|불이 켜졌어요.\nART|RUST|1X6P5X1\nEND|2|배가 떠났어요."
                    }
                }) {}
        }
        ui.onNodeWithTag("game_theme").performScrollTo().performTextInput("대화형 모험")
        click("game_create")
        ui.onNodeWithTag("game_director_art").assertExists()
        click("director_game_choice_0")
        ui.onNodeWithTag("director_game_line").assertTextContains("불이 켜졌어요.", substring = true)
        ui.onNodeWithTag("director_game_score").assertTextContains("2", substring = true)
        click("director_game_replay")
        click("director_game_choice_1")
        ui.onNodeWithTag("director_game_line").assertTextContains("배가 떠났어요.", substring = true)
        assertEquals(1, calls)
    }

    @Test fun ordinaryChatGameStillStartsLocallyWhenCloudIsConfigured() {
        var local = 0
        var cloud = 0
        ui.setContent {
            PocketGamePanel("Make a duel game in turn-based battle mode", MiraCopy(false),
                { local++; "DUEL\nStars\nKnight|Dragon\n123123" },
                cloudCreate = { _, _, _ -> cloud++; null }) {}
        }
        click("duel_ATTACK")
        assertEquals(1, local)
        assertEquals(0, cloud)
    }

    @Test fun branchingConversationReplaysAllFourEndingsFromOneDesign() {
        var calls = 0
        ui.setContent {
            PocketGamePanel("Make a cloud dialogue adventure", MiraCopy(false), { error("unexpected local call") },
                cloudCreate = { brief, ko, genre ->
                    calls++
                    assertEquals(PocketGenre.STORY, genre)
                    createPocketGame(brief, ko, genre) {
                        "Last ferry\nWhere next?|Dock|Bridge\nBoat ready?|Sail|Wait\nBridge closed?|Climb|Call\nOpen sea\nThe morning boat\nThe hilltop\nA rescue"
                    }
                }) {}
        }
        ui.onNodeWithTag("game_theme").performScrollTo().performTextInput("A branching ferry story")
        click("genre_STORY")
        click("game_create")
        val endings = listOf("Open sea", "The morning boat", "The hilltop", "A rescue")
        for (route in endings.indices) {
            click("adventure_reply_" + route / 2)
            ui.onNodeWithTag("adventure_line").assertTextContains(if (route < 2) "Boat ready?" else "Bridge closed?", substring = true)
            click("adventure_reply_" + route % 2)
            ui.onNodeWithTag("adventure_ending").assertTextEquals(endings[route])
            click("adventure_replay")
        }
        assertEquals(1, calls)
    }

    @Test fun cloudCanAuthorPlayableTurnBasedRules() {
        var requests = 0
        ui.setContent {
            PocketGamePanel("", MiraCopy(false), { error("unexpected local call") },
                cloudCreate = { brief, ko, genre ->
                    requests++
                    createPocketGame(brief, ko, genre) {
                        "RULES\nMoon rescue\nOxygen|Signal\n6 0 6\nB>=6\nA<=0\n2 -1 0\nTransmit|A>=2|-2 3\nCharge|*|2 0"
                    }
                }) {}
        }
        ui.onNodeWithTag("game_local").assertIsSelected()
        ui.onNodeWithTag("game_theme").performScrollTo().performTextInput("Make a survival game on the moon")
        click("game_cloud")
        ui.onNodeWithTag("game_create").assertIsNotEnabled()
        ui.onNodeWithTag("game_theme").performScrollTo().performTextInput("A fictional moon rescue")
        click("game_create")
        click("rules_move_0")
        click("rules_move_0")
        ui.onNodeWithTag("rules_won").assertExists()
        assertEquals(1, requests)
    }
}

/** Explicit opt-in plus project binding keeps normal instrumentation entirely offline. */
class LiveCloudPocketGameTest {
    @get:Rule val ui = createComposeRule()

    @Test fun realDirectorCreatesAndPlaysTwoGames() {
        val registry = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("verifyCloudGames") == "true")
        assertEquals(requireNotNull(args.getString("expectedProjectId")), FirebaseApp.getInstance().options.projectId)
        assertTrue(BuildConfig.GAME_CLOUD_ENABLED)
        val app = registry.targetContext.applicationContext as MiraApplication
        val quizBrief = "클라우드로 태양계 퀴즈 만들어줘"
        val adventureBrief = "Make a cloud dialogue adventure about a lost lighthouse keeper, with clues and distinct endings."
        val adventureOnly = args.getString("adventureOnly") == "true"
        val brief = androidx.compose.runtime.mutableStateOf(if (adventureOnly) adventureBrief else quizBrief)
        var result: DirectedGame? = null
        val failure = java.util.concurrent.atomic.AtomicReference<String?>()
        ui.setContent {
            androidx.compose.runtime.key(brief.value) {
                PocketGamePanel(brief.value, MiraCopy(brief.value == quizBrief), { error("unexpected local call") },
                    cloudCreate = { text, ko, genre ->
                        try {
                            app.cloudGameDesigner.create(text, ko, genre).also {
                                result = it
                                if (it == null) failure.set("Design rejected by validator")
                            }
                        } catch (e: Exception) {
                            failure.set(e.javaClass.simpleName)
                            throw e
                        }
                    }) {}
            }
        }
        fun click(tag: String) = ui.onNodeWithTag(tag).performScrollTo().performClick()
        fun create(): DirectedGame {
            ui.onNodeWithTag("game_theme").performScrollTo().performTextInput(brief.value)
            click("game_create")
            ui.waitUntil(100_000) { failure.get() != null || ui.runOnUiThread { result != null } }
            assertNull("Firebase director failed", failure.get())
            ui.onNodeWithTag("game_director_art").assertExists()
            return ui.runOnUiThread { requireNotNull(result) }
        }
        fun evidence(key: String, value: String) {
            registry.sendStatus(0, android.os.Bundle().apply { putString(key, value) })
        }
        if (!adventureOnly) {
            val quiz = (create().content as PocketCreation.Quiz).design
            for (q in quiz.questions) {
                click("trivia_choice_" + q.answer)
                click("trivia_next")
            }
            ui.onNodeWithTag("trivia_score").assertTextContains("3 / 3", substring = true)
            evidence("quiz", quiz.title + " / " + quiz.questions.first().prompt)
            ui.runOnIdle { result = null; brief.value = adventureBrief }
        }
        val graph = (create().content as PocketCreation.Scenes).design
        fun playFirstPath(): Int {
            var id = 0
            var points = 0
            while (graph.scenes[id].choices.isNotEmpty()) {
                val choices = graph.scenes[id].choices
                val i = 0
                click("director_game_choice_$i")
                id = choices[i].target
                points += choices[i].points
            }
            ui.onNodeWithTag("director_game_line").assertTextContains(graph.scenes[id].line, substring = true)
            ui.onNodeWithTag("director_game_score").assertTextContains("  $points", substring = true)
            return id
        }
        val end = playFirstPath()
        click("director_game_replay")
        // Find a concrete choice sequence reaching a different ending, even for graphs that merge.
        fun alternate(id: Int): List<Int>? {
            val moves = graph.scenes[id].choices
            if (moves.isEmpty()) return emptyList<Int>().takeIf { id != end }
            moves.forEachIndexed { i, move -> alternate(move.target)?.let { return listOf(i) + it } }
            return null
        }
        var other = 0
        for (i in requireNotNull(alternate(0))) {
            click("director_game_choice_$i")
            other = graph.scenes[other].choices[i].target
        }
        ui.onNodeWithTag("director_game_line").assertTextContains(graph.scenes[other].line, substring = true)
        evidence("adventure", graph.title + " / nodes=" + graph.scenes.size + " / endings=" + graph.scenes.count { it.choices.isEmpty() })
        evidence("played_endings", graph.scenes[end].line + " / " + graph.scenes[other].line)
    }
}
