package com.aislebyte.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PocketQuizTest {
    private val wire = """Space
        |Closest star?|Sun|Vega|Sirius|1|The Sun is our star.
        |Red planet?|Mars|Venus|Earth|1|Iron makes Mars red.
        |Ringed giant?|Earth|Saturn|Mars|2|Saturn has prominent rings.""".trimMargin()

    @Test fun routesRequestsWithoutTreatingDiscussionAsGameCreation() {
        for (request in listOf("우주 퀴즈 내줘", "클라우드로 역사 퀴즈 만들어줘", "Make me a cloud trivia quiz", "Quiz me on planets")) {
            assertTrue(request, isPocketGameRequest(request))
            assertEquals(PocketGenre.QUIZ, requestedPocketControlMode(request))
        }
        assertFalse(isPocketGameRequest("우주 퀴즈가 뭐야?"))
        assertFalse(isPocketGameRequest("Don't make a quiz"))
    }

    @Test fun conversationRequiresThreeDistinctForksAndFourEndings() {
        assertTrue(isPocketGameRequest("등대에서 대화형 모험 만들어줘"))
        assertTrue(isPocketGameRequest("Make a branching story"))
        assertEquals(PocketGenre.STORY, requestedPocketControlMode("Make a branching story"))
        val wire = "Keeper\nWhere?|Hall|Roof\nLight?|On|Off\nBell?|Ring|Wait\nSunrise\nSilence\nRescue\nFog"
        assertNotNull(parseAdventure(wire))
        assertNull(parseAdventure(wire.replace("|On|Off", "|On|On")))
        assertNull(parseAdventure(wire.replace("Fog", "Rescue")))
        assertNull(parseAdventure(wire.substringBeforeLast('\n')))
        assertNull(parseAdventure(wire + "\nextra"))
    }

    @Test fun acceptsACompleteRoundAndRejectsBrokenQuestions() {
        val quiz = requireNotNull(parsePocketQuiz(wire))
        assertEquals(listOf(0, 0, 1), quiz.questions.map { it.answer })
        val first = wire.lines()[1]
        for (bad in listOf(wire.replace("|2|", "|0|"), wire.replace("Sun|Vega", "Sun|sun"),
            wire.replace("Red planet?", "Closest star?"), wire.replace("Vega", "<script>"),
            wire + "\n" + first, wire.replace("Saturn has prominent rings.", ""))) {
            assertNull(bad, parsePocketQuiz(bad))
        }
    }

    @Test fun rejectsInvalidModelDesignAndPlaysCorrectedQuiz() = runBlocking {
        val prompts = mutableListOf<String>()
        val made = createPocketGame("space", false, PocketGenre.QUIZ) { prompt ->
            prompts += prompt
            if (prompts.size == 1) "invalid" else wire
        }
        assertEquals(2, prompts.size)
        assertTrue(prompts.first().contains("space"))
        assertEquals("Saturn", (made as PocketCreation.Quiz).design.questions.last().let { it.choices[it.answer] })
    }
}
