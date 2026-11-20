package com.aislebyte.mira.diagnostics

import com.aislebyte.core.Availability
import com.aislebyte.core.DialogueContext
import com.aislebyte.core.DialogueResult
import com.aislebyte.core.Language
import com.aislebyte.core.Message
import com.aislebyte.core.PrivateDialogueEngine
import com.aislebyte.core.Provider
import com.aislebyte.core.Role
import com.aislebyte.core.Stage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

internal sealed interface AiProbeResult {
    data object Generated : AiProbeResult
    data object Failed : AiProbeResult
    data object TimedOut : AiProbeResult
    data object UnexpectedProvider : AiProbeResult
    data class Blocked(val availability: Availability) : AiProbeResult
}

internal suspend fun runFixedAiProbe(engine: PrivateDialogueEngine, language: Language): AiProbeResult {
    val prompt = when (language) {
        Language.KO -> "무지개는 어떻게 생기는지 한국어 한 문장으로 설명해 주세요."
        Language.EN -> "Explain how a rainbow forms in one English sentence."
    }
    val context = DialogueContext(
        stage = Stage.ASSISTANT,
        language = language,
        messages = listOf(Message(id = "device-diagnostics", turn = 1, role = Role.USER, text = prompt)),
        memories = emptyList(),
        demo = false,
    )
    return try {
        withTimeoutOrNull(30_000) {
            when (val result = engine.reply(context)) {
                is DialogueResult.Generated -> when {
                    result.provider != Provider.ON_DEVICE -> AiProbeResult.UnexpectedProvider
                    result.text.isBlank() -> AiProbeResult.Failed
                    else -> AiProbeResult.Generated
                }
                is DialogueResult.Unavailable -> when (result.reason) {
                    Availability.AVAILABLE, Availability.FAILED -> AiProbeResult.Failed
                    else -> AiProbeResult.Blocked(result.reason)
                }
            }
        } ?: AiProbeResult.TimedOut
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        AiProbeResult.Failed
    }
}
