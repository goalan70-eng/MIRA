package com.aislebyte.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class InventedGameTest {
    private val rescue = """RULES
Last relay
Air|Signal
6 0 6
B>=6
A<=0
2 -1 0
Transmit|A>=2|-2 3
Refill|*|2 0
Inspect|*|-1 1"""
    private val orbit = """RULES
Orbital trim
Heat|Fuel
2 6 5
A=5
B<=0
0 0 0
Thrust|*|2 -1
Align|A>=3|1 -2
Cool|*|-1 1"""

    @Test fun themesNeverSelectANativeRuleSetWithoutAnExplicitModeRequest() {
        for (text in listOf("수족관 경영 퍼즐 만들어줘", "달 플랫포머 만들어줘", "make me a platformer"))
            assertNull(requestedPocketControlMode(text))
        for (text in listOf("달 플랫포머 모드로 만들어줘", "create a platformer mode")) {
            assertTrue(isPocketGameRequest(text))
            assertEquals(PocketGenre.PLATFORM, requestedPocketControlMode(text))
        }
    }

    @Test fun customGenreRequestsReachFreeCreationWithThePlayersOriginalBrief() = runBlocking {
        val requests = listOf("레이싱 만들어줘", "카드 배틀 만들어줘", "종이비행기 우체국 게임으로 만들어줘",
            "‘달 우체국’ 게임 만들어줘", "리듬 게임 만들어줘", "Build me a deckbuilder")
        for (request in requests) {
            assertTrue(request, isPocketGameRequest(request))
            val selected = requestedPocketControlMode(request)
            assertNull(selected)
            val result = createPocketGame(request, true, selected) { prompt ->
                assertTrue(request, request in prompt)
                rescue
            }
            assertTrue(request, result is PocketCreation.Rules)
        }
    }

    @Test fun discussingGamesOrRequestingAnotherArtifactStaysInChat() {
        for (text in listOf("레이싱 포스터 만들어줘", "카드 배틀이 뭐야?", "레이싱 만들어주지 마",
            "‘게임 만들어줘’라고 말하면 어떻게 돼?", "게임 만들어줘 하면 되는 거야?",
            "카드 배틀 만드는 법 알려줘", "Build me a deckbuilder guide")) {
            assertFalse(text, isPocketGameRequest(text))
        }
    }

    @Test fun generatedRulesControlMovesGatesWorldEventsAndTerminalStates() {
        val g = requireNotNull(parseInventedGame(rescue))
        val one = g.play(g.start, 0)
        assertEquals(RuleState(4,3,1), one)
        val two = g.play(one, 0)
        assertEquals(RuleState(1,6,2), two)
        assertEquals(RuleOutcome.WON, g.outcome(two))
        assertEquals(two, g.play(two, 1))
        var expired = g.start
        repeat(g.turnLimit) { expired = g.play(expired, 1) }
        assertEquals(RuleOutcome.LOST, g.outcome(expired))
        val other = requireNotNull(parseInventedGame(orbit))
        assertFalse(other.enabled(other.start, 1))
        assertEquals(other.start, other.play(other.start, 1))
        assertEquals(RuleOutcome.WON, other.outcome(other.play(other.play(other.start, 0), 1)))
    }

    @Test fun rejectsUnsafeUnboundedTrivialAndImpossibleDesigns() {
        listOf(rescue.replace("B>=6","B>=0"), rescue.replace("B>=6","B>=3"),
            rescue.replace("B>=6","B=11"), rescue.replace("6 0 6","6 0 999"),
            rescue.replace("A<=0","B>=6"), rescue.replace("A>=2","openFile()"),
            rescue.replace("Transmit","<script>"), rescue.replace("2 -1 0","0 -1 0"),
            rescue.replace("Refill","Inspect"), rescue.replace("-2 3","-2 -3").replace("-1 1","-1 -1"),
            rescue + "\nEXEC device", "x".repeat(721)).forEach { assertNull(parseInventedGame(it)) }
    }

    @Test fun crossingBothThresholdsIsALossAndBlockedMovesDoNothing() {
        val g = requireNotNull(parseInventedGame(rescue))
        val end = g.play(RuleState(2,3,1),0)
        assertEquals(RuleOutcome.LOST, g.outcome(end))
        assertEquals(g.start, g.play(g.start, 99))
    }

    @Test fun identicalRequestsCanProduceDifferentMechanicsAndNeverLoadTheLastRound() = runBlocking {
        val responses = ArrayDeque(listOf(rescue, orbit, "invalid", "invalid"))
        suspend fun request() = createPocketGame("게임 하나 만들어줘", true, null) { responses.removeFirst() }
        val first = (request() as PocketCreation.Rules).design
        val second = (request() as PocketCreation.Rules).design
        assertNotEquals(first.actions, second.actions)
        assertNotEquals(first.win, second.win)
        assertNotEquals(first.interval, second.interval)
        assertNull(request())
        assertTrue(responses.isEmpty())
    }

    @Test fun retryUsesNewModelOutputAndGenericRequestsCannotSilentlyBecomeAStoredArcade() = runBlocking {
        val prompts = mutableListOf<String>()
        val game = createPocketGame("태풍이 오기 전에 다리를 완성하는 게임 만들어줘", true, null) { prompt ->
            prompts += prompt
            if (prompts.size == 1) "DUEL\nDuel\nFirst|Other\n123123" else rescue
        }
        assertTrue(game is PocketCreation.Rules)
        assertEquals(2, prompts.size)
        assertTrue(prompts.all { "다리를 완성" in it })
        assertNotEquals(prompts[0], prompts[1])
    }

    @Test fun parsersTolerateMarkdownFencesBlankLinesAndKoreanQuizAnswerSuffixes() = runBlocking {
        val fencedRules = "Here is your game:\n```text\n$rescue\n```".replace("B>=6", "B>=6\n")
        assertNotNull(parseInventedGame(fencedRules))
        val doubleEqOrbit = orbit.replace("A=5", "A==5")
        assertNotNull(parseInventedGame(doubleEqOrbit))
        val fencedQuiz = "```\n우주 퀴즈\n\n붉은 행성은? | 화성 | 금성 | 지구 | 1번 | 화성은 붉어요.\n지구의 위성은? | 태양 | 달 | 화성 | 2번 | 달은 지구를 돌아요.\n별은? | 금성 | 수성 | 태양 | 3번 | 태양은 별이에요.\n```"
        val quiz = requireNotNull(createPocketGame("우주 퀴즈", true, PocketGenre.QUIZ) { fencedQuiz } as? PocketCreation.Quiz)
        assertEquals(listOf(0, 1, 2), quiz.design.questions.map { it.answer })
        val spacedArcade = "```text\nDUEL\n\n별빛 결투\n기사 | 드래곤\n1 2 3 1 2 3\n```"
        assertNotNull(parseArcadeDesign(PocketGenre.DUEL, spacedArcade))
    }
}
