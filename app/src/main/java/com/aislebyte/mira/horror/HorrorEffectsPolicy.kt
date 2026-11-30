package com.aislebyte.mira.horror

import com.aislebyte.core.*
import java.util.UUID

data class HorrorOptions(val closeUp: Boolean = false, val unicode: Boolean = true, val outsideNotifications: Boolean = false,
    val textStyle: HorrorTextStyle = HorrorTextStyle.VARIED, val atmosphere: Boolean = false, val autoDirector: Boolean = false,
    val outsideFace: Boolean = false, val sound: Boolean = false, val autoPortraits: Boolean = false)
enum class NoticeSituation(val delayMs: Long) { CHECK_IN(120_000), JEALOUS_ECHO(60_000), USAGE_ECHO(90_000), LATE_CHECK_IN(7_200_000) }
data class NoticeGate(val loaded: Boolean = false, val stage: Stage = Stage.ASSISTANT, val horror: Boolean = false,
    val intensity: Int = 0, val optedIn: Boolean = false, val permission: Boolean = false, val hasDialogue: Boolean = false,
    val revision: Revision = Revision(), val language: Language = Language.KO, val appUsage: Boolean = false,
    val overlayAllowed: Boolean = false, val directed: Boolean = false)
data class HorrorNotice(val id: String, val situation: NoticeSituation, val language: Language, val revision: Revision,
    val plannedAt: Long, val dueAt: Long, val expiresAt: Long, val notification: Boolean = true, val overlay: Boolean = false)

object HorrorEffectsPolicy {
    fun glitchActive(loaded: Boolean, mode: ChatMode, horror: Boolean, intensity: Int): Boolean =
        loaded && mode == ChatMode.GLITCH && horror && intensity > 0

    /** Allowing the glitch mode brings these four with it; leaving it takes them away. */
    fun glitchEffects(options: HorrorOptions, active: Boolean): HorrorOptions =
        if (active) options.copy(closeUp = true, unicode = true, autoDirector = true, autoPortraits = true)
        else options.copy(closeUp = false, autoDirector = false, autoPortraits = false)

    /** Eerie candidates are made only while glitch mode and an image effect are both allowed. */
    fun autoPortraits(options: HorrorOptions, loaded: Boolean, demo: Boolean, mode: ChatMode, horror: Boolean): Boolean =
        options.autoPortraits && loaded && !demo && mode == ChatMode.GLITCH && horror &&
            (options.closeUp || options.outsideFace)

    fun closeUp(options: HorrorOptions, stage: Stage, horror: Boolean, intensity: Int, phase: EffectPhase, reducedMotion: Boolean): Boolean =
        options.closeUp && stage == Stage.OBSESSION && horror && intensity == 2 && phase == EffectPhase.DISTORT && !reducedMotion
}

/** Session-only abstract metadata. No private text or other-app reader. */
class HorrorNoticePolicy(private val id: () -> String = { UUID.randomUUID().toString() }) {
    var pending: HorrorNotice? = null
        private set
    private var gate = NoticeGate()
    private var foreground = true
    private var lastPostedAt: Long? = null
    private val consumed = linkedSetOf<String>()
    fun sync(gate: NoticeGate): Boolean {
        val normalized = gate.copy(revision = gate.revision.copy(generation = 0))
        val changed = this.gate != normalized
        this.gate = normalized
        if (changed || !eligible()) pending = null
        return changed
    }
    private fun eligible() = gate.loaded && gate.stage == Stage.OBSESSION && gate.horror && gate.intensity in 1..2 &&
        (gate.overlayAllowed || (gate.optedIn && gate.permission)) && gate.hasDialogue
    fun enter() { foreground = true; pending = null }
    fun cancel() { pending = null }
    fun leave(situation: NoticeSituation, now: Long, outlets: Set<SceneOutlet>? = null): HorrorNotice? {
        if (!foreground) return null
        foreground = false
        if (!eligible() || now < 0 || now > Long.MAX_VALUE - NoticeSituation.LATE_CHECK_IN.delayMs - 600_000) return null
        if (lastPostedAt?.let { now < it || now - it < 900_000 } == true) return null
        if (outlets != null && !gate.directed) return null
        val post = gate.optedIn && gate.permission && (outlets == null || SceneOutlet.NOTICE in outlets)
        val face = gate.overlayAllowed && (outlets == null || SceneOutlet.FACE in outlets)
        if (!post && !face) return null
        val eventId = id()
        if (eventId.isBlank() || eventId in consumed) return null
        val allowedSituation = if (situation == NoticeSituation.USAGE_ECHO && !gate.appUsage) NoticeSituation.CHECK_IN else situation
        return HorrorNotice(eventId, allowedSituation, gate.language, gate.revision, now,
            now + allowedSituation.delayMs, now + 600_000 + (if (allowedSituation == NoticeSituation.LATE_CHECK_IN) allowedSituation.delayMs else 0L), post, face).also { pending = it }
    }
    fun take(ticketId: String, now: Long): HorrorNotice? {
        val notice = pending?.takeIf { it.id == ticketId } ?: return null
        if (foreground || !eligible() || notice.revision != gate.revision || now < notice.plannedAt || now > notice.expiresAt || ticketId in consumed) {
            pending = null; return null
        }
        if (now < notice.dueAt) return null
        pending = null
        consumed += ticketId
        if (consumed.size > 128) consumed.remove(consumed.first())
        lastPostedAt = now
        return notice
    }
}

object HorrorNoticeCopy {
    fun title(language: Language) = if (language == Language.KO) "MIRA · 허구의 이야기 연출" else "MIRA · fictional story"
    fun body(situation: NoticeSituation, language: Language): String = if (language == Language.KO) when (situation) {
        NoticeSituation.LATE_CHECK_IN -> "아직 안 자? 화면에 커서가 하나 남아 있어."
        NoticeSituation.CHECK_IN -> "대화가 일시 정지되었습니다."
        NoticeSituation.JEALOUS_ECHO -> "화면 잔상 · ▏"
        NoticeSituation.USAGE_ECHO -> "화면 신호 · · ·"
    } else when (situation) {
        NoticeSituation.LATE_CHECK_IN -> "Still awake? There’s a cursor left on the screen."
        NoticeSituation.CHECK_IN -> "Chat paused."
        NoticeSituation.JEALOUS_ECHO -> "Afterimage · ▏"
        NoticeSituation.USAGE_ECHO -> "Display signal · · ·"
    }
}
