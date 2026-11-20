package com.aislebyte.mira.ui

import com.aislebyte.core.EffectPhase
import com.aislebyte.core.Emotion
import com.aislebyte.core.InteractionPhase
import com.aislebyte.mira.appearance.AppearanceSettings
import com.aislebyte.mira.appearance.AppearanceStyle
import org.junit.Assert.*
import org.junit.Test

class AvatarMotionPolicyTest {
    @Test fun planningAndReactionLookDifferentFromTypingAndHappyReply() {
        assertEquals(Emotion.LISTENING, presentation(draft = true).emotion)
        assertEquals(Emotion.THINKING, presentation(InteractionPhase.REPLYING, draft = true).emotion)
        assertEquals(Emotion.THINKING, presentation(InteractionPhase.PLANNING, draft = true).emotion)
        assertEquals(Emotion.THINKING, presentation(InteractionPhase.REACTING).emotion)
        assertEquals(Emotion.WARM, presentation().emotion)
    }

    @Test fun fictionalSequenceFreezesOnlyAtFreezeThenRecovers() {
        for (phase in listOf(EffectPhase.EXPRESSION, EffectPhase.GLITCH, EffectPhase.DISTORT)) {
            val avatar = presentation(effect = phase)
            assertEquals(Emotion.JEALOUS, avatar.emotion)
            assertTrue(avatar.horrorActive)
            assertFalse(avatar.frozen)
        }
        assertTrue(presentation(effect = EffectPhase.FREEZE).frozen)
        val recovery = presentation(effect = EffectPhase.RECOVER)
        assertFalse(recovery.frozen)
        assertFalse(recovery.horrorActive)
        assertFalse(presentation().horrorActive)
        assertEquals(Emotion.CALM, recovery.emotion)
        assertEquals(AvatarState.RECOVERING, recovery.state)
    }

    @Test fun eitherUserPreferenceOrSystemOffKeepsEveryEffectReadableAndMovingOff() {
        for ((user, system) in listOf(true to true, false to false, true to false)) {
            assertTrue(AvatarMotionPolicy.reduceMotion(user, system))
            for (phase in EffectPhase.entries) {
                val avatar = AvatarMotionPolicy.present(InteractionPhase.IDLE, Emotion.WARM, false, phase, true)
                assertFalse(avatar.animate)
                assertFalse(avatar.frozen)
                assertEquals(EffectPhase.NORMAL, AvatarMotionPolicy.textPhase(phase, true))
            }
        }
        assertFalse(AvatarMotionPolicy.reduceMotion(false, true))
        assertEquals(EffectPhase.DISTORT, AvatarMotionPolicy.textPhase(EffectPhase.DISTORT, false))
    }

    @Test fun styleChoicesAndNormalizationPreserveMotionPreference() {
        assertFalse(AppearanceSettings().reduceMotion)
        val preferred = AppearanceSettings(fontSizePercent = 125, reduceMotion = true)
        for (style in AppearanceStyle.entries) {
            val applied = style.applyTo(preferred).normalized()
            assertTrue(applied.reduceMotion)
            assertEquals(125, applied.fontSizePercent)
        }
    }

    private fun presentation(
        interaction: InteractionPhase = InteractionPhase.IDLE,
        draft: Boolean = false,
        effect: EffectPhase = EffectPhase.NORMAL,
    ) = AvatarMotionPolicy.present(interaction, Emotion.WARM, draft, effect, false)
}
