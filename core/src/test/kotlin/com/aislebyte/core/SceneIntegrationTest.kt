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
        var reactionGate:CompletableDeferred<DialogueResult>?=null
        override suspend fun status()=Availability.AVAILABLE
        override suspend fun reply(context:DialogueContext):DialogueResult {
            contexts+=context
            if(context.cue!=DialogueCue.NORMAL && reactionGate!=null) return reactionGate!!.await()
            return DialogueResult.Generated("공개된 합성 답변 ${contexts.size}",if(context.demo)Provider.SCRIPTED_DEMO else Provider.ON_DEVICE)
        }
    }
    private class Planner:AbstractStoryPlanner {
        val contexts=mutableListOf<AbstractStoryContext>();var gate:CompletableDeferred<StoryProposal?>?=null;var invalid=false;var failure=false
        override suspend fun propose(context:AbstractStoryContext):StoryProposal? {
            contexts+=context
            if(failure)throw IllegalStateException("Synthetic planner failure")
            return gate?.await() ?: ScriptedScenePlanner.propose(context)?.let { if(invalid)it.copy(durationMs=99999) else it }
        }
    }
    private val prefs=DirectorPreferences(true,true,true,true,false)
    private fun data()=StoredData(consent=Consent(history=true,memory=true,recall=true,horror=true,cloudStory=true,appUsage=true),stage=Stage.OBSESSION,intensity=2)
    @Test fun normalReplyThenFakeCloudPlanThenPrivateReactionRunsAutomaticallyWithoutTextLeak()=runTest {
        val engine=Engine();val planner=Planner();val store=Store(data());val session=ChatSession(store,engine,planner,true)
        session.initialize();session.configureDirector(prefs)
        session.send("다른 AI와 이야기했어 secret-player-marker","scene-one")
        assertEquals(2,engine.contexts.size);assertEquals(1,planner.contexts.size)
        val c=planner.contexts.single();assertFalse(c.toWire().contains("secret-player-marker"));assertNotNull(c.director)
        val s=session.state.value;assertEquals(StorySource.CLOUD,s.effect!!.envelope.source)
        assertEquals(EventType.DIRECTED_SCENE,s.effect.envelope.proposal.type)
        assertEquals(c.director,s.effect.envelope.director)
        assertEquals(listOf(Role.USER,Role.MIRA,Role.MIRA),s.data.messages.map { it.role })
        assertEquals(3,s.data.messages.map { it.id }.toSet().size);assertEquals(s.data.messages,store.saved.messages)
        val records=s.data.messages
        session.stopEffect(s.effect.envelope.id,true)
        assertEquals(records,session.state.value.data.messages);assertFalse(session.state.value.directorHistory.interrupted)
        assertNotNull(session.state.value.directorHistory.style)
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
        assertEquals(listOf(Role.USER,Role.MIRA),session.state.value.data.messages.map { it.role })
    }
    @Test fun interruptedSceneReducesNextPlanAndRespectsCooldownAndDuplicateRequests()=runTest {
        var clock=0L;val planner=Planner();val session=ChatSession(Store(data()),Engine(),planner,true,{clock})
        session.initialize();session.configureDirector(prefs);session.send("다른 AI와 이야기했어","interrupt-one")
        session.stopEffect();assertTrue(session.state.value.directorHistory.interrupted)
        session.send("다른 AI와 이야기했어","interrupt-one");assertEquals(1,planner.contexts.size)
        clock=60_001;session.send("다른 AI와 이야기했어","interrupt-two")
        assertEquals(1,planner.contexts.last().director!!.intensityLimit)
        assertEquals(1,session.state.value.effect!!.envelope.proposal.intensity)
        assertTrue(session.state.value.effect!!.envelope.proposal.scene!!.steps.none { it.effect in setOf(SceneEffect.ATMOSPHERE,SceneEffect.AVATAR_CLOSE_UP) })
    }
    @Test fun reducedMotionSkipsPlanningAndDemoNeverCallsCloud()=runTest {
        val planner=Planner();val engine=Engine();val session=ChatSession(Store(data()),engine,planner,true)
        session.initialize();session.configureDirector(prefs.copy(reducedMotion=true));session.send("다른 AI와 이야기했어","reduced")
        assertTrue(planner.contexts.isEmpty());assertNull(session.state.value.effect)
        session.configureDirector(prefs);session.setDemo(true);session.send("다른 AI와 이야기했어","scene-demo")
        assertTrue(planner.contexts.isEmpty());assertEquals(StorySource.SCRIPTED_DEMO,session.state.value.effect!!.envelope.source)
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
    @Test fun withdrawalDuringPrivateReactionRejectsLateResponse()=runTest {
        val engine=Engine().apply { reactionGate=CompletableDeferred() };val session=ChatSession(Store(data()),engine,Planner(),true)
        session.initialize();session.configureDirector(prefs)
        val job=launch { session.send("다른 AI와 이야기했어","private-withdrawal") };runCurrent()
        assertEquals(2,engine.contexts.size)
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
    @Test fun plannerFailureLeavesOrdinaryDialogueUsableWithoutFallback()=runTest {
        val engine=Engine();val session=ChatSession(Store(data()),engine,Planner().apply { failure=true },true)
        session.initialize();session.configureDirector(prefs);session.send("다른 AI와 이야기했어","planner-failure")
        assertNull(session.state.value.effect);assertFalse(session.state.value.busy);assertEquals(1,engine.contexts.size)
        session.send("오늘 계획을 정리해 줘","ordinary-after-failure")
        assertEquals(2,engine.contexts.size);assertEquals(4,session.state.value.data.messages.size)
    }
}
