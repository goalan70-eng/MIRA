package com.aislebyte.mira.ui

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aislebyte.core.EffectPhase
import com.aislebyte.core.Emotion
import com.aislebyte.core.InteractionPhase
import com.aislebyte.core.SceneFace

enum class AvatarState { IDLE, LISTENING, THINKING, HAPPY, JEALOUS, FROZEN, RECOVERING, FICTIONAL_EVENT;
    fun label(ko: Boolean): String = when (this) {
        IDLE -> if (ko) "차분히 기다리는 중" else "Calm and ready"
        LISTENING -> if (ko) "이야기를 듣는 중" else "Listening"
        THINKING -> if (ko) "생각하는 중" else "Thinking"
        HAPPY -> if (ko) "반갑게 미소 짓는 중" else "Smiling warmly"
        JEALOUS -> if (ko) "허구의 질투 표정" else "Fictional jealous expression"
        FROZEN -> if (ko) "허구의 연출로 잠시 멈춤" else "Brief fictional freeze"
        RECOVERING -> if (ko) "평소 모습으로 복구 중" else "Returning to normal"
        FICTIONAL_EVENT -> if (ko) "허구의 이야기 연출 중 · 모션 감소" else "Fictional story event · reduced motion"
    }
}

data class AvatarPresentation(
    val emotion: Emotion,
    val state: AvatarState,
    val animate: Boolean,
    val frozen: Boolean,
    val horrorActive: Boolean,
)

/** Display-only policy. It never mutates canonical messages, event timing or consent. */
object AvatarMotionPolicy {
    fun reduceMotion(userPreference: Boolean, systemAnimationsEnabled: Boolean) = userPreference || !systemAnimationsEnabled
    fun textPhase(phase: EffectPhase, reduced: Boolean) = if (reduced) EffectPhase.NORMAL else phase
    fun present(interaction: InteractionPhase, emotion: Emotion, hasDraft: Boolean, effect: EffectPhase, reduced: Boolean, face: SceneFace? = null,
        holdListening: Boolean = false): AvatarPresentation {
        if (holdListening && !reduced) return AvatarPresentation(Emotion.LISTENING, AvatarState.LISTENING, false, true, false)
        val showingEvent = effect != EffectPhase.NORMAL && effect != EffectPhase.RECOVER
        val displayEmotion = when {
            effect == EffectPhase.RECOVER -> Emotion.CALM
            !reduced && face == SceneFace.ORIGINAL -> Emotion.CALM
            !reduced && face == SceneFace.SMILE -> Emotion.WARM
            !reduced && face == SceneFace.STARE -> Emotion.JEALOUS
            showingEvent -> Emotion.JEALOUS
            interaction != InteractionPhase.IDLE -> Emotion.THINKING
            hasDraft -> Emotion.LISTENING
            else -> emotion
        }
        val frozen = effect == EffectPhase.FREEZE && !reduced
        val state = when {
            reduced && showingEvent -> AvatarState.FICTIONAL_EVENT
            frozen -> AvatarState.FROZEN
            effect == EffectPhase.RECOVER -> AvatarState.RECOVERING
            displayEmotion == Emotion.JEALOUS -> AvatarState.JEALOUS
            displayEmotion == Emotion.THINKING -> AvatarState.THINKING
            displayEmotion == Emotion.LISTENING -> AvatarState.LISTENING
            displayEmotion == Emotion.WARM -> AvatarState.HAPPY
            else -> AvatarState.IDLE
        }
        return AvatarPresentation(displayEmotion, state, !reduced, frozen, horrorActive = if (face == null) showingEvent else !reduced && face == SceneFace.STARE)
    }
}

/** Observe Android's Remove animations switch while this screen is open, including resume. */
@Composable
internal fun rememberSystemAnimationsEnabled(): Boolean {
    val resolver = LocalContext.current.contentResolver
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    fun read() = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    var enabled by remember(resolver) { mutableStateOf(read()) }
    DisposableEffect(resolver, lifecycle) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { enabled = read() }
        }
        val resume = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) enabled = read() }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        lifecycle.addObserver(resume)
        enabled = read()
        onDispose { resolver.unregisterContentObserver(observer); lifecycle.removeObserver(resume) }
    }
    return enabled
}
