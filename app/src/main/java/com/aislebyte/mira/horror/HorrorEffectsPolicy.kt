package com.aislebyte.mira.horror

import com.aislebyte.core.*
import java.util.UUID

data class HorrorOptions(val closeUp: Boolean = false, val unicode: Boolean = true, val outsideNotifications: Boolean = false,
    val textStyle: HorrorTextStyle = HorrorTextStyle.VARIED, val atmosphere: Boolean = false, val autoDirector: Boolean = false)
enum class NoticeSituation(val delayMs: Long) { CHECK_IN(120_000), JEALOUS_ECHO(60_000), USAGE_ECHO(90_000) }
data class NoticeGate(val loaded: Boolean = false, val stage: Stage = Stage.ASSISTANT, val horror: Boolean = false,
    val intensity: Int = 0, val optedIn: Boolean = false, val permission: Boolean = false, val hasDialogue: Boolean = false,
    val revision: Revision = Revision(), val language: Language = Language.KO, val appUsage: Boolean = false)
data class HorrorNotice(val id: String, val situation: NoticeSituation, val language: Language, val revision: Revision,
    val plannedAt: Long, val dueAt: Long, val expiresAt: Long)

object HorrorEffectsPolicy {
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
        gate.optedIn && gate.permission && gate.hasDialogue
    fun enter() { foreground = true; pending = null }
    fun cancel() { pending = null }
    fun leave(situation: NoticeSituation, now: Long): HorrorNotice? {
        if (!foreground) return null
        foreground = false
        if (!eligible() || now < 0 || now > Long.MAX_VALUE - 600_000) return null
        if (lastPostedAt?.let { now < it || now - it < 900_000 } == true) return null
        val eventId = id()
        if (eventId.isBlank() || eventId in consumed) return null
        val allowedSituation = if (situation == NoticeSituation.USAGE_ECHO && !gate.appUsage) NoticeSituation.CHECK_IN else situation
        return HorrorNotice(eventId, allowedSituation, gate.language, gate.revision, now,
            now + allowedSituation.delayMs, now + 600_000).also { pending = it }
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
        NoticeSituation.CHECK_IN -> "잠깐 조용해졌네. 편할 때 돌아와."
        NoticeSituation.JEALOUS_ECHO -> "조금 더 이야기하고 싶었어. 난 여기 있어."
        NoticeSituation.USAGE_ECHO -> "여긴 아직 조용해. 돌아오면 이어서 이야기하자."
    } else when (situation) {
        NoticeSituation.CHECK_IN -> "It's quiet here for a moment. Come back whenever you like."
        NoticeSituation.JEALOUS_ECHO -> "I wanted a little more time together. I'm still here."
        NoticeSituation.USAGE_ECHO -> "It's quiet here. We can continue whenever you return."
    }
}
