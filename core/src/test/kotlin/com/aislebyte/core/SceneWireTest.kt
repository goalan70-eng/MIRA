package com.aislebyte.core

import org.junit.Assert.*
import org.junit.Test

class SceneWireTest {
    private val json="""{"type":"DIRECTED_SCENE","durationMs":1700,"intensity":2,"style":"ECHO","step1":"TEXT_GLITCH","step1Ms":400,"step2":"ATMOSPHERE","step2Ms":600,"step3":"AVATAR_FREEZE","step3Ms":400,"step4":"NONE","step4Ms":0}"""
    @Test fun storyboardDecodesEveryTrackAndRejectsUnusableOrOverBudgetCues() {
        val choreography = json.dropLast(1) + ""","motif":"XOOOXOOXOOOOXOOOOXOOXOOOX","delivery":"BRIGHT","face1":"SMILE","screen1":"OFF","face2":"STARE","screen2":"OFF","face3":"ORIGINAL","screen3":"OFF","face4":"NONE","screen4":"OFF"}"""
        val plan = StrictStoryParser.parse(choreography)!!.scene!!
        assertEquals(SceneDelivery.BRIGHT, plan.delivery)
        assertEquals(listOf(SceneFace.SMILE, SceneFace.STARE, SceneFace.ORIGINAL), plan.steps.map { it.face })
        for (bad in listOf(
            choreography.replace(plan.motif!!, "XXXXX"), choreography.replace(plan.motif, "O".repeat(25)),
            choreography.replace("BRIGHT", "RUN_CODE"), choreography.replace("STARE", "UNLISTED"),
            choreography.replace("\"face4\":\"NONE\"", "\"face4\":\"STARE\""),
            choreography.replace("\"screen1\":\"OFF\"", "\"screen1\":\"ON\""),
            choreography.replace("\"screen2\":\"OFF\"", "\"screen2\":\"ON\"")
        )) assertNull(StrictStoryParser.parse(bad))
        val overlay = plan.copy(steps = plan.steps.map {
            if (it.effect == SceneEffect.ATMOSPHERE) it.copy(effect = SceneEffect.PAUSE, backdrop = true) else it
        })
        val prefs = DirectorPreferences(enabled = true, atmosphere = true, reducedMotion = false)
        assertTrue(SceneRules.valid(overlay, 1700, 2, SceneRules.context(prefs, 2, EventTrigger.CHAT)))
        assertFalse(SceneRules.valid(overlay, 1700, 1))
        assertFalse(SceneRules.valid(overlay, 1700, 2, SceneRules.context(prefs.copy(atmosphere = false), 2, EventTrigger.CHAT)))
    }
    @Test fun parsesTypedFlatSceneAndPreservesLegacyContract() {
        val p=StrictStoryParser.parse(json)!!
        assertEquals(EventType.DIRECTED_SCENE,p.type);assertEquals(SceneStyle.ECHO,p.scene!!.style)
        assertEquals(listOf(SceneEffect.TEXT_GLITCH,SceneEffect.ATMOSPHERE,SceneEffect.AVATAR_FREEZE),p.scene.steps.map { it.effect })
        assertEquals(StoryProposal(EventType.JEALOUS_GLITCH,2100,1),StrictStoryParser.parse("""{"type":"JEALOUS_GLITCH","durationMs":2100,"intensity":1}"""))
    }
    @Test fun rejectsUnknownFieldsCommandsStringsNestedValuesAndOversizedWire() {
        for (bad in listOf(json.replace("TEXT_GLITCH","RUN_CODE"),json.replace("ECHO","private text"),
            json.dropLast(1)+",\"consent\":1}",json.replace("\"ECHO\"","{\"name\":\"ECHO\"}"),
            json.replace("\"style\":\"ECHO\"","\"style\":\"ECHO\",\"style\":\"FRACTURE\"")," ".repeat(769)+json,
            json.replace("DIRECTED_SCENE","JEALOUS_GLITCH"))) assertNull(bad.take(30),StrictStoryParser.parse(bad))
    }
    @Test fun rejectsGapsOverflowMismatchedTotalAndMissingFields() {
        for (bad in listOf(json.replace("\"ATMOSPHERE\"","\"NONE\"").replace("\"step2Ms\":600","\"step2Ms\":0"),
            json.replace("\"step1Ms\":400","\"step1Ms\":9223372036854775808"),json.replace("\"durationMs\":1700","\"durationMs\":1800"),
            json.replace(",\"step4Ms\":0",""),json.replace("\"step1Ms\":400","\"step1Ms\":-1"))) assertNull(StrictStoryParser.parse(bad))
    }
    @Test fun allScriptedVariantsRespectCapsAndNeverEscalateAfterInterruption() {
        for (unicode in listOf(false,true)) for (screen in listOf(false,true)) for (close in listOf(false,true)) for (level in 1..2) for (n in 1L..6) {
            val c=SceneRules.context(DirectorPreferences(true,unicode,screen,close,false),level,EventTrigger.CHAT,DirectorHistory(interrupted=n%2==0L))!!
            val p=ScriptedScenePlanner.propose(AbstractStoryContext(Stage.OBSESSION,Emotion.JEALOUS,c.intensityLimit,n,c))!!
            assertTrue(SceneRules.valid(p.scene!!,p.durationMs,p.intensity,c))
        }
    }
    @Test fun plannerMayOmitAnAllowedEffectRatherThanAlwaysExecutingEveryPermission() {
        val c=SceneRules.context(DirectorPreferences(true,true,true,true,false),2,EventTrigger.CHAT)!!
        val p=ScriptedScenePlanner.propose(AbstractStoryContext(Stage.OBSESSION,Emotion.JEALOUS,2,2,c))!!
        assertTrue(SceneEffect.ATMOSPHERE in c.effects)
        assertTrue(p.scene!!.steps.none { it.effect==SceneEffect.ATMOSPHERE })
        assertTrue(SceneRules.valid(p.scene,p.durationMs,p.intensity,c))
    }
}
