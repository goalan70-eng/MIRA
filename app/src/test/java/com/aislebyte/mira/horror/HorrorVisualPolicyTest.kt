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
    @Test fun routeLegsStopWhenConsentMotionOrTheTargetChanges() {
        val prefs = DirectorPreferences(enabled = true, atmosphere = true, closeUp = true, reducedMotion = false)
        val ctx = SceneRules.context(prefs, 2, EventTrigger.CHAT)!!
        val wire = """{"style":"ECHO","delivery":"BRIGHT","program":"PLAY:TEXT_GLITCH:SMILE:500;PLAY:PAUSE:ORIGINAL:500","route":"DOT__RIGHT__ALWAYS__DIM__TITLE__AVATAR__REPLY"}"""
        val proposal = requireNotNull(CloudStoryboard.compile(wire, ctx).proposal)
        val base = state()
        val active = base.copy(directorPreferences = prefs, effect = ActiveEffect(
            base.effect!!.envelope.copy(proposal = proposal, director = ctx), message.id))
        fun leg(s: ChatState = active, time: Long = 400, atmosphere: Boolean = true,
            unicode: Boolean = true, reduce: Boolean = false): RouteLeg? {
            val moment = active.effect!!.timeline!!.at(time)
            return HorrorVisualPolicy.frame(s, moment.phase, unicode = unicode, atmosphere = atmosphere,
                reducedMotion = reduce, sceneEffect = moment.effect, faceOnly = moment.faceOnly).routeLeg
        }
        // The first beat settles the face before its end. The mark still meets the next leg.
        assertEquals(LayerTarget.AVATAR, leg()!!.to)
        assertEquals(leg()!!.to, leg(time = 500)!!.from)
        assertNull(leg(time = 1050))
        assertNull(leg(reduce = true))
        assertNull(leg(unicode = false))
        assertNull(leg(atmosphere = false))
        assertNull(leg(active.copy(directorPreferences = prefs.copy(closeUp = false))))
        assertNull(leg(active.copy(data = active.data.copy(consent = Consent(horror = false)))))
        assertNull(leg(active.copy(data = active.data.copy(messages = emptyList()))))
    }

    @Test fun directorRoutesNewInterfaceCuesOnlyForTheApprovedBeat() {
        val prefs = DirectorPreferences(enabled = true, atmosphere = true, reducedMotion = false)
        val dc = SceneRules.context(prefs, 2, EventTrigger.CHAT)!!
        val wire = """{"style":"FRACTURE","pace":"EVEN","delivery":"DEADPAN","opening":"TITLE_ROLL__ORIGINAL","middle":"DIVIDER_SLIP__ORIGINAL","ending":"COMPOSER_ECHO__ORIGINAL"}"""
        val proposal = CloudStoryboard.compile(wire, dc).proposal!!
        val scene = proposal.scene!!
        val base = state()
        val active = base.copy(directorPreferences = prefs, effect = ActiveEffect(
            base.effect!!.envelope.copy(proposal = proposal, director = dc), message.id))
        fun frame(ms: Long, atmosphere: Boolean = true, reduced: Boolean = false): HorrorVisualFrame {
            val moment = SceneTimeline.at(scene, proposal.durationMs, ms, 2)
            return HorrorVisualPolicy.frame(active, moment.phase, atmosphere = atmosphere, reducedMotion = reduced,
                sceneEffect = moment.effect, faceOnly = moment.faceOnly)
        }
        for ((index, cue) in listOf(SceneEffect.TITLE_ROLL, SceneEffect.DIVIDER_SLIP, SceneEffect.COMPOSER_ECHO).withIndex()) {
            val ms = 500L * index
            assertEquals(cue, frame(ms).intrusion)
            assertEquals(original, HorrorVisualPolicy.render(original, frame(ms)))
            assertNull(frame(ms, atmosphere = false).intrusion)
            assertNull(frame(ms, reduced = true).intrusion)
        }
        assertNull(frame(proposal.durationMs).intrusion)
    }

    @Test fun reviewedGlitchesProjectOntoTheTargetAndRestoreOrdinaryText() {
        val prefs = DirectorPreferences(true,true,true,true,false)
        val dc = SceneRules.context(prefs, 2, EventTrigger.CHAT)!!
        val draft = CloudStoryboard.compile("""{"style":"ECHO","pace":"EVEN","delivery":"DEADPAN","opening":"PAUSE__ORIGINAL","ending":"TEXT_GLITCH__SMILE"}""",dc).proposal!!
        val choices = GlitchReview.options(draft,dc)
        fun frame(choice: String, time: Long): HorrorVisualFrame {
            val p = choices.getValue(choice)!!
            val base = state()
            val active = base.copy(directorPreferences=prefs, effect=ActiveEffect(base.effect!!.envelope.copy(proposal=p,director=dc),message.id))
            val moment = SceneTimeline.at(p.scene!!,p.durationMs,time,p.intensity)
            return HorrorVisualPolicy.frame(active,moment.phase,atmosphere=true,sceneEffect=moment.effect,faceOnly=moment.faceOnly)
        }
        assertEquals(SceneEffect.STRAY_TYPING,frame("BORROWED_DOT_FIRST",0).intrusion)
        assertEquals("·",frame("BORROWED_DOT_FIRST",500).replyMark)
        assertEquals(SceneEffect.PORTRAIT_LAG,frame("LATE_PORTRAIT_FIRST",0).intrusion)
        assertEquals(SceneFace.STARE,frame("LATE_PORTRAIT_FIRST",500).face)
        val split = frame("UNFINISHED_WORD_FIRST",0)
        assertEquals("괜찮ᄋ ᅡ.",HorrorVisualPolicy.render("괜찮아.",split))
        assertEquals("All good.▏",HorrorVisualPolicy.render("All good.",split))
        assertEquals("괜찮아.",HorrorVisualPolicy.render("괜찮아.",frame("UNFINISHED_WORD_FIRST",500)))
        for (option in choices.keys - setOf("KEEP","SKIP")) assertEquals(HorrorVisualFrame(),frame(option,1500))
    }

    @Test fun eachNewCueChangesOnlyItsOwnBeatAndLeavesTheOriginalReplyIntact() {
        val prefs = DirectorPreferences(true, true, true, true, false)
        val dc = SceneRules.context(prefs, 2, EventTrigger.CHAT)!!
        for (cue in dc.effects.filter { it.chatAnomaly }) {
            val wire = """{"style":"FRACTURE","pace":"EVEN","delivery":"DEADPAN","opening":"${cue.name}__ORIGINAL","ending":"PAUSE__ORIGINAL"}"""
            val proposal = CloudStoryboard.compile(wire, dc).proposal!!
            val base = state()
            val active = base.copy(directorPreferences = prefs, effect = ActiveEffect(
                base.effect!!.envelope.copy(proposal = proposal, director = dc), message.id))
            fun frame(time: Long, reduced: Boolean = false): HorrorVisualFrame {
                val moment = SceneTimeline.at(proposal.scene!!, proposal.durationMs, time, proposal.intensity)
                return HorrorVisualPolicy.frame(active, moment.phase, atmosphere = true, reducedMotion = reduced,
                    sceneEffect = moment.effect, faceOnly = moment.faceOnly)
            }
            assertEquals(cue, frame(0).intrusion)
            assertEquals(cue == SceneEffect.EDGE_SHADOW, frame(0).artifact == ScreenArtifact.EDGE_SHADOW)
            assertEquals(original, HorrorVisualPolicy.render(message.text, frame(0)))
            assertNull(frame(proposal.scene!!.steps.first().durationMs).intrusion)
            assertEquals(HorrorVisualFrame(), frame(0, true))
            assertEquals(HorrorVisualFrame(), frame(proposal.durationMs))
            assertEquals(listOf(message), active.data.messages)
        }
    }

    @Test fun compiledPlanTransfersOneGlyphOnTheTimelineAndDimsOnlyOnArrival() {
        val base = state()
        val prefs = DirectorPreferences(enabled = true, atmosphere = true, reducedMotion = false)
        val context = SceneRules.context(prefs, 2, EventTrigger.CHAT)!!
        val wire = """{"style":"FRACTURE","pace":"EVEN","delivery":"DEADPAN","opening":"PAUSE__ORIGINAL","middle":"TEXT_GLITCH__SMILE","ending":"AVATAR_FREEZE__STARE","glyph":"DOT","origin":"OPENING__REPLY","arrival":"ENDING__BUBBLE","arrivalAction":"DIM"}"""
        val proposal = CloudStoryboard.compile(wire, context).proposal!!
        val plan = proposal.scene!!
        val active = base.copy(directorPreferences = prefs, effect = ActiveEffect(
            base.effect!!.envelope.copy(proposal = proposal, director = context), message.id))
        fun frame(time: Long, s: ChatState = active, unicode: Boolean = true): HorrorVisualFrame {
            val moment = SceneTimeline.at(plan, proposal.durationMs, time, proposal.intensity)
            return HorrorVisualPolicy.frame(s, moment.phase, unicode = unicode, atmosphere = true,
                sceneEffect = moment.effect, faceOnly = moment.faceOnly)
        }
        for (time in listOf(0L, 520L, 999L)) {
            assertEquals("·", frame(time).replyMark)
            assertNull(frame(time).secondBubble)
            assertEquals(0f, HorrorVisualPolicy.signalLossOpacity(proposal, time))
        }
        // Another plan sends the same mark to the avatar with no blackout.
        val alternate = CloudStoryboard.compile(wire.replace("ENDING__BUBBLE", "ENDING__AVATAR")
            .replace("DIM", "NONE"), context).proposal!!
        val alternateState = active.copy(effect = ActiveEffect(active.effect!!.envelope.copy(proposal = alternate), message.id))
        val avatar = frame(1080, alternateState)
        assertEquals("·", avatar.avatarMark)
        assertNull(avatar.replyMark)
        assertNull(avatar.secondBubble)
        assertEquals(ScreenArtifact.NONE, avatar.artifact)
        assertEquals(0f, HorrorVisualPolicy.signalLossOpacity(alternate, 1080))
        val arrival = frame(1080)
        assertNull(arrival.replyMark)
        assertEquals("·", arrival.secondBubble)
        assertEquals(ScreenArtifact.SCANLINES, arrival.artifact)
        assertEquals(.96f, HorrorVisualPolicy.signalLossOpacity(proposal, 1080))
        assertEquals(original, HorrorVisualPolicy.render(original, arrival))
        assertEquals(HorrorVisualFrame(), frame(proposal.durationMs))
        assertEquals(HorrorVisualFrame(), frame(1080, unicode = false))
        assertEquals(HorrorVisualFrame(), frame(1080, active.copy(effect = null)))
    }

    @Test fun signalLossHasOneBoundedDipAndNeverBrightensTheScreen() {
        val proposal = state().effect!!.envelope.proposal
        fun intervals(p: StoryProposal) = (0L..p.durationMs).filter { HorrorVisualPolicy.signalLossOpacity(p, it) > 0f }
        val dark = intervals(proposal)
        assertTrue(dark.isNotEmpty())
        assertEquals((dark.first()..dark.last()).toList(), dark)
        assertTrue(dark.size <= 320)
        val values = dark.map { HorrorVisualPolicy.signalLossOpacity(proposal, it) }
        assertTrue(values.all { it in 0f..0.96f })
        assertEquals(.96f, values.max())
        assertTrue(intervals(proposal.copy(intensity = 1)).isEmpty())
        val scene = ScenePlan(SceneStyle.SIGNAL_LOSS, listOf(
            SceneStep(SceneEffect.PAUSE, 500, SceneFace.ORIGINAL, backdrop = true),
            SceneStep(SceneEffect.AVATAR_FREEZE, 600, SceneFace.STARE, backdrop = false)
        ), SceneDelivery.DEADPAN)
        val directed = proposal.copy(scene = scene, durationMs = SceneRules.playbackDuration(scene))
        assertTrue(intervals(directed).last() < 320)
        assertTrue(intervals(directed.copy(scene = scene.copy(style = SceneStyle.ECHO))).isEmpty())
        assertTrue(intervals(directed.copy(scene = scene.copy(steps = scene.steps.map { it.copy(backdrop = false) }))).isEmpty())
        val short = scene.copy(steps = listOf(SceneStep(SceneEffect.ATMOSPHERE, 100, SceneFace.ORIGINAL)))
        assertTrue(intervals(directed.copy(scene = short)).isEmpty())
    }

    @Test fun visualEffectNeverQuotesTheOriginalReply() {
        val base = state()
        for ((language, greeting) in listOf(Language.KO to "왔구나.", Language.EN to "There you are.")) {
            val reply = message.copy(text = "$greeting private-marker")
            val active = base.copy(data = base.data.copy(language = language, messages = listOf(reply)),
                effect = base.effect!!.copy(vocalDelivery = SceneDelivery.DEADPAN))
            fun frame(phase: EffectPhase, s: ChatState = active) = HorrorVisualPolicy.frame(s, phase)
            assertNull(frame(EffectPhase.GLITCH).secondBubble)
            val echo = frame(EffectPhase.DISTORT)
            assertNull(echo.secondBubble)
            assertEquals("$greeting private-marker", active.data.messages.single().text)
            assertNull(frame(EffectPhase.RECOVER).secondBubble)
            assertNull(frame(EffectPhase.DISTORT, active.copy(effect = null)).secondBubble)
            assertNull(HorrorVisualPolicy.frame(active, EffectPhase.DISTORT, reducedMotion = true).secondBubble)
            assertNull(HorrorVisualPolicy.frame(active, EffectPhase.DISTORT, unicode = false).secondBubble)
            assertNull(frame(EffectPhase.DISTORT, active.copy(data = active.data.copy(messages = listOf(message)))).secondBubble)
            assertNull(frame(EffectPhase.DISTORT, active.copy(data = active.data.copy(consent = Consent()))).secondBubble)
        }
    }

    @Test fun directedFaceTextAndBackdropShareOneClockAndRecoverTogether() {
        val base = state()
        val prefs = DirectorPreferences(enabled = true, atmosphere = true, reducedMotion = false)
        val scene = ScenePlan(SceneStyle.ECHO, listOf(
            SceneStep(SceneEffect.TEXT_DISTORT, 600, SceneFace.SMILE, backdrop = true),
            SceneStep(SceneEffect.AVATAR_FREEZE, 600, SceneFace.STARE)
        ), SceneDelivery.DEADPAN, "XOOOXOOXOOOOXOOOOXOOXOOOX")
        val event = base.effect!!.envelope.copy(proposal = StoryProposal(EventType.DIRECTED_SCENE, 1500, 2, scene),
            director = SceneRules.context(prefs, 2, EventTrigger.CHAT))
        val active = base.copy(directorPreferences = prefs, effect = ActiveEffect(event, message.id))
        fun frameAt(time: Long, reduced: Boolean = false): HorrorVisualFrame {
            val moment = SceneTimeline.at(scene, 1500, time)
            return HorrorVisualPolicy.frame(active, moment.phase, atmosphere = true, reducedMotion = reduced, sceneEffect = moment.effect)
        }
        val first = frameAt(599)
        assertEquals(scene.motif, first.motif)
        assertEquals(SceneFace.SMILE, first.face)
        assertEquals(ScreenArtifact.AFTERIMAGE, first.artifact)
        assertEquals(original, HorrorVisualPolicy.render(original, first))
        assertEquals("", first.secondBubble)

        val next = frameAt(600)
        assertNull(next.motif)
        assertEquals(SceneFace.STARE, next.face)
        assertEquals(ScreenArtifact.NONE, next.artifact)
        val frozen = com.aislebyte.mira.ui.AvatarMotionPolicy.present(InteractionPhase.IDLE, Emotion.CALM, false, EffectPhase.FREEZE, false, next.face)
        assertTrue(frozen.frozen && frozen.horrorActive)
        assertEquals(original, HorrorVisualPolicy.render(original, next))
        assertEquals(HorrorVisualFrame(), frameAt(599, reduced = true))
        assertEquals(HorrorVisualFrame(), frameAt(1200))
        assertEquals(HorrorVisualFrame(), frameAt(1500))
        assertEquals(original, active.data.messages.single().text)
    }
    @Test fun moderateSceneSeparatesTheSmileAndFinalStareFromTheVisibleGlitch() {
        val prefs = DirectorPreferences(enabled = true, closeUp = true, reducedMotion = false)
        val limits = SceneRules.context(prefs, 2, EventTrigger.CHAT)!!
        val scene = ScenePlan(SceneStyle.SIGNAL_LOSS, listOf(
            SceneStep(SceneEffect.TEXT_DISTORT, 300, SceneFace.ORIGINAL),
            SceneStep(SceneEffect.TEXT_GLITCH, 450, SceneFace.SMILE),
            SceneStep(SceneEffect.AVATAR_CLOSE_UP, 200, SceneFace.STARE)
        ), SceneDelivery.HESITANT)
        val base = state()
        val event = base.effect!!.envelope.copy(proposal = StoryProposal(EventType.DIRECTED_SCENE, 1500, 2, scene), director = limits)
        val active = base.copy(directorPreferences = prefs, effect = ActiveEffect(event, message.id))
        fun frame(time: Long, state: ChatState = active, reduced: Boolean = false): HorrorVisualFrame {
            val moment = SceneTimeline.at(scene, 1500, time, 2)
            return HorrorVisualPolicy.frame(state, moment.phase, reducedMotion = reduced, sceneEffect = moment.effect, faceOnly = moment.faceOnly)
        }
        assertEquals(EffectPhase.GLITCH, frame(589).textPhase)
        assertEquals(HorrorVisualFrame(face = SceneFace.SMILE), frame(590))
        assertEquals(original, HorrorVisualPolicy.render(original, frame(749)))
        assertEquals(EffectPhase.DISTORT, SceneTimeline.at(scene, 1500, 949, 2).phase)
        assertEquals(HorrorVisualFrame(face = SceneFace.STARE), frame(950))
        assertEquals(HorrorVisualFrame(face = SceneFace.STARE), frame(1189))
        assertEquals(HorrorVisualFrame(), frame(1190))
        assertEquals(HorrorVisualFrame(), frame(1500))
        assertEquals(HorrorVisualFrame(), frame(950, reduced = true))
        assertEquals(HorrorVisualFrame(), frame(950, active.copy(data = active.data.copy(stage = Stage.COMPANION))))
        assertEquals(HorrorVisualFrame(), frame(950, active.copy(data = active.data.copy(consent = Consent()))))
        assertFalse(SceneTimeline.at(scene, 1500, 590, 1).faceOnly)
        assertEquals(original, active.data.messages.single().text)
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
            assertEquals(ScreenArtifact.NONE,frame.artifact)
            assertNotEquals(original,HorrorVisualPolicy.render(original,frame))
        }
    }
    @Test fun atmosphereAndTextHaveIndependentOptIns() {
        val s=state()
        val textOnly=HorrorVisualPolicy.frame(s,EffectPhase.DISTORT)
        assertEquals(ScreenArtifact.NONE,textOnly.artifact)
        val screenOnly=HorrorVisualPolicy.frame(s,EffectPhase.DISTORT,unicode=false,atmosphere=true)
        assertNotEquals(ScreenArtifact.NONE,screenOnly.artifact)
        assertEquals(original,HorrorVisualPolicy.render(original,screenOnly))
    }
    @Test fun distinctScreenStylesRemainWordlessInBothLanguages() {
        val artifacts=mutableSetOf<ScreenArtifact>()
        for (style in listOf(HorrorTextStyle.FRACTURE,HorrorTextStyle.ECHO,HorrorTextStyle.SIGNAL_LOSS)) {
            val ko=HorrorVisualPolicy.frame(state(),EffectPhase.DISTORT,style,atmosphere=true)
            val en=HorrorVisualPolicy.frame(state().let { it.copy(data=it.data.copy(language=Language.EN)) },EffectPhase.DISTORT,style,atmosphere=true)
            artifacts+=ko.artifact

            assertEquals(ko.artifact, en.artifact)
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
