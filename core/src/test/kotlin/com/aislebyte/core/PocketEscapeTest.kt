package com.aislebyte.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class PocketEscapeTest {
    private val design = "Night train\nCoach|Cab\nTicket|A paper stub\nLamp|A hidden mark\nWatch|A stopped hand\n312"

    @Test fun recognizesDirectRequestsInBothLanguages() {
        listOf("게임 만들어줘", "시간 때우기용 게임을 제작해줘", "이런 게임을 만들어 줄 수 있어?",
            "야간열차 방탈출 만들어 줘. 비가 오는 밤으로!", "Make me a short escape room on a train!",
            "Can you create a mini game?").forEach { assertTrue(it, isPocketGameRequest(it)) }
        listOf("사진 퀴즈 내줘", "게임 만들어 주지 마", "게임을 어떻게 만들어?", "게임을 만드는 코드를 설명해 줘",
            "Don't make me a game", "What game did you make?").forEach { assertFalse(it, isPocketGameRequest(it)) }
    }

    @Test fun rejectsMalformedOrUnplayableProposals() {
        listOf(design + "\nextra", design.replace("312", "111"), design.replace("312", "521"),
            design.replace("Watch|", "lamp|"), design.replace("Coach|Cab", "Cab|Cab"), design.replace("Lamp|A hidden mark", "Lamp|"),
            design.replace("Watch", "<button>"), design.replace("Coach", "A".repeat(70))).forEach { assertNull(parseEscapeGame(it)) }
    }

    @Test fun everySupportedOrderCanBeSolvedAndEarlyGuessesCannotWin() {
        for (order in listOf("123", "132", "213", "231", "312", "321")) {
            val game = requireNotNull(parseEscapeGame(design.replace("312", order)))
            var play = EscapeRound(game, Random(42))
            assertSame(play, play.inspect(2))
            assertSame(play, play.unlock("123"))
            play = play.inspect(1).inspect(0)
            assertEquals(1, play.roomIndex)
            assertNull(play.mark(2))
            play = play.inspect(2)
            assertSame(play, play.inspect(2))
            val code = game.order.joinToString("") { play.mark(it).toString() }
            assertSame(play, play.unlock("000"))
            assertTrue(play.unlock(code).won)
        }
    }

    @Test fun freeQuestionsOnlyReceiveRevealedEvidenceAndCannotAdvanceTheGame() {
        val play = EscapeRound(requireNotNull(parseEscapeGame(design))).inspect(0)
        val prompt = play.guidePrompt("Can you see the mark?", false)
        assertTrue(prompt.contains("paper stub"))
        assertFalse(prompt.contains("hidden mark"))
        assertFalse(prompt.contains("stopped hand"))
        assertNull(play.mark(2))
        assertFalse(play.canUnlock)
    }
}
