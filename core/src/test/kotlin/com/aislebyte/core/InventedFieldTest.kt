package com.aislebyte.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class InventedFieldTest {
    private val run = "FIELD\nLunar bridge\nCrystal|Wisp\nRUN EXIT 0 24\nMOVE PUSH 2 STILL\n........\n........\nS.....E.\n##..####"
    private val roam = "FIELD\nBeacon\nCell|Ghost\nROAM CLEAR 1 18\nIDLE REMOVE 2 STILL\n......\nS.X...\n......"

    @Test fun generatedPlatformsRequireAJumpAndFallWithoutInput() {
        val field = requireNotNull(parseInventedField(run))
        var s = field.step(field.start, FieldInput.WAIT)
        s = field.step(s,FieldInput.JUMP)
        repeat(5) { s = field.step(s,FieldInput.WAIT) }
        assertEquals(RuleOutcome.WON,s.outcome)
        assertSame(s,field.step(s,FieldInput.JUMP))
        var idle = field.start
        repeat(field.limit) { idle = field.step(idle,FieldInput.WAIT) }
        assertEquals(RuleOutcome.LOST,idle.outcome)
        assertNull(parseInventedField(run.replace("##..####","########")))
    }

    @Test fun movingCannotChargeAnIdleWeaponAndItsEffectActuallyRemovesFoes() {
        val field = requireNotNull(parseInventedField(roam))
        var s = field.step(field.start,FieldInput.RIGHT)
        assertEquals(0,s.charge)
        s = field.step(s,FieldInput.WAIT)
        assertEquals(1,s.charge)
        assertEquals(RuleOutcome.PLAY,s.outcome)
        s = field.step(s,FieldInput.WAIT)
        assertTrue(s.pulse)
        assertEquals(-1,field.enemyCell(0,s))
        assertEquals(RuleOutcome.WON,s.outcome)
    }

    @Test fun pushChangesPositionAndSurvivalIsReachableButRequiresMoving() {
        val push = roam.replace("CLEAR 1", "GATHER 1").replace("REMOVE","PUSH").replace("S.X...", "SX..*.")
        val field = requireNotNull(parseInventedField(push))
        val s = field.step(field.step(field.start,FieldInput.WAIT),FieldInput.WAIT)
        assertEquals(2,field.enemyCell(0,s) % field.width)
        assertEquals(0,s.cleared)
        val survival = requireNotNull(parseInventedField(roam.replace("CLEAR 1","SURVIVE 0").replace("IDLE REMOVE 2 STILL","MOVE PUSH 5 HORIZONTAL")))
        var safe = survival.step(survival.start,FieldInput.UP)
        var idle = survival.start
        repeat(survival.limit) {
            idle = survival.step(idle,FieldInput.WAIT)
            safe = survival.step(safe,FieldInput.WAIT)
        }
        assertEquals(RuleOutcome.LOST,idle.outcome)
        assertEquals(RuleOutcome.WON,safe.outcome)
    }

    @Test fun invalidDimensionsImpossibleObjectivesAndCommandsAreRejected() {
        listOf(run.replace("S.....E.", "S......E."), run.replace("S.....E.","SS....E."), run.replace("EXIT 0","EXIT 3"),
            run.replace("MOVE PUSH","EXEC FILE"), run.replace(" 24"," 999"), run.replace("\n........\n........","\nE.......\n........").replace("S.....E.","S......."),
            roam.replace("CLEAR 1","CLEAR 2"), roam.replace("REMOVE","PUSH"),
            roam.replace("S.X...", "S#X###").replace("......", "######")).forEach { assertNull(it,parseInventedField(it)) }
        assertNull(parseInventedField(roam,FieldMotion.RUN))
    }

    @Test fun freeCreationInvokesTheGeneratorForEveryRequestAndValidatesItsPhysics() = runBlocking {
        val answers = ArrayDeque(listOf(roam, run, run.replace("Lunar bridge","Night ridge").replace("##..####","###..###")))
        val prompts = mutableListOf<String>()
        suspend fun generate() = createPocketGame("달에서 점프하는 플랫포머 만들어줘", true, null) {
            prompts += it
            answers.removeFirst()
        }
        val first = (generate() as PocketCreation.Field).design
        val second = (generate() as PocketCreation.Field).design
        assertNotEquals(first.rows,second.rows)
        assertEquals(3,prompts.size)
        assertTrue(prompts.all { it.contains("달에서 점프") })
        assertNull(createPocketGame("손전등으로 유령을 밀어내는 게임 만들어줘", true, null) { roam })
        val push = roam.replace("CLEAR 1", "GATHER 1").replace("REMOVE","PUSH").replace("S.X...", "SX..*.")
        assertTrue(createPocketGame("손전등으로 유령을 밀어내는 게임 만들어줘", true, null) { push } is PocketCreation.Field)
        assertTrue(createPocketGame("심심할 때 할 게임 만들어줘", true, null) { run } is PocketCreation.Field)
    }
}
