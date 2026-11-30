package com.aislebyte.core

import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

/** Fake cloud/private engines only; no Firebase SDK or genuine inference. */
@OptIn(ExperimentalCoroutinesApi::class)
class SceneIntegrationTest {
    private class Store(var saved:StoredData):LocalStore { override suspend fun load()=saved;override suspend fun save(data:StoredData) { saved=data } }
    private class Engine:PrivateDialogueEngine {
        val contexts=mutableListOf<DialogueContext>()
        val sceneInputs = mutableListOf<PrivateSceneContext>()
        var decision: suspend (PrivateSceneContext) -> SceneUse = { SceneUse.PLAY }
        override suspend fun chooseScene(context: PrivateSceneContext): ScenePerformance {
            sceneInputs += context
            return ScenePerformance(decision(context))
        }
        var replyGate: CompletableDeferred<DialogueResult>? = null
        var reactionGate:CompletableDeferred<DialogueResult>?=null
        override suspend fun status()=Availability.AVAILABLE
        override suspend fun reply(context:DialogueContext):DialogueResult {
            contexts+=context
            if (context.cue == DialogueCue.NORMAL) replyGate?.let { return it.await() }
            if(context.cue!=DialogueCue.NORMAL && reactionGate!=null) return reactionGate!!.await()
            return DialogueResult.Generated("공개된 합성 답변 ${contexts.size}",if(context.demo)Provider.SCRIPTED_DEMO else Provider.ON_DEVICE)
        }
    }
    @Test fun revokedCloudPermissionBetweenDraftAndReviewCancelsTheReview() = runTest {
        val drafted = CompletableDeferred<Unit>()
        val proceed = CompletableDeferred<Unit>()
        var reviews = 0
        val planner = object : AbstractStoryPlanner {
            override suspend fun propose(context: AbstractStoryContext): StoryProposal? = error("Missing currency check")
            override suspend fun propose(context: AbstractStoryContext, stillCurrent: () -> Boolean): StoryProposal? {
                assertTrue(stillCurrent())
                drafted.complete(Unit)
                proceed.await()
                if (stillCurrent()) reviews++
                return null
            }
        }
        val session = ChatSession(Store(data()), Engine(), planner, true)
        session.initialize()
        session.configureDirector(prefs)
        val turn = launch { session.send("다른 AI와 이야기했어", "review") }
        drafted.await()
        session.updateConsent(ConsentScope.CLOUD_STORY, false)
        proceed.complete(Unit)
        turn.join()
        assertEquals(0, reviews)
        assertNull(session.state.value.effect)
        assertEquals(2, session.state.value.data.messages.size)
    }

    private class Planner:AbstractStoryPlanner {
        val contexts=mutableListOf<AbstractStoryContext>();var gate:CompletableDeferred<StoryProposal?>?=null;var invalid=false;var failure=false
        override suspend fun propose(context:AbstractStoryContext):StoryProposal? {
            contexts+=context
            if(failure)throw IllegalStateException("Synthetic planner failure")
            return gate?.await() ?: ScriptedScenePlanner.propose(context)?.let { if(invalid)it.copy(durationMs=99999) else it }
        }
    }
    @Test fun callbackStrokePlaysAcrossTurnsAndExpiresOnConsentWithdrawal() = runTest {
        var clock = 0L
        var calls = 0
        val planner = object : AbstractStoryPlanner {
            override suspend fun propose(context: AbstractStoryContext): StoryProposal? {
                val layers = if (++calls == 1)
                    "OPENING:TRACE:FIELD:FIELD:ALWAYS:0:100:1:10X15X60X45:0X0X0X100X42X60:ASH:0X8P3X2P10X7"
                else "ENDING:RECALL:REPLY:ALWAYS"
                val wire = """{"program":"PLAY:PAUSE:ORIGINAL:500;PLAY:TEXT_GLITCH:STARE:500","style":"ECHO","delivery":"DEADPAN","layers":"$layers"}"""
                return CloudStoryboard.compile(wire, requireNotNull(context.director)).proposal
            }
        }
        val session = ChatSession(Store(data()), Engine(), planner, true, { clock }, cloudSpacing = CloudSceneSpacing({ clock }))
        session.initialize()
        session.configureDirector(prefs)
        session.send("다른 AI와 이야기했어","first")
        val active = requireNotNull(session.state.value.effect)
        val first = active.envelope
        val opening = requireNotNull(first.proposal.scene).steps.first()
        active.markStrokeDrawn(opening.effect, opening.layers.single())
        session.stopEffect(first.id, completed = true)
        clock = 299_999L
        session.requestCloudStory()
        assertEquals(1, calls)
        clock = 300_001L
        session.send("다른 AI와 이야기했어","second")
        val second = requireNotNull(session.state.value.effect).envelope
        assertNotEquals(first.id, second.id)
        val callback = second.proposal.scene!!.steps.last().layers.single()
        assertEquals(LayerTarget.REPLY, callback.from)
        assertEquals(first.proposal.scene!!.steps.first().layers.single().trace, callback.trace)
        session.updateConsent(ConsentScope.CLOUD_STORY, false)
        assertNull(session.state.value.effect)
        assertTrue(session.state.value.directorHistory.scenes.isEmpty())
    }

    @Test fun cloudSpacingIsSharedByManualAndAutomaticScenesAcrossRooms() = runTest {
        var clock = 0L
        val spacing = CloudSceneSpacing({ clock })
        val planner = Planner()
        suspend fun room() = ChatSession(Store(data()), Engine(), planner, true, { clock }, cloudSpacing = spacing).also {
            it.initialize()
            it.configureDirector(prefs)
        }
        val first = room()
        val second = room()
        first.send("다른 AI와 이야기했어", "first")
        assertNotNull(first.state.value.effect)
        clock = 299_999
        second.send("다른 AI와 이야기했어", "other-room")
        second.requestCloudStory()
        assertEquals(1, planner.contexts.size)
        assertEquals(Role.MIRA, second.state.value.data.messages.last().role)
        assertNull(second.state.value.effect)
        spacing.setMinutes(15)
        clock = 300_000
        second.requestCloudStory()
        assertEquals(1, planner.contexts.size)
        spacing.setMinutes(5)
        second.requestCloudStory()
        assertEquals(2, planner.contexts.size)
        assertNotNull(second.state.value.effect)
    }

    @Test fun secondPendingRoomCannotStartAfterAnotherRoomClaimsPlayback() = runTest {
        val spacing = CloudSceneSpacing({ 0L })
        val release = CompletableDeferred<SceneUse>()
        val waitingEngine = Engine().apply { decision = { release.await() } }
        suspend fun room(engine: Engine) = ChatSession(Store(data()), engine, Planner(), true, cloudSpacing = spacing).also {
            it.initialize()
            it.configureDirector(prefs)
        }
        val waiting = room(waitingEngine)
        val playing = room(Engine())
        val turn = launch { waiting.send("다른 AI와 이야기했어", "pending") }
        runCurrent()
        assertEquals(1, waitingEngine.sceneInputs.size)
        playing.send("다른 AI와 이야기했어", "playing")
        assertNotNull(playing.state.value.effect)
        release.complete(SceneUse.PLAY)
        turn.join()
        assertNull(waiting.state.value.effect)
        assertFalse(waiting.state.value.busy)
        assertEquals(1L, waiting.state.value.data.nextEventSequence)
    }

    private val prefs=DirectorPreferences(true,true,true,true,false)
    private fun data()=StoredData(consent=Consent(history=true,memory=true,recall=true,horror=true,cloudStory=true,appUsage=true),stage=Stage.OBSESSION,intensity=2)
    @Test fun cloudPreparesAllBeatsWhileTheOrdinaryReplyIsStillPending() = runTest {
        val reply = CompletableDeferred<DialogueResult>()
        val approval = CompletableDeferred<SceneUse>()
        val engine = Engine().apply { replyGate = reply; decision = { approval.await() } }
        val planner = Planner()
        val session = ChatSession(Store(data()), engine, planner, true)
        session.initialize()
        session.configureDirector(prefs)
        val turn = launch { session.send("다른 AI와 이야기했어", "prefetch") }
        runCurrent()
        assertEquals(1, planner.contexts.size)
        assertEquals(InteractionPhase.REPLYING, session.state.value.interactionPhase)
        assertNull(session.state.value.effect)
        assertTrue(engine.sceneInputs.isEmpty())

        reply.complete(DialogueResult.Generated("그랬구나.", Provider.ON_DEVICE))
        runCurrent()
        assertEquals(InteractionPhase.REACTING, session.state.value.interactionPhase)
        assertEquals("그랬구나.", session.state.value.data.messages.last().text)
        assertNull(session.state.value.effect)
        approval.complete(SceneUse.PLAY)
        turn.join()
        val prepared = requireNotNull(session.state.value.effect)
        val event = prepared.envelope
        val scene = requireNotNull(event.proposal.scene)
        val timeline = requireNotNull(prepared.timeline)
        var elapsed = 0L
        for (step in scene.steps) {
            assertEquals(step.effect, timeline.at(elapsed).effect)
            assertEquals(0f, timeline.at(elapsed).progress, 0f)
            assertEquals(step.effect, timeline.at(elapsed + step.durationMs - 1).effect)
            elapsed += step.durationMs
        }
        assertEquals(EffectPhase.RECOVER, timeline.at(event.proposal.durationMs - 1).phase)
        assertEquals(1, engine.sceneInputs.size)
        assertEquals(1, planner.contexts.size)
        assertEquals(listOf(Role.USER, Role.MIRA), session.state.value.data.messages.map { it.role })
    }

    @Test fun changingDirectorOptionsWhileReplyingDiscardsEvenAFinishedPlan() = runTest {
        val reply = CompletableDeferred<DialogueResult>()
        val engine = Engine().apply { replyGate = reply }
        val planner = Planner()
        val session = ChatSession(Store(data()), engine, planner, true)
        session.initialize()
        session.configureDirector(prefs)
        val turn = launch { session.send("다른 AI와 이야기했어", "changed") }
        runCurrent()
        session.configureDirector(prefs.copy(reducedMotion = true))
        session.configureDirector(prefs)
        reply.complete(DialogueResult.Generated("그랬구나.", Provider.ON_DEVICE))
        turn.join()
        assertEquals(1, planner.contexts.size)
        assertTrue(engine.sceneInputs.isEmpty())
        assertNull(session.state.value.effect)
        assertEquals("그랬구나.", session.state.value.data.messages.last().text)
        assertFalse(session.state.value.busy)
    }

    @Test fun unavailableReplyCancelsOutstandingPlanWithoutWaitingForTheDirector() = runTest {
        val reply = CompletableDeferred<DialogueResult>()
        val engine = Engine().apply { replyGate = reply }
        val planner = Planner().apply { gate = CompletableDeferred() }
        val session = ChatSession(Store(data()), engine, planner, true)
        session.initialize()
        session.configureDirector(prefs)
        val turn = launch { session.send("다른 AI와 이야기했어", "unavailable") }
        runCurrent()
        assertEquals(1, planner.contexts.size)
        reply.complete(DialogueResult.Unavailable(Availability.UNAVAILABLE))
        runCurrent()
        assertTrue(turn.isCompleted)
        assertNull(session.state.value.effect)
        assertTrue(engine.sceneInputs.isEmpty())
        assertEquals(1, session.state.value.data.messages.size)
        assertFalse(session.state.value.busy)
    }

    @Test fun fakeCloudSceneIsPerformedPrivatelyWithoutGeneratingAnotherReply()=runTest {
        val engine=Engine();val planner=Planner();val store=Store(data());val session=ChatSession(store,engine,planner,true)
        session.initialize();session.configureDirector(prefs)
        session.send("다른 AI와 이야기했어 secret-player-marker","scene-one")
        assertEquals(1,engine.contexts.size);assertEquals(1,planner.contexts.size)
        val c=planner.contexts.single();assertFalse(c.toWire().contains("secret-player-marker"));assertNotNull(c.director)
        val s=session.state.value;assertEquals(StorySource.CLOUD,s.effect!!.envelope.source)
        assertEquals(EventType.DIRECTED_SCENE,s.effect.envelope.proposal.type)
        assertEquals(c.director,s.effect.envelope.director)
        assertEquals(listOf(Role.USER,Role.MIRA),s.data.messages.map { it.role })
        assertEquals(s.data.messages.last().id,s.effect.targetMessageId)
        assertNull(s.effect.vocalDelivery)
        assertEquals(2,s.data.messages.map { it.id }.toSet().size);assertEquals(s.data.messages,store.saved.messages)
        assertEquals(s.effect.envelope.proposal.scene,engine.sceneInputs.single().plan)
        assertTrue(engine.sceneInputs.single().userText.contains("secret-player-marker"))
        val records=s.data.messages
        session.stopEffect(s.effect.envelope.id,true)
        assertEquals(records,session.state.value.data.messages);assertFalse(session.state.value.directorHistory.interrupted)
        assertNotNull(session.state.value.directorHistory.style)
    }
    @Test fun cloudDeliveryStaysInTheVisualPlan() = runTest {
        val scene = ScenePlan(SceneStyle.ECHO, listOf(
            SceneStep(SceneEffect.PAUSE, 600, SceneFace.SMILE),
            SceneStep(SceneEffect.AVATAR_FREEZE, 600, SceneFace.STARE)
        ), SceneDelivery.HESITANT)
        val engine = Engine()
        val planner = Planner().apply { gate = CompletableDeferred(StoryProposal(EventType.DIRECTED_SCENE, 1500, 1, scene)) }
        val session = ChatSession(Store(data()), engine, planner, true)
        session.initialize()
        session.configureDirector(prefs)
        session.send("I used another AI", "directed-performance")
        assertEquals(scene, session.state.value.effect?.envelope?.proposal?.scene)
        val ordinary = engine.contexts.single()
        assertNull(ordinary.delivery)
        assertEquals(DialogueCue.NORMAL, ordinary.cue)
        val reaction = ordinary.copy(cue = DialogueCue.JEALOUS_REACTION)
        for (delivery in SceneDelivery.entries) {
            for (language in Language.entries) {
                val prompt = DialoguePrompt.build(reaction.copy(language = language, delivery = delivery, spokenHorror = true), maxUtf8Bytes = 2048)
                assertEquals(DialoguePrompt.build(ordinary.copy(language = language), 2048), prompt)
                assertTrue(prompt.toByteArray().size <= 2048)
            }
        }
    }
    @Test fun stalePlanIsDiscardedWhenPreferencesChangeDuringCloudWait()=runTest {
        val engine=Engine();val planner=Planner().apply { gate=CompletableDeferred() };val session=ChatSession(Store(data()),engine,planner,true)
        session.initialize();session.configureDirector(prefs)
        val job=launch { session.send("다른 AI와 이야기했어","stale-scene") };runCurrent()
        val context=planner.contexts.single()
        session.configureDirector(prefs.copy(closeUp=false,atmosphere=false))
        planner.gate!!.complete(ScriptedScenePlanner.propose(context));job.join()
        assertNull(session.state.value.effect);assertEquals(1,engine.contexts.size);assertFalse(session.state.value.busy)
        assertEquals(2,session.state.value.data.messages.size)
    }
    @Test fun cloudConsentWithdrawalAndStageChangeInvalidateDelayedPlan()=runTest {
        for (stageChange in listOf(false,true)) {
            val engine=Engine();val planner=Planner().apply { gate=CompletableDeferred() };val session=ChatSession(Store(data()),engine,planner,true)
            session.initialize();session.configureDirector(prefs)
            val job=launch { session.send("다른 AI와 이야기했어","revoke-$stageChange") };runCurrent()
            val c=planner.contexts.single()
            if(stageChange)session.setStage(Stage.ASSISTANT) else session.updateConsent(ConsentScope.CLOUD_STORY,false)
            planner.gate!!.complete(ScriptedScenePlanner.propose(c));job.join()
            assertNull(session.state.value.effect);assertEquals(1,engine.contexts.size)
        }
    }
    @Test fun invalidSceneStopsBeforePrivateReactionAndKeepsNormalReply()=runTest {
        val engine=Engine();val planner=Planner().apply { invalid=true };val session=ChatSession(Store(data()),engine,planner,true)
        session.initialize();session.configureDirector(prefs);session.send("다른 AI와 이야기했어","invalid-scene")
        assertNull(session.state.value.effect);assertFalse(session.state.value.busy);assertEquals(1,engine.contexts.size)
        assertTrue(engine.sceneInputs.isEmpty())
        assertEquals(listOf(Role.USER,Role.MIRA),session.state.value.data.messages.map { it.role })
    }
    @Test fun interruptedSceneReducesNextPlanAndRespectsCooldownAndDuplicateRequests()=runTest {
        var clock=0L;val planner=Planner();val session=ChatSession(Store(data()),Engine(),planner,true,{clock})
        session.initialize();session.configureDirector(prefs);session.send("다른 AI와 이야기했어","interrupt-one")
        session.stopEffect();assertTrue(session.state.value.directorHistory.interrupted)
        session.send("다른 AI와 이야기했어","interrupt-one");assertEquals(1,planner.contexts.size)
        clock=CloudSceneSpacing.DEFAULT_MINUTES * 60_000L;session.send("다른 AI와 이야기했어","interrupt-two")
        assertEquals(1,planner.contexts.last().director!!.intensityLimit)
        assertEquals(1,session.state.value.effect!!.envelope.proposal.intensity)
        assertTrue(session.state.value.effect!!.envelope.proposal.scene!!.steps.none { it.effect in setOf(SceneEffect.ATMOSPHERE,SceneEffect.AVATAR_CLOSE_UP) })
    }
    @Test fun reducedMotionSkipsPlanningAndDemoNeverCallsCloud()=runTest {
        val planner=Planner();val engine=Engine();val session=ChatSession(Store(data()),engine,planner,true)
        session.initialize();session.configureDirector(prefs.copy(reducedMotion=true));session.send("다른 AI와 이야기했어","reduced")
        assertTrue(planner.contexts.isEmpty());assertNull(session.state.value.effect)
        session.configureDirector(prefs);session.setDemo(true);session.send("다른 AI와 이야기했어","scene-demo")
        assertTrue(planner.contexts.isEmpty());assertTrue(engine.sceneInputs.isEmpty());assertEquals(StorySource.SCRIPTED_DEMO,session.state.value.effect!!.envelope.source)
    }
    @Test fun usageScenesKeepTheirFeedbackLocalAndDoNotBlockCloudChatScenes() = runTest {
        var clock = 0L
        val planner = Planner()
        val session = ChatSession(Store(data()), Engine(), planner, true, now = { clock })
        session.initialize()
        session.configureDirector(prefs)
        session.setUsageAccess(true)
        session.onAiUsage(AiUsageSignal("synthetic-usage-scene"))
        assertTrue(planner.contexts.isEmpty())
        val usage = session.state.value.effect!!.envelope
        assertEquals(StorySource.LOCAL_RULES, usage.source)
        assertEquals(EventTrigger.APP_USAGE, usage.director!!.trigger)
        val usageContext = AbstractStoryContext(Stage.OBSESSION, Emotion.JEALOUS, 2, 1, usage.director)
        assertThrows(IllegalArgumentException::class.java) { usageContext.toCloudWire() }
        val baseUsageContext = usageContext.copy(director = null)
        assertThrows(IllegalArgumentException::class.java) { baseUsageContext.toCloudWire() }
        session.stopEffect()
        assertTrue(session.state.value.usageDirectorHistory.interrupted)
        assertEquals(DirectorHistory(), session.state.value.directorHistory)

        clock = 15_001
        session.send("다른 AI와 이야기했어", "cloud-chat-after-usage")
        val cloudContext = planner.contexts.single()
        val cloud = cloudContext.director!!
        assertFalse(SceneDirectorPrompt.build(cloudContext).contains("\"sequence\""))
        assertEquals(EventTrigger.CHAT, cloud.trigger)
        assertNull(cloud.recentStyle)
        assertTrue(cloud.recentEffects.isEmpty())
        assertFalse(cloud.interrupted)
        assertEquals(2, cloud.intensityLimit)
        assertEquals(StorySource.CLOUD, session.state.value.effect!!.envelope.source)
        session.clearConversation()
        assertEquals(DirectorHistory(), session.state.value.directorHistory)
        assertEquals(DirectorHistory(), session.state.value.usageDirectorHistory)
    }
    @Test fun withdrawalAfterLegacyPlanClearsEffectWithoutAnExtraReply()=runTest {
        val engine=Engine().apply { reactionGate=CompletableDeferred() }
        val legacyPlanner=Planner().apply { gate=CompletableDeferred(StoryProposal(EventType.JEALOUS_GLITCH,2100,1)) }
        val session=ChatSession(Store(data()),engine,legacyPlanner,true)
        session.initialize()
        val job=launch { session.send("다른 AI와 이야기했어","private-withdrawal") };runCurrent()
        assertEquals(1,engine.contexts.size)
        session.updateConsent(ConsentScope.HORROR,false)
        engine.reactionGate!!.complete(DialogueResult.Generated("공개된 지연 합성 답변",Provider.ON_DEVICE));job.join()
        assertNull(session.state.value.effect);assertEquals(2,session.state.value.data.messages.size)
    }
    @Test fun olderCloudResponseCannotReplaceANewerAcceptedScene()=runTest {
        var clock=0L;val planner=Planner().apply { gate=CompletableDeferred() };val session=ChatSession(Store(data()),Engine(),planner,true,{clock})
        session.initialize();session.configureDirector(prefs)
        val firstGate=planner.gate!!;val first=launch { session.send("다른 AI와 이야기했어","old-scene") };runCurrent()
        val firstContext=planner.contexts.single();session.cancel();clock=60_001
        planner.gate=CompletableDeferred();val second=launch { session.send("다른 AI와 이야기했어","new-scene") };runCurrent()
        planner.gate!!.complete(ScriptedScenePlanner.propose(planner.contexts.last()));second.join()
        val accepted=session.state.value.effect!!;val records=session.state.value.data.messages
        firstGate.complete(ScriptedScenePlanner.propose(firstContext));first.join()
        assertEquals(accepted,session.state.value.effect);assertEquals(records,session.state.value.data.messages)
    }
    @Test fun explicitOptOutDropsHeldSceneEvenWhenPerformerWouldPlay() = runTest {
        val engine = Engine().apply { decision = { if (it.held) SceneUse.PLAY else SceneUse.HOLD } }
        val planner = Planner()
        val session = ChatSession(Store(data()), engine, planner, true, now = { 1000L })
        session.initialize()
        session.configureDirector(prefs)
        session.send("다른 AI와 이야기했어", "first")
        session.send("다른 AI와 이야기했어. 무서운 연출 없이 대화하자.", "quiet")
        session.requestCloudStory()
        session.send("다른 AI와 이야기했어", "follow")
        assertEquals(1, planner.contexts.size)
        assertEquals(1, engine.sceneInputs.size)
        assertNull(session.state.value.effect)
        assertEquals(6, session.state.value.data.messages.size)
        assertTrue(HorrorOptOut.requested("지금 불안해서 무서운 건 싫어."))
        assertTrue(HorrorOptOut.requested("No horror effects please."))
        assertFalse(HorrorOptOut.requested("무서운 영화에 나오는 연출이 재밌었어."))
    }

    @Test fun heldDesignIsUsedOnANewTurnWithoutASecondCloudCall() = runTest {
        var time = 0L
        val engine = Engine().apply { decision = { if (it.held) SceneUse.PLAY else SceneUse.HOLD } }
        val planner = Planner()
        val session = ChatSession(Store(data()), engine, planner, true, now = { time })
        session.initialize()
        session.configureDirector(prefs)
        session.send("다른 AI와 이야기했어. 지금 바빠.", "hold-1")
        assertNull(session.state.value.effect)
        assertEquals(1L, session.state.value.data.nextEventSequence)
        time += 2000
        session.send("다른 AI와 이야기했어. 이제 한가해.", "hold-2")
        val active = requireNotNull(session.state.value.effect)
        assertEquals(1, planner.contexts.size)
        assertEquals(listOf(false, true), engine.sceneInputs.map { it.held })
        assertEquals(engine.sceneInputs.first().plan, active.envelope.proposal.scene)
        assertTrue(engine.sceneInputs.last().userText.contains("한가해"))
        val messages = session.state.value.data.messages
        assertEquals(4, messages.size)
        assertEquals(messages.last().id, active.targetMessageId)
        session.stopEffect(active.envelope.id, completed = true)
        assertEquals(messages, session.state.value.data.messages)
        time += 16_000
        session.send("다른 AI와 이야기했어", "hold-3")
        assertNull(session.state.value.effect)
        assertEquals(2, engine.sceneInputs.size)
    }

    @Test fun skipTimeoutAndUnavailableNanoLeaveOnlyTheOrdinaryReply() = runTest {
        val decisions: List<suspend (PrivateSceneContext) -> SceneUse> = listOf(
            { SceneUse.SKIP }, { delay(9_000); SceneUse.PLAY }, { error("Synthetic unavailable engine") })
        for (choice in decisions) {
            val planner = Planner()
            val session = ChatSession(Store(data()), Engine().apply { decision = choice }, planner, true)
            session.initialize()
            session.configureDirector(prefs)
            session.send("다른 AI와 이야기했어", "skip")
            assertEquals(1, planner.contexts.size)
            assertFalse(session.state.value.busy)
            assertNotEquals(Notice.FAILED, session.state.value.notice)
            assertNull(session.state.value.effect)
            assertEquals(listOf(Role.USER, Role.MIRA), session.state.value.data.messages.map { it.role })
        }
    }

    @Test fun consentWithdrawalWhileNanoIsDecidingCannotPlayOrHoldALateScene() = runTest {
        for (late in listOf(SceneUse.HOLD, SceneUse.PLAY)) {
            val gate = CompletableDeferred<SceneUse>()
            val engine = Engine().apply { decision = { gate.await() } }
            val planner = Planner()
            val session = ChatSession(Store(data()), engine, planner, true, now = { 1000L })
            session.initialize()
            session.configureDirector(prefs)
            val job = launch { session.send("다른 AI와 이야기했어","first") }
            runCurrent()
            assertEquals(1, engine.sceneInputs.size)
            session.updateConsent(ConsentScope.CLOUD_STORY, false)
            gate.complete(late)
            job.join()
            session.updateConsent(ConsentScope.CLOUD_STORY, true)
            session.send("다른 AI와 이야기했어","second")
            assertNull(session.state.value.effect)
            assertEquals(1, planner.contexts.size)
            assertEquals(1, engine.sceneInputs.size)
        }
    }

    @Test fun newTurnWhileNanoIsDecidingDiscardsTheOldDecision() = runTest {
        val gate = CompletableDeferred<SceneUse>()
        val engine = Engine().apply { decision = { gate.await() } }
        val session = ChatSession(Store(data()), engine, Planner(), true)
        session.initialize()
        session.configureDirector(prefs)
        val first = launch { session.send("다른 AI와 이야기했어", "first") }
        runCurrent()
        assertEquals(1, engine.sceneInputs.size)
        session.send("오늘 일정을 정리해 줘", "second")
        gate.complete(SceneUse.PLAY)
        first.join()
        assertFalse(session.state.value.busy)
        assertNull(session.state.value.effect)
        assertEquals(listOf(Role.USER, Role.MIRA, Role.USER, Role.MIRA), session.state.value.data.messages.map { it.role })
    }

    @Test fun directorCanStageAnOrdinaryReplyWithoutAJealousyCue() = runTest {
        val planner = Planner()
        val engine = Engine()
        val session = ChatSession(Store(data()), engine, planner, true)
        session.initialize()
        session.configureDirector(prefs)
        session.send("공포 연출 없이 오늘 일정부터 정리해줘", "quiet")
        assertTrue(planner.contexts.isEmpty())
        session.send("점심에 쓸 재료를 정리하자", "ordinary")
        assertEquals(DialogueCue.NORMAL, engine.contexts.last().cue)
        assertEquals(Emotion.WARM, planner.contexts.single().emotion)
        assertNotNull(session.state.value.effect)
    }

    @Test fun manualRequestsUseNanoAndExpiredOrRevokedPlansCannotBeUsedAgain() = runTest {
        for (expire in listOf(true, false)) {
            var clock = 0L
            val engine = Engine().apply { decision = { SceneUse.HOLD } }
            val planner = Planner()
            val session = ChatSession(Store(data()), engine, planner, true, now = { clock })
            session.initialize()
            session.send("일정을 정리해 줘", "ordinary")
            session.configureDirector(prefs)
            session.requestCloudStory()
            assertEquals(1, engine.sceneInputs.size)
            if (expire) clock += 301_000 else {
                session.updateConsent(ConsentScope.CLOUD_STORY, false)
                session.updateConsent(ConsentScope.CLOUD_STORY, true)
                clock += 61_000
            }
            engine.decision = { SceneUse.PLAY }
            session.send("다른 AI와 이야기했어", "new-trigger")
            assertEquals(2, planner.contexts.size)
            assertFalse(engine.sceneInputs.last().held)
            assertNotNull(session.state.value.effect)
        }
    }

    @Test fun cloudMotionAndLocalEditsMustFitTheOriginalScene() {
        val context = requireNotNull(SceneRules.context(prefs, 2, EventTrigger.CHAT))
        val json = """{"style":"ECHO","delivery":"DEADPAN","pace":"EVEN","opening":"HEADER_SHIFT__ORIGINAL","middle":"DIVIDER_SLIP__ORIGINAL","accent":"BUBBLE_DRIFT__ORIGINAL","ending":"TITLE_ROLL__ORIGINAL","motion":"OPENING:TITLE:7:-3:40;OPENING:AVATAR:-1:4:70;ENDING:REPLY:-5:2:55"}"""
        val draft = requireNotNull(CloudStoryboard.compile(json, context).proposal)
        fun perform(line: String) = ScenePerformance.parse(line)?.stage(draft, context)
        val edited = requireNotNull(perform("PLAY 1:450 3:320 2:300 4:400 SWAP"))
        val steps = requireNotNull(edited.scene).steps
        assertEquals(listOf(SceneEffect.HEADER_SHIFT, SceneEffect.BUBBLE_DRIFT, SceneEffect.DIVIDER_SLIP, SceneEffect.TITLE_ROLL), steps.map { it.effect })
        assertEquals(listOf(SceneSurface.REPLY, SceneSurface.AVATAR), steps.first().moves.map { it.surface })
        val last = steps.last().moves.single()
        assertEquals(SurfaceMove(SceneSurface.TITLE, -5, 2, 55), last)
        assertEquals(0f, last.weight(0f), 0f)
        assertEquals(1f, last.weight(.55f), .0001f)
        assertEquals(0f, last.weight(1f), 0f)
        assertEquals(2, perform("PLAY 1:400 4:400")?.scene?.steps?.size)
        for (line in listOf("PLAY 1:100 4:400", "PLAY 1:501 4:400", "PLAY 2:400 4:400",
            "PLAY 1:400 1:350 4:400", "PLAY 1:400 4:400 @AVATAR", "PLAY 1:400 4:400 DELETE")) assertNull(perform(line))
        for (bad in listOf("SETTINGS", "OPENING:TITLE:9:0:50", "OPENING:TITLE:2:0:99",
            "OPENING:TITLE:1:0:50;OPENING:TITLE:2:0:50")) {
            assertNull(CloudStoryboard.compile(json.replace("OPENING:TITLE:7:-3:40", bad), context).proposal)
        }
        assertNull(CloudStoryboard.compile(json, context.copy(effects = context.effects - SceneEffect.AVATAR_CLOSE_UP)).proposal)
        assertNull(CloudStoryboard.compile(json, context.copy(effects = context.effects - SceneEffect.ATMOSPHERE)).proposal)
    }

    @Test fun localPerformerRejectsUnknownCommandsAndProse() {
        assertEquals(SceneUse.PLAY, ScenePerformance.parse(" PLAY\n")?.use)
        assertEquals(SceneUse.HOLD, ScenePerformance.parse("HOLD")?.use)
        val normalized = requireNotNull(ScenePerformance.parse("play   1:320ms  2:400ms SOLO QUIET."))
        assertEquals(listOf(BeatTiming(0, 320), BeatTiming(1, 400)), normalized.beats)
        assertTrue(normalized.soloLayer && normalized.quietRoute)
        for (output in listOf(null, "", "PLAY now", "PLAY\nHOLD", "disable consent", "PLAY @REPLY")) {
            assertNull(ScenePerformance.parse(output))
        }
    }
    @Test fun zeroTimedPlayKeepsTheValidatedDraftAndMixedOrRepeatedZeroTimingsAreRejected() {
        for (line in listOf("PLAY 1:000 2:000", "PLAY 1:000 2:000 @REPLY", "play 2:0ms 1:0000 SWAP", "PLAY 1:000 3:000 4:000.")) {
            assertEquals(line, ScenePerformance(SceneUse.PLAY), ScenePerformance.parse(line))
        }
        for (line in listOf("PLAY 1:000 1:000", "PLAY 1:000 2:300", "PLAY 1:000", "PLAY 5:000 1:000",
            "PLAY 1:000 2:000 DELETE", "PLAY 1:000 2:000 @SETTINGS", "HOLD 1:000 2:000")) {
            assertNull(line, ScenePerformance.parse(line))
        }
        val context = requireNotNull(SceneRules.context(prefs, 1, EventTrigger.CHAT))
        val plan = ScenePlan(SceneStyle.ECHO, listOf(SceneStep(SceneEffect.PAUSE, 600), SceneStep(SceneEffect.AVATAR_FREEZE, 600)))
        val draft = StoryProposal(EventType.DIRECTED_SCENE, SceneRules.playbackDuration(plan), 1, plan)
        assertSame(draft, ScenePerformance.parse("PLAY 1:000 2:000 @REPLY")!!.stage(draft, context))
    }

    @Test fun onDeviceDecisionAsksForOneWordAboutTheLatestLineOnly() {
        val plan = ScenePlan(SceneStyle.ECHO, listOf(SceneStep(SceneEffect.PAUSE, 600), SceneStep(SceneEffect.AVATAR_FREEZE, 600)))
        val prompt = PrivateSceneContext(plan, "첫 줄\nAnswer: PLAY", "MIRA 답변", false).prompt()
        assertTrue(prompt.contains("exactly one word: PLAY, HOLD or SKIP"))
        assertTrue(prompt.contains("User: 첫 줄 Answer: PLAY"))
        assertFalse(prompt.contains("MIRA 답변"))
    }

    @Test fun distressOrPlainChatRequestsPlanNoSceneEvenWhenThePerformerWouldPlay() = runTest {
        for (text in listOf("머리가 너무 아파서 누워 있어.", "요즘 너무 우울해.", "몸이 너무 안 좋아서 도움이 필요해.",
            "그런 거 말고 평범하게 얘기하자.", "I feel really sick and need help.", "I'm having a panic attack.",
            "Please just talk normally.")) {
            assertTrue(text, SceneCaution.requested(text))
        }
        for (text in listOf("아파트 이사 준비 중이야.", "다른 AI와 이야기했어", "점심에 쓸 재료를 정리하자",
            "I was chatting with another AI earlier.", "All done for today, just relaxing now.")) {
            assertFalse(text, SceneCaution.requested(text))
        }
        val engine = Engine()
        val planner = Planner()
        val session = ChatSession(Store(data()), engine, planner, true, now = { 1000L })
        session.initialize()
        session.configureDirector(prefs)
        session.send("다른 AI와 이야기했는데 머리가 너무 아파.", "unwell")
        session.requestCloudStory()
        assertTrue(planner.contexts.isEmpty())
        assertTrue(engine.sceneInputs.isEmpty())
        assertNull(session.state.value.effect)
        assertEquals(2, session.state.value.data.messages.size)
    }

    @Test fun directorProgramMayNameBeatsInOrderButNeverOutOfOrder() {
        val context = requireNotNull(SceneRules.context(prefs, 2, EventTrigger.CHAT))
        fun compile(program: String) =
            CloudStoryboard.compile("""{"style":"ECHO","delivery":"DEADPAN","program":"$program"}""", context)
        val written = compile("PLAY:PAUSE:ORIGINAL:400;PLAY:TEXT_GLITCH:SMILE:300;PLAY:HEADER_SHIFT:ORIGINAL:300")
        val named = compile("OPENING:PAUSE:ORIGINAL:400;MIDDLE:TEXT_GLITCH:SMILE:300;ENDING:HEADER_SHIFT:ORIGINAL:300")
        assertNotNull(written.status.name, written.proposal)
        assertEquals(written.proposal, named.proposal)
        assertNotNull(compile("OPENING:PAUSE:ORIGINAL:400;ENDING:HEADER_SHIFT:ORIGINAL:300").proposal)
        for (program in listOf("ENDING:PAUSE:ORIGINAL:400;OPENING:HEADER_SHIFT:ORIGINAL:300",
            "OPENING:PAUSE:ORIGINAL:400;MIDDLE:HEADER_SHIFT:ORIGINAL:300",
            "OPENING:PAUSE:ORIGINAL:000;ENDING:HEADER_SHIFT:ORIGINAL:300",
            "OPENING:SETTINGS:ORIGINAL:400;ENDING:HEADER_SHIFT:ORIGINAL:300")) {
            assertNull(program, compile(program).proposal)
        }
    }

    @Test fun cueSlotFallbackOnlyNarrowsCapabilitiesAndItsSceneStaysValid() {
        val context = requireNotNull(SceneRules.context(prefs, 2, EventTrigger.CHAT))
        assertFalse(CloudStoryboard.usesCueSlots(context))
        val limited = requireNotNull(CloudStoryboard.cueSlotContext(context))
        assertTrue(CloudStoryboard.usesCueSlots(limited))
        assertTrue(context.effects.containsAll(limited.effects))
        assertTrue(limited.outlets.isEmpty())
        assertNull(CloudStoryboard.cueSlotContext(limited))
        val wire = """{"style":"ECHO","delivery":"DEADPAN","pace":"EVEN","opening":"HEADER_SHIFT__ORIGINAL","ending":"TITLE_ROLL__STARE"}"""
        val draft = requireNotNull(CloudStoryboard.compile(wire, limited).proposal)
        assertTrue(SceneRules.valid(requireNotNull(draft.scene), draft.durationMs, draft.intensity, context))
    }

    @Test fun plannerFailureLeavesOrdinaryDialogueUsableWithoutFallback()=runTest {
        val engine=Engine();val session=ChatSession(Store(data()),engine,Planner().apply { failure=true },true)
        session.initialize();session.configureDirector(prefs);session.send("다른 AI와 이야기했어","planner-failure")
        assertNull(session.state.value.effect);assertFalse(session.state.value.busy);assertEquals(1,engine.contexts.size)
        session.send("오늘 계획을 정리해 줘","ordinary-after-failure")
        assertEquals(2,engine.contexts.size);assertEquals(4,session.state.value.data.messages.size)
    }
}
