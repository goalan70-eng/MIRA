package com.aislebyte.mira.horror

import com.aislebyte.core.*
import org.junit.Assert.*
import org.junit.Test

class HorrorEffectsPolicyTest {
    private val gate = NoticeGate(true, Stage.OBSESSION, true, 2, true, true, true, appUsage = true)
    private fun policy(): HorrorNoticePolicy {
        var sequence = 0
        return HorrorNoticePolicy { "synthetic-${++sequence}" }.apply { sync(gate) }
    }

    @Test fun closeUpRequiresStageThreeSeparateOptInAndMotion() {
        val o=HorrorOptions(closeUp=true)
        assertTrue(HorrorEffectsPolicy.closeUp(o,Stage.OBSESSION,true,2,EffectPhase.DISTORT,false))
        assertFalse(HorrorEffectsPolicy.closeUp(HorrorOptions(),Stage.OBSESSION,true,2,EffectPhase.DISTORT,false))
        for (stage in listOf(Stage.ASSISTANT,Stage.COMPANION)) assertFalse(HorrorEffectsPolicy.closeUp(o,stage,true,2,EffectPhase.DISTORT,false))
        assertFalse(HorrorEffectsPolicy.closeUp(o,Stage.OBSESSION,false,2,EffectPhase.DISTORT,false))
        assertFalse(HorrorEffectsPolicy.closeUp(o,Stage.OBSESSION,true,1,EffectPhase.DISTORT,false))
        assertFalse(HorrorEffectsPolicy.closeUp(o,Stage.OBSESSION,true,2,EffectPhase.DISTORT,true))
        assertFalse(HorrorEffectsPolicy.closeUp(o,Stage.OBSESSION,true,2,EffectPhase.RECOVER,false))
    }
    @Test fun authoredExitCanOnlyNarrowLocallyConsentedOutputs() {
        val gate = NoticeGate(loaded = true, stage = Stage.OBSESSION, horror = true, intensity = 2,
            optedIn = true, permission = true, hasDialogue = true, overlayAllowed = true, directed = true)
        fun leave(selected: Set<SceneOutlet>, allowed: NoticeGate = gate) =
            HorrorNoticePolicy().apply { sync(allowed) }.leave(NoticeSituation.CHECK_IN, 1000, selected)
        assertFalse(leave(setOf(SceneOutlet.NOTICE))!!.overlay)
        assertFalse(leave(setOf(SceneOutlet.FACE))!!.notification)
        assertNull(leave(setOf(SceneOutlet.FACE), gate.copy(overlayAllowed = false)))
        assertNull(leave(setOf(SceneOutlet.NOTICE), gate.copy(directed = false)))
        assertNull(leave(emptySet()))
    }

    @Test fun contextsHaveDifferentBoundedDelaysAndAuthoredCopy() {
        for (situation in NoticeSituation.entries) {
            val n=policy().leave(situation,1000)!!
            assertEquals(situation,n.situation);assertEquals(1000+situation.delayMs,n.dueAt)
            assertTrue(n.expiresAt>n.dueAt && n.expiresAt-n.dueAt<=600_000)
            for (lang in Language.entries) assertTrue(HorrorNoticeCopy.body(situation,lang).length in 1..140)
        }
        assertEquals(NoticeSituation.entries.size,NoticeSituation.entries.map { it.delayMs }.toSet().size)
    }
    @Test fun usageConsentWithdrawalInvalidatesPendingAndFallsBackToACheckIn() {
        val policy = policy()
        val previous = policy.leave(NoticeSituation.USAGE_ECHO, 1000)!!
        policy.sync(gate.copy(appUsage = false))
        assertNull(policy.take(previous.id, previous.dueAt))
        policy.enter()
        val next = policy.leave(NoticeSituation.USAGE_ECHO, 2000)!!
        assertEquals(NoticeSituation.CHECK_IN, next.situation)
        assertEquals(2000 + NoticeSituation.CHECK_IN.delayMs, next.dueAt)
    }

    @Test fun lateNoticeHonorsTheTwoHourDelayAndReturningCancelsIt() {
        val p = policy()
        val event = requireNotNull(p.leave(NoticeSituation.LATE_CHECK_IN, 500))
        assertEquals(7_200_500L, event.dueAt)
        assertNull(p.take(event.id, event.dueAt - 1))
        p.enter()
        assertNull(p.take(event.id, event.dueAt))
        val second = requireNotNull(p.leave(NoticeSituation.LATE_CHECK_IN, event.dueAt))
        assertNotNull(p.take(second.id, second.dueAt))
        assertNull(p.take(second.id, second.dueAt))
    }

    @Test fun everyGateConditionIsRequired() {
        for (g in listOf(gate.copy(loaded=false),gate.copy(stage=Stage.COMPANION),gate.copy(horror=false),gate.copy(intensity=0),
            gate.copy(optedIn=false),gate.copy(permission=false),gate.copy(hasDialogue=false))) {
            assertNull(HorrorNoticePolicy().apply { sync(g) }.leave(NoticeSituation.CHECK_IN,1000))
        }
    }
    @Test fun overlayOnlyHasIndependentPermissionAndSharesConsentRevisionAndCooldown() {
        val overlay = gate.copy(optedIn = false, permission = false, overlayAllowed = true)
        val p = HorrorNoticePolicy()
        p.sync(overlay)
        val ticket = p.leave(NoticeSituation.CHECK_IN, 0)!!
        assertTrue(ticket.overlay)
        assertFalse(ticket.notification)
        p.sync(overlay.copy(overlayAllowed = false))
        assertNull(p.take(ticket.id, ticket.dueAt))
        p.enter()
        p.sync(overlay)
        val next = p.leave(NoticeSituation.CHECK_IN, 1)!!
        assertNotNull(p.take(next.id, next.dueAt))
        p.enter()
        assertNull(p.leave(NoticeSituation.CHECK_IN, next.dueAt + 1))
        for (disabled in listOf(overlay.copy(horror = false), overlay.copy(stage = Stage.ASSISTANT), overlay.copy(intensity = 0))) {
            assertNull(HorrorNoticePolicy().apply { sync(disabled) }.leave(NoticeSituation.CHECK_IN, 0))
        }
    }
    @Test fun earlyDeliveryWaitsAndEachTicketIsAcceptedOnce() {
        val p=policy();val n=p.leave(NoticeSituation.CHECK_IN,1000)!!
        assertNull(p.take(n.id,n.dueAt-1));assertNotNull(p.take(n.id,n.dueAt));assertNull(p.take(n.id,n.dueAt+1))
    }
    @Test fun returnAndRepeatedBackgroundDoNotDuplicateOrDeliver() {
        val p=policy();val n=p.leave(NoticeSituation.CHECK_IN,1000)!!
        assertNull(p.leave(NoticeSituation.JEALOUS_ECHO,1001));p.enter()
        assertNull(p.pending);assertNull(p.take(n.id,n.dueAt))
    }
    @Test fun revocationAndRelevantRevisionsCancelPending() {
        for (g in listOf(gate.copy(optedIn=false),gate.copy(permission=false),gate.copy(stage=Stage.ASSISTANT),
            gate.copy(revision=Revision(consent=1)),gate.copy(revision=Revision(memory=1)),gate.copy(revision=Revision(conversation=1)))) {
            val p=policy();val n=p.leave(NoticeSituation.CHECK_IN,1000)!!;p.sync(g)
            assertNull(p.pending);assertNull(p.take(n.id,n.dueAt))
        }
    }
    @Test fun cancellingPrivateGenerationKeepsGenericNoticeAuthority() {
        val p=policy();val n=p.leave(NoticeSituation.CHECK_IN,1000)!!
        p.sync(gate.copy(revision=Revision(generation=1)));assertNotNull(p.take(n.id,n.dueAt))
    }
    @Test fun expiredAndForgedTicketsDoNotDeliver() {
        val p=policy();val n=p.leave(NoticeSituation.CHECK_IN,1000)!!
        assertNull(p.take("forged",n.dueAt));assertNotNull(p.pending)
        assertNull(p.take(n.id,n.expiresAt+1));assertNull(p.pending)
    }
    @Test fun cooldownSurvivesReturnAndLaterAllowsAnotherEvent() {
        val p=policy();val n=p.leave(NoticeSituation.CHECK_IN,1000)!!
        assertNotNull(p.take(n.id,n.dueAt));p.enter();assertNull(p.leave(NoticeSituation.CHECK_IN,n.dueAt+1))
        p.enter();assertNotNull(p.leave(NoticeSituation.CHECK_IN,n.dueAt+900_000))
    }
    @Test fun restartHasNoOptInOrOldTicket() {
        val n=policy().leave(NoticeSituation.CHECK_IN,1000)!!;val restarted=HorrorNoticePolicy()
        assertNull(restarted.take(n.id,n.dueAt));assertNull(restarted.leave(NoticeSituation.CHECK_IN,n.dueAt))
        assertFalse(HorrorOptions().closeUp);assertFalse(HorrorOptions().outsideNotifications);assertTrue(HorrorOptions().unicode)
    }
    @Test fun reusedEventIdCannotExecuteAgainAfterCooldown() {
        val p=HorrorNoticePolicy { "reused" }.apply { sync(gate) }
        val first=p.leave(NoticeSituation.CHECK_IN,1000)!!
        assertNotNull(p.take(first.id,first.dueAt));p.enter()
        assertNull(p.leave(NoticeSituation.CHECK_IN,first.dueAt+900_000))
    }
}
