package com.aislebyte.mira.horror

import com.aislebyte.core.*

enum class HorrorTextStyle { VARIED, FRACTURE, ECHO, SIGNAL_LOSS }
enum class ScreenArtifact { NONE, FRACTURE_BANDS, AFTERIMAGE, SCANLINES }
data class HorrorVisualFrame(val style: HorrorTextStyle = HorrorTextStyle.FRACTURE,
    val textPhase: EffectPhase = EffectPhase.NORMAL, val artifact: ScreenArtifact = ScreenArtifact.NONE, val caption: String? = null)

/** Display-only metadata; no private history copies or executable model instructions. */
object HorrorVisualPolicy {
    fun frame(state: ChatState, phase: EffectPhase, style: HorrorTextStyle = HorrorTextStyle.VARIED,
        unicode: Boolean = true, atmosphere: Boolean = false, reducedMotion: Boolean = false, sceneEffect: SceneEffect? = null): HorrorVisualFrame {
        val effect = state.effect ?: return HorrorVisualFrame()
        val event = effect.envelope
        val data = state.data
        if (reducedMotion || !state.loaded || state.busy || data.stage != Stage.OBSESSION || !data.consent.horror ||
            data.intensity !in 1..2 || event.proposal.intensity !in 1..data.intensity ||
            event.proposal.durationMs !in 1500..3000 || event.revision != data.revision || event.sequence <= 0 ||
            event.sequence != data.nextEventSequence - 1 ||
            data.messages.none { it.id == effect.targetMessageId && it.role == Role.MIRA }) return HorrorVisualFrame()
        val scene = event.proposal.scene
        if (scene != null && (sceneEffect == null || !state.directorPreferences.enabled || event.director == null ||
            !SceneRules.valid(scene,event.proposal.durationMs,event.proposal.intensity,event.director) ||
            scene.steps.none { it.effect == sceneEffect } ||
            (style != HorrorTextStyle.VARIED && style.name != scene.style.name))) return HorrorVisualFrame()
        if (scene == null && phase !in listOf(EffectPhase.GLITCH, EffectPhase.DISTORT, EffectPhase.FREEZE)) return HorrorVisualFrame()
        val selected = if (scene != null) HorrorTextStyle.valueOf(scene.style.name) else if (style == HorrorTextStyle.VARIED) when ((event.sequence - 1) % 3) {
            0L -> HorrorTextStyle.FRACTURE
            1L -> HorrorTextStyle.ECHO
            else -> HorrorTextStyle.SIGNAL_LOSS
        } else style
        val showAtmosphere = atmosphere && event.proposal.intensity == 2 && (scene == null || sceneEffect == SceneEffect.ATMOSPHERE)
        val artifact = if (!showAtmosphere) ScreenArtifact.NONE else when (selected) {
            HorrorTextStyle.FRACTURE -> ScreenArtifact.FRACTURE_BANDS
            HorrorTextStyle.ECHO -> ScreenArtifact.AFTERIMAGE
            else -> ScreenArtifact.SCANLINES
        }
        val caption = if (!showAtmosphere || (scene == null && phase != EffectPhase.DISTORT)) null else if (data.language == Language.KO) when (selected) {
            HorrorTextStyle.FRACTURE -> "목소리가… 겹쳤네."
            HorrorTextStyle.ECHO -> "아직 여기 있어."
            else -> "잠깐… 조용해졌어."
        } else when (selected) {
            HorrorTextStyle.FRACTURE -> "The voices… overlapped."
            HorrorTextStyle.ECHO -> "Still here."
            else -> "It's quiet… for a moment."
        }
        val textPhase = if (!unicode) EffectPhase.NORMAL else if (scene != null) when (sceneEffect) {
            SceneEffect.TEXT_GLITCH -> EffectPhase.GLITCH
            SceneEffect.TEXT_DISTORT -> EffectPhase.DISTORT
            else -> EffectPhase.NORMAL
        } else phase
        return HorrorVisualFrame(selected, textPhase, artifact, caption)
    }

    /** Decorations are authored constants. Never split, repeat or rewrite the private original. */
    fun render(original: String, frame: HorrorVisualFrame): String = when (frame.textPhase) {
        EffectPhase.GLITCH -> when (frame.style) {
            HorrorTextStyle.ECHO -> "… MIRA … MIRA …"
            HorrorTextStyle.SIGNAL_LOSS -> "▌░▌  ⟦ ∅ ⟧  ▌░▌"
            else -> "░▒▓  M\u0337I\u0337R\u0337A\u0337  ▓▒░"
        }
        EffectPhase.DISTORT -> when (frame.style) {
            HorrorTextStyle.ECHO -> "⋯ MIRA · MIRA ⋯\n$original\n⋯ ┄ ⋯"
            HorrorTextStyle.SIGNAL_LOSS -> "░▒▓  ⟦ ∅ ⟧  ▓▒░\n$original\n▁▂▁ ▔▁"
            else -> "⟦ M\u0337I\u0337R\u0337A\u0337 ⟧\n$original\n╳ ┄ ╳"
        }
        else -> original
    }
}
