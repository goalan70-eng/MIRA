package com.aislebyte.core

import org.junit.Assert.*
import org.junit.Test

class SceneDirectorTest {
    private val prefs=DirectorPreferences(true,true,true,true,false)
    private val plan=ScenePlan(SceneStyle.ECHO,listOf(SceneStep(SceneEffect.TEXT_GLITCH,400),SceneStep(SceneEffect.ATMOSPHERE,600),SceneStep(SceneEffect.AVATAR_FREEZE,400)))
    private val duration=1700L
    @Test fun defaultOffReducedMotionAndInvalidIntensityDoNotPlan() {
        assertNull(SceneRules.context(DirectorPreferences(),2,EventTrigger.CHAT))
        assertNull(SceneRules.context(prefs.copy(reducedMotion=true),2,EventTrigger.CHAT))
        assertNull(SceneRules.context(prefs,0,EventTrigger.CHAT));assertNull(SceneRules.context(prefs,3,EventTrigger.CHAT))
    }
    @Test fun capabilitiesFollowIndividualOptInsAndManualStyle() {
        val c=SceneRules.context(prefs.copy(unicode=false,atmosphere=false,closeUp=false,style=SceneStyle.FRACTURE),2,EventTrigger.CHAT)!!
        assertEquals(setOf(SceneEffect.PAUSE,SceneEffect.AVATAR_FREEZE),c.effects)
        assertEquals(setOf(SceneStyle.FRACTURE),c.styles)
        assertEquals(SceneStyle.entries.toSet(),SceneRules.context(prefs,2,EventTrigger.CHAT)!!.styles)
    }
    @Test fun interruptedSceneCapsNextPlanAndCloudMetadataContainsOnlyAllowlistedEnums() {
        val c=SceneRules.context(prefs,2,EventTrigger.APP_USAGE,DirectorHistory(SceneStyle.ECHO,setOf(SceneEffect.ATMOSPHERE),true))!!
        assertEquals(1,c.intensityLimit);assertTrue(c.interrupted)
        assertFalse(SceneEffect.ATMOSPHERE in c.effects);assertFalse(SceneEffect.AVATAR_CLOSE_UP in c.effects)
        val wire=c.toWire()
        assertTrue(wire.contains("APP_USAGE"));assertTrue(wire.contains("ECHO"));assertTrue(wire.contains("interrupted"))
        assertFalse(wire.contains("messages"));assertFalse(wire.contains("memories"));assertFalse(wire.contains("package"))
        assertTrue(wire.length<768)
    }
    @Test fun validPlanRequiresMatchingCapabilitiesAndIntensity() {
        val c=SceneRules.context(prefs,2,EventTrigger.CHAT)!!
        assertTrue(SceneRules.valid(plan,duration,2,c))
        assertFalse(SceneRules.valid(plan,duration,1,c))
        assertFalse(SceneRules.valid(plan,duration,2,c.copy(effects=setOf(SceneEffect.PAUSE))))
        assertFalse(SceneRules.valid(plan,duration,2,c.copy(styles=setOf(SceneStyle.FRACTURE))))
        assertFalse(SceneRules.valid(plan,duration,2,c.copy(intensityLimit=1)))
    }
    @Test fun durationsCountsDuplicatesAndOverflowAreRejected() {
        assertFalse(SceneRules.valid(plan,duration+1,2))
        assertFalse(SceneRules.valid(plan.copy(steps=emptyList()),duration,2))
        assertFalse(SceneRules.valid(plan.copy(steps=plan.steps+plan.steps),duration,2))
        assertFalse(SceneRules.valid(plan.copy(steps=listOf(SceneStep(SceneEffect.TEXT_GLITCH,600),SceneStep(SceneEffect.TEXT_GLITCH,600))),1500,2))
        assertFalse(SceneRules.valid(plan.copy(steps=listOf(SceneStep(SceneEffect.TEXT_GLITCH,Long.MAX_VALUE),SceneStep(SceneEffect.PAUSE,300))),1500,2))
        assertFalse(SceneRules.valid(plan,50_000,2));assertFalse(SceneRules.valid(plan,duration,-1))
    }
    @Test fun closeUpHasShortHardLimitAndCannotRunAtMild() {
        val close=ScenePlan(SceneStyle.FRACTURE,listOf(SceneStep(SceneEffect.TEXT_DISTORT,800),SceneStep(SceneEffect.AVATAR_CLOSE_UP,200),SceneStep(SceneEffect.PAUSE,200)))
        assertTrue(SceneRules.valid(close,1500,2));assertFalse(SceneRules.valid(close,1500,1))
        assertFalse(SceneRules.valid(close.copy(steps=close.steps.map { if(it.effect==SceneEffect.AVATAR_CLOSE_UP)it.copy(durationMs=300) else it }),1600,2))
    }
    @Test fun timelineFollowsProposedOrderAndAlwaysEndsInRecovery() {
        assertEquals(SceneMoment(SceneEffect.TEXT_GLITCH,EffectPhase.GLITCH),SceneTimeline.at(plan,duration,0))
        assertEquals(SceneEffect.TEXT_GLITCH,SceneTimeline.at(plan,duration,399).effect)
        assertEquals(SceneEffect.ATMOSPHERE,SceneTimeline.at(plan,duration,400).effect)
        assertEquals(SceneMoment(SceneEffect.AVATAR_FREEZE,EffectPhase.FREEZE),SceneTimeline.at(plan,duration,1000))
        assertEquals(SceneMoment(phase=EffectPhase.RECOVER),SceneTimeline.at(plan,duration,1400))
        assertEquals(SceneMoment(),SceneTimeline.at(plan,duration,1700))
        assertEquals(SceneMoment(),SceneTimeline.at(plan,duration,-1))
        assertEquals(SceneMoment(),SceneTimeline.at(plan,99999,100))
    }
}
