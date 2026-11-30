package com.aislebyte.mira.shortcut

import com.aislebyte.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeShortcutControllerTest {
    private class Port : HomeShortcutPort {
        var available=true; var isPinned=false; var avatar=true; var accepted=true; var updateOk=true
        var holdNormal:CompletableDeferred<Unit>?=null; var throwArm=false; var holdArm:CompletableDeferred<Unit>?=null
        var sourceRevision=0L
        var due:Long?=null
        var pinCalls=0; val looks=mutableListOf<HomeIconLook>(); var ticket:String?=null
        var holdGlitch:CompletableDeferred<Unit>?=null; var throwUpdate=false
        var throwAfterEffectWrite = false
        override suspend fun supported()=available
        override suspend fun pinned()=isPinned
        override fun avatarRevision()=sourceRevision
        override suspend fun hasAvatar()=avatar
        override suspend fun requestPin():Boolean { pinCalls++;return accepted }
        override suspend fun update(look:HomeIconLook):Boolean {
            if(look!=HomeIconLook.NORMAL) holdGlitch?.await() else holdNormal?.await()
            if(throwUpdate) throw IllegalStateException("Synthetic OS failure")
            looks += look
            if (look != HomeIconLook.NORMAL && throwAfterEffectWrite) error("Synthetic failure after OS write")
            return updateOk
        }
        override suspend fun armRecovery(id:String,dueAt:Long) {holdArm?.await();if(throwArm) throw IllegalStateException("Synthetic persistence failure");ticket=id;due=dueAt}
        override suspend fun recoveryTicket()=ticket
        override suspend fun recoveryDueAt()=due
        override suspend fun clearRecovery() {ticket=null;due=null}
    }
    private val ready=HomeShortcutGate(true,Stage.OBSESSION,true,2,false,Revision())
    private fun scene(id:String="one",style:SceneStyle=SceneStyle.FRACTURE)=EventEnvelope(id,
        StoryProposal(EventType.DIRECTED_SCENE,1500,2,ScenePlan(style,listOf(
            SceneStep(SceneEffect.TEXT_DISTORT,600),SceneStep(SceneEffect.AVATAR_FREEZE,600)))),
        Revision(),1,StorySource.CLOUD)

    @Test fun acceptedPinRequestWaitsForActualLauncherConfirmation()=runTest {
        val p=Port();val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        c.pin();assertEquals(1,p.pinCalls);assertFalse(c.state.value.pinned)
        assertEquals(HomeShortcutNotice.CONFIRM_ON_HOME,c.state.value.notice)
        p.isPinned=true;c.refresh();assertTrue(c.state.value.pinned)
    }
    @Test fun unsupportedLauncherOrMissingAvatarNeverRequestsPin()=runTest {
        val p=Port();val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        p.available=false;c.pin();assertEquals(HomeShortcutNotice.UNSUPPORTED,c.state.value.notice)
        p.available=true;p.avatar=false;c.pin();assertEquals(HomeShortcutNotice.SELECT_AVATAR,c.state.value.notice)
        assertEquals(0,p.pinCalls)
    }
    @Test fun existingShortcutIsUpdatedWithoutAnotherPinPrompt()=runTest {
        val p=Port().apply{isPinned=true};val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        c.pin();assertEquals(0,p.pinCalls);assertEquals(listOf(HomeIconLook.NORMAL),p.looks)
    }
    @Test fun everyPermissionAndStageGateIsRequired()=runTest {
        val gates=listOf(ready.copy(loaded=false),ready.copy(stage=Stage.COMPANION),ready.copy(horror=false),
            ready.copy(intensity=0),ready.copy(reducedMotion=true))
        for((i,g) in gates.withIndex()) {
            val p=Port().apply{isPinned=true};val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
            c.setGate(g);c.setAllowed(true);c.scene(scene("blocked-$i"));assertTrue(p.looks.isEmpty())
        }
        val p=Port().apply{isPinned=true};val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        c.setGate(ready);c.scene(scene());assertTrue(p.looks.isEmpty())
    }
    @Test fun sandboxOnlyChangesTheShortcutWhenItsProgramRequestsIt() = runTest {
        val port = Port().apply { isPinned = true }
        val controller = HomeShortcutController(port, backgroundScope, { testScheduler.currentTime })
        controller.setGate(ready); controller.setAllowed(true)
        val ctx = requireNotNull(SceneRules.context(DirectorPreferences(enabled = true, reducedMotion = false,
            outlets = setOf(SceneOutlet.ICON)), 2, EventTrigger.CHAT))
        fun event(id: String, suffix: String): EventEnvelope {
            val code = "PLAY:PAUSE:ORIGINAL:400;PLAY:AVATAR_FREEZE:STARE:500$suffix"
            val wire = """{"style":"ECHO","delivery":"DEADPAN","program":"$code"}"""
            return scene(id).copy(proposal = requireNotNull(CloudStoryboard.compile(wire, ctx).proposal), director = ctx)
        }
        controller.scene(event("without", ""))
        assertFalse(HomeIconLook.ECHO in port.looks)
        controller.scene(event("with", ";HOST:ICON"))
        assertEquals(HomeIconLook.ECHO, port.looks.last())
        controller.restore()
        assertEquals(HomeIconLook.NORMAL, port.looks.last())
    }

    @Test fun cloudSelectedStyleIsAppliedOnceThenRestoredAfterLease()=runTest {
        val p=Port().apply{isPinned=true};val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        c.setGate(ready);c.setAllowed(true);c.scene(scene(style=SceneStyle.ECHO));runCurrent()
        assertEquals(HomeIconLook.ECHO,c.state.value.look);assertNotNull(p.ticket)
        c.scene(scene(style=SceneStyle.ECHO));assertEquals(1,p.looks.size)
        advanceTimeBy(3_599_000);runCurrent()
        assertEquals(HomeIconLook.ECHO,c.state.value.look)
        advanceTimeBy(1_001);runCurrent()
        assertEquals(HomeIconLook.NORMAL,c.state.value.look);assertNull(p.ticket)
        assertEquals(listOf(HomeIconLook.ECHO,HomeIconLook.NORMAL),p.looks)
    }
    @Test fun optingOutOrChangingStageRestoresImmediately()=runTest {
        val p=Port().apply{isPinned=true};val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        c.setGate(ready);c.setAllowed(true);c.scene(scene());c.setAllowed(false)
        assertEquals(HomeIconLook.NORMAL,c.state.value.look);assertNull(p.ticket)
        advanceTimeBy(60_000);c.setAllowed(true);c.scene(scene("second"));c.setGate(ready.copy(stage=Stage.ASSISTANT))
        assertEquals(HomeIconLook.NORMAL,c.state.value.look)
    }
    @Test fun withdrawalWhileImageUpdateIsInFlightCannotLeaveGlitchBehind()=runTest {
        val p=Port().apply{isPinned=true;holdGlitch=CompletableDeferred()}
        val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        c.setGate(ready);c.setAllowed(true)
        val apply=launch{c.scene(scene())};runCurrent()
        val revoke=launch{c.setAllowed(false)};runCurrent()
        p.holdGlitch!!.complete(Unit);apply.join();revoke.join()
        assertEquals(HomeIconLook.NORMAL,p.looks.last());assertFalse(c.state.value.allowed)
    }
    @Test fun staleRecoveryCannotAffectANewerIconLease()=runTest {
        val p=Port().apply{isPinned=true};val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        c.setGate(ready);c.setAllowed(true);c.scene(scene());val old=p.ticket!!
        c.restore();advanceTimeBy(60_000);c.scene(scene("new",SceneStyle.SIGNAL_LOSS));val latest=p.ticket
        c.recover(old);assertEquals(latest,p.ticket);assertEquals(HomeIconLook.SIGNAL_LOSS,c.state.value.look)
    }
    @Test fun failedRestorationRemainsPendingInsteadOfClaimingSuccess()=runTest {
        val p=Port().apply{isPinned=true};val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        c.setGate(ready);c.setAllowed(true);c.scene(scene());p.updateOk=false;c.restore()
        assertTrue(c.state.value.restorePending);assertEquals(HomeShortcutNotice.RECOVERY_PENDING,c.state.value.notice)
        p.updateOk=true;c.refresh();assertFalse(c.state.value.restorePending);assertEquals(HomeIconLook.NORMAL,c.state.value.look)
    }
    @Test fun processRestartWithPersistedRecoveryRetriesEvenWhenTheOsThrows()=runTest {
        val p=Port().apply{isPinned=true;ticket="persisted-lease";throwUpdate=true}
        val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        c.refresh();assertTrue(c.state.value.restorePending)
        assertEquals(HomeShortcutNotice.RECOVERY_PENDING,c.state.value.notice)
        p.throwUpdate=false;advanceTimeBy(60_001);runCurrent()
        assertFalse(c.state.value.restorePending);assertNull(p.ticket)
        assertEquals(HomeIconLook.NORMAL,p.looks.last())
    }
    @Test fun rejectedPinRequestDoesNotClaimTheShortcutExists()=runTest {
        val p=Port().apply{accepted=false};val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        c.pin();assertFalse(c.state.value.pinned);assertEquals(HomeShortcutNotice.FAILED,c.state.value.notice)
    }
    @Test fun avatarResetKeepsShortcutLaunchableAndRestoresNormalAppearance()=runTest {
        val p=Port().apply{isPinned=true};val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        c.setGate(ready);c.setAllowed(true);c.scene(scene());p.avatar=false;c.refresh()
        assertTrue(c.state.value.pinned);assertEquals(HomeIconLook.NORMAL,c.state.value.look);assertNull(p.ticket)
    }
    @Test fun newMessagesKeepTheIconButLeavingTheGlitchModeRestoresIt()=runTest {
        val p=Port().apply{isPinned=true};val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        c.setGate(ready);c.setAllowed(true);c.scene(scene())
        c.setGate(ready.copy(revision=Revision(generation=3)))
        assertEquals(HomeIconLook.FRACTURE,c.state.value.look)
        c.setGate(ready.copy(revision=Revision(conversation=1,generation=4)))
        c.setGate(HomeShortcutGate()) // A reloading screen is not a withdrawal.
        assertEquals(HomeIconLook.FRACTURE,c.state.value.look)
        c.setGate(ready.copy(horror=false))
        assertEquals(HomeIconLook.NORMAL,c.state.value.look)
    }
    @Test fun cooldownAndStaleRevisionPreventFurtherChanges()=runTest {
        val p=Port().apply{isPinned=true};val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        c.setGate(ready);c.setAllowed(true);c.scene(scene());c.restore();val count=p.looks.size
        c.scene(scene("too-soon"));assertEquals(count,p.looks.size)
        advanceTimeBy(60_000);c.setGate(ready.copy(revision=Revision(consent=1)));c.scene(scene("stale"))
        assertEquals(count,p.looks.size)
    }
    @Test fun memoryRetrySurvivesRecoveryTicketPersistenceFailure()=runTest {
        val p=Port().apply{isPinned=true;updateOk=false;throwArm=true}
        val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        c.refresh();assertTrue(c.state.value.restorePending);assertNull(p.ticket)
        p.updateOk=true
        advanceTimeBy(60_001);runCurrent()
        assertFalse("Memory retry must not depend on a persisted ticket",c.state.value.restorePending)
        assertEquals(HomeIconLook.NORMAL,p.looks.last())
    }
    @Test fun repeatedRefreshesDoNotRewriteAnUnchangedNormalPortrait()=runTest {
        val p=Port().apply{isPinned=true};val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        repeat(4){c.refresh()}
        assertEquals("Only initial synchronization should write the normal icon",1,p.looks.size)
    }
    @Test fun refreshRetriesFailedNormalWritesAndKeepsAnActiveIconForItsHour()=runTest {
        val p=Port().apply{isPinned=true;updateOk=false};val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        c.refresh();p.updateOk=true;c.refresh();val baseline=p.looks.size
        c.setGate(ready);c.setAllowed(true);c.scene(scene());c.refresh()
        assertEquals(baseline+1,p.looks.size);assertFalse(c.state.value.restorePending);assertNotNull(p.ticket)
        advanceTimeBy(3_600_001);runCurrent()
        assertEquals(baseline+2,p.looks.size);assertNull(p.ticket)
    }

    @Test fun reopeningOrClosingTheAppKeepsTheIconUntilItsTimeEnds()=runTest {
        val p=Port().apply{isPinned=true};val first=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        first.setGate(ready);first.setAllowed(true);first.scene(scene());first.release()
        assertFalse(first.state.value.allowed);assertEquals(listOf(HomeIconLook.FRACTURE),p.looks)
        // A new process knows only the persisted recovery.
        advanceTimeBy(1_000_000)
        val reopened=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        reopened.refresh();reopened.setGate(ready)
        assertEquals(listOf(HomeIconLook.FRACTURE),p.looks);assertNotEquals(HomeIconLook.NORMAL,reopened.state.value.look)
        advanceTimeBy(2_600_001);runCurrent()
        assertEquals(HomeIconLook.NORMAL,p.looks.last());assertNull(p.ticket)
    }

    @Test fun leftoverRecoveryFromBeforeARebootRestoresAtOnce()=runTest {
        val p=Port().apply{isPinned=true;ticket="before-reboot";due=9_000_000}
        val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        c.refresh()
        assertEquals(listOf(HomeIconLook.NORMAL),p.looks);assertNull(p.ticket)
    }

    @Test fun aChangedPortraitEndsTheIconsHour()=runTest {
        val p=Port().apply{isPinned=true};val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        c.setGate(ready);c.setAllowed(true);c.scene(scene());p.sourceRevision++;c.refresh()
        assertEquals(HomeIconLook.NORMAL,p.looks.last());assertNull(p.ticket)
    }

    @Test fun changedPortraitInvalidatesTheNormalIconCache()=runTest {
        val p=Port().apply{isPinned=true};val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        c.refresh();c.refresh(avatarChanged=true);c.refresh()
        assertEquals(2,p.looks.size)
        c.pin();assertEquals("Explicit update remains available",3,p.looks.size)
    }
    @Test fun removingAndPinningAgainDoesNotReuseTheOldNormalCache()=runTest {
        val p=Port().apply{isPinned=true};val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        c.refresh();p.isPinned=false;c.refresh();p.isPinned=true;c.refresh()
        assertEquals(2,p.looks.size)
    }
    @Test fun restoreRequestInvalidatesAnEffectBeforeItsImageWrite()=runTest {
        val p=Port().apply{isPinned=true;holdArm=CompletableDeferred()}
        val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        c.setGate(ready);c.setAllowed(true)
        val effect=launch{c.scene(scene())};runCurrent()
        val stop=launch{c.restore()};runCurrent()
        assertTrue("Stop request is visible before waiting for OS work",c.state.value.stopping)
        p.holdArm!!.complete(Unit);effect.join();stop.join()
        assertTrue(p.looks.none{it!=HomeIconLook.NORMAL});assertFalse(c.state.value.stopping)
    }
    @Test fun effectsQueuedBeforeRestoreCannotExecuteAfterIt()=runTest {
        val p=Port().apply{isPinned=true;holdNormal=CompletableDeferred()}
        val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        c.setGate(ready);c.setAllowed(true)
        val refresh=launch{c.refresh()};runCurrent()
        val effect=launch{c.scene(scene())};runCurrent()
        val stop=launch{c.restore()};runCurrent()
        p.holdNormal!!.complete(Unit);refresh.join();effect.join();stop.join()
        c.scene(scene()) // A later state update must not replay the cancelled event.
        assertTrue(p.looks.none{it!=HomeIconLook.NORMAL})
    }
    @Test fun cooldownIsVisibleUntilAnotherEffectCanActuallyRun()=runTest {
        val p=Port().apply{isPinned=true};val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        c.setGate(ready);c.setAllowed(true);c.scene(scene());runCurrent()
        assertEquals(60,c.state.value.cooldownSeconds)
        advanceTimeBy(30_001);runCurrent();assertEquals(30,c.state.value.cooldownSeconds)
        val writes=p.looks.size;c.preview();assertEquals(writes,p.looks.size)
        advanceTimeBy(30_000);runCurrent();assertEquals(0,c.state.value.cooldownSeconds)
        c.preview();assertEquals(writes+1,p.looks.size)
    }

    @Test fun portraitChangeDuringANormalWriteRequiresOneFreshWrite()=runTest {
        val p=Port().apply{isPinned=true;holdNormal=CompletableDeferred()}
        val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        val first=launch{c.refresh()};runCurrent()
        val changed=launch{c.refresh(avatarChanged=true)};runCurrent()
        p.holdNormal!!.complete(Unit);first.join();changed.join();c.refresh()
        assertEquals(2,p.looks.size)
    }

    @Test fun effectsRequestedDuringRestoreCannotRunAfterRestorationCompletes()=runTest {
        val p=Port().apply{isPinned=true;holdNormal=CompletableDeferred()}
        val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        c.setGate(ready);c.setAllowed(true)
        val stop=launch{c.restore()};runCurrent()
        assertTrue(c.state.value.stopping)
        val effect=launch{c.scene(scene())};runCurrent()
        p.holdNormal!!.complete(Unit);stop.join();effect.join()
        c.scene(scene())
        assertTrue("An event received during recovery must stay cancelled",p.looks.none{it!=HomeIconLook.NORMAL})
    }

    @Test fun committedSourceChangeIsFoundWithoutAViewModelNotification()=runTest {
        val p=Port().apply{isPinned=true};val c=HomeShortcutController(p,backgroundScope,{testScheduler.currentTime})
        c.refresh();p.sourceRevision++ // Save committed, but the previous ViewModel never published it.
        c.refresh();c.refresh()
        assertEquals("Foreground sync must observe the app-scoped store revision",2,p.looks.size)
    }


    @Test fun exceptionAfterEffectWriteAttemptsNormalImageImmediately() = runTest {
        val port = Port().apply { isPinned = true; throwAfterEffectWrite = true }
        val controller = HomeShortcutController(port, backgroundScope, { testScheduler.currentTime })
        controller.setGate(ready)
        controller.setAllowed(true)
        controller.scene(scene())
        assertEquals(listOf(HomeIconLook.FRACTURE, HomeIconLook.NORMAL), port.looks)
        assertNull(port.ticket)
        assertFalse(controller.state.value.restorePending)
    }

    @Test fun cancellationAndCleanupFailureKeepMemoryRetryWhenTicketCannotBeSaved() = runTest {
        val port = Port().apply { isPinned = true; updateOk = false; throwArm = true }
        val controller = HomeShortcutController(port, backgroundScope, { testScheduler.currentTime })
        controller.refresh()
        assertTrue(controller.state.value.restorePending)
        assertNull(port.ticket)
        port.holdNormal = CompletableDeferred()
        val refresh = launch { controller.refresh() }
        runCurrent()
        port.holdNormal = null
        port.throwUpdate = true
        refresh.cancelAndJoin()
        port.throwUpdate = false
        port.updateOk = true
        advanceTimeBy(60_001)
        runCurrent()
        assertFalse(controller.state.value.restorePending)
        assertEquals(HomeIconLook.NORMAL, port.looks.last())
    }

}

