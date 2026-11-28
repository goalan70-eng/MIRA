package com.aislebyte.mira.horror

import com.aislebyte.core.*

enum class HorrorTextStyle { VARIED, FRACTURE, ECHO, SIGNAL_LOSS }
enum class ScreenArtifact { NONE, FRACTURE_BANDS, AFTERIMAGE, SCANLINES, EDGE_SHADOW }
data class HorrorVisualFrame(val style: HorrorTextStyle = HorrorTextStyle.FRACTURE,
    val textPhase: EffectPhase = EffectPhase.NORMAL, val artifact: ScreenArtifact = ScreenArtifact.NONE,
    val face: SceneFace? = null, val motif: String? = null, val secondBubble: String? = null, val replyMark: String? = null, val avatarMark: String? = null,
    val intrusion: SceneEffect? = null, val moves: List<SurfaceMove> = emptyList(), val layers: List<LayerCue> = emptyList(), val routeLeg: RouteLeg? = null)

/** Display-only metadata; no private history copies or executable model instructions. */
object HorrorVisualPolicy {
    fun frame(state: ChatState, phase: EffectPhase, style: HorrorTextStyle = HorrorTextStyle.VARIED,
        unicode: Boolean = true, atmosphere: Boolean = false, reducedMotion: Boolean = false, sceneEffect: SceneEffect? = null,
        faceOnly: Boolean = false): HorrorVisualFrame {
        val effect = state.effect ?: return HorrorVisualFrame()
        val event = effect.envelope
        val data = state.data
        if (reducedMotion || !state.loaded || state.busy || data.stage != Stage.OBSESSION || !data.consent.horror ||
            data.intensity !in 1..2 || event.proposal.intensity !in 1..data.intensity ||
            event.proposal.durationMs !in 1500..3000 || event.revision != data.revision || event.sequence <= 0 ||
            event.sequence != data.nextEventSequence - 1) return HorrorVisualFrame()
        if (effect.targetMessageId == null) {
            if (event.trigger != EventTrigger.APP_USAGE) return HorrorVisualFrame()
        } else if (data.messages.none { it.id == effect.targetMessageId && it.role == Role.MIRA }) return HorrorVisualFrame()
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
        val beat = scene?.steps?.firstOrNull { it.effect == sceneEffect }
        val moves = if (atmosphere && state.directorPreferences.atmosphere && event.trigger == EventTrigger.CHAT)
            beat?.moves.orEmpty().filter { it.surface != SceneSurface.AVATAR || state.directorPreferences.closeUp } else emptyList()
        val layers = if (!faceOnly && atmosphere && state.directorPreferences.atmosphere && event.trigger == EventTrigger.CHAT)
            beat?.layers.orEmpty().filter { layer ->
                (layer.op != LayerOp.CURSOR || unicode && state.directorPreferences.unicode) &&
                    (LayerTarget.AVATAR !in listOf(layer.from, layer.to) || state.directorPreferences.closeUp)
            } else emptyList()
        val routeLeg = scene?.route?.takeIf { beat != null && event.trigger == EventTrigger.CHAT &&
            atmosphere && unicode && state.directorPreferences.atmosphere && state.directorPreferences.unicode &&
            (LayerTarget.AVATAR !in it.stops || state.directorPreferences.closeUp) }?.leg(scene.steps.indexOf(beat))
        val intrusion = beat?.effect?.takeIf { !faceOnly && event.trigger == EventTrigger.CHAT && when (it) {
            SceneEffect.REPLY_VOID, SceneEffect.STRAY_TYPING, SceneEffect.DOT_ARRIVAL, SceneEffect.IME_UNSETTLED -> unicode && state.directorPreferences.unicode
            SceneEffect.PORTRAIT_ABSENCE, SceneEffect.PORTRAIT_LAG -> state.directorPreferences.closeUp
            SceneEffect.EDGE_SHADOW, SceneEffect.HEADER_SHIFT, SceneEffect.TITLE_ROLL,
            SceneEffect.DIVIDER_SLIP, SceneEffect.COMPOSER_ECHO -> atmosphere && state.directorPreferences.atmosphere
            else -> when (it.illusion) {
                IllusionChannel.TEXT -> unicode && state.directorPreferences.unicode
                IllusionChannel.SCREEN -> atmosphere && state.directorPreferences.atmosphere
                IllusionChannel.SOUND -> state.directorPreferences.sound
                null -> false
            }
        } }
        if (intrusion == SceneEffect.DOT_ARRIVAL) {
            return HorrorVisualFrame(style = selected, face = beat.face, replyMark = "·", intrusion = intrusion, moves = moves, layers = layers, routeLeg = routeLeg)
        }
        val path = scene?.glyphPath
        if (path != null && beat != null) {
            if (!unicode || !state.directorPreferences.unicode || event.trigger != EventTrigger.CHAT ||
                (path.dim && (!atmosphere || !state.directorPreferences.atmosphere))) return HorrorVisualFrame()
            val index = scene.steps.indexOf(beat)
            val anchor = path.anchorAt(index)
            if (anchor != null) {
                val decorated = atmosphere && state.directorPreferences.atmosphere && (beat.backdrop || beat.effect == SceneEffect.ATMOSPHERE)
                val artifact = when {
                    decorated && path.dim && index == path.arrival.beat -> ScreenArtifact.SCANLINES
                    intrusion == SceneEffect.EDGE_SHADOW -> ScreenArtifact.EDGE_SHADOW
                    !decorated -> ScreenArtifact.NONE
                    selected == HorrorTextStyle.ECHO -> ScreenArtifact.AFTERIMAGE
                    selected == HorrorTextStyle.FRACTURE -> ScreenArtifact.FRACTURE_BANDS
                    else -> ScreenArtifact.SCANLINES
                }
                return HorrorVisualFrame(style = selected, face = beat.face, artifact = artifact, intrusion = intrusion,
                    moves = moves, layers = layers, routeLeg = routeLeg, motif = scene.motif?.takeIf { decorated },
                    avatarMark = path.glyph.text.takeIf { anchor == GlyphAnchor.AVATAR },
                    replyMark = path.glyph.text.takeIf { anchor == GlyphAnchor.REPLY },
                    secondBubble = path.glyph.text.takeIf { anchor == GlyphAnchor.BUBBLE })
            }
        }
        if (faceOnly) {
            val face = beat?.face
            return if (event.proposal.intensity == 2 && phase == EffectPhase.EXPRESSION &&
                (face == SceneFace.STARE || face == SceneFace.SMILE)) HorrorVisualFrame(face = face, moves = moves, layers = layers, routeLeg = routeLeg) else HorrorVisualFrame(moves = moves, layers = layers, routeLeg = routeLeg)
        }
        val showAtmosphere = atmosphere && event.proposal.intensity == 2 &&
            (scene == null || sceneEffect == SceneEffect.ATMOSPHERE || beat?.backdrop == true)
        val artifact = if (intrusion == SceneEffect.EDGE_SHADOW) ScreenArtifact.EDGE_SHADOW else if (!showAtmosphere) ScreenArtifact.NONE else when (selected) {
            HorrorTextStyle.FRACTURE -> ScreenArtifact.FRACTURE_BANDS
            HorrorTextStyle.ECHO -> ScreenArtifact.AFTERIMAGE
            else -> ScreenArtifact.SCANLINES
        }
        val directedChat = scene != null && event.trigger == EventTrigger.CHAT
        val textPhase = if (!unicode) EffectPhase.NORMAL else if (scene != null) when (sceneEffect) {
            SceneEffect.TEXT_GLITCH -> EffectPhase.GLITCH
            SceneEffect.TEXT_DISTORT -> EffectPhase.DISTORT
            else -> EffectPhase.NORMAL
        } else phase
        if (directedChat && selected == HorrorTextStyle.ECHO && event.proposal.intensity == 2 &&
            textPhase in setOf(EffectPhase.GLITCH, EffectPhase.DISTORT)) {
            return HorrorVisualFrame(style = selected, face = beat?.face, artifact = artifact,
                moves = moves, layers = layers, routeLeg = routeLeg, motif = scene.motif?.takeIf { showAtmosphere },
                secondBubble = if (textPhase == EffectPhase.GLITCH) "···" else "")
        }
        return HorrorVisualFrame(selected, textPhase, artifact, beat?.face, scene?.motif?.takeIf { showAtmosphere }, intrusion = intrusion, moves = moves, layers = layers, routeLeg = routeLeg)
    }

    /** One loss of signal per event, evaluated on the same clock as the validated scene. */
    fun signalLossOpacity(proposal: StoryProposal, elapsedMs: Long): Float {
        if (proposal.intensity != 2 || elapsedMs !in 0L until proposal.durationMs) return 0f
        val scene = proposal.scene
        var start = proposal.durationMs * 35 / 100
        var length = 320L
        if (scene != null) {
            val path = scene.glyphPath
            val index = if (path?.dim == true) path.arrival.beat else {
                if (scene.style != SceneStyle.SIGNAL_LOSS) return 0f
                scene.steps.indexOfFirst { it.effect == SceneEffect.ATMOSPHERE || it.backdrop }
            }
            if (index !in scene.steps.indices) return 0f
            start = scene.steps.take(index).sumOf { it.durationMs }
            val step = scene.steps[index]
            length = minOf(length, step.durationMs)
        }
        // Very short director cues keep their ordinary scanlines instead.
        val time = elapsedMs - start
        if (length < 240 || time !in 0L until length) return 0f
        val attack = time / 80f
        val release = (length - time) / 120f
        return .96f * minOf(1f, attack, release)
    }

    private val finalSyllable = Regex("""([가-힣])([\s.!?…。！？]*)\z""")

    /** Split a single complete Hangul syllable only in the displayed reply. Other endings get a cursor. */
    private fun unfinished(original: String): String {
        val last = finalSyllable.find(original) ?: return original + "▏"
        val jamo = java.text.Normalizer.normalize(last.groupValues[1], java.text.Normalizer.Form.NFD)
        return original.substring(0, last.range.first) + jamo.toList().joinToString(" ") + last.groupValues[2]
    }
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
        else -> if (frame.intrusion == SceneEffect.IME_UNSETTLED) unfinished(original) else original
    }
}
