package com.aislebyte.core

import org.junit.Assert.*
import org.junit.Test

class PocketGenresTest {
    @Test fun genreSpecificRequestsAndExistingEscapeRouteInBothLanguages() {
        for ((text, genre) in listOf(
            "달 플랫포머 만들어줘" to PocketGenre.PLATFORM, "Make me a moon platformer" to PocketGenre.PLATFORM,
            "유령 뱀서라이크 만들어줘" to PocketGenre.SURVIVOR, "create a vampire survivors game" to PocketGenre.SURVIVOR,
            "턴제 RPG 만들어줘" to PocketGenre.DUEL, "Make a turn-based battle" to PocketGenre.DUEL,
            "불 끄기 퍼즐 만들어줘" to PocketGenre.LIGHTS, "create a Lights Out puzzle" to PocketGenre.LIGHTS,
            "야간 열차 방탈출 만들어줘" to PocketGenre.ESCAPE,
        )) {
            assertTrue(text, isPocketGameRequest(text))
            assertEquals(genre, requestedPocketGenre(text))
        }
        assertNull(requestedPocketGenre("게임 만들어줘"))
        assertNull(requestedPocketGenre("플랫포머와 방탈출 게임 만들어줘"))
        assertFalse(isPocketGameRequest("플랫포머가 뭐야?"))
        assertFalse(isPocketGameRequest("Don't make a platformer"))
    }

    @Test fun rejectsSwappedGenresOutOfBoundsAndAlreadySolvedPuzzles() {
        fun raw(id: String, digits: String) = "$id\nMoon\nRover|Base\n$digits"
        for (genre in PocketGenre.entries.filter { it !in setOf(PocketGenre.ESCAPE, PocketGenre.QUIZ, PocketGenre.STORY) }) {
            assertNotNull(parseArcadeDesign(genre, raw(genre.name, if (genre == PocketGenre.LIGHTS) "123456" else "112233")))
            assertNull(parseArcadeDesign(genre, raw("OTHER", "123123")))
            assertNull(parseArcadeDesign(genre, raw(genre.name, "000000")))
            assertNull(parseArcadeDesign(genre, raw(genre.name, "123123") + "\nrun something"))
            assertNull(parseArcadeDesign(genre, raw(genre.name, "123123").replace("Rover", "<script>")))
        }
        assertNull(parseArcadeDesign(PocketGenre.LIGHTS, raw("LIGHTS", "112233")))
        assertNull(parseArcadeDesign(PocketGenre.PLATFORM, raw("PLATFORM", "145231")))
    }

    @Test fun generatedPuzzlesCanAlwaysBeSolvedByReversingTheirSwitches() {
        val a = listOf(1,2,3,4,5,6)
        val b = listOf(3,4,7,8,9,6)
        assertNotEquals(puzzleBoard(a), puzzleBoard(b))
        for (pattern in listOf(a,b)) {
            val start = puzzleBoard(pattern)
            assertNotEquals(0, start)
            assertEquals(start, flipLight(start, -1))
            assertEquals(0, pattern.reversed().fold(start) { board, cell -> flipLight(board, cell - 1) })
        }
    }

    @Test fun everyLegalActionPatternHasReachableRunnerDuelAndSurvivorWins() {
        for (seed in 0 until 729) {
            var code = seed
            val pattern = List(6) { val digit = code % 3 + 1; code /= 3; digit }
            val track = JumpTrack(pattern)
            var player = RunnerState()
            repeat(track.finish) {
                if (player.x + 1 in track.gaps && player.air == 0) player = player.jump()
                player = player.tick(track)
            }
            assertFalse(player.lost)
            assertEquals(track.finish, player.x)

            var wave = WaveState()
            repeat(WaveState.END) {
                if (wave.choosingUpgrade) wave = wave.equip(WaveUpgrade.RAPID_FIRE)
                if (wave.foes.any { it.distance == 1 && it.lane == wave.lane })
                    wave = wave.move(if (wave.lane == 0) 1 else -1)
                wave = wave.tick(pattern)
            }
            assertTrue(wave.hp > 0 && wave.finished)

            var duel = DuelState()
            repeat(8) {
                val defend = pattern[duel.turn % pattern.size] != 3
                duel = duel.act(if (defend) DuelMove.GUARD else DuelMove.ATTACK, pattern)
            }
            assertTrue(duel.hp > 0 && duel.enemy == 0)
        }
    }

    @Test fun waveUpgradePausesPlayAndOnlyAppliesOnce() {
        val pending = WaveState(kills = 2)
        assertEquals(pending, pending.move(1).tick(listOf(1,2,3)))
        val shield = pending.equip(WaveUpgrade.SHIELD)
        assertEquals(3, shield.hp)
        assertEquals(shield, shield.equip(WaveUpgrade.SHIELD))
        assertFalse(shield.choosingUpgrade)
        val linedUp = pending.copy(time = 5, foes = listOf(Foe(1, 3)))
        assertTrue(linedUp.equip(WaveUpgrade.RAPID_FIRE).tick(listOf(1,2,3)).shot)
        assertFalse(linedUp.equip(WaveUpgrade.SHIELD).tick(listOf(1,2,3)).shot)
    }

    @Test fun losingAndTerminalStatesRespectInputAndCollisions() {
        val track = JumpTrack(listOf(3,1,2,3,2,1))
        var runner = RunnerState()
        repeat(8) { runner = runner.tick(track) }
        assertTrue(runner.lost)
        assertEquals(runner, runner.jump().tick(track))
        var wave = WaveState(lane = 0)
        repeat(WaveState.END) {
            if (wave.choosingUpgrade) wave = wave.equip(WaveUpgrade.SHIELD)
            wave = wave.tick(listOf(1,1,1,1,2,1))
        }
        assertEquals(0, wave.hp)
        assertTrue(wave.kills > 0)
        assertEquals(wave, wave.move(1).tick(listOf(1,2,3)))
        var duel = DuelState()
        repeat(5) { duel = duel.act(DuelMove.RECOVER, listOf(2,2,2,2,2,1)) }
        assertEquals(0, duel.hp)
        assertEquals(duel, duel.act(DuelMove.ATTACK, listOf(3)))
    }
}
