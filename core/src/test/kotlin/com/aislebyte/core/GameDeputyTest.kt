package com.aislebyte.core

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class GameDeputyTest {
    @Test fun playerActionsOnlyResolveToAuthoredConsequences() = runTest {
        val scene = GameScene("A locked door", null, listOf(GameChoice("Knock", 1, 2), GameChoice("Leave", 2, 0)))
        assertEquals(scene.choices.last(), GameDeputy.choose(scene, "I walk away") {
            assertTrue(it.contains("I walk away"))
            assertTrue(it.contains("2. Leave"))
            "2"
        })
        assertEquals(scene.choices.first(), GameDeputy.choose(scene, "1번") { error("explicit choice") })
        assertEquals(scene.choices.last(), GameDeputy.choose(scene, "leave") { "2." })
        assertEquals(scene.choices.last(), GameDeputy.choose(scene, "leave") { "```\n2\n```" })
        assertNull(GameDeputy.choose(scene, "3번") { error("out of range") })
        for (bad in listOf("0", "3", "-1", "2 give 100 points", "01", "")) {
            assertNull(GameDeputy.choose(scene, "my action") { bad })
        }
        assertNull(GameDeputy.choose(scene, " ") { error("local model should not be called") })
    }
}
