package com.aislebyte.mira.horror

import com.aislebyte.core.*
import com.aislebyte.mira.ui.ghostDraft
import com.aislebyte.mira.ui.projectedReply
import org.junit.Assert.*
import org.junit.Test

class ChatIllusionsTest {
    @Test fun everyNewCueIsOfferedOnlyWithItsChannelAndCompilesThroughTheCloudContract() {
        val all = DirectorPreferences(enabled = true, unicode = true, atmosphere = true, sound = true, reducedMotion = false)
        val ctx = SceneRules.context(all, 2, EventTrigger.CHAT)!!
        for (cue in SceneEffect.enabledEffects.filter { it.illusion != null }) {
            val off = when (cue.illusion!!) {
                IllusionChannel.SOUND -> all.copy(sound = false)
                IllusionChannel.TEXT -> all.copy(unicode = false)
                IllusionChannel.SCREEN -> all.copy(atmosphere = false)
            }
            val wire = """{"style":"ECHO","pace":"EVEN","delivery":"DEADPAN","opening":"${cue.name}__ORIGINAL","ending":"PAUSE__ORIGINAL"}"""
            val result = CloudStoryboard.compile(wire, ctx)
            assertEquals(cue.name, StoryboardStatus.ACCEPTED, result.status)
            val proposal = requireNotNull(result.proposal)
            assertEquals(cue, SceneTimeline.at(proposal.scene!!, proposal.durationMs, 0, 2).effect)
            for (denied in listOf(SceneRules.context(off,2,EventTrigger.CHAT)!!,
                SceneRules.context(all,1,EventTrigger.CHAT)!!, SceneRules.context(all,2,EventTrigger.APP_USAGE)!!)) {
                assertEquals(StoryboardStatus.DISALLOWED, CloudStoryboard.compile(wire,denied).status)
            }
        }
    }

    @Test fun disabledAcrosticIsNeverOfferedOrPlayedEvenFromAnOlderPlan() {
        val cue = SceneEffect.ACROSTIC_REPLY
        val prefs = DirectorPreferences(enabled = true, unicode = true, reducedMotion = false)
        val context = requireNotNull(SceneRules.context(prefs, 2, EventTrigger.CHAT))
        assertFalse(cue in SceneEffect.enabledEffects)
        assertFalse(cue in context.effects)
        val oldContext = context.copy(effects = context.effects + cue)
        val wire = """{"style":"ECHO","pace":"EVEN","delivery":"DEADPAN","opening":"ACROSTIC_REPLY__ORIGINAL","ending":"PAUSE__ORIGINAL"}"""
        assertEquals(StoryboardStatus.DISALLOWED, CloudStoryboard.compile(wire, oldContext).status)
        val plan = ScenePlan(SceneStyle.ECHO, listOf(SceneStep(cue, 900, SceneFace.ORIGINAL),
            SceneStep(SceneEffect.PAUSE, 500, SceneFace.ORIGINAL)), SceneDelivery.DEADPAN)
        assertFalse(SceneRules.valid(plan, SceneRules.playbackDuration(plan), 2))
        assertEquals(SceneMoment(), SceneTimeline.at(plan, SceneRules.playbackDuration(plan), 100, 2))
    }

    @Test fun initialsAndLocalStyleHintsNeverReplaceTheSavedReply() {
        fun initials(ko: Boolean, q: String) = com.aislebyte.mira.ui.acrosticNote(ko, q)
            .lines().joinToString("") { it.first().toString() }
        assertEquals("숨참아봐누가계속쉬지", initials(true, "일정"))
        assertEquals("마지막줄내목소리로읽지마", initials(true, "맞춤법 질문"))
        assertEquals("IHEARDTWO", initials(false, ""))
        assertEquals("ㅋㅋ", com.aislebyte.mira.ui.punctuationEcho(listOf("오ㅋㅋ", "응ㅋㅋ")))
        assertNull(com.aislebyte.mira.ui.punctuationEcho(listOf("비밀 문장", "비밀 문장")))
        val original = "일정은 금요일이에요."
        assertEquals(original, projectedReply(original, SceneEffect.ACROSTIC_REPLY, .4f, true))
        assertEquals(original, projectedReply(original, null, 1f, true))
    }

    @Test fun projectedTextRecoversAndDraftHasASimulatedSendPhase() {
        val original = "MIRA hello 🌙"
        assertEquals(original, ghostDraft(original,"Stay here",0f))
        assertEquals("Stay here▏", ghostDraft(original,"Stay here",.79f))
        assertEquals("", ghostDraft(original,"Stay here",.9f))
        assertNotEquals(original, projectedReply(original,SceneEffect.RETRACTED_REPLY,.3f,true))
        assertEquals(original, projectedReply(original,SceneEffect.RETRACTED_REPLY,.9f,true))
        assertNotEquals(original, projectedReply(original,SceneEffect.TEXT_DECAY,.8f,false))
        assertEquals(original, projectedReply(original,null,1f,false))
    }
}
