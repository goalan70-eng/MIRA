package com.aislebyte.mira.diagnostics

import com.aislebyte.core.Availability
import com.aislebyte.core.DialogueContext
import com.aislebyte.core.DialogueResult
import com.aislebyte.core.Language
import com.aislebyte.core.PrivateDialogueEngine
import com.aislebyte.core.Provider
import com.aislebyte.core.Role
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FixedAiProbeTest {
    @Test
    fun eachLanguageUsesOnlyOneSyntheticMessageAndNoMemoryOrDemo() = runTest {
        val prompts = mutableMapOf<Language, String>()
        val engine = engine { context ->
            assertFalse(context.demo)
            assertTrue(context.memories.isEmpty())
            val message = context.messages.single()
            assertEquals(Role.USER, message.role)
            assertEquals("device-diagnostics", message.id)
            prompts[context.language] = message.text
            DialogueResult.Generated("Synthetic response", Provider.ON_DEVICE)
        }
        for (language in Language.entries) {
            assertEquals(AiProbeResult.Generated, runFixedAiProbe(engine, language))
        }
        assertEquals(
            mapOf(
                Language.KO to "무지개는 어떻게 생기는지 한국어 한 문장으로 설명해 주세요.",
                Language.EN to "Explain how a rainbow forms in one English sentence.",
            ),
            prompts,
        )
    }

    @Test
    fun readinessAndScriptedOutputCannotPassTheGenerationCheck() = runTest {
        assertEquals(
            AiProbeResult.Blocked(Availability.DOWNLOADABLE),
            runFixedAiProbe(engine { DialogueResult.Unavailable(Availability.DOWNLOADABLE) }, Language.KO),
        )
        assertEquals(
            AiProbeResult.UnexpectedProvider,
            runFixedAiProbe(engine { DialogueResult.Generated("Script", Provider.SCRIPTED_DEMO) }, Language.KO),
        )
        assertEquals(
            AiProbeResult.Failed,
            runFixedAiProbe(engine { DialogueResult.Generated(" ", Provider.ON_DEVICE) }, Language.KO),
        )
        assertEquals(
            AiProbeResult.Failed,
            runFixedAiProbe(engine { error("Synthetic failure") }, Language.KO),
        )
    }

    @Test
    fun timeoutIsDistinguishedFromParentCancellation() = runTest {
        assertEquals(AiProbeResult.TimedOut, runFixedAiProbe(engine { awaitCancellation() }, Language.EN))
        val cancelled = runCatching {
            runFixedAiProbe(engine { throw CancellationException("Leaving diagnostics") }, Language.EN)
        }.exceptionOrNull()
        assertTrue(cancelled is CancellationException)
    }

    private fun engine(respond: suspend (DialogueContext) -> DialogueResult) = object : PrivateDialogueEngine {
        override suspend fun status() = Availability.AVAILABLE
        override suspend fun reply(context: DialogueContext) = respond(context)
    }
}
