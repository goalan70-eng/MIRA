package com.aislebyte.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CloudGameDirectorTest {
    private val graph = """FORMAT|SCENES
ART|ICE|0X9P5X1P10X9
The last light
NODE|0|The keeper offers a key.
PICK|Take it|1|1
PICK|Wait|2|-1
NODE|1|A code is carved on the door.
ART|RUST|1X1P8X8
PICK|Open the door|3|2
PICK|Ask MIRA|2|1
END|2|The ferry takes you home.
END|3|The beacon returns."""

    @Test fun sandboxAcceptsBranchingAndRejectsBrokenOrExecutablePlans() {
        val game = (requireNotNull(parseDirectedGame(graph, "lighthouse", null)).content as PocketCreation.Scenes).design
        assertEquals(4, game.scenes.size)
        assertEquals(TraceInk.RUST, game.scenes[1].art?.ink)
        val reordered = graph.replace("|Take it|1", "|Take it|2").replace("|Wait|2", "|Wait|1")
            .replace("NODE|1|", "END|1|The ferry takes you home.\nNODE|2|")
            .replace("|Ask MIRA|2", "|Ask MIRA|1").replace("END|2|The ferry takes you home.\n", "")
        assertNotNull(parseDirectedGame(reordered, "lighthouse", null))
        for (bad in listOf(graph.replace("|1|1","|0|1"), graph.replace("|1|1","|7|1"),
            graph.replace("|Wait|2|-1","|Wait|2|-99"), graph.replace("ICE","CAMERA"),
            graph.replace("10X9","11X9"), graph.replace("PICK|Wait","EXEC|Wait"),
            graph + "\nEND|4|Unreachable", graph.replace("The keeper offers a key.", "<script>"))) {
            assertNull(parseDirectedGame(bad, "lighthouse", null))
        }
        assertNull(parseDirectedGame(graph, "platformer", null))
        assertNull(parseDirectedGame(graph, "quiz", PocketGenre.QUIZ))
    }

    @Test fun freeDirectorCanInventDifferentMechanicsForSameBrief() = runBlocking {
        val rules = "FORMAT|RULES\nART|ICE|0X0P7X7\nRULES\nSignal\nAir|Signal\n6 0 6\nB>=6\nA<=0\n2 -1 0\nSend|A>=2|-2 3\nCharge|*|2 0"
        for (wire in listOf(graph, rules)) {
            var calls = 0
            val game = directPocketGame("lost at sea", false, null) { calls++; if (calls == 1) "invalid" else wire }
            assertEquals(2, calls)
            assertTrue(if (wire == graph) game?.content is PocketCreation.Scenes else game?.content is PocketCreation.Rules)
        }
    }

    @Test fun directorToleratesCodeFencesBlankLinesAndPipeSpacingWithoutRelaxingValidation() {
        val fenced = "```text\nFORMAT | SCENES\n\nART | ICE | 0X9P5X1P10X9\n\nThe last light\n\nNODE | 0 | The keeper offers a key.\nPICK | Take it | 1 | 1\nPICK | Wait | 2 | -1\n\nEND | 1 | The beacon returns.\nEND | 2 | The ferry leaves.\n```"
        val parsed = requireNotNull(parseDirectedGame(fenced, "lighthouse", null))
        assertTrue(parsed.content is PocketCreation.Scenes)
        assertEquals(3, (parsed.content as PocketCreation.Scenes).design.scenes.size)
        assertNull(parseDirectedGame(fenced.replace("The keeper offers a key.", "<script>"), "lighthouse", null))
    }
}
