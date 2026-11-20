package com.aislebyte.mira.horror

import com.aislebyte.core.*
import org.junit.Assert.*
import org.junit.Test

class DirectedSceneVisualTest {
    private val original="원문 👩‍🚀 e\u0301"
    private val scene=ScenePlan(SceneStyle.ECHO,listOf(SceneStep(SceneEffect.TEXT_DISTORT,700),SceneStep(SceneEffect.ATMOSPHERE,500),SceneStep(SceneEffect.AVATAR_FREEZE,300)))
    private fun state():ChatState {
        val p=DirectorPreferences(true,true,true,false,false)
        val d=StoredData(messages=listOf(Message("target",1,Role.MIRA,original)),stage=Stage.OBSESSION,consent=Consent(horror=true),intensity=2,nextEventSequence=2)
        return ChatState(data=d,loaded=true,directorPreferences=p,effect=ActiveEffect(EventEnvelope("scene",StoryProposal(EventType.DIRECTED_SCENE,1800,2,scene),d.revision,1,director=SceneRules.context(p,2,EventTrigger.CHAT)),"target"))
    }
    @Test fun planStyleWinsOverLocalCycleAndOnlyThePlannedEffectAppears() {
        val f=HorrorVisualPolicy.frame(state(),EffectPhase.DISTORT,atmosphere=true,sceneEffect=SceneEffect.TEXT_DISTORT)
        assertEquals(HorrorTextStyle.ECHO,f.style);assertEquals(ScreenArtifact.NONE,f.artifact)
        assertTrue(HorrorVisualPolicy.render(original,f).startsWith("⋯ MIRA"))
        assertTrue(HorrorVisualPolicy.render(original,f).contains(original))
    }
    @Test fun atmosphereStepDoesNotCorruptTextAndFreezeHasNoIncidentalArtifacts() {
        val f=HorrorVisualPolicy.frame(state(),EffectPhase.EXPRESSION,atmosphere=true,sceneEffect=SceneEffect.ATMOSPHERE)
        assertEquals(ScreenArtifact.AFTERIMAGE,f.artifact);assertNotNull(f.caption)
        assertEquals(original,HorrorVisualPolicy.render(original,f))
        val frozen=HorrorVisualPolicy.frame(state(),EffectPhase.FREEZE,atmosphere=true,sceneEffect=SceneEffect.AVATAR_FREEZE)
        assertEquals(ScreenArtifact.NONE,frozen.artifact);assertEquals(original,HorrorVisualPolicy.render(original,frozen))
    }
    @Test fun noCursorRecoveryReducedMotionOrConflictingManualStyleFailClosed() {
        for (f in listOf(HorrorVisualPolicy.frame(state(),EffectPhase.DISTORT),
            HorrorVisualPolicy.frame(state(),EffectPhase.RECOVER,atmosphere=true),
            HorrorVisualPolicy.frame(state(),EffectPhase.DISTORT,reducedMotion=true,sceneEffect=SceneEffect.TEXT_DISTORT),
            HorrorVisualPolicy.frame(state(),EffectPhase.DISTORT,HorrorTextStyle.FRACTURE,sceneEffect=SceneEffect.TEXT_DISTORT))) assertEquals(HorrorVisualFrame(),f)
    }
}
