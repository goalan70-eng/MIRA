package com.aislebyte.mira.horror

import com.aislebyte.core.*
import org.junit.Assert.*
import org.junit.Test

class HorrorVisualPolicyTest {
    private val original="안녕 👩🏽‍🚀 👨‍👩‍👧‍👦 🇰🇷 e\u0301 가\n같이 이야기하자"
    private val message=Message("synthetic-mira",1,Role.MIRA,original,Provider.SCRIPTED_DEMO)
    private fun state(sequence:Long=1,intensity:Int=2):ChatState {
        val data=StoredData(stage=Stage.OBSESSION,consent=Consent(horror=true),intensity=intensity,
            messages=listOf(message),nextEventSequence=sequence+1)
        return ChatState(data=data,loaded=true,effect=ActiveEffect(EventEnvelope("synthetic-$sequence",
            StoryProposal(EventType.JEALOUS_GLITCH,2100,intensity),data.revision,sequence),message.id))
    }
    @Test fun variedStylesCycleDeterministicallyAndManualChoiceWins() {
        val expected=listOf(HorrorTextStyle.FRACTURE,HorrorTextStyle.ECHO,HorrorTextStyle.SIGNAL_LOSS)
        for (n in 1L..9) {
            val s=state(n)
            assertEquals(expected[((n-1)%3).toInt()],HorrorVisualPolicy.frame(s,EffectPhase.DISTORT).style)
            assertEquals(HorrorVisualPolicy.frame(s,EffectPhase.DISTORT),HorrorVisualPolicy.frame(s,EffectPhase.DISTORT))
            for (style in expected) assertEquals(style,HorrorVisualPolicy.frame(s,EffectPhase.DISTORT,style).style)
        }
    }
    @Test fun everyDistortionPreservesTheFullOriginalUnicodeSequenceExactlyOnce() {
        val displays=HorrorTextStyle.entries.filter { it!=HorrorTextStyle.VARIED }.map { style ->
            val display=HorrorVisualPolicy.render(original,HorrorVisualPolicy.frame(state(),EffectPhase.DISTORT,style))
            assertNotEquals(original,display);assertTrue(display.contains(original))
            assertEquals(display.indexOf(original),display.lastIndexOf(original))
            assertTrue(display.length<=original.length+96)
            display
        }
        assertEquals(3,displays.toSet().size);assertEquals(original,message.text)
    }
    @Test fun temporaryAnomalyIsBoundedAndDoesNotCopyPrivateText() {
        for (style in HorrorTextStyle.entries) {
            val display=HorrorVisualPolicy.render(original,HorrorVisualPolicy.frame(state(),EffectPhase.GLITCH,style))
            assertTrue(display.length in 1..64);assertFalse(display.contains(original));assertEquals(original,message.text)
        }
    }
    @Test fun normalRecoveryFreezeAndNoEventReturnTheExactOriginal() {
        for (phase in listOf(EffectPhase.NORMAL,EffectPhase.EXPRESSION,EffectPhase.FREEZE,EffectPhase.RECOVER)) {
            val frame=HorrorVisualPolicy.frame(state(),phase,atmosphere=true)
            assertEquals(original,HorrorVisualPolicy.render(original,frame))
        }
        assertEquals(HorrorVisualFrame(),HorrorVisualPolicy.frame(state().copy(effect=null),EffectPhase.DISTORT,atmosphere=true))
        assertEquals(HorrorVisualFrame(),HorrorVisualPolicy.frame(state(),EffectPhase.RECOVER,atmosphere=true))
    }
    @Test fun stagesConsentRevisionAndTargetsFailClosed() {
        val s=state();val e=s.effect!!
        val invalid=listOf(s.copy(loaded=false),s.copy(busy=true),s.copy(data=s.data.copy(stage=Stage.ASSISTANT)),
            s.copy(data=s.data.copy(stage=Stage.COMPANION)),s.copy(data=s.data.copy(consent=Consent())),
            s.copy(data=s.data.copy(intensity=0)),s.copy(data=s.data.copy(revision=Revision(consent=1))),
            s.copy(data=s.data.copy(messages=emptyList())),s.copy(effect=e.copy(targetMessageId="missing")),
            s.copy(data=s.data.copy(messages=listOf(message.copy(role=Role.USER)))) ,
            s.copy(effect=e.copy(envelope=e.envelope.copy(sequence=3))),
            s.copy(effect=e.copy(envelope=e.envelope.copy(proposal=e.envelope.proposal.copy(durationMs=50_000)))))
        for (v in invalid) assertEquals(HorrorVisualFrame(),HorrorVisualPolicy.frame(v,EffectPhase.DISTORT,atmosphere=true))
    }
    @Test fun reducedMotionSuppressesAllNewPresentation() {
        for (phase in EffectPhase.entries) assertEquals(HorrorVisualFrame(),
            HorrorVisualPolicy.frame(state(),phase,atmosphere=true,reducedMotion=true))
    }
    @Test fun mildProposalCapsAtmosphereEvenWhenUserAllowsModerate() {
        val s=state();val e=s.effect!!
        for (v in listOf(state(intensity=1),s.copy(effect=e.copy(envelope=e.envelope.copy(proposal=e.envelope.proposal.copy(intensity=1)))))) {
            val frame=HorrorVisualPolicy.frame(v,EffectPhase.DISTORT,atmosphere=true)
            assertEquals(ScreenArtifact.NONE,frame.artifact);assertNull(frame.caption)
            assertNotEquals(original,HorrorVisualPolicy.render(original,frame))
        }
    }
    @Test fun atmosphereAndTextHaveIndependentOptIns() {
        val s=state()
        val textOnly=HorrorVisualPolicy.frame(s,EffectPhase.DISTORT)
        assertEquals(ScreenArtifact.NONE,textOnly.artifact);assertNull(textOnly.caption)
        val screenOnly=HorrorVisualPolicy.frame(s,EffectPhase.DISTORT,unicode=false,atmosphere=true)
        assertNotEquals(ScreenArtifact.NONE,screenOnly.artifact);assertNotNull(screenOnly.caption)
        assertEquals(original,HorrorVisualPolicy.render(original,screenOnly))
    }
    @Test fun screenStylesAndCaptionsAreDistinctBoundedAndLocalized() {
        val artifacts=mutableSetOf<ScreenArtifact>()
        for (style in listOf(HorrorTextStyle.FRACTURE,HorrorTextStyle.ECHO,HorrorTextStyle.SIGNAL_LOSS)) {
            val ko=HorrorVisualPolicy.frame(state(),EffectPhase.DISTORT,style,atmosphere=true)
            val en=HorrorVisualPolicy.frame(state().let { it.copy(data=it.data.copy(language=Language.EN)) },EffectPhase.DISTORT,style,atmosphere=true)
            artifacts+=ko.artifact
            assertTrue(ko.caption!!.length in 1..48);assertNotEquals(ko.caption,en.caption)
            assertFalse(ko.caption.contains(original))
        }
        assertEquals(3,artifacts.size);assertFalse(ScreenArtifact.NONE in artifacts)
    }
    @Test fun decorationsIntroduceNoInvisibleDirectionOrUnboundedCombiningRuns() {
        for (style in HorrorTextStyle.entries) for (phase in listOf(EffectPhase.GLITCH,EffectPhase.DISTORT)) {
            val decoration=HorrorVisualPolicy.render("",HorrorVisualPolicy.frame(state(),phase,style))
            assertTrue(decoration.length<=96)
            assertFalse(decoration.any { Character.getType(it)==Character.FORMAT.toInt() })
            assertTrue(decoration.count { Character.getType(it)==Character.NON_SPACING_MARK.toInt() }<=8)
        }
    }
}
